package com.xiaomi.mirror.fix.traditional;

import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.hook.HookBackend;
import com.xiaomi.mirror.fix.hook.HookParam;
import com.xiaomi.mirror.fix.hook.MethodHookCallback;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

import java.lang.reflect.Constructor;
import java.lang.reflect.Member;
import java.lang.reflect.Method;

/**
 * 传统 Xposed API 82 的 HookBackend 极薄适配层。
 */
final class TraditionalHookBackend implements HookBackend {

    private static final String TAG = "[MiMirrorFix-Trad] ";
    private static final String EXTRA_HP = "mmf_hp";
    private static final String EXTRA_SHORT = "mmf_short";

    @Override
    public String getModulePackageName() {
        return BridgeProtocol.PKG_TRADITIONAL;
    }

    @Override
    public void log(String message) {
        XposedBridge.log(TAG + message);
    }

    @Override
    public void hookMethod(Method method, MethodHookCallback callback) {
        if (method == null || callback == null) return;
        method.setAccessible(true);
        hookMember(method, callback);
    }

    @Override
    public void hookConstructor(Constructor<?> constructor, MethodHookCallback callback) {
        if (constructor == null || callback == null) return;
        constructor.setAccessible(true);
        hookMember(constructor, callback);
    }

    private static void hookMember(Member member, MethodHookCallback callback) {
        XposedBridge.hookMethod(member, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) throws Throwable {
                TraditionalHookParam hp = new TraditionalHookParam(p);
                p.setObjectExtra(EXTRA_HP, hp);
                callback.before(hp);
                if (hp.shortCircuited) {
                    p.setObjectExtra(EXTRA_SHORT, Boolean.TRUE);
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam p) throws Throwable {
                if (Boolean.TRUE.equals(p.getObjectExtra(EXTRA_SHORT))) {
                    return;
                }
                Object saved = p.getObjectExtra(EXTRA_HP);
                TraditionalHookParam hp = saved instanceof TraditionalHookParam
                        ? (TraditionalHookParam) saved
                        : new TraditionalHookParam(p);
                callback.after(hp);
            }
        });
    }

    private static final class TraditionalHookParam implements HookParam {
        private final XC_MethodHook.MethodHookParam delegate;
        boolean shortCircuited = false;
        private Object extra;

        TraditionalHookParam(XC_MethodHook.MethodHookParam delegate) {
            this.delegate = delegate;
        }

        @Override
        public Object getThisObject() {
            return delegate.thisObject;
        }

        @Override
        public Object[] getArgs() {
            return delegate.args;
        }

        @Override
        public void setArg(int index, Object value) {
            if (delegate.args != null && index >= 0 && index < delegate.args.length) {
                delegate.args[index] = value;
            }
        }

        @Override
        public Object getResult() {
            return delegate.getResult();
        }

        @Override
        public void setResult(Object result) {
            this.shortCircuited = true;
            delegate.setResult(result);
        }

        @Override
        public Throwable getThrowable() {
            return delegate.getThrowable();
        }

        @Override
        public void setThrowable(Throwable throwable) {
            this.shortCircuited = true;
            delegate.setThrowable(throwable);
        }

        @Override
        public boolean hasThrowable() {
            return delegate.hasThrowable();
        }

        @Override
        public Object getExtra() {
            return extra;
        }

        @Override
        public void setExtra(Object extra) {
            this.extra = extra;
        }
    }
}
