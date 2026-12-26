package com.xiaomi.mirror.fix.hook;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ObfuscatedClassResolverTest {

    @Test
    public void extractClassNamesFromDex_parsesDescriptorsAndAppliesFilter() {
        byte[] dex = buildMinimalDex(
                "Lcom/xiaomi/mirror/sink/c;",
                "LE4/n;",
                "Lcom/xiaomi/mirror/BuildConfig;"
        );

        List<String> all = ObfuscatedClassResolver.extractClassNamesFromDex(dex, null);
        assertEquals(
                Arrays.asList(
                        "com.xiaomi.mirror.sink.c",
                        "E4.n",
                        "com.xiaomi.mirror.BuildConfig"
                ),
                all
        );

        List<String> filtered = ObfuscatedClassResolver.extractClassNamesFromDex(
                dex, ObfuscatedClassResolver::isShortObfuscatedClassName
        );
        assertEquals(Arrays.asList("E4.n"), filtered);
    }

    @Test
    public void extractClassNamesFromDex_ignoresMalformedAndTruncatedInputs() {
        assertTrue(ObfuscatedClassResolver.extractClassNamesFromDex(null, null).isEmpty());
        assertTrue(ObfuscatedClassResolver.extractClassNamesFromDex(new byte[32], null).isEmpty());
        byte[] badMagic = new byte[128];
        badMagic[0] = 'x';
        assertTrue(ObfuscatedClassResolver.extractClassNamesFromDex(badMagic, null).isEmpty());
    }

    @Test
    public void obfuscatedNameMatchers_identifyTopLevelAndInnerShortNames() {
        assertTrue(ObfuscatedClassResolver.isShortObfuscatedClassName("E4.n"));
        assertTrue(ObfuscatedClassResolver.isShortObfuscatedClassName("G4.x0"));
        assertTrue(ObfuscatedClassResolver.isShortObfuscatedClassName("fm.b"));
        assertFalse(ObfuscatedClassResolver.isShortObfuscatedClassName("J3.g$b"));
        assertFalse(ObfuscatedClassResolver.isShortObfuscatedClassName("com.xiaomi.mirror.Mirror"));

        assertTrue(ObfuscatedClassResolver.isShortObfuscatedInnerClassName("J3.g$b"));
        assertTrue(ObfuscatedClassResolver.isShortObfuscatedInnerClassName("G3.h$b"));
        assertFalse(ObfuscatedClassResolver.isShortObfuscatedInnerClassName("E4.n"));
        assertFalse(ObfuscatedClassResolver.isShortObfuscatedInnerClassName("com.xiaomi.Foo$Bar"));
    }

    @Test
    public void parseApkPathsFromStrings_handlesManifestUrlsAndPathClassLoaderDesc() {
        List<String> paths = ObfuscatedClassResolver.parseApkPathsFromStrings(Arrays.asList(
                "jar:file:/system_ext/priv-app/MiuiMirror/MiuiMirror.apk!/AndroidManifest.xml",
                "dalvik.system.PathClassLoader[DexPathList[[zip file \"/system_ext/priv-app/MiuiMirror/MiuiMirror.apk\", zip file \"/data/app/split_feature.apk\"],nativeLibraryDirectories=[/system/lib64]]]"
        ));

        assertEquals(
                Arrays.asList(
                        "/system_ext/priv-app/MiuiMirror/MiuiMirror.apk",
                        "/data/app/split_feature.apk"
                ),
                paths
        );
    }

    @Test
    public void resolveClass_supportsFastPathAndInMemoryRememberCache() {
        ClassLoader cl = ObfuscatedClassResolverTest.class.getClassLoader();
        Class<?> byFastPath = ObfuscatedClassResolver.resolveClass(
                cl,
                "com.example.host",
                "slot_fast",
                new String[]{"com.example.Missing", SampleTarget.class.getName()},
                null,
                cls -> SampleTarget.class.equals(cls)
        );
        assertEquals(SampleTarget.class, byFastPath);

        ObfuscatedClassResolver.remember("com.example.host", "slot_remember", SampleTarget.class.getName());
        Class<?> fromMemory = ObfuscatedClassResolver.resolveClass(
                cl,
                "com.example.host",
                "slot_remember",
                new String[]{"com.example.Missing"},
                null,
                cls -> SampleTarget.class.equals(cls)
        );
        assertNotNull(fromMemory);
        assertEquals(SampleTarget.class, fromMemory);

        Class<?> unmatched = ObfuscatedClassResolver.resolveClass(
                cl,
                "com.example.host",
                "slot_missing",
                new String[]{"com.example.DoesNotExist"},
                null,
                cls -> true
        );
        assertNull(unmatched);
    }

    @Test
    public void extractMethodNameReferencingStringFromDex_findsObfuscatedMethod() {
        byte[] dex = buildMinimalDexWithMethods();
        HashSet<String> candidates = new HashSet<>(Arrays.asList("A0", "G0"));
        assertEquals(
                "G0",
                ObfuscatedClassResolver.extractMethodNameReferencingStringFromDex(
                        dex, "K3.C", "isRemoteNeedReport ignore ", candidates)
        );
        assertNull(
                ObfuscatedClassResolver.extractMethodNameReferencingStringFromDex(
                        dex, "K3.C", "does_not_exist", candidates)
        );
        assertNull(
                ObfuscatedClassResolver.extractMethodNameReferencingStringFromDex(
                        dex, "K3.C", "isRemoteNeedReport ignore ", Collections.singleton("A0"))
        );
    }

    public static final class SampleTarget {
    }

    private static byte[] buildMinimalDexWithMethods() {
        String[] strings = new String[]{
                "LK3/C;",
                "isRemoteNeedReport ignore ",
                "other string",
                "A0",
                "G0"
        };
        int headerSize = 112;
        int stringIdsOff = headerSize;
        int typeIdsOff = stringIdsOff + strings.length * 4;
        int methodIdsOff = typeIdsOff + 4; // 1 type
        int classDefsOff = methodIdsOff + 2 * 8; // 2 methods
        int dataOff = classDefsOff + 32; // 1 class

        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int[] stringDataOffsets = new int[strings.length];
        for (int i = 0; i < strings.length; i++) {
            stringDataOffsets[i] = dataOff + data.size();
            byte[] utf8 = strings[i].getBytes(StandardCharsets.UTF_8);
            data.write(utf8.length & 0x7F);
            data.write(utf8, 0, utf8.length);
            data.write(0);
        }
        // Align to 4 bytes for code_items
        while ((dataOff + data.size()) % 4 != 0) {
            data.write(0);
        }
        // code_item 0 (method A0): const-string v0, 2 ("other string"); return-void
        int code0Off = dataOff + data.size();
        writeCodeItemWithConstString(data, 2);
        // code_item 1 (method G0): const-string v0, 1 ("isRemoteNeedReport ignore "); return-void
        int code1Off = dataOff + data.size();
        writeCodeItemWithConstString(data, 1);

        // class_data_item: 0 static, 0 instance, 2 direct, 0 virtual
        int classDataOff = dataOff + data.size();
        data.write(0);
        data.write(0);
        data.write(2);
        data.write(0);
        // direct method 0: diff=0, access=0x09 (public static), codeOff=code0Off
        writeUleb128(data, 0);
        writeUleb128(data, 0x09);
        writeUleb128(data, code0Off);
        // direct method 1: diff=1, access=0x09 (public static), codeOff=code1Off
        writeUleb128(data, 1);
        writeUleb128(data, 0x09);
        writeUleb128(data, code1Off);

        byte[] dataBytes = data.toByteArray();
        byte[] dex = new byte[dataOff + dataBytes.length];
        System.arraycopy(dataBytes, 0, dex, dataOff, dataBytes.length);

        byte[] magic = "dex\n035\0".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(magic, 0, dex, 0, magic.length);
        writeIntLE(dex, 32, dex.length);
        writeIntLE(dex, 36, headerSize);
        writeIntLE(dex, 56, strings.length);
        writeIntLE(dex, 60, stringIdsOff);
        writeIntLE(dex, 64, 1);
        writeIntLE(dex, 68, typeIdsOff);
        writeIntLE(dex, 88, 2);
        writeIntLE(dex, 92, methodIdsOff);
        writeIntLE(dex, 96, 1);
        writeIntLE(dex, 100, classDefsOff);

        for (int i = 0; i < strings.length; i++) {
            writeIntLE(dex, stringIdsOff + i * 4, stringDataOffsets[i]);
        }
        writeIntLE(dex, typeIdsOff, 0); // LK3/C;
        // method_id 0 -> class_idx=0, proto_idx=0, name_idx=3 (A0)
        writeIntLE(dex, methodIdsOff + 4, 3);
        // method_id 1 -> class_idx=0, proto_idx=0, name_idx=4 (G0)
        writeIntLE(dex, methodIdsOff + 8 + 4, 4);
        // class_def 0 -> class_idx=0, class_data_off=classDataOff
        writeIntLE(dex, classDefsOff, 0);
        writeIntLE(dex, classDefsOff + 24, classDataOff);
        return dex;
    }

    private static void writeCodeItemWithConstString(ByteArrayOutputStream out, int strIdx) {
        // registers=1, ins=0, outs=0, tries=0, debug_info_off=0, insns_size=3 (u16 units)
        byte[] hdr = new byte[16 + 8];
        hdr[0] = 1; // registers_size
        writeIntLE(hdr, 12, 3); // insns_size = 3 code units
        // const-string v0, strIdx -> 0x1a 0x00, u16 strIdx
        hdr[16] = 0x1a;
        hdr[17] = 0x00;
        hdr[18] = (byte) (strIdx & 0xFF);
        hdr[19] = (byte) ((strIdx >>> 8) & 0xFF);
        // return-void -> 0x0e 0x00
        hdr[20] = 0x0e;
        hdr[21] = 0x00;
        out.write(hdr, 0, hdr.length);
    }

    private static void writeUleb128(ByteArrayOutputStream out, int value) {
        int v = value;
        do {
            int b = v & 0x7F;
            v >>>= 7;
            if (v != 0) {
                b |= 0x80;
            }
            out.write(b);
        } while (v != 0);
    }

    private static byte[] buildMinimalDex(String... descriptors) {
        int n = descriptors.length;
        int headerSize = 112;
        int stringIdsOff = headerSize;
        int typeIdsOff = stringIdsOff + n * 4;
        int classDefsOff = typeIdsOff + n * 4;
        int dataOff = classDefsOff + n * 32;

        ByteArrayOutputStream stringsData = new ByteArrayOutputStream();
        int[] stringDataOffsets = new int[n];
        for (int i = 0; i < n; i++) {
            stringDataOffsets[i] = dataOff + stringsData.size();
            byte[] utf8 = descriptors[i].getBytes(StandardCharsets.UTF_8);
            stringsData.write(utf8.length & 0x7F); // single-byte ULEB128 for short test strings
            stringsData.write(utf8, 0, utf8.length);
            stringsData.write(0); // null terminator
        }

        byte[] strBytes = stringsData.toByteArray();
        byte[] dex = new byte[dataOff + strBytes.length];
        System.arraycopy(strBytes, 0, dex, dataOff, strBytes.length);

        byte[] magic = "dex\n035\0".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(magic, 0, dex, 0, magic.length);
        writeIntLE(dex, 32, dex.length); // file_size
        writeIntLE(dex, 36, headerSize); // header_size
        writeIntLE(dex, 56, n); // string_ids_size
        writeIntLE(dex, 60, stringIdsOff);
        writeIntLE(dex, 64, n); // type_ids_size
        writeIntLE(dex, 68, typeIdsOff);
        writeIntLE(dex, 96, n); // class_defs_size
        writeIntLE(dex, 100, classDefsOff);

        for (int i = 0; i < n; i++) {
            writeIntLE(dex, stringIdsOff + i * 4, stringDataOffsets[i]);
            writeIntLE(dex, typeIdsOff + i * 4, i);
            writeIntLE(dex, classDefsOff + i * 32, i);
        }
        return dex;
    }

    private static void writeIntLE(byte[] buf, int offset, int value) {
        buf[offset] = (byte) (value & 0xFF);
        buf[offset + 1] = (byte) ((value >>> 8) & 0xFF);
        buf[offset + 2] = (byte) ((value >>> 16) & 0xFF);
        buf[offset + 3] = (byte) ((value >>> 24) & 0xFF);
    }
}
