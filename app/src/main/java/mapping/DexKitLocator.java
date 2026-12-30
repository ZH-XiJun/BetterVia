package mapping;

import android.content.Context;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.FindField;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.query.matchers.FieldMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.query.matchers.MethodsMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.ClassDataList;
import org.luckypray.dexkit.result.FieldData;
import org.luckypray.dexkit.result.FieldDataList;
import org.luckypray.dexkit.result.MethodData;
import org.luckypray.dexkit.result.MethodDataList;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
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
 * 两种模式：
 *   1. 宿主版本在 mapper 支持范围内：mapper 为主，DexKit 只做兜底（补 mapper 解析不到的 key）；
 *   2. 宿主版本不在支持范围内：全部走 DexKit，mapper 完全不参与
 *      （见 {@link #locateAll(Context, int)}）。
 *
 * 设计原则：
 *   1. 特征只有命中唯一结果才采用，命中 0 个或多个都放弃（宁可漏，不可错）；
 *   2. 结果缓存在进程内（同一个 key 只查一次）；DexKit 桥只创建一次复用；
 *   3. 整个流程任何异常都被吃掉，绝不影响宿主启动。
 */
public final class DexKitLocator {
    private DexKitLocator() {}

    // ---- 全局状态（进程内单例）----
    private static volatile DexKitBridge sBridge;
    private static volatile boolean sBridgeTried;
    private static volatile boolean sBridgeReady;
    /** 桥初始化失败时的重试计数（避免早期时序问题导致永久失败，也避免无限重试） */
    private static volatile int sBridgeAttempts;
    private static final int MAX_BRIDGE_ATTEMPTS = 5;

    /** key -> 已定位结果 */
    private static final Map<ViaClassMapping.ClassMethodKey, ViaClassMapping.ClassMethodMapping>
            sCache = new HashMap<ViaClassMapping.ClassMethodKey, ViaClassMapping.ClassMethodMapping>();
    /** 查过但没结果（不重复查） */
    private static final Set<ViaClassMapping.ClassMethodKey> sMisses =
            new HashSet<ViaClassMapping.ClassMethodKey>();
    /** key -> 定位到的方法的参数类型列表（供 METHOD_PARAM 派生用） */
    private static final Map<ViaClassMapping.ClassMethodKey, List<String>> sParams =
            new HashMap<ViaClassMapping.ClassMethodKey, List<String>>();

    /** 全 DexKit 模式的整体结果缓存（按宿主版本） */
    private static Map<ViaClassMapping.ClassMethodKey, ViaClassMapping.ClassMethodMapping>
            sAllCache = null;
    private static int sAllCacheVersion = Integer.MIN_VALUE;

    /** 空占位：key 存在但没定位到（避免回退到 mapper 的默认枚举名） */
    private static final ViaClassMapping.ClassMethodMapping EMPTY_MAPPING =
            new ViaClassMapping.ClassMethodMapping("", "", "");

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
            ViaClassMapping.ClassMethodMapping result = resolve(key, feature, context);
            if (result != null) {
                // 静态 mapper 的 JSON 里会带 parameterClassName（如 PRIVACY_LOCK_OVERLAY
                // 的 p23.s3(xi3) -> "xi3"），Hook 用它做 findAndHookMethod 的参数类型。
                // DexKit 定位的结果没有这个字段（第三参恒为 ""），于是 Hook 里的
                // overlayParamType 回退成 View.class，报 NoSuchMethodError: ww2#o3(View)。
                // 这里把方法签名的第一个参数类型（描述符 -> 点号类名）补进 parameterClassName。
                String p0 = "";
                List<String> params;
                synchronized (sCache) {
                    params = sParams.get(key);
                }
                if (params != null && !params.isEmpty()) {
                    String typeName = descToTypeName(params.get(0));
                    if (typeName != null) p0 = typeName;
                }
                if (!p0.isEmpty() && (result.parameterClassName == null || result.parameterClassName.isEmpty())) {
                    result =
                            new ViaClassMapping.ClassMethodMapping(
                                    result.className, result.methodName, p0);
                }
            }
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

    /**
     * 全 DexKit 模式：按特征定位全部 key（不走 mapper）。
     *
     * 未定位到的 key 一律放进空占位（className = ""），这样调用方
     * {@link ViaClassMapping#getClassName} 不会回退到枚举里的静态类名。
     *
     * @param hostVersion 宿主实际版本码（用于缓存失效判定）
     * @return 完整 map（每个 key 都有条目，可能为空占位）
     */
    public static Map<ViaClassMapping.ClassMethodKey, ViaClassMapping.ClassMethodMapping>
            locateAll(Context context, int hostVersion) {
        synchronized (sCache) {
            if (sAllCache != null && sAllCacheVersion == hostVersion) {
                return sAllCache;
            }
        }
        Map<ViaClassMapping.ClassMethodKey, ViaClassMapping.ClassMethodMapping> out =
                new HashMap<
                        ViaClassMapping.ClassMethodKey,
                        ViaClassMapping.ClassMethodMapping>();
        int located = 0;
        for (ViaClassMapping.ClassMethodKey key : ViaClassMapping.ClassMethodKey.values()) {
            ViaClassMapping.ClassMethodMapping m = locate(key, context);
            if (m != null) {
                out.put(key, m);
                located++;
            } else {
                out.put(key, EMPTY_MAPPING);
            }
        }
        synchronized (sCache) {
            sAllCache = out;
            sAllCacheVersion = hostVersion;
        }
        LogUtils.log(
                "[BetterVia-DexKit] locateAll host=" + hostVersion + " located=" + located
                        + "/" + ViaClassMapping.ClassMethodKey.values().length);
        return out;
    }

    /**
     * 全空占位 map：每个 key 都有条目但类名/方法名都是 ""。
     * 用在「不支持宿主 + DexKit 定位失败」的兜底 —— 保证不会回退到 mapper 的静态类名。
     */
    public static Map<ViaClassMapping.ClassMethodKey, ViaClassMapping.ClassMethodMapping>
            emptyAll() {
        Map<ViaClassMapping.ClassMethodKey, ViaClassMapping.ClassMethodMapping> out =
                new HashMap<
                        ViaClassMapping.ClassMethodKey,
                        ViaClassMapping.ClassMethodMapping>();
        for (ViaClassMapping.ClassMethodKey key : ViaClassMapping.ClassMethodKey.values()) {
            out.put(key, EMPTY_MAPPING);
        }
        return out;
    }

    /** 是否处于「宿主版本不支持 → 全 DexKit」模式（locateAll 跑过）。 */
    public static boolean isDexKitOnlyMode() {
        synchronized (sCache) {
            return sAllCache != null;
        }
    }

    /** 已按特征定位成功的 key 数（0 = DexKit 没找到任何东西）。 */
    public static int locatedCount() {
        synchronized (sCache) {
            return sCache.size();
        }
    }

    /** 清空缓存（换了宿主版本 / 重启之后重新定位）。 */
    public static void reset() {
        synchronized (sCache) {
            sCache.clear();
            sMisses.clear();
            sParams.clear();
            sAllCache = null;
            sAllCacheVersion = Integer.MIN_VALUE;
            sBridgeAttempts = 0;
            sBridgeTried = false;
        }
    }

    // ------------------------------------------------------------------
    private static synchronized boolean ensureBridge(Context context) {
        if (sBridgeTried) {
            return sBridgeReady;
        }
        if (sBridgeAttempts >= MAX_BRIDGE_ATTEMPTS) {
            sBridgeTried = true;
            return sBridgeReady;
        }
        sBridgeAttempts++;
        sBridgeTried = true;
        try {
            String moduleApk = ModuleApk.path(context);
            if (moduleApk == null) {
                LogUtils.log("[BetterVia-DexKit] module apk path is null");
                sBridgeTried = false; // 允许下次重试
                return false;
            }
            if (!DexKitLoader.ensureLoaded(context, moduleApk)) {
                LogUtils.log(
                        "[BetterVia-DexKit] libdexkit.so not loaded: "
                                + DexKitLoader.failureReason());
                sBridgeTried = false; // 允许下次重试
                return false;
            }
            String hostApk = context.getApplicationInfo().sourceDir;
            sBridge = DexKitBridge.create(hostApk);
            sBridgeReady = sBridge != null;
            LogUtils.log("[BetterVia-DexKit] bridge ready=" + sBridgeReady);
            if (!sBridgeReady) {
                sBridgeTried = false;
            }
            return sBridgeReady;
        } catch (Throwable t) {
            LogUtils.log("[BetterVia-DexKit] bridge init failed: " + t);
            sBridgeReady = false;
            sBridgeTried = false; // 允许下次重试
            return false;
        }
    }

    private static ViaClassMapping.ClassMethodMapping resolve(
            ViaClassMapping.ClassMethodKey key, LocatorFeature f, Context context) {
        switch (f.kind) {
            case STRING:
                return findByStrings(key, f);
            case SUPERCLASS:
                return findBySuperClass(key, f);
            case METHOD:
                return findByMethod(key, f);
            case METHOD_PARAM:
                return findByMethodParam(key, f, context);
            case METHOD_INVOKE:
                return findByMethodInvoke(key, f, context);
            case METHOD_INVOKE_SIG:
                return findByInvokeSignature(key, f);
            case METHOD_IN_CLASS_WITH_FIELD:
                return findByMethodInClassWithField(key, f);
            case METHOD_IN_LOCATED_CLASS:
                return findByMethodInLocatedClass(key, f, context);
            case FIELD_BY_READER:
                return findByFieldByReader(key, f, context);
            case METHOD_CALLED_BY:
                return findByMethodCalledBy(key, f, context);
            case METHOD_IN_STRING_CLASS:
                return findByMethodInStringClass(key, f);
            case FIELD_BY_WRITER:
                return findByFieldByWriter(key, f, context);
            case CLASS_WITH_METHOD:
                return findByClassWithMethod(key, f);
            case METHOD_CALLED_BY_SIG:
                return findByMethodCalledBySig(key, f, context);
            default:
                return null;
        }
    }

    /** 用字符串常量特征定位：全部字符串都出现在同一个类里，且唯一命中。 */
    private static ViaClassMapping.ClassMethodMapping findByStrings(
            ViaClassMapping.ClassMethodKey key, LocatorFeature f) {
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
    private static ViaClassMapping.ClassMethodMapping findBySuperClass(
            ViaClassMapping.ClassMethodKey key, LocatorFeature f) {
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
     * 用方法签名特征定位：先用 DexKit 按返回类型过滤，再在 Java 侧按参数类型
     * （支持 "*" 通配）精确比对。唯一命中才采用。
     */
    private static ViaClassMapping.ClassMethodMapping findByMethod(
            ViaClassMapping.ClassMethodKey key, LocatorFeature f) {
        DexKitBridge bridge = sBridge;
        if (bridge == null) {
            return null;
        }
        MethodMatcher matcher = MethodMatcher.create();
        if (f.returnType != null && !f.returnType.isEmpty() && !"*".equals(f.returnType)) {
            matcher.returnType(f.returnType);
        }
        if (f.methodHint != null && !f.methodHint.isEmpty()) {
            matcher.name(f.methodHint);
        }
        MethodDataList methods = bridge.findMethod(FindMethod.create().matcher(matcher));
        if (methods == null || methods.isEmpty()) {
            LogUtils.log("[BetterVia-DexKit] method " + key.name() + " matched 0 methods");
            return null;
        }
        MethodData hit = null;
        int matchCount = 0;
        for (MethodData md : methods) {
            // 参数类型统一走 getDescriptor() 解析：getParamTypeNames() 返回的是
            // 实现相关的展示串，和 "android.widget.TextView" 这种写法对不上
            // （baidu_input 踩过这个坑）。
            List<String> params = splitParams(sigOf(md));
            if (!paramTypesMatch(f.paramTypes, params)) {
                continue;
            }
            hit = md;
            matchCount++;
        }
        if (matchCount != 1) {
            LogUtils.log(
                    "[BetterVia-DexKit] method " + key.name() + " matched " + matchCount
                            + " methods (need exactly 1)");
            return null;
        }
        synchronized (sCache) {
            sParams.put(key, splitParams(sigOf(hit)));
        }
        return new ViaClassMapping.ClassMethodMapping(
                hit.getClassName(), hit.getMethodName(), "");
    }

    /** 取方法签名里 "(" 开始的那一段，例如 (Ljava/lang/String;)V */
    private static String sigOf(MethodData md) {
        String d = md.getDescriptor();
        int arrow = d.indexOf("->");
        if (arrow < 0) return "";
        return d.substring(d.indexOf('(', arrow));
    }

    /**
     * 把签名里的参数段拆成单个类型描述符。
     * "(Landroid/content/Context;ZZ)V" -> ["Landroid/content/Context;", "Z", "Z"]
     *
     * 为什么自己拆：MethodData.getParamTypeNames() 返回的是实现相关的展示串
     * （实测匹配不上 "android.content.Context" 这种写法），而 descriptor 是
     * dex 规范定义的，解析不会出错。
     */
    private static List<String> splitParams(String sig) {
        if (sig == null || !sig.startsWith("(")) return null;
        int close = sig.indexOf(')');
        if (close < 0) return null;
        String body = sig.substring(1, close);
        List<String> out = new java.util.ArrayList<String>();
        int i = 0;
        while (i < body.length()) {
            int start = i;
            char c = body.charAt(i);
            if (c == '[') {
                // 数组：吃掉所有 '[' 再吃元素类型
                while (i < body.length() && body.charAt(i) == '[') i++;
                i = skipOneType(body, i);
            } else if (c == 'L') {
                int semi = body.indexOf(';', i);
                if (semi < 0) return null;
                i = semi + 1;
            } else {
                i++;
            }
            if (i <= start) return null;
            out.add(body.substring(start, i));
        }
        return out;
    }

    /** 跳过 body 中位置 i 处的一个类型，返回其后的下标 */
    private static int skipOneType(String body, int i) {
        if (i >= body.length()) return i;
        char c = body.charAt(i);
        if (c == 'L') {
            int semi = body.indexOf(';', i);
            return semi < 0 ? body.length() : semi + 1;
        }
        if (c == '[') {
            int j = i;
            while (j < body.length() && body.charAt(j) == '[') j++;
            return skipOneType(body, j);
        }
        return i + 1;
    }

    /** 描述符 -> 点号类名：Ljc3; -> jc3，Lcom/a/b; -> com.a.b */
    private static String descToTypeName(String desc) {
        if (desc == null || desc.isEmpty()) return null;
        if (desc.startsWith("[")) {
            return descToTypeName(desc.substring(1)) + "[]";
        }
        if (desc.startsWith("L") && desc.endsWith(";")) {
            return desc.substring(1, desc.length() - 1).replace('/', '.');
        }
        // 基本类型（I/Z/...) 原样返回，调用方自己判断
        return desc;
    }

    /**
     * 方法体特征定位：返回类型 + 参数个数 + 用到的字符串常量 + 调用了另一个 key 定位到的类的构造器。
     *
     * 例：PRIVACY_LOCK_WHITELIST = 无参返回 java.util.List、用到 "%d%%"、调用了 SETTINGS_ITEM_CLASS 的构造器。
     * 这个组合在 7.7.0 全部「无参返回 List」方法里唯一命中 p23.f3。
     */
    private static ViaClassMapping.ClassMethodMapping findByMethodInvoke(
            ViaClassMapping.ClassMethodKey key, LocatorFeature f, Context context) {
        DexKitBridge bridge = sBridge;
        if (bridge == null) {
            return null;
        }
        ViaClassMapping.ClassMethodMapping target = locate(f.derivedFrom, context);
        if (target == null || target.className == null || target.className.isEmpty()) {
            LogUtils.log(
                    "[BetterVia-DexKit] method-invoke " + key.name()
                            + ": target class " + f.derivedFrom + " not located");
            return null;
        }
        MethodMatcher invokeMatcher =
                MethodMatcher.create().declaredClass(target.className).name("<init>");
        MethodMatcher matcher = MethodMatcher.create().addInvoke(invokeMatcher);
        if (f.returnType != null && !f.returnType.isEmpty() && !"*".equals(f.returnType)) {
            matcher.returnType(f.returnType);
        }
        if (f.paramCount >= 0) {
            matcher.paramCount(f.paramCount);
        }
        if (f.usingString != null && !f.usingString.isEmpty()) {
            matcher.addUsingString(f.usingString);
        }
        MethodDataList methods = bridge.findMethod(FindMethod.create().matcher(matcher));
        if (methods == null || methods.size() != 1) {
            LogUtils.log(
                    "[BetterVia-DexKit] method-invoke " + key.name() + " matched "
                            + (methods == null ? 0 : methods.size()) + " methods (need exactly 1)");
            return null;
        }
        MethodData hit = methods.get(0);
        return new ViaClassMapping.ClassMethodMapping(
                hit.getClassName(), hit.getMethodName(), "");
    }

    /**
     * 方法体特征定位：返回类型 + 参数个数 + 调用了「某个签名」的方法。
     *
     * 跟 findByMethodInvoke 的区别：被调方法不是靠「另一个 key 的混淆类名」找的，
     * 而是直接按**签名**（返回类型 + 参数类型）匹配 —— 签名里没有混淆名，跨版本稳定。
     *
     * 例：PRIVACY_LOCK_WHITELIST = 无参返回 java.util.List + 调用了
     * (java.util.List, android.content.Context, int, int[], int, int)V 签名的方法。
     * 7.7.0 全 dex 里该签名唯一（c33.d3），只有一个 caller（c33.e3 = 主设置页条目列表）。
     */
    private static ViaClassMapping.ClassMethodMapping findByInvokeSignature(
            ViaClassMapping.ClassMethodKey key, LocatorFeature f) {
        DexKitBridge bridge = sBridge;
        if (bridge == null) {
            return null;
        }
        MethodMatcher callee = MethodMatcher.create();
        if (f.invokedReturnType != null
                && !f.invokedReturnType.isEmpty()
                && !"*".equals(f.invokedReturnType)) {
            callee.returnType(f.invokedReturnType);
        }
        if (f.invokedParamTypes != null && f.invokedParamTypes.length > 0) {
            callee.paramTypes(f.invokedParamTypes);
        }
        MethodMatcher matcher;
        if (f.invokeCountMin > 0) {
            // 要求「被调签名匹配的目标」至少 invokeCountMin 个（MethodsMatcher.countMin）
            MethodsMatcher mm =
                    MethodsMatcher.create().add(callee).countMin(f.invokeCountMin);
            matcher = MethodMatcher.create().invokeMethods(mm);
        } else {
            matcher = MethodMatcher.create().addInvoke(callee);
        }
        if (f.returnType != null && !f.returnType.isEmpty() && !"*".equals(f.returnType)) {
            matcher.returnType(f.returnType);
        }
        if (f.paramCount >= 0) {
            matcher.paramCount(f.paramCount);
        }
        MethodDataList methods = bridge.findMethod(FindMethod.create().matcher(matcher));
        if (methods == null || methods.size() != 1) {
            LogUtils.log(
                    "[BetterVia-DexKit] invoke-sig " + key.name() + " matched "
                            + (methods == null ? 0 : methods.size()) + " methods (need exactly 1)");
            return null;
        }
        MethodData hit = methods.get(0);
        synchronized (sCache) {
            sParams.put(key, splitParams(sigOf(hit)));
        }
        return new ViaClassMapping.ClassMethodMapping(
                hit.getClassName(), hit.getMethodName(), "");
    }

    /**
     * 返回类型 + 参数个数 + 声明类里有某个类型的字段。
     *
     * 例：PRIVACY_LOCK_WHITELIST = 无参返回 java.util.List + 声明类里有
     * android.widget.EditText 字段（7.7.0 的主设置页 ww2 有搜索框字段 v0）。
     *
     * 7.7.0 全 dex 里该组合唯一命中 ww2.m3（count_ww2.py 扫过：34 个带 EditText 字段
     * 的类中只有一个有无参 List 方法）。之前用 byInvokeSignature 定的 c33.e3 是
     * 「通用」子页而不是主设置页（模块入口被加进了子页）。
     */
    private static ViaClassMapping.ClassMethodMapping findByMethodInClassWithField(
            ViaClassMapping.ClassMethodKey key, LocatorFeature f) {
        DexKitBridge bridge = sBridge;
        if (bridge == null) {
            return null;
        }
        ClassMatcher classMatcher = ClassMatcher.create();
        if (f.fieldType != null && !f.fieldType.isEmpty()) {
            classMatcher.addFieldForType(f.fieldType);
        }
        MethodMatcher matcher = MethodMatcher.create().declaredClass(classMatcher);
        if (f.returnType != null && !f.returnType.isEmpty() && !"*".equals(f.returnType)) {
            matcher.returnType(f.returnType);
        }
        if (f.paramCount >= 0) {
            matcher.paramCount(f.paramCount);
        }
        MethodDataList methods = bridge.findMethod(FindMethod.create().matcher(matcher));
        if (methods == null || methods.size() != 1) {
            LogUtils.log(
                    "[BetterVia-DexKit] class-with-field " + key.name() + " matched "
                            + (methods == null ? 0 : methods.size()) + " methods (need exactly 1)");
            return null;
        }
        MethodData hit = methods.get(0);
        synchronized (sCache) {
            sParams.put(key, splitParams(sigOf(hit)));
        }
        return new ViaClassMapping.ClassMethodMapping(
                hit.getClassName(), hit.getMethodName(), "");
    }

    /**
     * 在「derivedFrom 定位到的类」里，找参数类型为「paramClassKey 定位到的类」的方法。
     *
     * 例：PRIVACY_LOCK_OVERLAY（设置项点击回调）= 在 PRIVACY_LOCK_WHITELIST 定位到的
     * 类（7.7.0 的主设置页 ww2）里，找参数类型为 SETTINGS_ITEM_CLASS（jc3）的
     * (jc3)V 方法 → 唯一命中 ww2.o3。
     *
     * 7.7.0 全 dex 里 (jc3)V 的方法有 5 个，但声明类为 ww2 的只有 ww2.o3。
     * 7.6.1 的对应物是 p23.s3(xi3)（单参设置项类）。
     */
    private static ViaClassMapping.ClassMethodMapping findByMethodInLocatedClass(
            ViaClassMapping.ClassMethodKey key, LocatorFeature f, Context context) {
        DexKitBridge bridge = sBridge;
        if (bridge == null) {
            return null;
        }
        if (f.derivedFrom == null) {
            return null;
        }
        ViaClassMapping.ClassMethodMapping owner = locate(f.derivedFrom, context);
        if (owner == null || owner.className == null || owner.className.isEmpty()) {
            LogUtils.log(
                    "[BetterVia-DexKit] method-in-located-class " + key.name()
                            + ": owner class " + f.derivedFrom + " not located");
            return null;
        }
        // 参数类型有两种指定方式：显式 paramTypes（如 "int"），或 paramClassKey 定位到的类
        String[] paramTypes = null;
        if (f.paramTypes != null && f.paramTypes.length > 0) {
            paramTypes = f.paramTypes;
        } else {
            if (f.paramClassKey == null) {
                return null;
            }
            ViaClassMapping.ClassMethodMapping paramCls = locate(f.paramClassKey, context);
            if (paramCls == null || paramCls.className == null || paramCls.className.isEmpty()) {
                LogUtils.log(
                        "[BetterVia-DexKit] method-in-located-class " + key.name()
                                + ": param class " + f.paramClassKey + " not located");
                return null;
            }
            paramTypes = new String[] {paramCls.className};
        }
        MethodMatcher matcher =
                MethodMatcher.create()
                        .declaredClass(owner.className)
                        .paramTypes(paramTypes);
        if (f.returnType != null && !f.returnType.isEmpty() && !"*".equals(f.returnType)) {
            matcher.returnType(f.returnType);
        }
        if (f.paramCount >= 0) {
            matcher.paramCount(f.paramCount);
        }
        MethodDataList methods = bridge.findMethod(FindMethod.create().matcher(matcher));
        if (methods == null || methods.size() != 1) {
            LogUtils.log(
                    "[BetterVia-DexKit] method-in-located-class " + key.name() + " matched "
                            + (methods == null ? 0 : methods.size()) + " methods (need exactly 1)");
            return null;
        }
        MethodData hit = methods.get(0);
        synchronized (sCache) {
            sParams.put(key, splitParams(sigOf(hit)));
        }
        return new ViaClassMapping.ClassMethodMapping(
                hit.getClassName(), hit.getMethodName(), "");
    }

    /**
     * 字段特征：在 owner 类里，找「被某个签名的方法读取」的字段。
     *
     * 例：SETTINGS_SEARCH_RESULTS_FIELD = 在 PRIVACY_LOCK_WHITELIST 定位到的类（ww2）里，
     * 找被 (int)V 方法（p3，结果点击）读的 java.util.List 字段 → ww2.x0。
     *
     * 7.7.0 的 ww2 里有两个 List 字段：w0 被 q3()V 读，x0 只被 p3(I)V 读；
     * 7.6.1 的 p23 也一样（t3(I)V 读 x0）。
     *
     * 返回的 ClassMethodMapping 的 methodName 位放字段名（这个 key 的调用方式就是
     * getMethodName(...) 当字段名用）。
     */
    private static ViaClassMapping.ClassMethodMapping findByFieldByReader(
            ViaClassMapping.ClassMethodKey key, LocatorFeature f, Context context) {
        DexKitBridge bridge = sBridge;
        if (bridge == null || f.derivedFrom == null) {
            return null;
        }
        ViaClassMapping.ClassMethodMapping owner = locate(f.derivedFrom, context);
        if (owner == null || owner.className == null || owner.className.isEmpty()) {
            LogUtils.log(
                    "[BetterVia-DexKit] field-by-reader " + key.name()
                            + ": owner class " + f.derivedFrom + " not located");
            return null;
        }
        FieldMatcher fieldMatcher = FieldMatcher.create().declaredClass(owner.className);
        if (f.fieldType != null && !f.fieldType.isEmpty()) {
            fieldMatcher.type(f.fieldType);
        }
        MethodMatcher readerMatcher = MethodMatcher.create();
        if (f.returnType != null && !f.returnType.isEmpty() && !"*".equals(f.returnType)) {
            readerMatcher.returnType(f.returnType);
        }
        if (f.paramTypes != null && f.paramTypes.length > 0) {
            readerMatcher.paramTypes(f.paramTypes);
        }
        fieldMatcher.readMethods(MethodsMatcher.create().add(readerMatcher));
        FieldDataList fields = bridge.findField(FindField.create().matcher(fieldMatcher));
        if (fields == null || fields.size() != 1) {
            LogUtils.log(
                    "[BetterVia-DexKit] field-by-reader " + key.name() + " matched "
                            + (fields == null ? 0 : fields.size()) + " fields (need exactly 1)");
            return null;
        }
        FieldData hit = fields.get(0);
        return new ViaClassMapping.ClassMethodMapping(
                hit.getClassName(), hit.getFieldName(), "");
    }

    /**
     * 找「被 derivedFrom 定位到的类里、签名匹配 caller 的方法所调用」的方法。
     *
     * 例：SETTINGS_SEARCH_INDEX = 被 PRIVACY_LOCK_WHITELIST 定位到的类（ww2 主设置页）里
     * 某个 ()V 方法调用的 (Context)List 方法 → 唯一命中 cx2.a（ww2.q3()V 调的）。
     *
     * 上一版用 MethodsMatcher.countMin 想表达「invoke 了很多 (Context)List 方法」，
     * 但真机上 matched 3 methods（countMin 的语义和预期不符），所以换成 addCaller 这个
     * DexKit 语义明确的「被谁调用」。
     */
    private static ViaClassMapping.ClassMethodMapping findByMethodCalledBy(
            ViaClassMapping.ClassMethodKey key, LocatorFeature f, Context context) {
        DexKitBridge bridge = sBridge;
        if (bridge == null || f.derivedFrom == null) {
            return null;
        }
        ViaClassMapping.ClassMethodMapping owner = locate(f.derivedFrom, context);
        if (owner == null || owner.className == null || owner.className.isEmpty()) {
            LogUtils.log(
                    "[BetterVia-DexKit] called-by " + key.name()
                            + ": owner class " + f.derivedFrom + " not located");
            return null;
        }
        MethodMatcher caller = MethodMatcher.create().declaredClass(owner.className);
        if (f.invokedReturnType != null
                && !f.invokedReturnType.isEmpty()
                && !"*".equals(f.invokedReturnType)) {
            caller.returnType(f.invokedReturnType);
        }
        if (f.paramCount >= 0) {
            caller.paramCount(f.paramCount);
        }
        MethodMatcher matcher = MethodMatcher.create().addCaller(caller);
        if (f.returnType != null && !f.returnType.isEmpty() && !"*".equals(f.returnType)) {
            matcher.returnType(f.returnType);
        }
        if (f.paramTypes != null && f.paramTypes.length > 0) {
            matcher.paramTypes(f.paramTypes);
        }
        MethodDataList methods = bridge.findMethod(FindMethod.create().matcher(matcher));
        if (methods == null || methods.size() != 1) {
            LogUtils.log(
                    "[BetterVia-DexKit] called-by " + key.name() + " matched "
                            + (methods == null ? 0 : methods.size()) + " methods (need exactly 1)");
            return null;
        }
        MethodData hit = methods.get(0);
        synchronized (sCache) {
            sParams.put(key, splitParams(sigOf(hit)));
        }
        return new ViaClassMapping.ClassMethodMapping(
                hit.getClassName(), hit.getMethodName(), "");
    }

    /**
     * 先用字符串常量定位类（唯一），再在这个类里找指定签名的方法（唯一）。
     * 例：COMPONENT_CHECK_METHOD = 用了 about.filing 的类 m 里的 (View,Bundle)V（S1）。
     */
    private static ViaClassMapping.ClassMethodMapping findByMethodInStringClass(
            ViaClassMapping.ClassMethodKey key, LocatorFeature f) {
        DexKitBridge bridge = sBridge;
        if (bridge == null || f.strings == null || f.strings.length == 0) {
            return null;
        }
        ClassDataList classes =
                bridge.findClass(
                        FindClass.create()
                                .matcher(ClassMatcher.create().usingStrings(f.strings)));
        if (classes == null || classes.size() != 1) {
            LogUtils.log(
                    "[BetterVia-DexKit] method-in-string-class " + key.name()
                            + ": strings matched " + (classes == null ? 0 : classes.size())
                            + " classes (need exactly 1)");
            return null;
        }
        String owner = classes.get(0).getName();
        MethodMatcher matcher = MethodMatcher.create().declaredClass(owner);
        if (f.returnType != null && !f.returnType.isEmpty() && !"*".equals(f.returnType)) {
            matcher.returnType(f.returnType);
        }
        if (f.paramTypes != null && f.paramTypes.length > 0) {
            matcher.paramTypes(f.paramTypes);
        }
        MethodDataList methods = bridge.findMethod(FindMethod.create().matcher(matcher));
        if (methods == null || methods.size() != 1) {
            LogUtils.log(
                    "[BetterVia-DexKit] method-in-string-class " + key.name() + " matched "
                            + (methods == null ? 0 : methods.size()) + " methods (need exactly 1)");
            return null;
        }
        MethodData hit = methods.get(0);
        synchronized (sCache) {
            sParams.put(key, splitParams(sigOf(hit)));
        }
        return new ViaClassMapping.ClassMethodMapping(
                hit.getClassName(), hit.getMethodName(), "");
    }

    /**
     * 类特征：类里有一个签名匹配的方法（唯一命中才采用）。
     *
     * 例：VIA_CHECK_CLASS = 类里有 boolean(Set,String) 方法 -> 7.6.1 Lem2、7.7.0 Lp13。
     */
    private static ViaClassMapping.ClassMethodMapping findByClassWithMethod(
            ViaClassMapping.ClassMethodKey key, LocatorFeature f) {
        DexKitBridge bridge = sBridge;
        if (bridge == null) {
            return null;
        }
        MethodMatcher m = MethodMatcher.create();
        if (f.returnType != null && !f.returnType.isEmpty() && !"*".equals(f.returnType)) {
            m.returnType(f.returnType);
        }
        if (f.paramTypes != null && f.paramTypes.length > 0) {
            m.paramTypes(f.paramTypes);
        }
        ClassMatcher cm = ClassMatcher.create().addMethod(m);
        ClassDataList classes = bridge.findClass(FindClass.create().matcher(cm));
        if (classes == null || classes.size() != 1) {
            LogUtils.log(
                    "[BetterVia-DexKit] class-with-method " + key.name() + " matched "
                            + (classes == null ? 0 : classes.size()) + " classes (need exactly 1)");
            return null;
        }
        return toMapping(classes.get(0).getName(), f);
    }

    /**
     * 在 owner 类里找「被任意类中某签名方法调用」的方法（唯一命中才采用）。
     *
     * 例：WHITELIST_AD/SCRIPT/SNIFF = 白名单类里的 (String)Z 包装方法，
     * 分别被 (String)Z、(Context)V、(int,int,String)V 调用者调用。
     */
    private static ViaClassMapping.ClassMethodMapping findByMethodCalledBySig(
            ViaClassMapping.ClassMethodKey key, LocatorFeature f, Context context) {
        DexKitBridge bridge = sBridge;
        if (bridge == null || f.derivedFrom == null) {
            return null;
        }
        ViaClassMapping.ClassMethodMapping owner = locate(f.derivedFrom, context);
        if (owner == null || owner.className == null || owner.className.isEmpty()) {
            LogUtils.log(
                    "[BetterVia-DexKit] called-by-sig " + key.name()
                            + ": owner class " + f.derivedFrom + " not located");
            return null;
        }
        MethodMatcher caller = MethodMatcher.create();
        if (f.invokedReturnType != null
                && !f.invokedReturnType.isEmpty()
                && !"*".equals(f.invokedReturnType)) {
            caller.returnType(f.invokedReturnType);
        }
        if (f.invokedParamTypes != null && f.invokedParamTypes.length > 0) {
            caller.paramTypes(f.invokedParamTypes);
        }
        MethodMatcher matcher =
                MethodMatcher.create().declaredClass(owner.className).addCaller(caller);
        if (f.returnType != null && !f.returnType.isEmpty() && !"*".equals(f.returnType)) {
            matcher.returnType(f.returnType);
        }
        if (f.paramTypes != null && f.paramTypes.length > 0) {
            matcher.paramTypes(f.paramTypes);
        }
        MethodDataList methods = bridge.findMethod(FindMethod.create().matcher(matcher));
        if (methods == null || methods.size() != 1) {
            LogUtils.log(
                    "[BetterVia-DexKit] called-by-sig " + key.name() + " matched "
                            + (methods == null ? 0 : methods.size()) + " methods (need exactly 1)");
            return null;
        }
        MethodData hit = methods.get(0);
        synchronized (sCache) {
            sParams.put(key, splitParams(sigOf(hit)));
        }
        return new ViaClassMapping.ClassMethodMapping(
                hit.getClassName(), hit.getMethodName(), "");
    }

    /**
     * 字段特征：在 owner 类里找「被指定签名的构造/方法写入」的字段（唯一）。
     * 例：COMPONENT_ITEM_TYPE_FIELD = 设置条目类里被 <init>(int,String,String,Z) 写入的 int 字段。
     */
    private static ViaClassMapping.ClassMethodMapping findByFieldByWriter(
            ViaClassMapping.ClassMethodKey key, LocatorFeature f, Context context) {
        DexKitBridge bridge = sBridge;
        if (bridge == null || f.derivedFrom == null) {
            return null;
        }
        ViaClassMapping.ClassMethodMapping owner = locate(f.derivedFrom, context);
        if (owner == null || owner.className == null || owner.className.isEmpty()) {
            LogUtils.log(
                    "[BetterVia-DexKit] field-by-writer " + key.name()
                            + ": owner class " + f.derivedFrom + " not located");
            return null;
        }
        FieldMatcher fieldMatcher = FieldMatcher.create().declaredClass(owner.className);
        if (f.fieldType != null && !f.fieldType.isEmpty()) {
            fieldMatcher.type(f.fieldType);
        }
        MethodMatcher writer = MethodMatcher.create();
        if (f.returnType != null && !f.returnType.isEmpty()) {
            writer.name(f.returnType);
        }
        if (f.paramTypes != null && f.paramTypes.length > 0) {
            writer.paramTypes(f.paramTypes);
        }
        fieldMatcher.writeMethods(MethodsMatcher.create().add(writer));
        FieldDataList fields = bridge.findField(FindField.create().matcher(fieldMatcher));
        if (fields == null || fields.size() != 1) {
            LogUtils.log(
                    "[BetterVia-DexKit] field-by-writer " + key.name() + " matched "
                            + (fields == null ? 0 : fields.size()) + " fields (need exactly 1)");
            return null;
        }
        FieldData hit = fields.get(0);
        return new ViaClassMapping.ClassMethodMapping(
                hit.getClassName(), hit.getFieldName(), "");
    }

    /**
     * 由另一个 key 定位到的方法的某个参数类型反推类名（例如「设置项类」就是
     * 「设置项图标方法」的第二个参数类型）。
     */
    private static ViaClassMapping.ClassMethodMapping findByMethodParam(
            ViaClassMapping.ClassMethodKey key, LocatorFeature f, Context context) {
        if (f.derivedFrom == null) {
            return null;
        }
        List<String> params;
        synchronized (sCache) {
            params = sParams.get(f.derivedFrom);
        }
        if (params == null) {
            // 触发 source key 的定位（可能尚未查过）
            locate(f.derivedFrom, context);
            synchronized (sCache) {
                params = sParams.get(f.derivedFrom);
            }
        }
        if (params == null || f.paramIndex < 0 || f.paramIndex >= params.size()) {
            return null;
        }
        String desc = params.get(f.paramIndex);
        if (desc == null || desc.isEmpty()) {
            return null;
        }
        // sParams 里存的是 dex 描述符（Ljc3; 这种），XposedHelpers.findClass 要的是点号类名
        String typeName = descToTypeName(desc);
        if (typeName == null || typeName.isEmpty()) {
            return null;
        }
        return new ViaClassMapping.ClassMethodMapping(typeName, "", "");
    }

    /** 参数类型比对（"*" 通配任意类型）。 */
    private static boolean paramTypesMatch(String[] expect, List<String> actual) {
        if (expect == null) {
            return true;
        }
        if (actual == null || actual.size() != expect.length) {
            return false;
        }
        for (int i = 0; i < expect.length; i++) {
            String e = expect[i];
            if (e == null || "*".equals(e)) {
                continue;
            }
            if (!e.equals(actual.get(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * 对 mapper 的 map 做一次 DexKit 兜底补全（宿主版本在支持范围内时用）。
     *
     * 对每个 key：先用 mapper 给的类名尝试 loadClass；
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