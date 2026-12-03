package com.xiaomi.mirror.fix.bridge;

import android.content.ContentProvider;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;

import org.json.JSONObject;

/**
 * 运行在 com.xiaomi.mirror (跨屏协同服务) 进程内的轻量自检服务端，
 * 供 MiMirrorFix 控制台实时检测模块在跨屏协同进程内的挂载状态。
 */
public final class MirrorBridgeHandler {

    private MirrorBridgeHandler() {
    }

    public static Bundle handleProviderCall(ContentProvider provider, String method, String arg, Bundle extras) {
        if (!BridgeProtocol.CALL_METHOD_BRIDGE.equals(method)) {
            return null;
        }
        Context context = provider != null ? provider.getContext() : null;
        if (!BridgeProtocol.isAuthorizedCaller(context)) {
            return BridgeProtocol.errorBundle("unauthorized caller");
        }
        String action = extras != null ? extras.getString(BridgeProtocol.EXTRA_ACTION, "ping") : "ping";
        if (!"ping".equals(action)) {
            return BridgeProtocol.errorBundle("unknown mirror action: " + action);
        }
        try {
            JSONObject res = new JSONObject();
            res.put("alive", true);
            res.put("packageName", context.getPackageName());
            res.put("pid", android.os.Process.myPid());
            res.put("sdkInt", Build.VERSION.SDK_INT);
            return BridgeProtocol.okBundle(res.toString());
        } catch (Throwable t) {
            return BridgeProtocol.errorBundle(t.getMessage());
        }
    }
}
