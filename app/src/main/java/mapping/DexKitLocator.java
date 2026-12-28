package mapping;

import android.content.Context;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.ClassDataList;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import utils.DexKitLoader;
import utils.LogUtils;
import utils.ModuleApk;

/**
 * DexKit 驱动的混淆类定位器。
 *
 * 背景：BetterVia 的全部 hook 点都写在 {@link ViaClassMapping} 一张按 Via versionCode
 * 索引的静态混淆名表里。作者不更新新版本，表就全错（实测 7.7.0 上 74 个 key 只有 23 个
 * 还能名义解析）。
 *
 * 这里做的是“运行时兜底”：当 mapper 给出的类名/方法名在宿主里找不到时，
 * 用 DexKit 按行为特征（字符串常量等）把真实的混淆名找回来。
 *
 * 设计原则：
 *   1. 不替代 mapper，只补 mapper 的洞。mapper 能用的 key 不跑 DexKit；
 *   2. 特征只有命中唯一结果才采用，命中 0 个或多个都放弃（宁可漏，不可错）；
 *   3. 结果缓存在进程内（同一个 key 只查一次）；DexKit 桥只创建一次复用；
 *   4. 整个流程任何异常都被吃掉，绝不影响宿主启动。
 */
public final class DexKitLocator {

    private DexKitLocator() {}

    // ---- 全局状态（进程内单例）----
    private static volatile DexKitBridge sBridge;
    private static volatile boolean sBridgeTried;
    private static volatile boolean sBridgeReady;

    /** key -> 已定位结果 */
    private static final Map<ViaClassMapping.ClassMethodKey, ViaClassMapping.ClassMethodMapping>
            sCache = new HashMap<ViaClassMapping.ClassMethodKey, ViaClassMapping.ClassMethodMapping>();

    /** 查过但没结果（不重复查） */
    private static final Set<ViaClassMapping.ClassMethodKey> sMisses =
            new HashSet<ViaClassMapping.ClassMethodKey>();

    public static boolean isAvailable() {
        return sBridgeReady;
    }

    /**
     * 尝试为某个 key 定位真实的混淆名。
     *
     * @return 定位到的 mapping，或 null（未命中/特征不足/DexKit 不可用）
     */
    public static ViaClassMapping.ClassMethodMapping locate(
            ViaClassMapping.ClassMethodKey key, Context context) {
        if (key == null || context == null) {
            return null;
        }
        synchronized (sCache) {
            if (sCache.containsKey(key)) {
                return sCache.get(key);
            }
            if (sMisses.contains(key)) {
                return null;
            }
        }
        try {
            LocatorFeature feature = LocatorFeatures.get(key);
            if (feature == null) {
                synchronized (sCache) {
                    sMisses.add(key);
                }
                return null;
            }
            if (!ensureBridge(context)) {
                return null;
            }
            ViaClassMapping.ClassMethodMapping result = resolve(feature);
            synchronized (sCache) {
                if (result != null) {
                    sCache.put(key, result);
                    LogUtils.log(
                            "[BetterVia-DexKit] located "
                                    + key.name()
                                    + " -> "
                                    + result.className
                                    + "."
                                    + result.methodName);
                } else {
                    sMisses.add(key);
                }
            }
            return result;
        } catch (Throwable t) {
            synchronized (sCache) {
                sMisses.add(key);
            }
            LogUtils.log("[BetterVia-DexKit] locate failed " + key.name() + ": " + t);
            return null;
        }
    }

    /** 清空缓存（换了宿主版本 / 重启之后重新定位）。 */
    public static void reset() {
        synchronized (sCache) {
            sCache.clear();
            sMisses.clear();
        }
    }

    // ------------------------------------------------------------------

    private static synchronized boolean ensureBridge(Context context) {
        if (sBridgeTried) {
            return sBridgeReady;
        }
        sBridgeTried = true;
        try {
            String moduleApk = ModuleApk.path(context);
            if (moduleApk == null) {
                LogUtils.log("[BetterVia-DexKit] module apk path is null");
                return false;
            }
            if (!DexKitLoader.ensureLoaded(context, moduleApk)) {
                LogUtils.log(
                        "[BetterVia-DexKit] libdexkit.so not loaded: "
                                + DexKitLoader.failureReason());
                return false;
            }
            String hostApk = context.getApplicationInfo().sourceDir;
            sBridge = DexKitBridge.create(hostApk);
            sBridgeReady = sBridge != null;
            LogUtils.log("[BetterVia-DexKit] bridge ready=" + sBridgeReady);
            return sBridgeReady;
        } catch (Throwable t) {
            LogUtils.log("[BetterVia-DexKit] bridge init failed: " + t);
            sBridgeReady = false;
            return false;
        }
    }

    private static ViaClassMapping.ClassMethodMapping resolve(LocatorFeature f) {
        switch (f.kind) {
            case STRING:
                return findByStrings(f);
            case SUPERCLASS:
                return findBySuperClass(f);
            default:
                return null;
        }
    }

    /** 用字符串常量特征定位：全部字符串都出现在同一个类里，且唯一命中。 */
    private static ViaClassMapping.ClassMethodMapping findByStrings(LocatorFeature f) {
        DexKitBridge bridge = sBridge;
        if (bridge == null || f.strings == null || f.strings.length == 0) {
            return null;
        }
        ClassDataList classes =
                bridge.findClass(
                        FindClass.create()
                                .matcher(
                                        ClassMatcher.create()
                                                .usingStrings(f.strings)));
        if (classes == null || classes.size() != 1) {
            LogUtils.log(
                    "[BetterVia-DexKit] strings "
                            + java.util.Arrays.toString(f.strings)
                            + " matched "
                            + (classes == null ? 0 : classes.size())
                            + " classes (need exactly 1)");
            return null;
        }
        ClassData cd = classes.get(0);
        return toMapping(cd.getName(), f);
    }

    /** 用父类特征定位。 */
    private static ViaClassMapping.ClassMethodMapping findBySuperClass(LocatorFeature f) {
        DexKitBridge bridge = sBridge;
        if (bridge == null || f.superClass == null) {
            return null;
        }
        ClassDataList classes =
                bridge.findClass(
                        FindClass.create()
                                .matcher(
                                        ClassMatcher.create()
                                                .superClass(f.superClass)));
        if (classes == null || classes.size() != 1) {
            return null;
        }
        return toMapping(classes.get(0).getName(), f);
    }

    /**
     * 对 mapper 的 map 做一次 DexKit 兜底补全。
     *
     * 对每个 key：先用 mapper 给的类名尝试 loadClass + 查方法；
     * 不行的话，如果该 key 有特征，就 DexKit 定位一次，成功则写进返回的新 map。
     *
     * @return 补全后的 map（原 map 为只读，返回新的）
     */
    public static Map<ViaClassMapping.ClassMethodKey, ViaClassMapping.ClassMethodMapping>
            patch(
                    Map<ViaClassMapping.ClassMethodKey, ViaClassMapping.ClassMethodMapping>
                            mappings,
                    Context context) {
        if (mappings == null || context == null) {
            return mappings;
        }
        Map<ViaClassMapping.ClassMethodKey, ViaClassMapping.ClassMethodMapping> out =
                new HashMap<ViaClassMapping.ClassMethodKey, ViaClassMapping.ClassMethodMapping>(
                        mappings);
        ClassLoader cl = context.getClassLoader();
        if (cl == null) {
            return mappings;
        }
        for (ViaClassMapping.ClassMethodKey key :
                ViaClassMapping.ClassMethodKey.values()) {
            ViaClassMapping.ClassMethodMapping cur = out.get(key);
            String className = cur != null ? cur.className : key.getClassName();
            if (looksResolvable(cl, className)) {
                continue;
            }
            ViaClassMapping.ClassMethodMapping located = locate(key, context);
            if (located != null) {
                out.put(key, located);
                LogUtils.log(
                        "[BetterVia-DexKit] patched " + key.name() + " -> " + located.className);
            }
        }
        return out;
    }

    private static boolean looksResolvable(ClassLoader cl, String className) {
        if (className == null || className.isEmpty()) {
            return false;
        }
        try {
            cl.loadClass(className);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static ViaClassMapping.ClassMethodMapping toMapping(String className, LocatorFeature f) {
        String methodName = f.methodHint == null ? "" : f.methodHint;
        return new ViaClassMapping.ClassMethodMapping(className, methodName, "");
    }
}
