package com.xiaomi.mirror.fix.hook;

import android.content.pm.ApplicationInfo;
import android.os.Bundle;

import com.xiaomi.mirror.fix.bridge.FeatureConfig;

import org.junit.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SystemServerHooksTest {

    @Test
    public void cloneWithSuperClipboardMetaData_clonesApplicationInfoAndBundle() {
        ApplicationInfo orig = new ApplicationInfo();
        orig.packageName = "com.tencent.wetype";
        orig.uid = 10395;
        orig.metaData = null;

        ApplicationInfo copy = SystemServerHooks.cloneWithSuperClipboardMetaData(orig);
        assertNotSame(orig, copy);
        assertNull(orig.metaData);
        assertNotNull(copy.metaData);

        Bundle origMeta = new Bundle();
        orig.metaData = origMeta;

        ApplicationInfo copy2 = SystemServerHooks.cloneWithSuperClipboardMetaData(orig);
        assertNotSame(orig, copy2);
        assertNotNull(copy2.metaData);
        assertNotSame(orig.metaData, copy2.metaData);
    }

    @Test
    public void hookBackendDefaultDeoptimize_returnsFalse() throws Exception {
        HookBackend backend = new HookBackend() {
            @Override
            public String getModulePackageName() {
                return "test.pkg";
            }

            @Override
            public void log(String message) {
            }

            @Override
            public void hookMethod(Method method, MethodHookCallback callback) {
            }

            @Override
            public void hookConstructor(Constructor<?> constructor, MethodHookCallback callback) {
            }
        };
        assertFalse(backend.deoptimize(null));
        assertFalse(backend.deoptimize(Object.class.getDeclaredMethod("toString")));
    }

    @Test
    public void isEmbeddingWindowJarPath_matchesOnlyEmbeddingWindowJar() {
        assertTrue(SystemServerHooks.isEmbeddingWindowJarPath(
                "/system_ext/framework/miui-embedding-window.jar"));
        assertTrue(SystemServerHooks.isEmbeddingWindowJarPath(
                "/system_ext/framework/miui-embedding-window-ext.jar"));

        assertFalse(SystemServerHooks.isEmbeddingWindowJarPath(null));
        assertFalse(SystemServerHooks.isEmbeddingWindowJarPath(""));
        assertFalse(SystemServerHooks.isEmbeddingWindowJarPath(
                "/system_ext/framework/miui-services.jar"));
        assertFalse(SystemServerHooks.isEmbeddingWindowJarPath(
                "/system/framework/services.jar"));
    }

    @Test
    public void shouldSkipForceKillReason_skipsProjectionAndSwitchReasonsOnly() {
        assertTrue(SystemServerHooks.shouldSkipForceKillReason(null));
        assertTrue(SystemServerHooks.shouldSkipForceKillReason("app-switch-to-projection"));
        assertTrue(SystemServerHooks.shouldSkipForceKillReason("app-switch-from-projection"));
        assertTrue(SystemServerHooks.shouldSkipForceKillReason("SwitchDisplay"));
        assertTrue(SystemServerHooks.shouldSkipForceKillReason("PROJECTION_STOP"));

        assertFalse(SystemServerHooks.shouldSkipForceKillReason("user-request"));
        assertFalse(SystemServerHooks.shouldSkipForceKillReason("force-stop"));
        assertFalse(SystemServerHooks.shouldSkipForceKillReason("crash"));
    }

    @Test
    public void libXposedScopeMapping_rejectsStaleAndroidAndMapsSystem() {
        // Stale "android" entry on LibXposed must NOT masquerade as granted "system"
        Set<String> stale = FeatureConfig.normalizeLibXposedGrantedScopes(
                Arrays.asList("android", "com.xiaomi.mirror")
        );
        assertFalse(stale.contains("android"));
        assertTrue(stale.contains("com.xiaomi.mirror"));

        // Granted "system" maps to logical "android" used by shared UI/FeatureConfig
        Set<String> granted = FeatureConfig.normalizeLibXposedGrantedScopes(
                Arrays.asList("system", "com.xiaomi.mirror")
        );
        assertTrue(granted.contains("android"));
        assertTrue(granted.contains("com.xiaomi.mirror"));
        assertFalse(granted.contains("system"));

        // Request translation maps logical "android" -> "system"
        List<String> req1 = FeatureConfig.translateLibXposedRequestedScopes(
                Arrays.asList("android", "com.miui.phrase"),
                Collections.singleton("com.miui.phrase")
        );
        assertEquals(Collections.singletonList("system"), req1);

        List<String> req2 = FeatureConfig.translateLibXposedRequestedScopes(
                Collections.singletonList("android"),
                new HashSet<>(Collections.singletonList("android"))
        );
        assertTrue(req2.isEmpty());

        // Approved translation maps "system" -> logical "android"
        List<String> approved = FeatureConfig.normalizeLibXposedApprovedScopes(
                Arrays.asList("system", "com.miui.phrase")
        );
        assertEquals(Arrays.asList("android", "com.miui.phrase"), approved);
    }
}
