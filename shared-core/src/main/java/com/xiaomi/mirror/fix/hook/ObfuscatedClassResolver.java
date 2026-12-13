package com.xiaomi.mirror.fix.hook;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 基于结构签名的动态混淆类解析与版本缓存器：
 * 1. Fast-path 优先尝试已知版本候选类名（零 IO 开销）；
 * 2. 命中失效时读取与宿主当前 versionCode 绑定的 SharedPreferences 缓存；
 * 3. 仍未命中则纯 Java 扫描宿主 APK DEX class_defs 定位符合签名校验的类并持久化缓存，
 *    降低超级小爱 / 跨屏协同升级混淆重排导致的 Hook 失效风险。
 */
public final class ObfuscatedClassResolver {

    private static final String PREFS_NAME = "mmf_obf_class_cache_v1";
    private static final int DEX_HEADER_MIN_LEN = 112;
    private static final int OFF_STRING_IDS_SIZE = 56;
    private static final int OFF_STRING_IDS_OFF = 60;
    private static final int OFF_TYPE_IDS_SIZE = 64;
    private static final int OFF_TYPE_IDS_OFF = 68;
    private static final int OFF_CLASS_DEFS_SIZE = 96;
    private static final int OFF_CLASS_DEFS_OFF = 100;

    private static volatile Context sAppContext;
    private static final Map<String, String> sMemoryClassCache = new HashMap<>();
    private static final Map<String, String> sPendingRemember = new HashMap<>();
    private static final Map<String, List<String>> sApkClassNamesCache = new HashMap<>();

    private ObfuscatedClassResolver() {
    }

    public static void attachContext(Context context) {
        if (context == null) return;
        Context appCtx = context.getApplicationContext();
        if (appCtx == null) {
            appCtx = context;
        }
        if (sAppContext == null) {
            sAppContext = appCtx;
        }
        flushPendingRemember(sAppContext);
    }

    public static void remember(String hostPkg, String slotKey, String className) {
        if (isEmpty(hostPkg) || isEmpty(slotKey) || isEmpty(className)) return;
        String memKey = memoryKey(hostPkg, slotKey);
        synchronized (sMemoryClassCache) {
            sMemoryClassCache.put(memKey, className);
        }
        Context ctx = sAppContext;
        if (ctx != null) {
            persistToPrefs(ctx, hostPkg, slotKey, className);
        } else {
            synchronized (sPendingRemember) {
                sPendingRemember.put(memKey, className);
            }
        }
    }

    public static Class<?> resolveClass(
            ClassLoader cl,
            String hostPkg,
            String slotKey,
            String[] knownCandidates,
            Predicate<String> nameFilter,
            Predicate<Class<?>> validator
    ) {
        if (cl == null || validator == null) return null;

        // 1. Fast-path：已知候选类名
        if (knownCandidates != null) {
            for (String candidate : knownCandidates) {
                Class<?> cls = loadIfValid(cl, candidate, validator);
                if (cls != null) {
                    if (!isEmpty(hostPkg) && !isEmpty(slotKey)) {
                        remember(hostPkg, slotKey, cls.getName());
                    }
                    return cls;
                }
            }
        }

        // 2. 内存缓存 / 按宿主 versionCode 绑定的持久化缓存
        String memKey = (!isEmpty(hostPkg) && !isEmpty(slotKey)) ? memoryKey(hostPkg, slotKey) : null;
        if (memKey != null) {
            String memCached;
            synchronized (sMemoryClassCache) {
                memCached = sMemoryClassCache.get(memKey);
            }
            Class<?> cls = loadIfValid(cl, memCached, validator);
            if (cls != null) {
                return cls;
            }
            Context ctx = sAppContext;
            if (ctx != null) {
                String persisted = loadFromPrefs(ctx, hostPkg, slotKey);
                cls = loadIfValid(cl, persisted, validator);
                if (cls != null) {
                    synchronized (sMemoryClassCache) {
                        sMemoryClassCache.put(memKey, cls.getName());
                    }
                    return cls;
                }
            }
        }

        // 3. 纯 Java 扫描 APK DEX class_defs 并校验结构签名
        List<String> allDexClasses = getOrScanApkClassNames(cl);
        if (allDexClasses.isEmpty()) {
            return null;
        }
        for (String className : allDexClasses) {
            if (nameFilter != null && !nameFilter.test(className)) {
                continue;
            }
            Class<?> cls = loadIfValid(cl, className, validator);
            if (cls != null) {
                if (!isEmpty(hostPkg) && !isEmpty(slotKey)) {
                    remember(hostPkg, slotKey, cls.getName());
                }
                return cls;
            }
        }
        return null;
    }

    /**
     * 匹配典型 R8 短混淆顶层类名，如 E4.n / G4.x0 / fm.b / em.b / Z3.c（不含内部类 $）。
     */
    public static boolean isShortObfuscatedClassName(String className) {
        if (isEmpty(className) || className.indexOf('$') >= 0) return false;
        int dot = className.indexOf('.');
        if (dot <= 0 || dot >= className.length() - 1) return false;
        if (className.indexOf('.', dot + 1) >= 0) return false;
        int pkgLen = dot;
        int simpleLen = className.length() - dot - 1;
        if (pkgLen > 4 || simpleLen > 4) return false;
        return isAsciiAlphaNum(className, 0, dot)
                && isAsciiAlphaNum(className, dot + 1, className.length());
    }

    /**
     * 匹配典型 R8 短混淆内部类名，如 J3.g$b / G3.h$b。
     */
    public static boolean isShortObfuscatedInnerClassName(String className) {
        if (isEmpty(className)) return false;
        int dollar = className.indexOf('$');
        if (dollar <= 0 || dollar >= className.length() - 1) return false;
        if (className.indexOf('$', dollar + 1) >= 0) return false;
        String outer = className.substring(0, dollar);
        String inner = className.substring(dollar + 1);
        return isShortObfuscatedClassName(outer)
                && inner.length() <= 4
                && isAsciiAlphaNum(inner, 0, inner.length());
    }

    private static Class<?> loadIfValid(ClassLoader cl, String className, Predicate<Class<?>> validator) {
        if (isEmpty(className)) return null;
        try {
            Class<?> cls = cl.loadClass(className);
            if (validator.test(cls)) {
                return cls;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void flushPendingRemember(Context ctx) {
        if (ctx == null) return;
        Map<String, String> snapshot;
        synchronized (sPendingRemember) {
            if (sPendingRemember.isEmpty()) return;
            snapshot = new HashMap<>(sPendingRemember);
            sPendingRemember.clear();
        }
        for (Map.Entry<String, String> entry : snapshot.entrySet()) {
            String key = entry.getKey();
            int sep = key.indexOf('|');
            if (sep > 0 && sep < key.length() - 1) {
                persistToPrefs(ctx, key.substring(0, sep), key.substring(sep + 1), entry.getValue());
            }
        }
    }

    private static String loadFromPrefs(Context ctx, String hostPkg, String slotKey) {
        try {
            long versionCode = resolvePackageVersionCode(ctx, hostPkg);
            if (versionCode < 0L) return null;
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            return prefs.getString(versionedPrefKey(hostPkg, versionCode, slotKey), null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void persistToPrefs(Context ctx, String hostPkg, String slotKey, String className) {
        try {
            long versionCode = resolvePackageVersionCode(ctx, hostPkg);
            if (versionCode < 0L) return;
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String targetKey = versionedPrefKey(hostPkg, versionCode, slotKey);
            if (className.equals(prefs.getString(targetKey, null))) {
                return;
            }
            SharedPreferences.Editor editor = prefs.edit();
            String pkgPrefix = hostPkg + ":";
            String currentVersionPrefix = pkgPrefix + versionCode + "|";
            for (String existingKey : prefs.getAll().keySet()) {
                if (existingKey != null && existingKey.startsWith(pkgPrefix) && !existingKey.startsWith(currentVersionPrefix)) {
                    editor.remove(existingKey);
                }
            }
            editor.putString(targetKey, className);
            editor.apply();
        } catch (Throwable ignored) {
        }
    }

    private static long resolvePackageVersionCode(Context ctx, String hostPkg) {
        try {
            PackageInfo info = ctx.getPackageManager().getPackageInfo(hostPkg, 0);
            if (info == null) return -1L;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                return info.getLongVersionCode();
            }
            @SuppressWarnings("deprecation")
            long code = info.versionCode;
            return code;
        } catch (Throwable ignored) {
            return -1L;
        }
    }

    private static List<String> getOrScanApkClassNames(ClassLoader cl) {
        List<String> apkPaths = discoverApkPaths(cl);
        if (apkPaths.isEmpty()) {
            return Collections.emptyList();
        }
        String cacheKey = String.join("|", apkPaths);
        synchronized (sApkClassNamesCache) {
            List<String> cached = sApkClassNamesCache.get(cacheKey);
            if (cached != null) {
                return cached;
            }
        }
        Set<String> merged = new LinkedHashSet<>();
        byte[] buf = new byte[8192];
        for (String apkPath : apkPaths) {
            File file = new File(apkPath);
            if (!file.isFile() || !file.canRead()) continue;
            try (ZipFile zip = new ZipFile(file)) {
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    String name = entry.getName();
                    if (name == null || !name.startsWith("classes") || !name.endsWith(".dex")) {
                        continue;
                    }
                    try (InputStream is = zip.getInputStream(entry)) {
                        ByteArrayOutputStream baos = new ByteArrayOutputStream(
                                entry.getSize() > 0 && entry.getSize() < 16 * 1024 * 1024
                                        ? (int) entry.getSize()
                                        : 65536);
                        int read;
                        while ((read = is.read(buf)) != -1) {
                            baos.write(buf, 0, read);
                        }
                        merged.addAll(extractClassNamesFromDex(baos.toByteArray(), null));
                    } catch (Throwable ignored) {
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        List<String> result = Collections.unmodifiableList(new ArrayList<>(merged));
        if (!result.isEmpty()) {
            synchronized (sApkClassNamesCache) {
                sApkClassNamesCache.put(cacheKey, result);
            }
        }
        return result;
    }

    static List<String> discoverApkPaths(ClassLoader cl) {
        List<String> sources = new ArrayList<>();
        try {
            Enumeration<URL> urls = cl.getResources("AndroidManifest.xml");
            while (urls != null && urls.hasMoreElements()) {
                URL url = urls.nextElement();
                if (url != null) {
                    sources.add(url.toString());
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            sources.add(cl.toString());
        } catch (Throwable ignored) {
        }
        return parseApkPathsFromStrings(sources);
    }

    static List<String> parseApkPathsFromStrings(List<String> sources) {
        if (sources == null || sources.isEmpty()) return Collections.emptyList();
        Set<String> paths = new LinkedHashSet<>();
        for (String src : sources) {
            if (isEmpty(src)) continue;
            if (src.startsWith("jar:file:")) {
                int bang = src.indexOf("!/");
                String rawUri = bang > 4 ? src.substring(4, bang) : src.substring(4);
                try {
                    String path = new URI(rawUri).getPath();
                    if (!isEmpty(path)) {
                        paths.add(path);
                    }
                } catch (Throwable ignored) {
                    String fallback = rawUri.startsWith("file:") ? rawUri.substring(5) : rawUri;
                    if (!isEmpty(fallback)) {
                        paths.add(fallback);
                    }
                }
            }
            int searchFrom = 0;
            String marker = "zip file \"";
            while (true) {
                int idx = src.indexOf(marker, searchFrom);
                if (idx < 0) break;
                int pathStart = idx + marker.length();
                int pathEnd = src.indexOf('"', pathStart);
                if (pathEnd <= pathStart) break;
                String candidate = src.substring(pathStart, pathEnd).trim();
                if (!candidate.isEmpty()) {
                    paths.add(candidate);
                }
                searchFrom = pathEnd + 1;
            }
        }
        return new ArrayList<>(paths);
    }

    static List<String> extractClassNamesFromDex(byte[] dexBytes, Predicate<String> nameFilter) {
        if (dexBytes == null || dexBytes.length < DEX_HEADER_MIN_LEN) {
            return Collections.emptyList();
        }
        if (dexBytes[0] != 'd' || dexBytes[1] != 'e' || dexBytes[2] != 'x' || dexBytes[3] != '\n') {
            return Collections.emptyList();
        }
        int stringIdsSize = readIntLE(dexBytes, OFF_STRING_IDS_SIZE);
        int stringIdsOff = readIntLE(dexBytes, OFF_STRING_IDS_OFF);
        int typeIdsSize = readIntLE(dexBytes, OFF_TYPE_IDS_SIZE);
        int typeIdsOff = readIntLE(dexBytes, OFF_TYPE_IDS_OFF);
        int classDefsSize = readIntLE(dexBytes, OFF_CLASS_DEFS_SIZE);
        int classDefsOff = readIntLE(dexBytes, OFF_CLASS_DEFS_OFF);

        if (stringIdsSize <= 0 || typeIdsSize <= 0 || classDefsSize <= 0
                || stringIdsOff < 0 || typeIdsOff < 0 || classDefsOff < 0) {
            return Collections.emptyList();
        }
        if ((long) stringIdsOff + (long) stringIdsSize * 4L > dexBytes.length
                || (long) typeIdsOff + (long) typeIdsSize * 4L > dexBytes.length
                || (long) classDefsOff + (long) classDefsSize * 32L > dexBytes.length) {
            return Collections.emptyList();
        }

        List<String> out = new ArrayList<>(Math.min(classDefsSize, 4096));
        for (int i = 0; i < classDefsSize; i++) {
            int typeIdx = readIntLE(dexBytes, classDefsOff + i * 32);
            if (typeIdx < 0 || typeIdx >= typeIdsSize) continue;
            int stringIdx = readIntLE(dexBytes, typeIdsOff + typeIdx * 4);
            if (stringIdx < 0 || stringIdx >= stringIdsSize) continue;
            int strDataOff = readIntLE(dexBytes, stringIdsOff + stringIdx * 4);
            if (strDataOff < 0 || strDataOff >= dexBytes.length) continue;

            // Skip ULEB128 utf16_size
            int pos = strDataOff;
            int lebCount = 0;
            while (pos < dexBytes.length && lebCount < 5) {
                int b = dexBytes[pos++] & 0xFF;
                lebCount++;
                if ((b & 0x80) == 0) {
                    break;
                }
            }
            if (pos >= dexBytes.length) continue;

            int strStart = pos;
            int strEnd = strStart;
            while (strEnd < dexBytes.length && dexBytes[strEnd] != 0) {
                strEnd++;
            }
            if (strEnd >= dexBytes.length) continue;
            int len = strEnd - strStart;
            if (len < 3 || dexBytes[strStart] != 'L' || dexBytes[strEnd - 1] != ';') {
                continue;
            }
            String className = new String(dexBytes, strStart + 1, len - 2, StandardCharsets.UTF_8)
                    .replace('/', '.');
            if (nameFilter == null || nameFilter.test(className)) {
                out.add(className);
            }
        }
        return out;
    }

    private static int readIntLE(byte[] buf, int offset) {
        return (buf[offset] & 0xFF)
                | ((buf[offset + 1] & 0xFF) << 8)
                | ((buf[offset + 2] & 0xFF) << 16)
                | ((buf[offset + 3] & 0xFF) << 24);
    }

    private static boolean isAsciiAlphaNum(String s, int start, int end) {
        if (end <= start) return false;
        for (int i = start; i < end; i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '_';
            if (!ok) return false;
        }
        return true;
    }

    private static String memoryKey(String hostPkg, String slotKey) {
        return hostPkg + "|" + slotKey;
    }

    private static String versionedPrefKey(String hostPkg, long versionCode, String slotKey) {
        return hostPkg + ":" + versionCode + "|" + slotKey;
    }

    private static boolean isEmpty(String s) {
        return s == null || s.isEmpty();
    }
}
