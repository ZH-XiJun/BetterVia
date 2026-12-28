# BetterVia 各 hook 点的引入时间与"必然存在"的 Via 版本区间

本文回答两个问题：

1. 每个 `ClassMethodKey` 是哪个上游 commit 加进来的（进而对应当时那一版 Via）；

2. 该 hook 点在哪些 Via 版本上是"必然存在"的（即 mapper 里有可用的映射，且运行时能解析到）。

方法：

- 用 `git clone git@github.com:JiGuroLGC/BetterVia.git` 取到 114 个 commit 的完整历史，

  逐个检查 7 个 "mapping 改动 commit" 的 `ViaClassMapping.java`，比对 `ClassMethodKey` 枚举首现。

- 用 `ViaVersionDetector.SUPPORTED_VERSION_CODES_LIST` 和历史 `VERSION_MAPPINGS.put(...)`

  确认每次 mapping 更新对应的 Via 版本。

- 运行时事实来自设备上三份诊断日志（`/storage/emulated/0/Documents/BetterVia/` 中的

  `bettervia_hook_diag_7.1.0.txt` / `_7.6.1.txt` / `_7.7.0.txt`）。


---

## 1. 引入时间表：hook 点 → 哪个 commit 加的

每次 mapping 更新的 commit 与当时新增的 Via 版本号：

| commit | BetterVia 版本 | 新增的 Via 映射 key | 当时 Via 版本 | 新增 ClassMethodKey 数 |
|---|---|---|---|---|
| `d817d36` | V1.8.0 (2026-03-29) | 7.0.0 | 20260211 | 11 |
| `8348c1b` | V2.0.0 (2026-07-04) | 7.2.0 | 20260703 | 7 |
| `41afc80` | V2.1.0 (2026-07-11) | 7.2.1 | 20260706 | 0 |
| `7765e0a` | V2.2.0 (2026-08-25) | 7.3.3 | 20260823 | 6 |
| `d72a1fa` | V2.3.0 (2026-11-14) | 7.4.1 | 20261113 | 34 |
| `f10d49b` | V2.4.0 (2026-11-29) | 7.5.0 | 20261125 | 12 |
| `0a62eac` | V2.5.0 (2026-12-14) | 7.6.1 | 20261210 | 4 |

（`41afc80` = V2.1.0 无新增 ClassMethodKey，只改了 `VERSION_MAPPINGS.put(20260703→20260706)`。）

## 2. 全量 hook 点生命周期表（74 个）

列说明：

- **引入 Via**：该 key 在哪个 Via 版本之后进模块（= 引入 commit 当次新增的最高 Via 版本号）。

- **映射可用区间**：`VERSION_MAPPINGS` 中该 key 有非空类名的连续 Via 版本区间。

- **7.1.0 / 7.6.1 诊断**：设备实测 OK/FAIL。


| ClassMethodKey | 引入 commit | 引入 Via | 映射可用区间 | 7.1.0 | 7.6.1 |
|---|---|---|---|---|---|
| `VIA_CHECK_CLASS` | `d817d36` | 20260211 | 6.6.0 → 7.6.1 | OK | OK |
| `PRIVACY_LOCK_WHITELIST` | `d817d36` | 20260211 | 6.6.0 → 7.6.1 | OK | OK |
| `PRIVACY_LOCK_OVERLAY` | `d817d36` | 20260211 | 6.6.0 → 7.6.1 | OK | OK |
| `PRIVACY_LOCK_VERIFY_1` | `d817d36` | 20260211 | 6.6.0 → 7.6.1 | OK | OK |
| `PRIVACY_LOCK_VERIFY_2` | `d817d36` | 20260211 | 6.6.0 → 7.6.1 | OK | OK |
| `SETTINGS_ITEM_CLASS` | `d817d36` | 20260211 | 6.6.0 → 7.6.1 | OK | OK |
| `COMPONENT_BLOCK_CLASS` | `d817d36` | 20260211 | 6.6.0 → 7.6.1 | OK | OK |
| `COMPONENT_CHECK_METHOD` | `d817d36` | 20260211 | 6.6.0 → 7.6.1 | OK | OK |
| `FIREBASE_ANALYTICS` | `d817d36` | 20260211 | 6.6.0 → 7.4.1 | OK | OK |
| `SCRIPT_REPO_1` | `d817d36` | 20260211 | 6.6.0 → 7.6.1 | OK | OK |
| `SCRIPT_REPO_2` | `d817d36` | 20260211 | 6.6.0 → 7.6.1 | OK | OK |
| `VIDEO_PLAYER_CLASS` | `8348c1b` | 20260703 | 6.6.0 → 7.6.1 | OK | FAIL |
| `VIDEO_PLAYER_FIELD_SPEED` | `8348c1b` | 20260703 | 6.6.0 → 7.6.1 | OK | FAIL |
| `VIDEO_PLAYER_FIELD_CALLBACK` | `8348c1b` | 20260703 | 6.6.0 → 7.6.1 | OK | FAIL |
| `VIDEO_PLAYER_FIELD_SPEED_TEXT` | `8348c1b` | 20260703 | 6.6.0 → 7.6.1 | OK | FAIL |
| `VIDEO_PLAYER_FIELD_START_X` | `8348c1b` | 20260703 | 6.6.0 → 7.6.1 | FAIL | FAIL |
| `VIDEO_PLAYER_FIELD_START_Y` | `8348c1b` | 20260703 | 6.6.0 → 7.6.1 | FAIL | FAIL |
| `VIDEO_PLAYER_CALLBACK_SET_SPEED` | `8348c1b` | 20260703 | 6.6.0 → 7.6.1 | OK | FAIL |
| `HOMEPAGE_CSS_WRITER_A` | `7765e0a` | 20260823 | 6.6.0 → 7.6.1 | FAIL | OK |
| `SEARCH_CORRECTION_HOOK` | `7765e0a` | 20260823 | 6.6.0 → 7.6.1 | OK | OK |
| `WINDOW_FULLSCREEN_HELPER` | `7765e0a` | 20260823 | 6.6.0 → 7.6.1 | OK | OK |
| `WINDOW_FULLSCREEN_CHECK` | `7765e0a` | 20260823 | 6.6.0 → 7.6.1 | OK | OK |
| `SHELL_SOFT_INPUT_FLAG` | `7765e0a` | 20260823 | 6.6.0 → 7.3.3 | OK | FAIL |
| `CUSTOMTAB_SOFT_INPUT_FLAG` | `7765e0a` | 20260823 | 6.6.0 → 7.3.3 | OK | FAIL |
| `WHITELIST_CORE` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `WHITELIST_SNIFF` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `WHITELIST_DOWNLOAD` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `WHITELIST_SCRIPT` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `WHITELIST_AD` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `LONG_PRESS_MENU_SHOW_AT` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `LONG_PRESS_MENU_ANCHOR_VIEW` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `LONG_PRESS_MENU_ANCHOR_VIEW_XY` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `LONG_PRESS_MENU_FIELD_CONTENT_HEIGHT` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `LONG_PRESS_MENU_FIELD_CONTENT_TOP` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `ADDRESS_BAR_CLASS` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `ADDRESS_BAR_FIELD_RELOAD` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `ADDRESS_BAR_FIELD_LOADING` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `ADDRESS_BAR_FIELD_SCAN_BUTTON` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `ICON_LOADER` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `SEARCH_ICON_DRAWABLE` | `d72a1fa` | 20261113 | 7.1.0 → 7.6.1 | FAIL | FAIL |
| `SEARCH_ICON_NAME` | `d72a1fa` | 20261113 | 7.1.0 → 7.6.1 | FAIL | FAIL |
| `BACK_ICON_DRAWABLE` | `d72a1fa` | 20261113 | 7.1.0 → 7.6.1 | FAIL | FAIL |
| `BACK_ICON_NAME` | `d72a1fa` | 20261113 | 7.1.0 → 7.6.1 | FAIL | FAIL |
| `LIST_SEARCH_TOOLBAR` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `LIST_SEARCH_TOOLBAR_BTN` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `LIST_SEARCH_RULE_FRAGMENT` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `LIST_SEARCH_RULE_BUILD` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `LIST_SEARCH_RULE_APPLY` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `LIST_SEARCH_RULE_ITEM` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `LIST_SEARCH_SCRIPT_FRAGMENT` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `LIST_SEARCH_SCRIPT_BUILD` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `LIST_SEARCH_SCRIPT_APPLY` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | OK | OK |
| `LIST_SEARCH_SCRIPT_ITEM` | `d72a1fa` | 20261113 | 6.6.0 → 7.6.1 | FAIL | FAIL |
| `SETTINGS_SEARCH_INDEX` | `d72a1fa` | 20261113 | 7.4.1 → 7.6.1 | FAIL | OK |
| `SETTINGS_SEARCH_ITEM_CLASS` | `d72a1fa` | 20261113 | 7.4.1 → 7.6.1 | FAIL | OK |
| `SETTINGS_SEARCH_RESULTS_FIELD` | `d72a1fa` | 20261113 | 7.4.1 → 7.6.1 | FAIL | OK |
| `SETTINGS_SEARCH_RESULT_CLICK` | `d72a1fa` | 20261113 | 7.4.1 → 7.6.1 | FAIL | OK |
| `SHELL_WEBVIEW_FIELD` | `d72a1fa` | 20261113 | 7.4.1 | OK | FAIL |
| `GLASS_ROOT` | `f10d49b` | 20261125 | 7.4.1 → 7.6.1 | FAIL | OK |
| `GLASS_ROOT_REBUILD` | `f10d49b` | 20261125 | 7.4.1 → 7.6.1 | FAIL | OK |
| `GLASS_MODE_DISPATCH` | `f10d49b` | 20261125 | 7.4.1 → 7.6.1 | FAIL | OK |
| `GLASS_INSETS` | `f10d49b` | 20261125 | 7.4.1 | FAIL | FAIL |
| `GLASS_FIELD_CONTENT` | `f10d49b` | 20261125 | 7.4.1 → 7.6.1 | FAIL | FAIL |
| `GLASS_FIELD_TOP` | `f10d49b` | 20261125 | 7.4.1 → 7.6.1 | FAIL | FAIL |
| `GLASS_FIELD_BOTTOM` | `f10d49b` | 20261125 | 7.4.1 → 7.6.1 | FAIL | FAIL |
| `GLASS_FIELD_WINDOW_BG` | `f10d49b` | 20261125 | 7.4.1 → 7.5.0 | FAIL | FAIL |
| `GLASS_FIELD_PROGRESS` | `f10d49b` | 20261125 | 7.4.1 → 7.6.1 | FAIL | OK |
| `GLASS_MENU_START` | `f10d49b` | 20261125 | 7.4.1 → 7.6.1 | FAIL | OK |
| `GLASS_PANEL_CREATE` | `f10d49b` | 20261125 | 7.4.1 → 7.6.1 | FAIL | OK |
| `GLASS_SEARCH_CREATE` | `f10d49b` | 20261125 | 7.4.1 → 7.6.1 | FAIL | OK |
| `SETTINGS_ITEM_ICON` | `0a62eac` | 20261210 | 7.6.1 | FAIL | OK |
| `SETTINGS_ITEM_BIND` | `0a62eac` | 20261210 | 7.1.0 → 7.5.0 | OK | FAIL |
| `COMPONENT_ITEM_TYPE_FIELD` | `0a62eac` | 20261210 | 7.6.1 | FAIL | OK |
| `GLASS_SEARCH_ENGINE_BAR` | `0a62eac` | 20261210 | 7.6.1 | FAIL | OK |

---

## 3. 按"必然存在"的 Via 版本分组

把 hook 点按"从哪个 Via 版本起一定可用、延续到哪"分组：

### 6.6.0 → 7.3.3（2 个）

- `SHELL_SOFT_INPUT_FLAG`  （引入 commit `7765e0a`, Via 20260823）
- `CUSTOMTAB_SOFT_INPUT_FLAG`  （引入 commit `7765e0a`, Via 20260823）

### 6.6.0 → 7.4.1（1 个）

- `FIREBASE_ANALYTICS`  （引入 commit `d817d36`, Via 20260211）

### 6.6.0 → 7.6.1（46 个）

- `VIA_CHECK_CLASS`  （引入 commit `d817d36`, Via 20260211）
- `PRIVACY_LOCK_WHITELIST`  （引入 commit `d817d36`, Via 20260211）
- `PRIVACY_LOCK_OVERLAY`  （引入 commit `d817d36`, Via 20260211）
- `PRIVACY_LOCK_VERIFY_1`  （引入 commit `d817d36`, Via 20260211）
- `PRIVACY_LOCK_VERIFY_2`  （引入 commit `d817d36`, Via 20260211）
- `SETTINGS_ITEM_CLASS`  （引入 commit `d817d36`, Via 20260211）
- `COMPONENT_BLOCK_CLASS`  （引入 commit `d817d36`, Via 20260211）
- `COMPONENT_CHECK_METHOD`  （引入 commit `d817d36`, Via 20260211）
- `SCRIPT_REPO_1`  （引入 commit `d817d36`, Via 20260211）
- `SCRIPT_REPO_2`  （引入 commit `d817d36`, Via 20260211）
- `VIDEO_PLAYER_CLASS`  （引入 commit `8348c1b`, Via 20260703）
- `VIDEO_PLAYER_FIELD_SPEED`  （引入 commit `8348c1b`, Via 20260703）
- `VIDEO_PLAYER_FIELD_CALLBACK`  （引入 commit `8348c1b`, Via 20260703）
- `VIDEO_PLAYER_FIELD_SPEED_TEXT`  （引入 commit `8348c1b`, Via 20260703）
- `VIDEO_PLAYER_FIELD_START_X`  （引入 commit `8348c1b`, Via 20260703）
- `VIDEO_PLAYER_FIELD_START_Y`  （引入 commit `8348c1b`, Via 20260703）
- `VIDEO_PLAYER_CALLBACK_SET_SPEED`  （引入 commit `8348c1b`, Via 20260703）
- `HOMEPAGE_CSS_WRITER_A`  （引入 commit `7765e0a`, Via 20260823）
- `SEARCH_CORRECTION_HOOK`  （引入 commit `7765e0a`, Via 20260823）
- `WINDOW_FULLSCREEN_HELPER`  （引入 commit `7765e0a`, Via 20260823）
- `WINDOW_FULLSCREEN_CHECK`  （引入 commit `7765e0a`, Via 20260823）
- `WHITELIST_CORE`  （引入 commit `d72a1fa`, Via 20261113）
- `WHITELIST_SNIFF`  （引入 commit `d72a1fa`, Via 20261113）
- `WHITELIST_DOWNLOAD`  （引入 commit `d72a1fa`, Via 20261113）
- `WHITELIST_SCRIPT`  （引入 commit `d72a1fa`, Via 20261113）
- `WHITELIST_AD`  （引入 commit `d72a1fa`, Via 20261113）
- `LONG_PRESS_MENU_SHOW_AT`  （引入 commit `d72a1fa`, Via 20261113）
- `LONG_PRESS_MENU_ANCHOR_VIEW`  （引入 commit `d72a1fa`, Via 20261113）
- `LONG_PRESS_MENU_ANCHOR_VIEW_XY`  （引入 commit `d72a1fa`, Via 20261113）
- `LONG_PRESS_MENU_FIELD_CONTENT_HEIGHT`  （引入 commit `d72a1fa`, Via 20261113）
- `LONG_PRESS_MENU_FIELD_CONTENT_TOP`  （引入 commit `d72a1fa`, Via 20261113）
- `ADDRESS_BAR_CLASS`  （引入 commit `d72a1fa`, Via 20261113）
- `ADDRESS_BAR_FIELD_RELOAD`  （引入 commit `d72a1fa`, Via 20261113）
- `ADDRESS_BAR_FIELD_LOADING`  （引入 commit `d72a1fa`, Via 20261113）
- `ADDRESS_BAR_FIELD_SCAN_BUTTON`  （引入 commit `d72a1fa`, Via 20261113）
- `ICON_LOADER`  （引入 commit `d72a1fa`, Via 20261113）
- `LIST_SEARCH_TOOLBAR`  （引入 commit `d72a1fa`, Via 20261113）
- `LIST_SEARCH_TOOLBAR_BTN`  （引入 commit `d72a1fa`, Via 20261113）
- `LIST_SEARCH_RULE_FRAGMENT`  （引入 commit `d72a1fa`, Via 20261113）
- `LIST_SEARCH_RULE_BUILD`  （引入 commit `d72a1fa`, Via 20261113）
- `LIST_SEARCH_RULE_APPLY`  （引入 commit `d72a1fa`, Via 20261113）
- `LIST_SEARCH_RULE_ITEM`  （引入 commit `d72a1fa`, Via 20261113）
- `LIST_SEARCH_SCRIPT_FRAGMENT`  （引入 commit `d72a1fa`, Via 20261113）
- `LIST_SEARCH_SCRIPT_BUILD`  （引入 commit `d72a1fa`, Via 20261113）
- `LIST_SEARCH_SCRIPT_APPLY`  （引入 commit `d72a1fa`, Via 20261113）
- `LIST_SEARCH_SCRIPT_ITEM`  （引入 commit `d72a1fa`, Via 20261113）

### 7.1.0 → 7.5.0（1 个）

- `SETTINGS_ITEM_BIND`  （引入 commit `0a62eac`, Via 20261210）

### 7.1.0 → 7.6.1（4 个）

- `SEARCH_ICON_DRAWABLE`  （引入 commit `d72a1fa`, Via 20261113）
- `SEARCH_ICON_NAME`  （引入 commit `d72a1fa`, Via 20261113）
- `BACK_ICON_DRAWABLE`  （引入 commit `d72a1fa`, Via 20261113）
- `BACK_ICON_NAME`  （引入 commit `d72a1fa`, Via 20261113）

### 仅 7.4.1（2 个）

- `SHELL_WEBVIEW_FIELD`  （引入 commit `d72a1fa`, Via 20261113）
- `GLASS_INSETS`  （引入 commit `f10d49b`, Via 20261125）

### 7.4.1 → 7.5.0（1 个）

- `GLASS_FIELD_WINDOW_BG`  （引入 commit `f10d49b`, Via 20261125）

### 7.4.1 → 7.6.1（14 个）

- `SETTINGS_SEARCH_INDEX`  （引入 commit `d72a1fa`, Via 20261113）
- `SETTINGS_SEARCH_ITEM_CLASS`  （引入 commit `d72a1fa`, Via 20261113）
- `SETTINGS_SEARCH_RESULTS_FIELD`  （引入 commit `d72a1fa`, Via 20261113）
- `SETTINGS_SEARCH_RESULT_CLICK`  （引入 commit `d72a1fa`, Via 20261113）
- `GLASS_ROOT`  （引入 commit `f10d49b`, Via 20261125）
- `GLASS_ROOT_REBUILD`  （引入 commit `f10d49b`, Via 20261125）
- `GLASS_MODE_DISPATCH`  （引入 commit `f10d49b`, Via 20261125）
- `GLASS_FIELD_CONTENT`  （引入 commit `f10d49b`, Via 20261125）
- `GLASS_FIELD_TOP`  （引入 commit `f10d49b`, Via 20261125）
- `GLASS_FIELD_BOTTOM`  （引入 commit `f10d49b`, Via 20261125）
- `GLASS_FIELD_PROGRESS`  （引入 commit `f10d49b`, Via 20261125）
- `GLASS_MENU_START`  （引入 commit `f10d49b`, Via 20261125）
- `GLASS_PANEL_CREATE`  （引入 commit `f10d49b`, Via 20261125）
- `GLASS_SEARCH_CREATE`  （引入 commit `f10d49b`, Via 20261125）

### 仅 7.6.1（3 个）

- `SETTINGS_ITEM_ICON`  （引入 commit `0a62eac`, Via 20261210）
- `COMPONENT_ITEM_TYPE_FIELD`  （引入 commit `0a62eac`, Via 20261210）
- `GLASS_SEARCH_ENGINE_BAR`  （引入 commit `0a62eac`, Via 20261210）

## 4. 为什么“已适配的版本也不全 OK”

先把两个“失败”拆开：**mapper 里根本没写这条**（旧版本没有这个 hook 功能）

vs **mapper 写了但运行时找不到**（类名或方法名随 Via 版本变了/删了）。


### Via 7.1.0

- 总 OK=47 FAIL=27（共 74）

- FAIL 中 **mapper 有该版条目但运行时挂了**：8 个

  - `BACK_ICON_DRAWABLE`
  - `BACK_ICON_NAME`
  - `HOMEPAGE_CSS_WRITER_A`
  - `LIST_SEARCH_SCRIPT_ITEM`
  - `SEARCH_ICON_DRAWABLE`
  - `SEARCH_ICON_NAME`
  - `VIDEO_PLAYER_FIELD_START_X`
  - `VIDEO_PLAYER_FIELD_START_Y`
- FAIL 中 **mapper 无该版条目**（该版不支持这个 hook）：19 个

  - `COMPONENT_ITEM_TYPE_FIELD`
  - `GLASS_FIELD_BOTTOM`
  - `GLASS_FIELD_CONTENT`
  - `GLASS_FIELD_PROGRESS`
  - `GLASS_FIELD_TOP`
  - `GLASS_FIELD_WINDOW_BG`
  - `GLASS_INSETS`
  - `GLASS_MENU_START`
  - `GLASS_MODE_DISPATCH`
  - `GLASS_PANEL_CREATE`
  - `GLASS_ROOT`
  - `GLASS_ROOT_REBUILD`
  - `GLASS_SEARCH_CREATE`
  - `GLASS_SEARCH_ENGINE_BAR`
  - `SETTINGS_ITEM_ICON`
  - `SETTINGS_SEARCH_INDEX`
  - `SETTINGS_SEARCH_ITEM_CLASS`
  - `SETTINGS_SEARCH_RESULTS_FIELD`
  - `SETTINGS_SEARCH_RESULT_CLICK`

### Via 7.6.1

- 总 OK=53 FAIL=21（共 74）

- FAIL 中 **mapper 有该版条目但运行时挂了**：15 个

  - `BACK_ICON_DRAWABLE`
  - `BACK_ICON_NAME`
  - `GLASS_FIELD_BOTTOM`
  - `GLASS_FIELD_CONTENT`
  - `GLASS_FIELD_TOP`
  - `LIST_SEARCH_SCRIPT_ITEM`
  - `SEARCH_ICON_DRAWABLE`
  - `SEARCH_ICON_NAME`
  - `VIDEO_PLAYER_CALLBACK_SET_SPEED`
  - `VIDEO_PLAYER_CLASS`
  - `VIDEO_PLAYER_FIELD_CALLBACK`
  - `VIDEO_PLAYER_FIELD_SPEED`
  - `VIDEO_PLAYER_FIELD_SPEED_TEXT`
  - `VIDEO_PLAYER_FIELD_START_X`
  - `VIDEO_PLAYER_FIELD_START_Y`
- FAIL 中 **mapper 无该版条目**（该版不支持这个 hook）：6 个

  - `CUSTOMTAB_SOFT_INPUT_FLAG`
  - `GLASS_FIELD_WINDOW_BG`
  - `GLASS_INSETS`
  - `SETTINGS_ITEM_BIND`
  - `SHELL_SOFT_INPUT_FLAG`
  - `SHELL_WEBVIEW_FIELD`


---

## 5. 结论：每个 hook 点“必然存在”的宿主版本

把“mapper 表里有非空映射”作为**该 hook 点在该 Via 版本上存在的前提**，

则每个 hook 点的“必然存在”区间 = 第 2 节表格里的「映射可用区间」。

归纳成三句话：


1. **长寿命的 46 个**（`6.6.0 → 7.6.1`）——从最早支持的 Via 6.6.0 到现在都没断过：

   隐私锁、白名单、地址栏、长按菜单、设置项、列表搜索规则/脚本、全屏、脚本仓库、

   视频播放器（除了下一节说的 7.6.1 包名问题）、图标加载器、`HOMEPAGE_CSS_WRITER_A` 等。

   这些是“作者没动过、也不会随便删”的主干 hook。

2. **中途加入、后来一直用的**：

   - `7.1.0 → 7.6.1`：4 个（`SEARCH_ICON_DRAWABLE/NAME`、`BACK_ICON_DRAWABLE/NAME`）——图标资源 hook

   - `7.4.1 → 7.6.1`：14 个（`SETTINGS_SEARCH_*` 4 个 + `GLASS_*` 10 个）——设置搜索、玻璃效果

   - `7.6.1` 新增：3 个（`SETTINGS_ITEM_ICON`、`COMPONENT_ITEM_TYPE_FIELD`、`GLASS_SEARCH_ENGINE_BAR`）

3. **只在一两个版本里出现过的**（映射只写了一版）：

   - `SHELL_WEBVIEW_FIELD`、`GLASS_INSETS`（仅 7.4.1）——仅 7.4.1 的 mapper 有类名，

     后续版本的 mapper 是空串（空类名 = 该版本没找这个 hook）

   - `GLASS_FIELD_WINDOW_BG`（7.4.1 → 7.5.0），7.6.1 变空

   - `SETTINGS_ITEM_BIND`（7.1.0 → 7.5.0），7.6.1 没写；但它 7.1.0 实测 OK、7.6.1 实测 FAIL

   - `SHELL_SOFT_INPUT_FLAG` / `CUSTOMTAB_SOFT_INPUT_FLAG`（6.6.0 → 7.3.3）——7.4.1 起 mapper 变空


### 5.1 “mapper 可用” ≠ “运行时可用”

表的「映射可用区间」只是**模块写了映射**，不等于**Via 里真的能找到**。

实测日志显示，即便在作者标为已适配的 7.1.0 / 7.6.1，仍有这些 key 是 FAIL：


| key | 7.1.0 | 7.6.1 | 原因 |
|---|---|---|---|
| `SEARCH_ICON_DRAWABLE` / `SEARCH_ICON_NAME` | FAIL | FAIL | 7.1.0: `z7.n.i1`/`z7.t.Pe` 不存在；7.6.1: `xg2.C1`/`oh2.Tf` 不存在 |
| `BACK_ICON_DRAWABLE` / `BACK_ICON_NAME` | FAIL | FAIL | 同上（`z7.n.r` / `xg2.u`） |
| `LIST_SEARCH_SCRIPT_ITEM` | FAIL | FAIL | 7.1.0: `va.f1.g`；7.6.1: `tw2.g` |
| `HOMEPAGE_CSS_WRITER_A` | FAIL | OK | 7.1.0 的 `i6.c` 不存在（7.1.0 里 `Li6;` 只有 `i6.a`） |
| `VIDEO_PLAYER_*` 7 个 | FAIL(2)/OK | FAIL(7) | 7.1.0: `com.tuyafeng.support.widget.v` 在但 `START_X/START_Y` 字段名不对；7.6.1: 包路径已改为默认包 `Lcd2;`（mapper 仍写 `com.tuyafeng.support.widget.cd2`） |
| `GLASS_FIELD_CONTENT/TOP/BOTTOM/WINDOW_BG/INSETS` | FAIL(7.1.0 无此版本) | FAIL | 7.6.1 的 `zr.o/p/q` 不存在；`GLASS_INSETS`/`GLASS_FIELD_WINDOW_BG` 在 mapper 里是空类名 |

→ **“必然存在于某个 Via 版本”这件事只能以运行时实测为准**。

  本文表格的「映射可用区间」是**静态下限**（在这区间里 mapper 一定写了），

  但区间内“确实能找到”还要看 Via 侧有没有保留那个混淆名。


### 5.2 对 DexKit locator 的直接含义

保留这张 mapper 表时，v7xx 里很多 hook 在运行时是无解的：

- 属于「mapper 无该版条目」的那 19（7.1.0）/ 6（7.6.1）个 key，是旧版没有这功能——

  它们在任何旧版本上都**天然无法 hook**，不需要 DexKit 去修。

- 属于「mapper 有但运行时 FAIL」的那些（7.1.0 8 个 / 7.6.1 15 个），才是 DexKit

  locator 真正要解决的痛点：**作者写的混淆名对不上 Via 实际**。

- 7.7.0 上 74 个里 51 个 FAIL（因未适配，全表失效）——这正好是 DexKit locator 的目标场景。

