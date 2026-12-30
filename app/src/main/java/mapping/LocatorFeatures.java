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

        // 设置页条目列表（7.6.1 的 p23.q3）：7.7.0 是 ww2.m3。
        //
        // 走过的弯路：
        //   1) 「无参返回 List + %d%% + new jc3(...)」-> p23.f3 = 「网站设定/All sites」子页
        //   2) 「无参返回 List + 调 (List,Context,int,int[],int,int)V」-> c33.e3 = 「通用」子页
        // 两者都是子页：模块入口被加进了「通用 - 网站设定」/「通用」里，不是主设置页。
        //
        // 主设置页的真指纹（由界面分析给出）：页面上有搜索框 EditText + 「设置」标题。
        //   - 返回 java.util.List、无参
        //   - 声明类里有 android.widget.EditText 类型的字段
        // 7.7.0 全 dex 里该组合唯一命中 ww2.m3（count_ww2.py：34 个带 EditText 字段的
        // 类中只有一个有无参 List 方法）。
        // ww2 与 7.6.1 p23 同构：super 同为设置页基类(Lag2/tl2)、字段 EditText+List+st1、
        // 点击回调 (View,int,jc3)V 对 (View,int,xi3)V；m3() 的条目 id 序列
        // 1,8,2,3,9,(12),5 与 7.6.1 q3() 完全一致。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.PRIVACY_LOCK_WHITELIST,
                LocatorFeature.byMethodInClassWithField(
                        "java.util.List",
                        0,
                        "android.widget.EditText"));

        // 设置条目类：7.6.1 是 xi3，7.7.0 是 jc3 —— 直接从 SETTINGS_ITEM_ICON 方法
        // 的第二个参数类型反推，不用另写混淆名。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.SETTINGS_ITEM_CLASS,
                LocatorFeature.byMethodParamOf(
                        ViaClassMapping.ClassMethodKey.SETTINGS_ITEM_ICON, 1));

        // 设置项点击回调（7.6.1 的 p23.s3(xi3)V）：7.7.0 是 ww2.o3(jc3)V。
        //
        // 模块入口出现在主设置页后点击无效 —— 因为 Via 的点击分发（ww2.o3）是按
        // 条目 id 的 switch（1->t91, 2->x82, 3->a3, 5->m, 8->za0, 9->qq2, 10->p23,
        // 11->ba2, 12->by0）；我们注入的条目 id=1000 不在 switch 里，什么都不做。
        // 所以必须 hook 这个点击回调，抢在 switch 前把它截下来（见 Hook 里的
        // PRIVACY_LOCK_OVERLAY 分支）。
        //
        // 特征：在 PRIVACY_LOCK_WHITELIST 定位到的类（ww2）里，找参数类型为
        // SETTINGS_ITEM_CLASS（jc3）的 (jc3)V 方法 —— 唯一命中 ww2.o3
        // （scan_overlay.py：全 dex 有 5 个 (jc3)V，声明类为 ww2 的只有 1 个）。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.PRIVACY_LOCK_OVERLAY,
                LocatorFeature.byMethodInLocatedClass(
                        ViaClassMapping.ClassMethodKey.PRIVACY_LOCK_WHITELIST,
                        ViaClassMapping.ClassMethodKey.SETTINGS_ITEM_CLASS,
                        "void",
                        1));

        // 设置项搜索索引（7.6.1 的 v23.a(Context)List）：7.7.0 是 cx2.a。
        //
        // 第一版用「(Context)List + 调了 ≥5 个 (Context)List」—— 真机上
        //   invoke-sig SETTINGS_SEARCH_INDEX matched 3 methods (need exactly 1)
        // 说明 MethodsMatcher.countMin 的语义和预期不符。换成「被主设置页调」：
        //   - 返回 java.util.List、1 个参数 (Context)
        //   - 被 PRIVACY_LOCK_WHITELIST 定位到的类（ww2）里某个 ()V 方法 addCaller
        // 7.7.0：ww2 里只有 q3()V 调了 (Context)List 方法（cx2.a）；
        // 7.6.1：p23 里只有 u3()V 调了 v23.a —— 两版同构（find_caller.py 验证）。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.SETTINGS_SEARCH_INDEX,
                LocatorFeature.byMethodCalledByLocatedClass(
                        ViaClassMapping.ClassMethodKey.PRIVACY_LOCK_WHITELIST,
                        "java.util.List",
                        new String[] {"android.content.Context"},
                        "void",
                        0));

        // 设置搜索结果点击（7.6.1 的 p23.t3(int)V）：7.7.0 是 ww2.p3(int)V。
        // 在 PRIVACY_LOCK_WHITELIST 定位到的类（ww2 主设置页）里找 (int)V 方法 ——
        // ww2 里只有一个 (int)V（p3）。
        // 7.6.1 的 t3 还用了字符串 "settings_search_target"（从 Bundle 取目标页 id），
        // 但 7.7.0 里该字符串有 6 个引用，所以改用「ww2 + (int)V」这个组合。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.SETTINGS_SEARCH_RESULT_CLICK,
                LocatorFeature.byMethodInLocatedClass(
                                ViaClassMapping.ClassMethodKey.PRIVACY_LOCK_WHITELIST,
                                ViaClassMapping.ClassMethodKey.SETTINGS_ITEM_CLASS,
                                "void",
                                1)
                        .withParamTypes("int"));

        // 设置搜索结果条目类（7.6.1 的 u23）：7.7.0 是 bx2。
        // 7.7.0 重构了设置搜索：ex2 变成 builder（<init>(Context,Class,int[]) + b/c/d/e 链），
        // ex2.e 里 new 的「结果条目」是 bx2 —— 它的构造器签名和 7.6.1 的 u23 一模一样：
        //   (String, String, String[], Class, Bundle, int, String[])V
        // 所以 SettingsSearchHelper.createEntry 的 findConstructorExact(...) 不用改。
        // 该签名在 7.7.0 全 dex 中唯一（只有 bx2.<init>）。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.SETTINGS_SEARCH_ITEM_CLASS,
                LocatorFeature.byMethod(
                        "void",
                        "Ljava/lang/String;",
                        "Ljava/lang/String;",
                        "[Ljava/lang/String;",
                        "Ljava/lang/Class;",
                        "Landroid/os/Bundle;",
                        "I",
                        "[Ljava/lang/String;"));

        // 设置搜索结果列表字段（7.6.1 的 p23.x0）：7.7.0 是 ww2.x0。
        // 用法（SettingsSearchHelper）：点击结果时 param.thisObject 上按字段名取 List。
        // 特征：在 PRIVACY_LOCK_WHITELIST 定位到的类（ww2）里，找被 (int)V 方法
        // （= SETTINGS_SEARCH_RESULT_CLICK，p3）读的 java.util.List 字段。
        // ww2 有两个 List 字段：w0 被 q3()V 读，x0 只被 p3(I)V 读（dump_field_refs.py 验证）。
        // 7.6.1 的 p23 同理（t3(I)V 读 x0）。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.SETTINGS_SEARCH_RESULTS_FIELD,
                LocatorFeature.byFieldByReader(
                        ViaClassMapping.ClassMethodKey.PRIVACY_LOCK_WHITELIST,
                        "java.util.List",
                        "void",
                        "int"));

        // 组件条目类（7.6.1 的 xi3）：7.7.0 是 jc3 —— 和 SETTINGS_ITEM_CLASS 同一个类。
        // ComponentBlockHelper 拿它做「list 里 item.getClass().getName() 对不上就跳过」的判据。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.COMPONENT_BLOCK_CLASS,
                LocatorFeature.byMethodParamOf(
                        ViaClassMapping.ClassMethodKey.SETTINGS_ITEM_ICON, 1));

        // 组件列表页的 onViewCreated（7.6.1 的 m.V1(View,Bundle)V）：7.7.0 是 m.S1。
        //
        // m 是另一个设置页（不是主设置页 ww2）：与 p23/ww2 同 super 基类模型、
        // 有 (Context)List 条目列表（7.6.1 m.j3 / 7.7.0 m.f3）和 (View,Bundle)V。
        //
        // 特征：用了字符串 about.filing 的类（唯一：7.6.1 只有 m.j3、7.7.0 只有 m.f3，
        // find_string_users.py 验证）里唯一的 (View,Bundle)V 方法。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.COMPONENT_CHECK_METHOD,
                LocatorFeature.byMethodInStringClass(
                        new String[] {"about.filing"},
                        "void",
                        "android.view.View",
                        "android.os.Bundle"));

        // 组件条目类型字段（7.6.1 的 xi3.d，int）：7.7.0 是 jc3.c。
        // 7.7.0 的 jc3 字段：b:I、c:I、d:String、e:Z、f:Z —— 两个 int 的 getter
        // 都是 ()I 同签名（c()读b、d()读c），FIELD_BY_READER 分不开；但写入方不同：
        //   b ← <init>(I,I,String)（id）
        //   c ← <init>(I,String,String,Z)（type）
        // 7.6.1 的 xi3 同构（d ← <init>(I,String,String,Z)）。所以用 writer 定位。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.COMPONENT_ITEM_TYPE_FIELD,
                LocatorFeature.byFieldByWriter(
                        ViaClassMapping.ClassMethodKey.COMPONENT_BLOCK_CLASS,
                        "int",
                        "<init>",
                        "int",
                        "java.lang.String",
                        "java.lang.String",
                        "boolean"));

        // ── 白名单组 ──────────────────────────────────────────────
        //
        // 7.6.1 的白名单类是 em2（VIA_CHECK_CLASS = em2 类名，WHITELIST_AD=em2.p、
        // DOWNLOAD=em2.q、SCRIPT=em2.r、SNIFF=em2.s、CORE=em2.t）。
        // 7.7.0 的对应类是 Lp13，但它只有 3 个 (String)Z 包装方法（a/b/c）+ 1 个
        // (Set,String)Z 核心方法 d —— 比对确认：
        //   em2.p (AD)      -> Lp13.a   （调用者 (String)Z 方法：ov.Y0 / qt.X0）
        //   em2.r (SCRIPT)  -> Lp13.b   （调用者 (Context)V、()List、()V、...）
        //   em2.s (SNIFF)   -> Lp13.c   （调用者 (II,String)V、q1()V r1()V）
        //   em2.q (DOWNLOAD) -> 7.7.0 已无对应（只有 3 个包装方法）
        // 依据：7.6.1 与 7.7.0 各包装方法的「被调用点签名集合」完全同构（find_caller
        // 扫出来的同签名调用者 + 同数量），不是按混淆名或顺序猜的。

        // 白名单类（7.6.1 em2 / 7.7.0 Lp13）：类里有唯一的 boolean(Set,String) 方法
        // （7.6.1 em2.t / 7.7.0 Lp13.d 都是唯一）。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.VIA_CHECK_CLASS,
                LocatorFeature.byClassWithMethod("boolean", "java.util.Set", "java.lang.String"));

        // 广告豁免白名单：白名单类里被 (String)Z 方法调用的 (String)Z 包装方法。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.WHITELIST_AD,
                LocatorFeature.byMethodCalledByAnyWhere(
                        ViaClassMapping.ClassMethodKey.VIA_CHECK_CLASS,
                        "boolean",
                        new String[] {"java.lang.String"},
                        "boolean",
                        "java.lang.String"));

        // 脚本白名单：白名单类里被 (Context)V 方法调用的 (String)Z 包装方法。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.WHITELIST_SCRIPT,
                LocatorFeature.byMethodCalledByAnyWhere(
                        ViaClassMapping.ClassMethodKey.VIA_CHECK_CLASS,
                        "boolean",
                        new String[] {"java.lang.String"},
                        "void",
                        "android.content.Context"));

        // 资源嗅探白名单：白名单类里被 (int,int,String)V 方法调用的 (String)Z 包装方法。
        TABLE.put(
                ViaClassMapping.ClassMethodKey.WHITELIST_SNIFF,
                LocatorFeature.byMethodCalledByAnyWhere(
                        ViaClassMapping.ClassMethodKey.VIA_CHECK_CLASS,
                        "boolean",
                        new String[] {"java.lang.String"},
                        "void",
                        "int",
                        "int",
                        "java.lang.String"));
    }

    static LocatorFeature get(ViaClassMapping.ClassMethodKey key) {
        if (key == null) return null;
        return TABLE.get(key);
    }

    static int size() {
        return TABLE.size();
    }
}
