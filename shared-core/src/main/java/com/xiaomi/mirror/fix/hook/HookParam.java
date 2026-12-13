package com.xiaomi.mirror.fix.hook;

/**
 * 跨 Xposed API（LibXposed API 102 / 传统 Xposed API 82）的统一回调参数上下文。
 */
public interface HookParam {

    Object getThisObject();

    Object[] getArgs();

    default Object getArg(int index) {
        Object[] args = getArgs();
        if (args == null || index < 0 || index >= args.length) {
            return null;
        }
        return args[index];
    }

    void setArg(int index, Object value);

    Object getResult();

    void setResult(Object result);

    Throwable getThrowable();

    void setThrowable(Throwable throwable);

    boolean hasThrowable();

    Object getExtra();

    void setExtra(Object extra);
}
