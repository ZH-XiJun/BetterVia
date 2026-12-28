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
    }

    static LocatorFeature get(ViaClassMapping.ClassMethodKey key) {
        if (key == null) return null;
        return TABLE.get(key);
    }

    static int size() {
        return TABLE.size();
    }
}
