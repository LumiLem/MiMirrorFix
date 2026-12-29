package com.xiaomi.mirror.fix.hook;

import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.bridge.FeatureConfig;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MirrorDeviceCompatHelperTest {

    @Test
    public void deviceTypeClassificationAndMapping() {
        assertFalse(MirrorDeviceCompatHelper.isMacDeviceType(4));
        assertFalse(MirrorDeviceCompatHelper.isMacDeviceType(12));
        for (int t = 13; t <= 17; t++) {
            assertTrue(MirrorDeviceCompatHelper.isMacDeviceType(t));
            assertTrue(MirrorDeviceCompatHelper.isMacOrCommonPc(t));
            assertEquals("Mac", MirrorDeviceCompatHelper.mapFusionDeviceType(t, "Unknown"));
        }
        assertFalse(MirrorDeviceCompatHelper.isMacDeviceType(18));
        assertTrue(MirrorDeviceCompatHelper.isCommonPcDeviceType(21));
        assertTrue(MirrorDeviceCompatHelper.isMacOrCommonPc(21));
        assertEquals("CommonPc", MirrorDeviceCompatHelper.mapFusionDeviceType(21, "Unknown"));
        assertEquals("Windows", MirrorDeviceCompatHelper.mapFusionDeviceType(4, "Windows"));
        assertEquals("AndroidPad", MirrorDeviceCompatHelper.mapFusionDeviceType(2, "AndroidPad"));
    }

    @Test
    public void lockscreenSubscreenFlagsLogic() {
        assertEquals(0x1800, MirrorDeviceCompatHelper.computeLockscreenSubscreenFlags(0, 35, 0));
        assertEquals(0x1800, MirrorDeviceCompatHelper.computeLockscreenSubscreenFlags(0, 34, 0));
        assertEquals(0x1800, MirrorDeviceCompatHelper.computeLockscreenSubscreenFlags(0, 33, 1));
        assertEquals(0, MirrorDeviceCompatHelper.computeLockscreenSubscreenFlags(0, 33, 0));
        assertEquals(0, MirrorDeviceCompatHelper.computeLockscreenSubscreenFlags(0, 31, 2));
        assertEquals(0x2000, MirrorDeviceCompatHelper.computeLockscreenSubscreenFlags(0x2000, 35, 0));
    }

    @Test
    public void featureConfigRegistersNewSwitches() {
        assertTrue(Arrays.asList(FeatureConfig.ALL_KEYS)
                .contains(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC));
        assertTrue(Arrays.asList(FeatureConfig.ALL_KEYS)
                .contains(FeatureConfig.KEY_PC_LOCKSCREEN_SUBSCREEN));
        assertFalse(FeatureConfig.getDefaultValue(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC));
        assertFalse(FeatureConfig.getDefaultValue(FeatureConfig.KEY_PC_LOCKSCREEN_SUBSCREEN));
        assertEquals(BridgeProtocol.MIRROR_PACKAGE,
                FeatureConfig.getRequiredScopeForFeature(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC));
        assertEquals(BridgeProtocol.MIRROR_PACKAGE,
                FeatureConfig.getRequiredScopeForFeature(FeatureConfig.KEY_PC_LOCKSCREEN_SUBSCREEN));
    }

    @Test
    public void macFusionAllowAndLegacyFallbackHelpers() {
        assertTrue(MirrorDeviceCompatHelper.shouldAllowMacInFusionCenter("Mac", true, 0, true));
        assertTrue(MirrorDeviceCompatHelper.shouldAllowMacInFusionCenter("Mac", false, 1, true));
        assertFalse(MirrorDeviceCompatHelper.shouldAllowMacInFusionCenter("Mac", false, 0, true));
        assertFalse(MirrorDeviceCompatHelper.shouldAllowMacInFusionCenter("Mac", true, 1, false));
        assertFalse(MirrorDeviceCompatHelper.shouldAllowMacInFusionCenter("CommonPc", true, 1, true));

        assertEquals("Mac",
                MirrorDeviceCompatHelper.resolveCompatCirculateDeviceType("Mac", "Mac", true, true));
        assertEquals("Windows",
                MirrorDeviceCompatHelper.resolveCompatCirculateDeviceType("Mac", "Mac", false, true));
        assertEquals("CommonPc",
                MirrorDeviceCompatHelper.resolveCompatCirculateDeviceType("CommonPc", "CommonPc", true, true));
        assertEquals("Windows",
                MirrorDeviceCompatHelper.resolveCompatCirculateDeviceType("CommonPc", "CommonPc", true, false));
        assertEquals("AndroidPad",
                MirrorDeviceCompatHelper.resolveCompatCirculateDeviceType("AndroidPad", "AndroidPad", false, false));
    }

    public static class MockClientChannelOptionsV2 {
        private int mediumType;

        public MockClientChannelOptionsV2(int mediumType) {
            this.mediumType = mediumType;
        }

        public int getConnectMediumType() {
            return mediumType;
        }

        public MockClientChannelOptionsV2 setConnectMediumType(int mediumType) {
            this.mediumType = mediumType;
            return this;
        }
    }

    @Test
    public void pcMirrorWlanConnectOverrideLogic() {
        assertTrue(Arrays.asList(FeatureConfig.ALL_KEYS)
                .contains(FeatureConfig.KEY_PC_MIRROR_WLAN_CONNECT));
        assertFalse(FeatureConfig.getDefaultValue(FeatureConfig.KEY_PC_MIRROR_WLAN_CONNECT));
        assertEquals(BridgeProtocol.MIRROR_PACKAGE,
                FeatureConfig.getRequiredScopeForFeature(FeatureConfig.KEY_PC_MIRROR_WLAN_CONNECT));

        assertEquals(0x80, MirrorDeviceCompatHelper.computePcMirrorWlanMediumType(0x20));
        assertEquals(0x02, MirrorDeviceCompatHelper.computePcMirrorWlanMediumType(0x02));
        assertEquals(0x80, MirrorDeviceCompatHelper.computePcMirrorWlanMediumType(0x80));
        assertEquals(0, MirrorDeviceCompatHelper.computePcMirrorWlanMediumType(0));

        MockClientChannelOptionsV2 p2pOpts = new MockClientChannelOptionsV2(0x20);
        assertTrue(MirrorDeviceCompatHelper.applyPcWlanMediumOverride(p2pOpts));
        assertEquals(0x80, p2pOpts.getConnectMediumType());
        assertFalse(MirrorDeviceCompatHelper.applyPcWlanMediumOverride(p2pOpts));

        MockClientChannelOptionsV2 bleOpts = new MockClientChannelOptionsV2(0x02);
        assertFalse(MirrorDeviceCompatHelper.applyPcWlanMediumOverride(bleOpts));
        assertEquals(0x02, bleOpts.getConnectMediumType());
    }

    @Test
    public void projectionControlSwitchesAndScreenCountHelpers() {
        String[] mirrorKeys = new String[]{
                FeatureConfig.KEY_PC_DISABLE_PROJECTION_EMBEDDING,
                FeatureConfig.KEY_PC_UNLIMIT_SCREEN_COUNT,
                FeatureConfig.KEY_PC_BYPASS_APPLOCK,
                FeatureConfig.KEY_PC_BYPASS_PRIVACY_BLOCK
        };
        for (String key : mirrorKeys) {
            assertTrue("missing key " + key, Arrays.asList(FeatureConfig.ALL_KEYS).contains(key));
            assertFalse("default must be false for " + key, FeatureConfig.getDefaultValue(key));
            assertEquals(BridgeProtocol.MIRROR_PACKAGE, FeatureConfig.getRequiredScopeForFeature(key));
        }

        assertTrue(Arrays.asList(FeatureConfig.ALL_KEYS)
                .contains(FeatureConfig.KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH));
        assertFalse(FeatureConfig.getDefaultValue(FeatureConfig.KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH));
        assertEquals("android",
                FeatureConfig.getRequiredScopeForFeature(FeatureConfig.KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH));

        assertEquals(3, MirrorDeviceCompatHelper.computeMaxScreenCount(3, false));
        assertEquals(8, MirrorDeviceCompatHelper.computeMaxScreenCount(2, true));
        assertEquals(8, MirrorDeviceCompatHelper.computeMaxScreenCount(3, true));
        assertEquals(12, MirrorDeviceCompatHelper.computeMaxScreenCount(12, true));

        assertFalse(MirrorDeviceCompatHelper.shouldAllowSubscreenCount(0, false));
        assertTrue(MirrorDeviceCompatHelper.shouldAllowSubscreenCount(2, true));
        assertTrue(MirrorDeviceCompatHelper.shouldAllowSubscreenCount(7, true));
        assertFalse(MirrorDeviceCompatHelper.shouldAllowSubscreenCount(8, true));
    }
}
