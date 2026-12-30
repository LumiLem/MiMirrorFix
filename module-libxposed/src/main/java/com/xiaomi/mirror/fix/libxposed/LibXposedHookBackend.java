package com.xiaomi.mirror.fix.libxposed;

import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.hook.HookBackend;
import com.xiaomi.mirror.fix.hook.HookParam;
import com.xiaomi.mirror.fix.hook.MethodHookCallback;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.function.BooleanSupplier;

/**
 * LibXposed API 102 的 HookBackend 极薄适配层。
 */
final class LibXposedHookBackend implements HookBackend {

    private final XposedModule module;

    LibXposedHookBackend(XposedModule module) {
        this.module = module;
    }

    @Override
    public String getModulePackageName() {
        return BridgeProtocol.PKG_LIBXPOSED;
    }

    @Override
    public void log(String message) {
        MainModule.log(message);
    }

    @Override
    public void runOrObserve(String label, BooleanSupplier condition, Runnable installer) {
        MainModule.runOrObserve(label, condition, installer);
    }

    @Override
    public void hookMethod(Method method, MethodHookCallback callback) {
        if (method == null || callback == null) return;
        method.setAccessible(true);
        module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> invokeIntercept(chain, callback));
    }

    @Override
    public void hookConstructor(Constructor<?> constructor, MethodHookCallback callback) {
        if (constructor == null || callback == null) return;
        constructor.setAccessible(true);
        module.hook(constructor)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> invokeIntercept(chain, callback));
    }

    @Override
    public boolean deoptimize(Method method) {
        if (method == null) return false;
        try {
            return module.deoptimize(method);
        } catch (Throwable t) {
            return false;
        }
    }

    private static Object invokeIntercept(XposedInterface.Chain chain, MethodHookCallback callback) throws Throwable {
        LibXposedHookParam param = new LibXposedHookParam(chain);
        callback.before(param);
        if (param.shortCircuited) {
            if (param.throwable != null) {
                throw param.throwable;
            }
            return param.result;
        }
        try {
            Object proceeded = param.argsModified ? chain.proceed(param.args) : chain.proceed();
            param.result = proceeded;
            param.throwable = null;
        } catch (Throwable t) {
            param.throwable = t;
        }
        callback.after(param);
        if (param.throwable != null) {
            throw param.throwable;
        }
        return param.result;
    }

    private static final class LibXposedHookParam implements HookParam {
        private final Object thisObject;
        final Object[] args;
        boolean argsModified = false;
        boolean shortCircuited = false;
        Object result;
        Throwable throwable;
        private Object extra;

        LibXposedHookParam(XposedInterface.Chain chain) {
            this.thisObject = chain.getThisObject();
            this.args = chain.getArgs().toArray();
        }

        @Override
        public Object getThisObject() {
            return thisObject;
        }

        @Override
        public Object[] getArgs() {
            return args;
        }

        @Override
        public void setArg(int index, Object value) {
            if (args != null && index >= 0 && index < args.length) {
                args[index] = value;
                argsModified = true;
            }
        }

        @Override
        public Object getResult() {
            return result;
        }

        @Override
        public void setResult(Object result) {
            this.result = result;
            this.throwable = null;
            this.shortCircuited = true;
        }

        @Override
        public Throwable getThrowable() {
            return throwable;
        }

        @Override
        public void setThrowable(Throwable throwable) {
            this.throwable = throwable;
            this.shortCircuited = true;
        }

        @Override
        public boolean hasThrowable() {
            return throwable != null;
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
