package com.xiaomi.mirror.fix.hook;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MilinkSuperClipboardFilterTest {

    @Test
    public void isClipboardPanelPasteUri_distinguishesBareAndPanelUris() {
        assertFalse(MilinkHooks.isClipboardPanelPasteUri(null));
        assertFalse(MilinkHooks.isClipboardPanelPasteUri(""));
        assertFalse(MilinkHooks.isClipboardPanelPasteUri(
                "content://com.xiaomi.continuity.universal.clipboard/94636E47_2"));
        assertFalse(MilinkHooks.isClipboardPanelPasteUri(
                "content://com.xiaomi.continuity.universal.clipboard/94636E47_2?itemId=0"));
        assertFalse(MilinkHooks.isClipboardPanelPasteUri(
                "content://com.xiaomi.continuity.universal.clipboard/94636E47_2?itemId=0&fileName="));

        assertTrue(MilinkHooks.isClipboardPanelPasteUri(
                "content://com.xiaomi.continuity.universal.clipboard/94636E47_2?itemId=0&fileName=clip.png&dataSize=117173&mimeType=157"));
        assertTrue(MilinkHooks.isClipboardPanelPasteUri(
                "content://com.xiaomi.continuity.universal.clipboard/94636E47_2?itemId=0&isTemp=1"));
    }

    @Test
    public void shouldAllowUniversalClipboardAccess_blocksBackgroundSnoopersAndAllowsRealPastes() {
        String bareUri = "content://com.xiaomi.continuity.universal.clipboard/94636E47_2?itemId=0";
        String fileUri = "content://com.xiaomi.continuity.universal.clipboard/94636E47_2?itemId=0&fileName=clip.png&dataSize=117173&mimeType=157";
        String tempUri = "content://com.xiaomi.continuity.universal.clipboard/94636E47_2?itemId=0&isTemp=1";

        // Background system packages are always denied
        assertFalse(MilinkHooks.shouldAllowUniversalClipboardAccess("com.miui.phrase", false, fileUri));
        assertFalse(MilinkHooks.shouldAllowUniversalClipboardAccess("com.miui.gallery", false, fileUri));
        assertFalse(MilinkHooks.shouldAllowUniversalClipboardAccess("com.miui.home", false, fileUri));
        assertFalse(MilinkHooks.shouldAllowUniversalClipboardAccess("com.android.systemui", false, fileUri));
        assertFalse(MilinkHooks.shouldAllowUniversalClipboardAccess("com.milink.service", false, fileUri));

        // Empty / null package denied
        assertFalse(MilinkHooks.shouldAllowUniversalClipboardAccess(null, false, fileUri));
        assertFalse(MilinkHooks.shouldAllowUniversalClipboardAccess("", false, fileUri));

        // Third-party IME background listener reading bare URI -> BLOCKED (stops auto-download to Gallery)
        assertFalse(MilinkHooks.shouldAllowUniversalClipboardAccess("com.tencent.wetype", true, bareUri));
        assertFalse(MilinkHooks.shouldAllowUniversalClipboardAccess("com.tencent.wetype", true, null));

        // Third-party IME performing real MIUI clipboard panel paste -> ALLOWED (e.g. WeChat paste)
        assertTrue(MilinkHooks.shouldAllowUniversalClipboardAccess("com.tencent.wetype", true, fileUri));
        assertTrue(MilinkHooks.shouldAllowUniversalClipboardAccess("com.tencent.wetype", true, tempUri));

        // Normal third-party target apps -> ALLOWED
        assertTrue(MilinkHooks.shouldAllowUniversalClipboardAccess("org.telegram.messenger", false, bareUri));
        assertTrue(MilinkHooks.shouldAllowUniversalClipboardAccess("com.ss.android.lark", false, fileUri));
    }
}
