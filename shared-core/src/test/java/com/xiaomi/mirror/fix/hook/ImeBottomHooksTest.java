package com.xiaomi.mirror.fix.hook;

import com.xiaomi.mirror.fix.bridge.FeatureConfig;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ImeBottomHooksTest {

    @Test
    public void isMiuiBuiltinIme_identifiesOemPackages() {
        assertTrue(ImeBottomHooks.isMiuiBuiltinIme("com.sohu.inputmethod.sogou.xiaomi"));
        assertTrue(ImeBottomHooks.isMiuiBuiltinIme("com.baidu.input_mi"));
        assertTrue(ImeBottomHooks.isMiuiBuiltinIme("com.iflytek.inputmethod.miui"));
        assertTrue(ImeBottomHooks.isMiuiBuiltinIme("com.xiaomi.type"));
        assertTrue(ImeBottomHooks.isMiuiBuiltinIme("com.iflytek.inputmethod.blackshark"));
        assertTrue(ImeBottomHooks.isMiuiBuiltinIme("com.baidu.input_heisha"));

        assertFalse(ImeBottomHooks.isMiuiBuiltinIme("com.tencent.wetype"));
        assertFalse(ImeBottomHooks.isMiuiBuiltinIme("com.google.android.inputmethod.latin"));
        assertFalse(ImeBottomHooks.isMiuiBuiltinIme(""));
        assertFalse(ImeBottomHooks.isMiuiBuiltinIme(null));
    }

    @Test
    public void isDarkColor_evaluatesPerceivedLuminance() {
        assertTrue(ImeBottomHooks.isDarkColor(0xFF000000));
        assertTrue(ImeBottomHooks.isDarkColor(0xFF1F1F1F));
        assertTrue(ImeBottomHooks.isDarkColor(0xFF1A3A5C));

        assertFalse(ImeBottomHooks.isDarkColor(0xFFFFFFFF));
        assertFalse(ImeBottomHooks.isDarkColor(0xFFF2F3F5));
        assertFalse(ImeBottomHooks.isDarkColor(0xFFD6E4FF));
    }

    @Test
    public void resolveBottomColorSpec_handlesOpaqueAndTransparentModes() {
        ImeBottomHooks.BottomColorSpec opaqueDark = ImeBottomHooks.resolveBottomColorSpec(0xFF121212, false);
        assertTrue(opaqueDark.isCustom);
        assertEquals(0xFF121212, opaqueDark.bgColor);
        assertEquals(0xCCFFFFFF, opaqueDark.iconUnpressed);
        assertEquals(0xFFFFFFFF, opaqueDark.iconPressed);
        assertEquals(2, opaqueDark.phraseThemeMode);

        ImeBottomHooks.BottomColorSpec opaqueLight = ImeBottomHooks.resolveBottomColorSpec(0xFFEFEFEF, true);
        assertTrue(opaqueLight.isCustom);
        assertEquals(0xFFEFEFEF, opaqueLight.bgColor);
        assertEquals(0x99000000, opaqueLight.iconUnpressed);
        assertEquals(0xFF000000, opaqueLight.iconPressed);
        assertEquals(1, opaqueLight.phraseThemeMode);

        ImeBottomHooks.BottomColorSpec transparentDark = ImeBottomHooks.resolveBottomColorSpec(0x00000000, true);
        assertTrue(transparentDark.isCustom);
        assertEquals(0xFF1F1F1F, transparentDark.bgColor);
        assertEquals(0xCCFFFFFF, transparentDark.iconUnpressed);
        assertEquals(0xFFFFFFFF, transparentDark.iconPressed);
        assertEquals(2, transparentDark.phraseThemeMode);

        ImeBottomHooks.BottomColorSpec transparentLight = ImeBottomHooks.resolveBottomColorSpec(0x00000000, false);
        assertFalse(transparentLight.isCustom);
        assertEquals(3, transparentLight.phraseThemeMode);
    }

    @Test
    public void featureConfig_includesUnlockImeBottomBarDefaultFalse() {
        assertTrue(Arrays.asList(FeatureConfig.ALL_KEYS).contains(FeatureConfig.KEY_UNLOCK_IME_BOTTOM_BAR));
        assertFalse(FeatureConfig.getDefaultValue(FeatureConfig.KEY_UNLOCK_IME_BOTTOM_BAR));
        assertTrue(FeatureConfig.getRequiredScopesForFeature(FeatureConfig.KEY_UNLOCK_IME_BOTTOM_BAR).isEmpty());
    }
}
