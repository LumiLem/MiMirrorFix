package com.xiaomi.mirror.fix.bridge;

import android.service.notification.StatusBarNotification;

import org.junit.Test;

import java.lang.reflect.Method;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

public class VoiceAssistReflectionUtilTest {

    @SuppressWarnings("unused")
    private static class FakeExactListener {
        public void onNotificationPosted(StatusBarNotification sbn) {
        }

        public void onNotificationRemoved(StatusBarNotification sbn) {
        }

        private void p(StatusBarNotification sbn) {
        }
    }

    @SuppressWarnings("unused")
    private static class FakeRenamedListener {
        public void onNotificationPosted(StatusBarNotification sbn) {
        }

        public void onNotificationRemoved(StatusBarNotification sbn) {
        }

        private void handlePosted(StatusBarNotification sbn) {
        }
    }

    @SuppressWarnings("unused")
    private static class FakeStaticAccessorListener {
        public void onNotificationPosted(StatusBarNotification sbn) {
        }

        public void onNotificationPosted(StatusBarNotification sbn, Object rankingMap) {
        }

        public static void access$handleNotificationPosted(
                FakeStaticAccessorListener self,
                StatusBarNotification sbn
        ) {
        }
    }

    @Test
    public void findHandleNotificationPostedMethod_prefersExactP() {
        Method m = VoiceAssistReflectionUtil.findHandleNotificationPostedMethod(FakeExactListener.class);
        assertNotNull(m);
        assertEquals("p", m.getName());
    }

    @Test
    public void findHandleNotificationPostedMethod_fallsBackToUniqueVoidSingleArgMethod() {
        Method m = VoiceAssistReflectionUtil.findHandleNotificationPostedMethod(FakeRenamedListener.class);
        assertNotNull(m);
        assertEquals("handlePosted", m.getName());
    }

    @Test
    public void findHandleNotificationPostedMethod_fallsBackToStaticSyntheticAccessor() {
        Method m = VoiceAssistReflectionUtil.findHandleNotificationPostedMethod(FakeStaticAccessorListener.class);
        assertNotNull(m);
        assertEquals("access$handleNotificationPosted", m.getName());
    }
}
