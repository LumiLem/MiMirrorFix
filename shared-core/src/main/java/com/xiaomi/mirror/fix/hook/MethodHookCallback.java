package com.xiaomi.mirror.fix.hook;

/**
 * 统一方法/构造器 Hook 回调契约。
 * before 调用 setResult/setThrowable 会短路原方法并跳过 after；未短路则继续执行原方法并回调 after。
 */
public abstract class MethodHookCallback {

    @FunctionalInterface
    public interface BeforeHook {
        void onBefore(HookParam param) throws Throwable;
    }

    @FunctionalInterface
    public interface AfterHook {
        void onAfter(HookParam param) throws Throwable;
    }

    public void before(HookParam param) throws Throwable {
    }

    public void after(HookParam param) throws Throwable {
    }

    public static MethodHookCallback before(BeforeHook fn) {
        return new MethodHookCallback() {
            @Override
            public void before(HookParam param) throws Throwable {
                fn.onBefore(param);
            }
        };
    }

    public static MethodHookCallback after(AfterHook fn) {
        return new MethodHookCallback() {
            @Override
            public void after(HookParam param) throws Throwable {
                fn.onAfter(param);
            }
        };
    }
}
