# LyricFocus 现有 UI 功能层级（重构基线）

> 采集时间：2026-11-28 · 分支 `main`（OS4）
> OS3 worktree `D:\Work\work\LyricFocus-OS3` 中 `MainActivity` / `HomeFragment` / `StyleSettingsFragment` / `AboutFragment` / 三个主布局 / 底部导航菜单 **逐文件哈希一致**，所以这份层级对两个渠道通用。

---

## 一、总体骨架

```mermaid
graph TD
    L[桌面图标 / LSPosed 模块设置 / 通知栏] --> M[MainActivity · 3 Tab]
    M --> H[① 主页 HomeFragment]
    M --> S[② 样式 StyleSettingsFragment]
    M --> A[③ 关于 AboutFragment]
    M -.首次安装.-> W[WelcomeActivity 3 步引导]
    H --> LS[LyricSourceActivity 歌词获取源]
    H --> WL[AppWhitelistActivity 白名单]
    M --> D1[重启 SystemUI]
    M --> D2[版本与更新]
```

- 主体：`AppCompatActivity` + `BottomNavigationView` + 3 个 `Fragment`，全部**单 Activity 内换 Fragment**；只有歌词源、白名单、引导是独立 `Activity`。
- 主题：`Theme.Material3.DayNight.NoActionBar` + `DynamicColors.applyToActivitiesIfAvailable`（`LyricFocusApp.kt:9`），材质 3 + 跟随系统动态取色，深色模式由 DayNight 自动切。
- 三个 Tab 的标题在代码里硬编码：`getString(R.string.app_name)` / `"样式设置"` / `"关于"`（`MainActivity.kt:62-64`）。
- 全部界面文字**内联在 Kotlin/XML 里**（`strings.xml` 只有 `app_name`、`app_version`、`system_requirements` 三条），i18n 目前不可做。

---

## 二、页面规模

| 页面 | 布局文件 | XML 体积 | Kotlin | 交互控件 | 说明 |
|---|---|---|---|---|---|
| 主页 | `fragment_home.xml` | 36 KB | `HomeFragment.kt` 653 行 | 5 开关 · 1 滑条 · 7 按钮 · 6 状态图标 · 1 帮助按钮 | 状态 + 总开关 + 权限 |
| 样式 | `activity_style_settings.xml` | **84 KB** | `StyleSettingsFragment.kt` 1359 行 | **11 开关 · 8 滑条 · 32 按钮 · 12 组分段按钮**，121 个 id | 一张长滚动页装完所有样式 |
| 关于 | `activity_about.xml` | 19 KB | `AboutFragment.kt` 623 行 | 7 按钮 · 2 帮助按钮 | 链接 + 日志 + 许可 |
| 歌词源 | `activity_lyric_source.xml` | 7.5 KB | `LyricSourceActivity.kt` 867 行 | 列表**由代码动态搭建**（8 个源 + AI 卡） | 二级页 |
| 白名单 | `activity_app_whitelist.xml` | 3.6 KB | `AppWhitelistActivity.kt` 295 行 | 3 按钮 + 2 RecyclerView | 二级页 |
| 引导 | `activity_welcome.xml` | 27 KB | `WelcomeActivity.kt` 221 行 | 8 按钮 · 3 页 | 首次启动 |

数据层：`FocusPreferences.kt` 1502 行 / 201 个函数，是唯一的设置真源（SharedPreferences，`lyric_focus_prefs.xml`）。

---

## 三、逐页功能层级

### ① 主页 `HomeFragment`

```
主页
├─ A. 服务状态卡（无标题，随状态变色）
│   ├─ 运行中 / 未运行（运行时整卡变 primary 色）
│   ├─ AOD 模式: <当前生效模式>
│   ├─ 当前播放: <歌名 - 歌手>
│   ├─ 歌词来源: <命中源>
│   └─ ? 帮助 → 「使用说明」弹窗
├─ B. 显示设置
│   ├─ 焦点通知歌词（总开关）            switch_focus_lyric
│   ├─ 万象息屏（自定义）AOD            switch_custom_aod_layout   ← 决定样式页哪张卡可编辑
│   ├─ 外部渲染（纯推送）                switch_aodchange           ← 开启后全 App 设置变灰
│   ├─ 音乐应用白名单                   switch_app_whitelist
│   │   └─ [管理白名单应用] → 白名单页
│   ├─ 隐藏桌面图标                     switch_hide_desktop_icon   ← 切 activity-alias
│   ├─ 歌词获取源 · [当前源 ▾ 下拉直接切换] · [设置] → 歌词源页（自动定位当前源）
│   └─ 歌词同步偏移 滑条 + 「偏慢向右调，偏快向左调」
└─ C. 权限设置
    ├─ 必要权限
    │   ├─ 通知访问权限   [授权] → 系统通知使用权
    │   └─ 发送通知权限   [授权] → 系统通知权限
    └─ 其他权限（均可选）
        ├─ Root 权限       [设置] → 重启 SystemUI / 看日志的前提
        ├─ 读取应用列表     [设置] → 白名单选应用
        ├─ 自启动权限       [设置]
        └─ 忽略电池优化     [设置]
```

> 权限行是「图标 ✓/✗ + 名称 + 说明 + 按钮」的固定四件套，6 行权限全部手写在 XML 里，没有复用 item 布局。

### ② 样式 `StyleSettingsFragment`（重构主战场）

```
样式（一张 NestedScrollView 长页，卡片顺序会随开关变化）
├─ A. 通用（全部样式）                    global_style_card
│   ├─ 歌词与翻译位置互换                 switch_swap_lyric_translation
│   ├─ 仅显示第一行                       switch_single_line_only（含标题/提示行）
│   ├─ Monet 动态取色                     monet_dynamic_switch
│   ├─ 仅背景取色                         monet_bg_only_switch（仅 Monet 开时显示）
│   ├─ 通知文字取色                       color_extraction_switch
│   ├─ 焦点通知背景                        background_group / _row2（默认·纯黑·专辑·纯白·自定义）
│   │   └─ [选择背景颜色…]（仅「自定义」时显示）
│   ├─ 色彩模式                            color_mode_switch（取色开启后才可点）
│   └─ 焦点通知背景取色透明度               slider_extracted_opacity（取色/自定义背景时才显示）
├─ B. 锁屏样式 AOD                        lock_screen_style_card
│   ├─ 多行模式                            switch_multi_line_lyrics
│   │   ├─ 通知高度 / 行距 / 多行字号       3 个滑条（多行开时显示）
│   │   ├─ 显示翻译歌词                    switch_multi_line_show_translation
│   │   ├─ 仅当前行显示翻译                 switch_multi_line_current_translation_only
│   │   └─ 仅 AOD 显示多行                  switch_aod_multi_line_only
│   ├─ 文字大小 · 歌词字号                 slider_text_size（多行开时禁用）
│   ├─ 文字颜色                            white / black / 推荐色格 + [自定义颜色…]
│   ├─ 固定行数                            第一行 1–2 行 · 第二行 1–2 行（多行开时禁用）
│   └─ 排版                               靠左 / 居中 / 靠右
└─ C. 万象息屏 AOD                        custom_aod_style_card
    ├─ 文字大小 · 歌词字号                 slider_custom_aod_text_size
    ├─ 歌词宽度（占屏比例）                 slider_custom_aod_lyric_width
    ├─ 歌名显示                            全部 / 隐藏歌名 / 隐藏歌手 / 全部隐藏
    ├─ 固定行数                            第一行 1–2 · 第二行 1–2
    ├─ 标题图标                            开关 + 图标大小滑条
    ├─ 排版                               靠左 / 居中 / 靠右
    └─ 歌词颜色                            白色 / 专辑取色 / 推荐色 + 色板 + [自定义颜色…]
```

### ③ 关于 `AboutFragment`

```
关于
├─ 头部：Logo + 版本号 + 描述 + 「系统要求」帮助按钮（连点 Logo 5 次重置欢迎引导）
├─ 项目信息以及联系作者：GitHub / Gitee / 移动网盘 / 反馈问题 / 联系邮箱 / 酷安作者
├─ 获取日志：自动扫描（Root 读 LSPosed 日志）/ 手动选文件 → 日志查看弹窗
├─ 许可证与致谢：MIT / 致谢
└─ Copyright
```

### ④ 歌词获取源 `LyricSourceActivity`（二级页）

```
歌词源
├─ A. 歌曲歌词信息（调试卡，可折叠：通知、专辑、匹配、来源、是否有翻译、是否 AI）
├─ B. 歌词源（下拉直接切换，跟随一行当前源说明）
├─ C. 该源设置（只显示当前源的设置，切换源只换这一块）
│   ├─ 自动 / 网易云 / QQ 音乐 / LRCLIB → 该源无需额外设置
│   ├─ SuperLyric（实时推送，不支持多行/翻译互换 → 反向禁用样式页一批控件）
│   ├─ Lyricon（完整歌词 + 缓存清理）
│   ├─ lyricInfo（读通知 MediaMetadata）
│   └─ 本地 LRC（当前目录 / 选文件夹 / 重置）
└─ D. 翻译增强（原 AI 卡，仅在「完整歌词源」下出现；SuperLyric/Lyricon 换成"不支持"说明）
    API 配置（可折叠）· AI 翻译 · 翻译所有歌词 · 润色 · 缓存 · token/缓存统计 · 清缓存
```

### ⑤ 白名单 `AppWhitelistActivity`

说明文字 + [添加应用]（搜索选择器）/ [添加包名]（手输）/ [恢复默认] + 白名单列表（删除）。

### ⑥ 欢迎引导 `WelcomeActivity`

3 页横向切换（圆点指示 + 上一步/下一步）：软件介绍 → 必要权限（通知访问、发送通知、LSPosed 作用域须知）→ 其他权限（应用列表/自启动/电池/Root）。

### ⑦ 弹窗与浮层（10 个在用 + 2 个死布局）

| 弹窗 | 触发点 | 内容 |
|---|---|---|
| 自定义颜色选择器 | 样式页文字色/背景色/万象色 | 预览 + #AARRGGBB 输入 + RGBA 四条滑条 |
| 版本与更新 | 顶栏菜单 / 收到更新 | 版本信息 + 三渠道下载链接 + 更新说明 |
| 日志查看器 | 关于页 | Tab 分文件 + 加载圈 + 空态 + 复制 |
| 使用说明 | 主页 ? | 用法/作用域提示 |
| 系统要求 | 关于页 | `system_requirements` 长文本 |
| 致谢 / MIT / 联系邮箱 | 关于页 | 文本 |
| 应用选择器 / 添加包名 | 白名单页 | 搜索列表 / 包名输入 |
| 发送通知权限引导 | 主页授权失败 | 跳系统设置 |
| **`dialog_ai_lyric_settings.xml`** | **无引用（死布局）** | AI 设置其实是代码搭的 |
| **`dialog_local_lrc_settings.xml`** | **无引用（死布局）** | 本地 LRC 设置已内联进歌词源页 |

### ⑧ 全局入口

- 顶栏菜单：`重启系统界面`（无 Root 时置灰，`MainActivity.kt:175`）、`版本与更新`（有更新时图标变红）。
- 通知栏常驻通知点击 → `MainActivity`（`LyricNotificationManager.kt:75`）。
- `MainActivity` 同时声明 `de.robv.android.xposed.category.MODULE_SETTINGS`，即 LSPosed 模块入口；桌面图标走 `LauncherAlias` 别名，可被「隐藏桌面图标」关掉。

---

## 四、跨页状态与依赖矩阵 ⚠

这套隐式联动是重构时最容易踩爆的地方（当前分散在 6 个函数里，互相调用）：

| 触发（改这个） | 影响（这些会变） | 代码位置 |
|---|---|---|
| 主页「万象息屏 AOD」开 | 样式页 **锁屏卡整卡禁用 + 置灰**、**万象卡可编辑**；两卡**顺序互换**；多行模式被强制关闭并写回 prefs | `updateLockScreenSectionState` `updateCustomAodSectionState` `updateMultiLineDependentUi` `reorderStyleCards` |
| 主页「外部渲染」开 | 全 App 样式页/主页设置项**全部禁用变灰**（`SettingsDim` 遍历），并 Toast 提示 | `applyAodchangeDim` `SettingsDim.apply` |
| 歌词源 = SuperLyric | 样式页禁用：翻译互换、仅第一行、多行、第二行行数；万象卡禁用「第二行」 | `updateMultiLineDependentUi` |
| 多行模式开 | 隐藏「仅显示第一行」，禁用「固定行数」「歌词字号」，显示 5 行多行参数 | `updateMultiLineDependentUi` |
| Monet 开 | 背景卡禁用、文字颜色卡禁用（「仅背景取色」时解锁文字）、文字取色开关禁用、色彩模式才可用 | `updateDynamicColorUi` |
| 文字取色开 | 文字颜色卡禁用 | `updateDynamicColorUi` |
| 色彩模式开 | 文字/背景提示改为「色彩模式已接管…」 | `updateDynamicColorUi` |
| 背景 = 自定义/专辑 或 任一取色开 | 显示「取色透明度」滑条 | `updateDynamicColorUi` |
| 万象颜色 = 推荐色 | 显示调色板 + 自定义按钮 | `updateCustomAodColorUi` |
| 标题图标开 | 显示「图标大小」滑条 | `bindCustomAodTitleIcon` |
| 通知访问权限已授予但服务没在跑 | 主页 `onResume` 时**直接拉起** `LyricService` + 音乐监听服务（隐式副作用） | `HomeFragment.updateStatus:406` |

另有 3 个**写死在代码里、没有 UI 入口**的配置：`isShowInShade`、`isPinAboveMedia`、`isShowOnIsland`（`FocusPreferences.kt:556-576`）；以及 `setAodKeepaliveSec` **无任何调用方**（AOD 保活时长只读不写）。

---

## 五、现状问题（按对重构的影响排序）

| # | 问题 | 证据 | 影响 |
|---|---|---|---|
| 1 | 样式页是 84 KB 单文件 XML + 1359 行 Fragment，一屏装完 ~90 个控件，要滚好几屏 | `activity_style_settings.xml` 121 个 id | 找不到设置项；新增一项就要动巨型 XML |
| 2 | 显隐/禁用逻辑是「命令式补丁」：6 个 update 函数互相调用，任何一个开关都要在多处补分支 | `onViewCreated` 里连调 5 个 update | 加一个设置项要改 3–5 处，回归风险高 |
| 3 | 卡片顺序在运行时被 `reorderStyleCards()` 换位，布局顺序和代码里的兄弟索引耦合 | `StyleSettingsFragment.kt:652` | 改布局顺序会静默失效；diff 时看不出 |
| 4 | 「锁屏样式」和「万象息屏」两组参数几乎同构（字号/行数/颜色/排版），却各写一套控件与绑定代码 | 两张卡 ~50 行 XML 近乎重复 | 改一处忘另一处，UI 不一致 |
| 5 | 「外部渲染」「万象」「焦点开关」是**互斥模式**，却和普通开关平铺在「显示设置」里 | `fragment_home.xml` | 用户开了外部渲染整页变灰，不知为何；模式冲突无引导 |
| 6 | 死代码/死资源：2 个未引用的 dialog 布局、3 个写死配置、1 个只有 setter 没有 UI 的配置 | 见上 | 重构时应顺手清掉，否则误导 |
| 7 | 二级页两套实现风格：歌词源页用**代码搭 UI**（867 行、8 个源的展开块全是手写），其余用 XML | `LyricSourceActivity.buildLyricSourceItems` | 样式无法统一，复用几乎为零 |
| 8 | 无搜索、无锚点/分组导航、无「恢复默认」、无实时预览 | — | 90 个控件只能靠滚动找；改完得去锁屏验证 |
| 9 | 文案全部硬编码，`strings.xml` 只有 3 条 | `values/strings.xml` | i18n 不可行；文案改动散落各处 |
| 10 | 权限不可用状态用「置灰 + 0.38 alpha」表达，但没有任何一处解释联动原因（只有 3 个 hint 文案） | `setSectionEnabled` | 用户看到灰控件不知道被谁接管 |

---

## 六、重构方案

### 方案 A · 轻量整理（不动信息架构）
- 样式页三张卡改成**可折叠**（默认只展开当前生效那张），加顶部锚点 Chips（通用 / 锁屏 / 万象）。
- 把 6 个 `updateXxx` 收敛成**一个** `render(state)`，所有显隐/禁用集中在一处声明。
- 清死资源、补「恢复默认」。
- 工作量：2–3 天；风险低；**解决不了「90 个控件堆在一页」的根本问题**。

### 方案 B · 信息架构重排（推荐）
- **样式页拆成二级页**：`样式` Tab 变成「概览 + 3 个入口」（通用 / 锁屏 / 万象），各自独立页面；未启用的那张显示「未启用 → 去开启」。
- 主页「显示设置」拆成**两种东西**：
  - 「播放模式」单选（焦点通知 / 万象息屏 / 外部渲染）——把互斥关系变成一次选择；
  - 其余普通开关归到「行为」分组。
- 引入 `StyleUiState`（一个 data class + 一个 render 函数），依赖矩阵从「if 散落」变成「状态 → 视图映射表」。
- 锁屏/万象两套同构参数抽成复用组件（一个 `SectionSpec` 列表驱动）。
- 工作量：1–1.5 周；中风险（要重排布局 + 回归全部联动）；用户感知最明显。

### 方案 C · Compose + 声明式设置模型
- 用 Compose 重写三个 Tab，设置项声明成 `SettingSpec` 列表（类型/默认值/依赖条件/可见条件），UI 与联动由框架生成。
- 工作量：3 周+，需引入 Compose 依赖、重写全部页面、双渠道同步成本翻倍；收益是以后加设置项只需加一行 spec。
- 建议：**暂不做**，除非后续设置项还会持续暴涨。

### 推荐路径（B，分 4 步走）
1. **抽状态层**（不改 UI）：把 6 个 update 函数 + 依赖判断抽成 `StyleUiState` + `render()`，行为完全不变，先用现有页面验证。
2. **拆页面**：样式 Tab → 概览 + 通用/锁屏/万象 3 个二级页；先把「重复的锁屏/万象参数」合并成复用组件。
3. **重排主页**：互斥模式改单选，权限区单独成页或折叠，状态卡精简。
4. **收尾**：删死资源、补 strings、加恢复默认、统一二级页风格（优先把歌词源页改成 XML/RecyclerView）。

> 约束：**prefs key 一律不改**（否则老用户升级丢设置）；OS3/OS4 双渠道需同步，但 UI 文件两边完全一致，可直接 `diff` 后整份同步（渠道专用文件只有 hook 那几个，不涉及）。

---

## 七、需要你拍板的事

1. 改造力度：A / B / C？
2. 允许改信息架构（合并/删减/重命名设置项），还是必须「一个功能对应一个控件」原样搬？
3. 是否接受把「外部渲染 / 万象 / 焦点通知」合并成「播放模式」单选（会改变用户操作路径，但能消掉一大半联动逻辑）？
