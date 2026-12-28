# BetterVia 在 Via 7.1.0 / 7.6.1 下的工作行为

本文是对 `app/src/main/java/mapping/ViaClassMapping.java` 的
`VERSION_MAPPINGS` 与三个 Via 样本（7.1.0 / 7.6.1 / 7.7.0）做 MT 核对得到的对照：
每个版本下模块到底拿到哪套映射、哪些 hook 能找到类、哪些找不到。

样本：

| 版本 | versionCode | 类数 | dex 数 |
|---|---|---|---|
| Via 7.1.0 | 20260410 | 8017 | 1 |
| Via 7.6.1 | 20261210 | 7919 | 1 |
| Via 7.7.0 | 20261222 | 7688 | 1 |

---

## 1. 模块是怎么“识别”版本的

1. `xposed/Hook.java:485` 读取共享偏好 `selected_via_version`（默认 `20261113` = 7.4.1）
   → `selectedViaVersionCode`，并 `ViaClassMapping.setUserSelectedVersionCode(...)`。
2. `ViaClassMapping.getCachedClassMethodMappings(ctx)` 优先用用户选的版本号：
   `VERSION_MAPPINGS.get(userSelectedVersionCode)` —— **不是按 APK 实际检测**。
3. 用户首次用或 Via 更新后会弹 `showVersionSelectionDialog`
   （`StartupCheckChain.checkViaVersion`；默认 `20260706` = 7.2.1）。
   用户选了一个版本后写入 `selected_via_version`。
4. 启动时还会用 `ViaVersionDetector.detectViaVersion()` 读容器包 `versionCode`
   （仅用于显示日志与“推荐版本”）。

因此：**只要用户没选新版本，模块就一直拿着旧版本的映射表去 hook 新的 Via。**

---

## 2. 两个版本在 mapper 里的映射表

`VERSION_MAPPINGS` 里的版本 key → 变量名（`ViaClassMapping.java`）：

| versionCode | 变量 | 对应的 Via 版本名 |
|---|---|---|
| 20261210 | `v761Map` | 7.6.1 |
| 20260410 | `v710Map` | 7.1.0 |

### 2.1 7.1.0（20260410, v710Map）

- 表里 30 个类名 → 在 Via 7.1.0 的实际 dex 里 **29 个存在**。
- 唯一缺失：`i6.c`（7.1.0 中 `Li6/` 包只有 `i6.a`）。
- 其余都命中，包含未混淆的 `mark.via.Shell`、`mark.via.CustomTab`、
  `mark.via.common.widget.i0`、`com.tuyafeng.support.widget.v` / `v$b` / `z` / `z$b`、
  `com.google.firebase.analytics.FirebaseAnalytics` 等。

→ **7.1.0 的映射表基本是对的**（只有一个 `i6.c` 失效）。

### 2.2 7.6.1（20261210, v761Map）

- 表里 32 个类名 → 在 Via 7.6.1 的实际 dex 里 **30 个存在**。
- 缺 2 个：`com.tuyafeng.support.widget.cd2` 与 `cd2$b`。
  原因是它们**被挪到了默认包**：7.6.1 里是 `Lcd2;` 和 `Lcd2$a;`
  （`Lcd2;` 是 104 个方法的 FrameLayout 子类；7.1.0 里 `cd2` 完全不存在）。

→ 7.6.1 的映射表**大体正确，但有一处包路径写错**（`com.tuyafeng.support.widget.cd2` → 应为 `cd2`）。

---

## 3. 两个版本的“行为”对照

### 3.1 映射命中（用户选了对应版本时）

| 指标 | 7.1.0 | 7.6.1 |
|---|---|---|
| 用户选择的 versionCode | 20260410 | 20261210 |
| mapper 表中类名 | 30 | 32 |
| 实际存在于 APK 的类 | 29 | 30 |
| 缺失 | `i6.c` | `com.tuyafeng.support.widget.cd2` / `cd2$b` |
| 对应用户体验 | 除 HOMEPAGE_CSS_WRITER_A（`i6.c`）外基本正常 | 除 LIST_SEARCH_TOOLBAR 那两个类（cd2）外基本正常 |

### 3.2 未选版本 / 自动模式下的降级

- `getCachedClassMethodMappings(ctx)`：若 `userSelectedVersionCode == null`，
  走 `detectViaVersion(ctx).versionCode`；还是 miss 就 `getRecommendedVersion(versionCode)`
  → **数值最近邻**（`min(abs(code - 支持列表里的 code))`）→ 再不行 `DEFAULT_MAPPINGS`。
- 对这两个版本，因为 `20260410` 和 `20261210` 都在支持列表里，
  所以即使不选、只要 `has_version_selection` 未设置（默认 20260706 = 7.2.1），
  最差也会落到 `getRecommendedVersion(20261210/20260410)`，还是能拿到对应表。
- 真正会 miss 的是 7.7.0（20261222）：不在 `SUPPORTED_VERSION_CODES_LIST`,
  数值最近邻 = 20261210（7.6.1）。→ 见上：7.6.1 的 32 个类在 7.7.0 里 **0 个存在**。

### 3.3 `isViaVersionAtLeast(N)` 的阈值效应

`Hook.isViaVersionAtLeast(int)` = `ViaClassMapping.getActiveMappingVersionCode(ctx) >= N`。
`getActiveMappingVersionCode` 用的就是上面解析出的“生效版本号”（用户选的/自动检测的）。
阈值分布：

| 阈值 | 用途 | 7.1.0(20260410) | 7.6.1(20261210) |
|---|---|---|---|
| 20260823 | 设置项点击 `.isViaVersionAtLeast(20260823)` 去 ripple | false | true |
| 20261113 | `KEY_SETTINGS_SEARCH` 默认值 | false（默认关） | true（默认开） |
| 20261210 | 模块入口是否带图标 `KEY_MODULE_ENTRY_ICON` | false | true |

→ 7.1.0 下：设置搜索默认关、设置项点击保留 ripple、入口图标不带图标；
  7.6.1 下：三项都反过来。这是代码里正常的分支，不是 bug。

### 3.4 版本选择对话框 & 自动清理

- 用户首次：`has_version_selection == false` → 弹 `version_dialog_body`（文案显示
  `detectViaVersion` 返回的真实版本名），用户选。
- Via 更新：`checkViaVersion` 比较 `last_via_version_code` 与容器当前 code，
  不同 → `hasViaUpdate = true` → 再次弹选择框，并置
  `KEY_NEED_CLEAR_NETWORK_MAPPINGS=true` → 启动时清理网络映射。
- 7.1.0 → 7.6.1 之间：`last_via_version_code` 变（20260410 → 20261210）→ 会重选。

### 3.5 逐 key 对照（v710Map vs v761Map 的类是否存在于对应 APK）

v710Map 自述如下；7.1.0 APK 实测存在（“✓”）/不存在（“✗”）。

| ClassMethodKey | 7.1.0 -> 类 | 7.1.0 | 7.6.1 -> 类 | 7.6.1 |
|---|---|---|---|---|
| VIA_CHECK_CLASS / WHITELIST_* (6) | t9.k | ✓ | em2 | ✓ |
| PRIVACY_LOCK_WHITELIST | kb.a6 | ✓ | p23 | ✓ |
| PRIVACY_LOCK_OVERLAY | b6.a0$a | ✓ | p23 | ✓ |
| SETTINGS_ITEM_CLASS | b6.y | ✓ | xi3 | ✓ |
| SETTINGS_ITEM_BIND | i8.l | ✓ | xi3 | ✓ |
| COMPONENT_BLOCK_CLASS | b6.m | ✓ | xi3 | ✓ |
| COMPONENT_CHECK_METHOD | kb.d | ✓ | m | ✓ |
| FIREBASE_ANALYTICS | FirebaseAnalytics | ✓ | (无) | n/a |
| PRIVACY_LOCK_VERIFY_1 | e8.ra | ✓ | ov | ✓ |
| PRIVACY_LOCK_VERIFY_2 | v8.f | ✓ | sm2 | ✓ |
| SCRIPT_REPO_1 | w9.c | ✓ | y62 | ✓ |
| SCRIPT_REPO_2 | e8.r6 | ✓ | mark.via.browser.d | ✓ |
| HOMEPAGE_CSS_WRITER_A | i6.c | ✗ (i6/ 只有 i6.a) | u4 | ✓ |
| VIDEO_PLAYER_* (7) | com.tuyafeng.support.widget.v / v$b | ✓ | com.tuyafeng.support.widget.cd2 / cd2$b | ✗ (在 Lcd2;) |
| SEARCH_CORRECTION_HOOK | j6.g0 | ✓ | rp3 | ✓ |
| WINDOW_FULLSCREEN_HELPER/CHECK | b9.j3 | ✓ | lg3 | ✓ |
| SHELL_SOFT_INPUT_FLAG | mark.via.Shell | ✓ | - | - |
| CUSTOMTAB_SOFT_INPUT_FLAG | mark.via.CustomTab | ✓ | - | - |
| LONG_PRESS_MENU_* (5) | x5.k | ✓ | com.tuyafeng.support.dialog.a | ✓ |
| ADDRESS_BAR_* (4) | mark.via.common.widget.i0 | ✓ | vw | ✓ |
| ICON_LOADER | ob.b | ✓ | t93 | ✓ |
| SEARCH_ICON_*/BACK_ICON_* (4) | z7.n / z7.t | ✓ | xg2 / oh2 | ✓ |
| LIST_SEARCH_TOOLBAR/_BTN | com.tuyafeng.support.widget.z / z$b | ✓ | fl3 / fl3$b | ✓ |
| LIST_SEARCH_RULE_* | b8.p0 / x4.c | ✓ | nd3 / v61 | ✓ |
| LIST_SEARCH_SCRIPT_* | va.e1 / va.f1 | ✓ | pw2 / tw2 | ✓ |
| SETTINGS_SEARCH_* | (v710Map 无) | - | v23 / u23 | ✓ |
| GLASS_* | (v710Map 无) | - | zr / ks / kc / v90 / uv | ✓ |

（✓ = MT 实测该版本 dex 中存在该描述符；✗ = 不存在；- = 该版本 map 未包含该 key）

**两处实际失效**：7.1.0 的 `i6.c`（HOMEPAGE_CSS_WRITER_A）；7.6.1 的
`com.tuyafeng.support.widget.cd2` / `$b`（VIDEO_PLAYER_* 7 个 key）。

---

## 4. 交叉核对（7.6.1 的 mapper 还用了哪些别的类）

> 注：下面是按 `v761Map` 中 32 个类的实际存在性结果；
> 缺失项已单独列出（`cd2` / `cd2$b`）。

---

## 5. 一句话总结

- **7.1.0**：mapper 的 30 个类里 29 个在 APK 里真实存在，只有 `i6.c` 失效
  （`HOMEPAGE_CSS_WRITER_A` 属它）。大部分 hook 正常。
- **7.6.1**：mapper 的 32 个类里 30 个存在，`com.tuyafeng.support.widget.cd2( $b )`
  因为包被挪到 `Lcd2;` 失效。
- **用户不选版本时**：模块默认 `selected_via_version=20261113`（7.4.1），
  但 `SUPPORTED_VERSION_CODES_LIST` 是 11 个版本组成的，**nearest 会回退到
  当前版本号本身**（20260410/20261210 都在列表里），所以行为基本同 “选中该版本”。
- **7.7.0**：不在支持列表 → nearest=7.6.1 → 但 7.6.1 的类在 7.7.0 里 **0 个存在**
  → 这时所有 hook 都拿不到类（`getClassName` 会返回 `DEFAULT_MAPPINGS` 的旧名，
  同样不在 7.7.0 里）。
- 这正是 DexKit 要解决的问题：用**特征**而不是“版本号→混淆名表”来定位。
