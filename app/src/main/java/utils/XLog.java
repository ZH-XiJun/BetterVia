package utils;

import de.robv.android.xposed.XposedBridge;

/**
 * DexKit 加载相关代码的统一日志封装。
 *
 * 用 XposedBridge.log（和 bettervia 其它模块日志一致），带前缀便于 logcat 过滤。
 * 只被 DexKitLoader / NativePath / ModuleApk 使用。
 */
public final class XLog {

    public static final String TAG = "BetterVia-DexKit";

    private XLog() {}

    public static void i(String msg) {
        XposedBridge.log(TAG + ": " + msg);
    }

    public static void w(String msg) {
        XposedBridge.log(TAG + " W/" + msg);
    }

    public static void e(String msg, Throwable t) {
        XposedBridge.log(TAG + ": !!! " + msg);
        if (t != null) {
            XposedBridge.log(t);
        }
    }

    public static void e(String msg) {
        e(msg, null);
    }
}
