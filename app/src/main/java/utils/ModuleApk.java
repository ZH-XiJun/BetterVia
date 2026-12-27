package utils;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

/**
 * 定位"模块自己"的 APK 路径（不是宿主的）。
 *
 * 为什么需要它：
 *   模块的代码是被 LSPosed 从模块 APK 加载进宿主进程的。要取自己的资源
 *   （ModuleRes）或者自己的 native 库（DexKitLoader），都必须朝模块 APK 去要，
 *   而不是朝宿主 APK。
 *
 * 为什么不能用 hostContext.getPackageCodePath()：
 *   这里的 Context 是**宿主**（mark.via）的，因为它来自
 *   ActivityThread.currentApplication()，跑的就是百度输入法进程。
 *   getPackageCodePath() 返回"本进程所属应用"的 APK —— 也就是百度的
 *   base.apk。朝百度 APK 里 addAssetPath 找模块的资源 id、或者找
 *   lib/arm64-v8a/libdexkit.so，都必然失败。我们要的恰好是相反的那个。
 *
 * 为什么不能只靠 getProtectionDomain().getCodeSource()：
 *   实测在 LSPosed 的 VectorModuleClassLoader 下这一步直接抛
 *     NullPointerException: ... ProtectionDomain.getCodeSource() on a null object
 *   该 ClassLoader 没有给模块类设置 ProtectionDomain。这条路只能兜底。
 *
 * 主路径：用宿主 Context 的 PackageManager 查**模块包名**的 PackageInfo，
 *   取 ApplicationInfo.sourceDir —— 即该包 base.apk 的绝对路径。
 *   模块是自己安装的包，进程内查询自身安装信息永远可见，不受 Android 11+
 *   包可见性限制（那条限制针对的是"别的"应用）。
 */
public final class ModuleApk {

    private ModuleApk() {}

    /** 模块包名。必须与 AndroidManifest 的 package 一致。 */
    private static final String MODULE_PKG = "com.jiguro.bettervia";

    private static volatile String sPath;

    /**
     * 模块 APK 的绝对路径；解析失败返回 null。
     *
     * 解析成功后缓存 —— 路径在进程生命周期内不会变。
     * 失败**不**缓存：早期 hook 阶段可能还没有可用的 Context，留给后续阶段重试。
     */
    public static String path(Context context) {
        String cached = sPath;
        if (cached != null) return cached;

        // 1) 主路径：查模块包自己的 sourceDir
        String p = fromPackageManager(context);
        if (p != null) {
            sPath = p;
            return p;
        }

        // 2) 兜底：CodeSource（某些环境里模块类是有 ProtectionDomain 的）
        p = fromCodeSource();
        if (p != null) {
            sPath = p;
            return p;
        }

        XLog.w("module apk path unresolved");
        return null;
    }

    private static String fromPackageManager(Context context) {
        if (context == null) return null;
        try {
            PackageManager pm = context.getPackageManager();
            if (pm == null) return null;
            PackageInfo pi = pm.getPackageInfo(MODULE_PKG, 0);
            if (pi == null || pi.applicationInfo == null) {
                XLog.w("getPackageInfo(" + MODULE_PKG + ") returned no applicationInfo");
                return null;
            }
            ApplicationInfo ai = pi.applicationInfo;
            String dir = ai.sourceDir != null ? ai.sourceDir : ai.publicSourceDir;
            if (dir == null) {
                XLog.w("module ApplicationInfo has no sourceDir");
                return null;
            }
            if (!dir.endsWith(".apk")) {
                XLog.w("module sourceDir is not an .apk: " + dir);
                return null;
            }
            XLog.i("module apk = " + dir);
            return dir;
        } catch (Throwable t) {
            // NameNotFoundException：模块可能已卸载；也可能是包可见性异常
            XLog.w("resolve module apk via PackageManager failed: " + t);
            return null;
        }
    }

    private static String fromCodeSource() {
        try {
            java.security.CodeSource cs =
                    ModuleApk.class.getProtectionDomain().getCodeSource();
            if (cs == null || cs.getLocation() == null) {
                XLog.w("module CodeSource/location is null");
                return null;
            }
            String p = cs.getLocation().getPath();
            if (p != null && p.endsWith(".apk")) {
                XLog.i("module apk (CodeSource) = " + p);
                return p;
            }
            XLog.w("module CodeSource path is not an .apk: " + p);
        } catch (Throwable t) {
            XLog.w("resolve module apk via CodeSource failed: " + t);
        }
        return null;
    }
}