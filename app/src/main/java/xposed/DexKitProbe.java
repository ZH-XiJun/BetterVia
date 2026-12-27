package xposed;

import android.content.Context;
import android.util.Log;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.ClassDataList;

import java.util.ArrayList;
import java.util.List;

/**
 * DexKit 功能验证探针。
 *
 * 目的：启动 Via 后跑一次“按特征找混淆类”的查询，把结果用 Toast 弹出来，
 * 确认 DexKit 的 native 库加载、DexKitBridge.create 和特征匹配都工作正常。
 *
 * 特征选取：字符串 "homepage.css"。
 * 依据：Via 7.7.0 里它是 HOMEPAGE_CSS_WRITER（BetterVia mapper 里的
 * HOMEPAGE_CSS_WRITER_A）使用的固定文件名常量，属于不易随版本变化的事实，
 * 而它的混淆类名（7.7.0 叫 ed1）几乎每版都变。
 */
public final class DexKitProbe {

    private static final String TAG = "BetterVia-DexKitProbe";
    /** 特征字符串：Via 主页 CSS 写手的文件名常量。 */
    private static final String FEATURE_HOMEPAGE_CSS = "homepage.css";

    private DexKitProbe() {}

    /** 在 Via 进程里跑一次 DexKit 查询并用 Toast 显示结果。 */
    public static void runOnce(final Context context) {
        if (context == null) {
            return;
        }
        new Thread(
                        new Runnable() {
                            @Override
                            public void run() {
                                String result = probe(context);
                                Log.i(TAG, result);
                                utils.ToastUtils.showToast(context, result);
                            }
                        },
                        "BetterVia-DexKitProbe")
                .start();
    }

    private static String probe(Context context) {
        DexKitBridge bridge = null;
        try {
            // 1) 先加载模块自己的 libdexkit.so（DexKit 2.3.0 的 aar 只有 so，
            //    没有加载代码；模块被注入宿主进程后 native 搜索路径指向宿主 lib，
            //    直接调 native 会抛 UnsatisfiedLinkError）。
            String moduleApk = utils.ModuleApk.path(context);
            if (moduleApk == null) {
                return "DexKit FAIL: 无法确定模块 APK 路径";
            }
            if (!utils.DexKitLoader.ensureLoaded(context, moduleApk)) {
                return "DexKit FAIL: libdexkit.so 加载失败: " + utils.DexKitLoader.failureReason();
            }
            // 2) 扫描**宿主**（Via）的 APK —— 要分析的是 Via 的 dex，不是模块的。
            String apkPath = context.getApplicationInfo().sourceDir;
            bridge = DexKitBridge.create(apkPath);
            if (bridge == null) {
                return "DexKit: bridge=null";
            }
            ClassDataList found =
                    bridge.findClass(
                            FindClass.create()
                                    .matcher(ClassMatcher.create().usingStrings(FEATURE_HOMEPAGE_CSS)));
            List<String> names = new ArrayList<String>();
            if (found != null) {
                for (ClassData cd : found) {
                    names.add(cd.getName());
                }
            }
            if (names.isEmpty()) {
                return "DexKit: 0 hit (" + FEATURE_HOMEPAGE_CSS + ")";
            }
            return "DexKit OK: " + names.size() + " hit -> " + names;
        } catch (Throwable t) {
            Log.e(TAG, "probe failed", t);
            return "DexKit FAIL: " + t.getClass().getSimpleName() + ": " + t.getMessage();
        } finally {
            if (bridge != null) {
                try {
                    bridge.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
