package com.xiaomi.mirror.fix.hook;

import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.bridge.FeatureConfig;

import org.junit.After;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PhraseHooksTest {

    @After
    public void tearDown() {
        FeatureConfig.setReader(null);
    }

    @Test
    public void isPackageAllowlist_recognizesExpectedLists() {
        List<String> valid = Arrays.asList(
                "com.baidu.input_mi",
                "com.iflytek.inputmethod.miui",
                "com.sohu.inputmethod.sogou.xiaomi",
                "com.xiaomi.type"
        );
        assertTrue(PhraseHooks.isPackageAllowlist(valid));
        assertFalse(PhraseHooks.isPackageAllowlist(Collections.emptyList()));
        assertFalse(PhraseHooks.isPackageAllowlist(null));
        assertFalse(PhraseHooks.isPackageAllowlist(Arrays.asList("_display_name", "_size", "_data")));
        assertFalse(PhraseHooks.isPackageAllowlist(Collections.singletonList("27196e386b875e76adf700e7ea84e4c6eee33dfa")));
    }

    @Test
    public void isSignatureAllowlist_recognizesSha1HexLists() {
        List<String> valid = Arrays.asList(
                "27196e386b875e76adf700e7ea84e4c6eee33dfa",
                "7b6dc7079c34739ce81159719fb5eb61d2a03225",
                "3e6bd5f09ce6f728f0841e7edcf0d30ff5648cd9"
        );
        assertTrue(PhraseHooks.isSignatureAllowlist(valid));
        assertFalse(PhraseHooks.isSignatureAllowlist(Collections.emptyList()));
        assertFalse(PhraseHooks.isSignatureAllowlist(null));
        assertFalse(PhraseHooks.isSignatureAllowlist(Collections.singletonList("com.sohu.inputmethod.sogou.xiaomi")));
        assertFalse(PhraseHooks.isSignatureAllowlist(Collections.singletonList("27196e386b875e76adf700e7ea84e4c6eee33dfz")));
        assertFalse(PhraseHooks.isSignatureAllowlist(Collections.singletonList("27196e386b875e76")));
    }

    @Test
    public void extractImePackagesFromSettings_parsesDefaultAndEnabledWithSubtypes() {
        Set<String> pkgs = PhraseHooks.extractImePackagesFromSettings(
                "com.tencent.wetype/.plugin.hld.WxHldService",
                "com.sohu.inputmethod.sogou.xiaomi/.SogouIME;123456:com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME;789;101:com.example.ime/.Service"
        );
        assertEquals(4, pkgs.size());
        assertTrue(pkgs.contains("com.tencent.wetype"));
        assertTrue(pkgs.contains("com.sohu.inputmethod.sogou.xiaomi"));
        assertTrue(pkgs.contains("com.google.android.inputmethod.latin"));
        assertTrue(pkgs.contains("com.example.ime"));

        assertTrue(PhraseHooks.extractImePackagesFromSettings(null, null).isEmpty());
        assertTrue(PhraseHooks.extractImePackagesFromSettings("", "::;").isEmpty());
    }

    @Test
    public void dynamicAllowlist_respectsOriginalAndFeatureToggle() {
        List<String> orig = Arrays.asList("com.sohu.inputmethod.sogou.xiaomi", "com.xiaomi.type");
        PhraseHooks.DynamicAllowlist wrapper = new PhraseHooks.DynamicAllowlist(
                orig,
                o -> "com.tencent.wetype".equals(o)
        );

        assertEquals(2, wrapper.size());
        assertEquals("com.sohu.inputmethod.sogou.xiaomi", wrapper.get(0));
        assertEquals("com.xiaomi.type", wrapper.get(1));

        // Feature disabled: original allowed, third-party denied
        FeatureConfig.setReader((key, defVal) -> false);
        assertTrue(wrapper.contains("com.xiaomi.type"));
        assertFalse(wrapper.contains("com.tencent.wetype"));
        assertFalse(wrapper.contains("com.unknown.app"));

        // Feature enabled: original allowed, matched third-party allowed, unmatched denied
        FeatureConfig.setReader((key, defVal) -> FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD.equals(key));
        assertTrue(wrapper.contains("com.xiaomi.type"));
        assertTrue(wrapper.contains("com.tencent.wetype"));
        assertFalse(wrapper.contains("com.unknown.app"));
    }

    @Test
    public void featureConfig_reportsRequiredScopesForUnlockSuperClipboard() {
        List<String> scopes = FeatureConfig.getRequiredScopesForFeature(FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD);
        assertEquals(
                Arrays.asList("android", BridgeProtocol.MILINK_PACKAGE, BridgeProtocol.PHRASE_PACKAGE),
                scopes
        );
        assertEquals(
                BridgeProtocol.PHRASE_PACKAGE,
                FeatureConfig.getRequiredScopeForFeature(FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD)
        );
        assertFalse(FeatureConfig.getDefaultValue(FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD));
    }
}
