package mapping;

import java.util.HashMap;
import java.util.Map;

/**
 * 各 hook 点的 DexKit 定位特征表。
 *
 * 目前只放了已验证的一个 key（HOMEPAGE_CSS_WRITER_A）作为框架验证。
 * 后续按 key 逐个加：加一个特征就把该 key 从 FAIL 救回来一个。
 *
 * 特征选择原则：
 *   - 只放**在 7.7.0 上实测唯一命中**的特征；
 *   - 命中 0 个或多个时直接放弃（宁可漏，不可错）——见 DexKitLocator.locate 里的判定。
 */
final class LocatorFeatures {

    private LocatorFeatures() {}

    private static final Map<ViaClassMapping.ClassMethodKey, LocatorFeature> TABLE =
            new HashMap<ViaClassMapping.ClassMethodKey, LocatorFeature>();

    static {
        // 主页 CSS 写手（7.6.1 的 u4.a(String)）：7.7.0 里是 y3。
        // 之前用 "homepage.css"+"homepage2.html" 定位到 ed1（唯一）但那是错的类 ——
        // ed1 只是持有这两个文件名、没有 (String) 方法，hook 报 NoSuchMethodError
        // ed1#a(java.lang.String)。正确的判据是 "File write error: "（英文技术
        // 提示，混淆器不改），7.6.1 只命中 u4、7.7.0 只命中 y3，两版的 a(String)
        // 指令数都是 43 且字符串一致。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.HOMEPAGE_CSS_WRITER_A,
                LocatorFeature.byStrings("File write error: ").withMethodHint("a"));

        // 设置条目图标：7.6.1 是 zi3.l(TextView, xi3) -> Drawable。
        // 7.7.0 上用「静态方法 (TextView, 任意) -> Drawable」唯一命中 lc3.s
        // （已用脚本扫 7.7.0 全部 44283 个方法验证：只有这一个）。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.SETTINGS_ITEM_ICON,
                LocatorFeature.byMethod(
                        "android.graphics.drawable.Drawable", "Landroid/widget/TextView;", "*"));

        // 设置页条目列表（7.6.1 的 p23.q3）：7.7.0 是 p23.f3。
        // 单看「无参返回 List」有几十个（每个设置子页都有），逐步加条件才唯一：
        //   - 返回 java.util.List、无参
        //   - 用到 "%d%%" 字符串 -> 8 个候选
        //   - 调用了 SETTINGS_ITEM_CLASS(jc3) 的构造器 -> 与上面取交集只剩 p23.f3
        // （脚本扫 7.7.0 全部 39861 个已定义方法验证过唯一）
        TABLE.put(
                ViaClassMapping.ClassMethodKey.PRIVACY_LOCK_WHITELIST,
                LocatorFeature.byMethodInvoke(
                        ViaClassMapping.ClassMethodKey.SETTINGS_ITEM_CLASS,
                        "java.util.List",
                        0,
                        "%d%%"));

        // 设置条目类：7.6.1 是 xi3，7.7.0 是 jc3 —— 直接从 SETTINGS_ITEM_ICON 方法
        // 的第二个参数类型反推，不用另写混淆名。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.SETTINGS_ITEM_CLASS,
                LocatorFeature.byMethodParamOf(
                        ViaClassMapping.ClassMethodKey.SETTINGS_ITEM_ICON, 1));
    }

    static LocatorFeature get(ViaClassMapping.ClassMethodKey key) {
        if (key == null) return null;
        return TABLE.get(key);
    }

    static int size() {
        return TABLE.size();
    }
}
