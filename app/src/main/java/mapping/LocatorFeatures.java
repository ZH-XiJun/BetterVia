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
        // 主页 CSS 写手：7.7.0 里是 ed1，持有 "homepage.css" + "homepage2.html"（交集唯一）
        // 两个字符串必须同时出现：单看 "homepage.css" 命中 3 个类。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.HOMEPAGE_CSS_WRITER_A,
                LocatorFeature.byStrings("homepage.css", "homepage2.html").withMethodHint("a"));

        // 设置条目图标：7.6.1 是 zi3.l(TextView, xi3) -> Drawable。
        // 7.7.0 上用「静态方法 (TextView, 任意) -> Drawable」唯一命中 lc3.s
        // （已用脚本扫 7.7.0 全部 44283 个方法验证：只有这一个）。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.SETTINGS_ITEM_ICON,
                LocatorFeature.byMethod(
                        "android.graphics.drawable.Drawable", "Landroid/widget/TextView;", "*"));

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
