package com.xiaomi.mirror.fix.hook;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.function.BooleanSupplier;

/**
 * 统一 Hook 后端接口，分别由 LibXposed（现代）与 Traditional（传统）模块做极薄实现。
 */
public interface HookBackend {

    String getModulePackageName();

    void log(String message);

    void hookMethod(Method method, MethodHookCallback callback);

    void hookConstructor(Constructor<?> constructor, MethodHookCallback callback);

    default boolean deoptimize(Method method) {
        return false;
    }

    default void runOrObserve(String label, BooleanSupplier condition, Runnable installer) {
        if (installer != null) {
            installer.run();
        }
    }
}
