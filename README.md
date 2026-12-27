<div align="center">

<img src="https://raw.githubusercontent.com/leowalk0613/LyricFocus/main/focus/src/main/res/drawable-nodpi/ic_launcher_full.png" alt="LyricFocus" width="96">

# LyricFocus

![GitHub Release](https://img.shields.io/github/v/release/leowalk0613/LyricFocus?style=for-the-badge)
![Android](https://img.shields.io/badge/Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-0095D5?&style=for-the-badge&logo=kotlin&logoColor=white)
![License](https://img.shields.io/badge/License-MIT-blue.svg?style=for-the-badge)

在小米 HyperOS 上于**锁屏、AOD（息屏显示）、通知中心**展示同步歌词。  
通过 LSPosed 注入 SystemUI，使用 HyperOS **焦点通知**（`miui.focus.*`）渲染歌词。

> 实现 HyperOS 锁屏息屏焦点歌词的 LSP 模块 — `com.leowalk.LyricFocus`

> ## ⚠️ 渠道包提醒（自 1.9.3 起）
> **OS3 / OS4 共用同一个 GitHub Release**（如 [V1.9.3](https://github.com/leowalk0613/LyricFocus/releases/tag/v1.9.3)），附件含两个 APK。  
> **包内 `versionName` 仍区分渠道**：`1.9.3(OS4)` / `1.9.3(OS3)`，请按系统安装对应包，**勿交叉安装**。  
> - HyperOS **4** → 下载 `LyricFocus.v*.OS4.apk`  
> - HyperOS **3** → 下载 `LyricFocus.v*.OS3.apk`  
> 源码分支：`main` = OS4，`hyperos3` = OS3。

[GitHub Releases](https://github.com/leowalk0613/LyricFocus/releases/latest) ·
[Gitee](https://gitee.com/leowalk0613/LyricFocus) ·
[移动网盘](https://yun.139.com/shareweb/#/w/i/2yA8R53NqLh5z)

</div>

---

## 📋 目录

| | | |
|---|---|---|
| [功能概览](#功能概览) | [系统要求](#系统要求) | [架构与数据流](#架构与数据流) |
| [项目结构](#项目结构) | [安装与配置](#安装与配置) | [设置项](#设置项) |
| [歌词源](#歌词源) | [进程间通信](#进程间通信) | [外部歌词接入](#外部歌词接入指南) |
| [Xposed Hook](#xposed-hook) | [依赖](#依赖) | [版本更新](#版本更新) |
| [调试与反馈](#调试与反馈) | [已知限制](#已知限制) | [致谢](#致谢) / [许可证](#许可证) |

---

## 功能概览

- **Material 3 界面**：主界面、歌词源管理、样式设置、关于页统一 Tonal 风格；工具栏常驻版本信息按钮（有更新变红）与重启 SystemUI 图标（需 Root）
- **版本更新检测**：并行检测 GitHub / Gitee 最新 Release；比较时忽略 `(OS3)`/`(OS4)` 渠道后缀；下载优先匹配本渠道 APK
- **实时歌词**：`NotificationListenerService` 绑定 MediaSession，监听播放进度与元数据；主界面 2 秒定时刷新歌曲状态
- **多歌词源**：网易云、QQ、SuperLyricApi、LyricInfo、词幕 Lyricon、本地 LRC、AI 翻译；**优先按播放器歌曲 ID 直取**（网易 / QQ / 小米），失败再标题搜索；自动源按播放器包名匹配
- **外部歌词推送**：开启外部渲染后本 App 仅推送歌词；第三方用 Manifest meta-data 声明即可接入（见 [外部歌词接入指南](#外部歌词接入指南)）。自研配套：[Aodchange](https://github.com/leowalk0613/Aodchange)（HyperOS 3 万象息屏）、[HyperLockMusic](https://github.com/leowalk0613/HyperLockMusic)（HyperOS 4 音乐锁屏）
- **本地 LRC**：应用内 SAF 选文件夹，支持「歌名-歌手」双向匹配、三语 LRC 同时间戳合并；专辑名优先加分、已知歌曲 ID 直绑
- **AI 翻译**：OpenAI 兼容 `/chat/completions` API，目标语言与附加要求可配，可选覆盖已有译文，支持连通性检测
- **AI 歌词净化**：独立开关，同时清理原文与译文中的演唱者 / 角色 / 声部标注、CV 与制作名单、翻译来源、水印、译文行首多余的 `/`；只删不改，特殊符号、假名注音和双语回响原样保留；程序校验纯删除结果，出现新增或改写会整份拒绝
- **AI 缓存管理**：按歌曲、原文 / 译文、Base URL、模型、语言、附加要求和提示词版本缓存；「无需净化」的歌曲也会记录，同条件下重复播放不再请求；缓存页支持歌名 / 歌手 / 歌词内容搜索、AI 翻译 / 歌词净化 / 无需净化多选标签筛选（默认全选）、删除所选与全部删除，不提供歌词预览
- **样式设置**：样式入口页内联通用取色 / 背景，另有焦点通知与锁屏、多行模式、万象息屏三个独立子页；开关联动互斥置灰
- **通用样式**：歌词翻译位置互换、仅显示第一行、焦点通知背景、Monet 动态取色、通知文字取色
- **锁屏样式 AOD**：字号、文字颜色、固定行数、对齐方式、**多行模式**（通知高度 / 行距可调；可选仅当前行显示翻译；当前行高亮+强调色；支持仅 AOD 展开多行）
- **万象息屏 AOD**：独立字号、歌词宽度（50–100%）、歌名显示选项（全部/隐藏歌名/隐藏歌手/全隐藏）、颜色模式（白/专辑取色/24 推荐色+RGB）；歌名 · 歌手 3:2 居中，标题图标按歌词染色
- **动态取色**：HSL 保彩对比度算法，从专辑封面 Palette 挑 3 差异色（通知三色+文字两色）；Monet 接管背景、文字取色仅接管文字
- **通知原地更新**：锁屏/AOD 换行不重建通知会话，仅更新 RemoteViews；600ms 防抖消除切歌掉帧
- **歌词焦点置顶**：焦点通知数据层+视图层双保险，歌词卡片始终优先于倒计时等通知
- **应用白名单**：可选仅对指定音乐 App 响应；支持搜索已安装应用、手动添加包名
- **AOD 过渡保护**：锁屏↔AOD 切换时保护歌词视图不被清除；AOD 仅显示歌词模式下自动隐藏其他焦点通知
- **服务保活**：开机自启、用户解锁拉起、AlarmManager 周期性保活
- **Root 重启 SystemUI**：主界面右上角一键重启，Hook/样式变更后快速生效
- **权限向导**：必要/其他分组，逐项显示用途说明与状态图标，一键跳转授权
- **LSPosed 日志查看**：应用内自动扫描或手动选择日志，筛选 LyricFocus 相关条目，支持一键复制
- **关于界面**：按渠道显示系统说明；项目链接居中；注明支持向第三方推送与转发歌词

---

## 系统要求

| 项目 | OS4 包 | OS3 包 |
|------|--------|--------|
| 系统 | **HyperOS 4.0+**（验证：Xiaomi HyperOS 4.0.0.35 / Android 17） | **HyperOS 3.x** |
| `versionName` | `x.y.z(OS4)` | `x.y.z(OS3)` |
| Android | API **31+**，`targetSdk 34` | 同左 |
| 框架 | **LSPosed 2.0**（API 102），旧版 API 82 不兼容 | 同左 |
| LSPosed 作用域 | `com.android.systemui`、`com.miui.aod`；可选 `com.xiaomi.xmsf`（焦点认证） | 同左（Hook 实现因系统 API 不同而分渠道） |
| 权限 | 通知访问、发送通知、网络、前台服务；可选应用列表 / Root / 忽略电池优化 | 同左 |

> ## ⚠️ 重要提醒
> **请勿交叉安装渠道包**：OS3 ↔ OS4 的 SystemUI / 焦点权限 API 不同，错装会导致焦点通知异常或退化为普通通知。  
> 自 **1.9.3** 起下载页为**同一 Release 下的两个 APK**，以文件名 / 包内 `versionName` 区分。

### 额外使用条件

**移除焦点通知白名单**：需移除系统级焦点通知白名单限制，否则 LyricFocus 无法正常显示歌词。可通过以下 LSPosed 模块实现：

| 模块 | 说明 | 链接 |
|------|------|------|
| **HyperIsland** | 移除焦点通知白名单，支持自定义超级岛内容 | [GitHub](https://github.com/1812z/HyperIsland) |
| **HyperCeiler** | HyperOS 系统增强模块，包含焦点通知相关功能 | [GitHub](https://github.com/ReChronoRain/HyperCeiler) |

> 若未安装上述类似模块，焦点通知可能无法显示或被系统拦截。

---

## 架构与数据流

App 进程拉歌词，SystemUI 进程发焦点通知：

```mermaid
flowchart LR
    subgraph App["com.leowalk.LyricFocus"]
        MMS[MusicMonitorService]
        LS[LyricService]
        LM[LyricManager]
        MMS -->|MediaSession| LS
        LS --> LM
        LS -->|Broadcast| SYSUI
    end

    subgraph SystemUI["com.android.systemui"]
        HOOK[SystemUIHyperFocusHook]
        STYLE[HyperFocusLyricStyle]
        HOOK --> STYLE
        STYLE -->|FocusApi.sendDiyFocus| FN[锁屏 / AOD / 岛]
    end

    subgraph AOD["com.miui.aod"]
        AODH[AodFocusPluginHook]
    end

    SYSUI --> FN
    AODH -.-> FN
```

1. `MusicMonitorService` 获取活跃 `MediaController`，回调 `LyricService`
2. `LyricService` 拉取歌词，100 ms ticker + Alarm 兜底推进行号
3. 向 SystemUI 广播 `UPDATE_LYRIC` / `LYRIC_DATA`（见 [进程间通信](#进程间通信)）
4. `SystemUIHyperFocusHook` 调用 `HyperFocusLyricStyle.postFocusNotification()`
5. SystemUI 就绪后发 `REQUEST_RESYNC`，`FocusResyncReceiver` 重推状态

---

## 项目结构

```
LyricFocus/
├── settings.gradle
├── build.gradle
├── docs/external-lyric-protocol.md     → 外部歌词推送协议
├── externalLyricTest/                  → 第三方接入最小示例（可运行）
└── focus/
    ├── build.gradle
    └── src/main/
        ├── AndroidManifest.xml
        ├── assets/xposed_init          → FocusMainHook
        ├── java/com/leowalk/LyricFocus/
        │   ├── MainActivity.kt
        │   ├── LyricSourceActivity.kt  → 歌词源管理
        │   ├── AppWhitelistActivity.kt  → 音乐应用白名单
        │   ├── WelcomeActivity.kt       → 欢迎页
        │   ├── FocusPreferences.kt
        │   ├── FocusStyleSnapshot.kt    → SystemUI 侧样式快照
        │   ├── ui/                       # HomeFragment、StyleSettingsFragment、AboutFragment
        │   ├── lyric/                    # 网易云 / QQ、ID 解析 PlayingSongIdResolver、LRC 解析
        │   ├── service/                  # MediaSession、歌词服务、通知管理、ExternalLyricProtocol
        │   ├── notification/             # HyperFocusLyricStyle
        │   ├── receiver/                 # FocusResyncReceiver、ServiceRestartReceiver
        │   ├── util/                     # RootHelper、AlbumColorExtractor、UpdateChecker
        │   └── xposed/                   # SystemUI / AOD Hook（OS3/OS4 实现不同，禁止整文件互拷）
        └── res/layout/                   # focus_lyric_* / activity_style_settings / about
```

---

## 安装与配置

### 前置条件

开始之前请确认：

| 项目 | 说明 |
|------|------|
| 设备 | 小米 / Redmi：HyperOS **4** 装 OS4 包，HyperOS **3** 装 OS3 包 |
| Android | **12 及以上**（`minSdk 31`） |
| Bootloader | 已解锁（安装 LSPosed 所需） |
| LSPosed | 已通过 Magisk / KernelSU 等模块安装并启用（**须 2.0 / API 102**） |
| 网络 | 拉取歌词需联网（网易云 / QQ 音乐 API） |
| Root（推荐） | 非必须，但 Hook 变更后可在应用内一键重启 SystemUI、查看 LSPosed 日志 |

> OS4 包已在 **Xiaomi HyperOS 4.0.0.35（Android 17）** 验证；OS3 包面向 HyperOS 3.x。两渠道 Hook 不可混用。

---

### 方式一：下载 Release APK（推荐）

1. 打开 [最新 Release](https://github.com/leowalk0613/LyricFocus/releases/latest)（自 1.9.3 起 **一个页面两个 APK**）
2. 按系统选择：
   - HyperOS **4** → `LyricFocus.v*.OS4.apk`（包内 `x.y.z(OS4)`）
   - HyperOS **3** → `LyricFocus.v*.OS3.apk`（包内 `x.y.z(OS3)`）
3. 传到手机，允许「安装未知来源」，安装后继续 [LSPosed 配置](#lsposed-配置) 与 [应用权限](#应用权限)

---

### 方式二：自行编译

**环境要求**：JDK 21、Android SDK（`compileSdk 36`）、Gradle（随仓库 Wrapper）

**Release 签名（安装 Release APK 必需）**：

1. 复制 `keystore.properties.example` 为 `keystore.properties`（已在 `.gitignore`，不会提交）
2. 若尚无密钥库，在项目根目录生成：

```bash
keytool -genkeypair -v -keystore lyricfocus-release.jks -alias lyricfocus \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass <你的密码> -keypass <你的密码> \
  -dname "CN=LyricFocus, OU=Dev, O=leowalk, L=Unknown, ST=Unknown, C=CN"
```

3. 在 `keystore.properties` 中填写 `storeFile`、`storePassword`、`keyAlias`、`keyPassword`

> 请妥善备份 `lyricfocus-release.jks` 与 `keystore.properties`，后续版本更新须使用同一签名，否则无法覆盖安装。

```bash
# 克隆仓库
git clone https://github.com/leowalk0613/LyricFocus.git
cd LyricFocus

# 编译 Debug APK（使用 debug 签名，可直接 adb 安装）
./gradlew :focus:assembleDebug

# 编译 Release APK（需 keystore.properties）
./gradlew :focus:assembleRelease
```

产物路径（文件名含渠道后缀）：

```
focus/build/outputs/apk/debug/LyricFocus.v{versionName}.apk
focus/build/outputs/apk/release/LyricFocus.v{versionName}.apk
```

例：`LyricFocus.v1.9.3(OS4).apk`。上传 GitHub 时括号可能被去掉为 `LyricFocus.v1.9.3.OS4.apk`。

**Android Studio**：打开项目根目录 → Sync Gradle → 选择运行配置 **`focus`** → Run。

安装到已连接设备：

```bash
adb install -r "focus/build/outputs/apk/debug/LyricFocus.v1.9.3(OS4).apk"
```

> 编译 OS3 请使用 `hyperos3` 分支 / worktree（`D:\work\LyricFocus-OS3`），**勿**把 OS4 的 `SystemUIHyperFocusHook.kt` 整文件覆盖到 OS3。

---

### LSPosed 配置

1. 打开 **LSPosed 管理器**
2. 进入 **模块** 列表，找到并启用 **LyricFocus**
3. 点击模块名称进入 **作用域**，勾选以下应用（缺一不可）：
   - **系统界面**（`com.android.systemui`）
   - **息屏与锁屏编辑**（`com.miui.aod`）
4. 保存后 **重启 SystemUI** 使 Hook 生效，任选其一：
   - 打开 LyricFocus → **重启系统界面**（需 Root，推荐）
   - LSPosed 日志页面对 SystemUI 执行重启
   - 直接 **重启手机**（最稳妥）

> 若只勾选 SystemUI 而未勾选 `com.miui.aod`，AOD 焦点歌词可能无法显示或权限校验失败。

---

### 应用权限

首次打开 LyricFocus 后，在 **权限设置** 卡片中逐项完成：

| 分类 | 权限 | 如何开启 | 用途 |
|------|------|----------|------|
| 必要 | **通知访问** | 点击「授权」→ 应用列表中找到 LyricFocus 并开启 | 读取 MediaSession，获取歌曲信息与播放进度 |
| 必要 | **发送通知** | Android 13+ 点击「授权」允许；若已拒绝则跳转应用通知设置 | 前台服务保活与相关通知 |
| 其他 | **Root** | Magisk / KernelSU 授予 LyricFocus Root | 应用内重启 SystemUI、自动扫描 LSPosed 日志 |
| 其他 | **读取应用列表** | 点击「设置」跳转应用权限页 | 白名单「添加应用」时列出已安装音乐 App |
| 其他 | **自启动** | 点击「设置」跳转系统自启动页（MIUI / HyperOS） | 开机与后台拉起服务 |
| 其他 | **忽略电池优化** | 点击「设置」跳转电池优化白名单 | 减少后台被冻结 |

**HyperOS 额外建议**：

- **设置 → 应用 → LyricFocus → 省电策略** 设为「无限制」，并开启自启动
- **设置 → 通知与状态栏 → 通知管理 → LyricFocus** 允许通知、关闭「静默」
- 若使用白名单，确认目标音乐 App 未被「应用双开」隔离到不同用户空间

---

### 首次使用步骤

按顺序操作，可减少「装了但没歌词」的情况：

1. **安装 APK** 并完成 [LSPosed 配置](#lsposed-配置)
2. **Root 重启 SystemUI**（或重启手机）
3. 打开 **LyricFocus**，授予 **通知访问** 与 **发送通知**
4. 确认 **服务状态** 显示为「运行中」
5. 打开任意音乐 App **播放歌曲**（带歌词 metadata 更易命中）
6. **锁屏** 或 **息屏（AOD）**，应看到焦点通知区域的歌词随播放更新
7. （可选）进入 **样式设置** 调整字号、Monet 动态取色等显示效果

**歌词源**：默认 `auto`（先网易云后 QQ）。可在设置中切换；界面会显示当前歌曲与命中来源。

**同步偏移**：歌词偏慢向右拖，偏快向左拖（默认提前 200 ms）。

**样式设置**：主界面「样式设置」入口（位于显示设置与权限设置之间），按场景分三类配置；修改后立即广播至 SystemUI 刷新当前歌词。

**万象息屏 AOD**：主界面「万象息屏（自定义）AOD」开关与样式设置内「万象息屏 AOD」区块配合使用；未开启开关时，专用样式项不可调整。

---

### 验证清单

| 检查项 | 预期结果 |
|--------|----------|
| LSPosed 模块状态 | LyricFocus 已启用，作用域含 SystemUI + AOD |
| 通知访问 | 设置页显示「已授权」 |
| 服务状态 | 「运行中」 |
| 播放音乐 | 「歌词获取源」下方出现歌曲名与来源命中 |
| 锁屏 | 焦点通知区显示当前歌词行 |
| 换行 | 歌词随进度切换，无明显长时间卡住 |

---

### 卸载

1. LSPosed 中 **关闭** LyricFocus 模块
2. **重启 SystemUI** 或重启手机（避免残留 Hook 行为）
3. 系统设置中 **卸载** LyricFocus
4. （可选）在「通知访问」设置中确认 LyricFocus 条目已消失

---

## 设置项

偏好文件：`lyric_focus_prefs`（`FocusPreferences.kt`）

| 设置 | 键 | 默认 | 说明 |
|------|-----|------|------|
| 焦点通知歌词 | `focus_lyric_enabled` | 开 | 总开关 |
| 通知栏显示 | `show_in_notification_shade` | 关 | 代码固定关闭（v1.3 主界面已移除开关） |
| 超级岛显示歌词 | `show_on_super_island` | 关 | 代码固定关闭（v1.3 主界面已移除开关） |
| 应用白名单 | `app_whitelist_enabled` | 关 | 限制 MediaSession 包名 |
| 白名单包名列表 | `app_whitelist_packages` | 空 | 开启白名单时默认填充常见音乐 App |
| 歌词获取源 | `lyric_source` | `auto` | `auto` / `netease` / `qq` / `local` / `ai` / `super_lyric` / `lyric_info` / `lyricon` |
| 歌词提前量 | `sync_advance_ms` | `200` | -1000 ~ 3000 ms |
| AOD 保活间隔 | `aod_keepalive_sec` | `9` | 受焦点会话 ~9s 系统上限约束 |
| 万象息屏 AOD | `custom_aod_layout` | 关 | 万象/自定义息屏时使用横向 rvAod 布局 |
| 歌词与翻译互换 | `swap_lyric_translation` | 关 | 全局：第一行显示翻译 |
| 仅显示第一行 | `single_line_only` | 关 | 全局：隐藏第二行；多行模式下不可用 |
| 万象息屏字号 | `custom_aod_text_size` | `18` sp | 12 ~ 32 sp；仅万象息屏 AOD |
| 万象息屏歌词宽度 | `custom_aod_lyric_width` | `100` | 50 ~ 100 % |
| 万象息屏歌词行数 | `custom_aod_lyric_max_lines` | `2` | 1 ~ 2 |
| 万象息屏翻译行数 | `custom_aod_translation_max_lines` | `1` | 1 ~ 2 |
| 万象息屏排版 | `custom_aod_gravity` | `center` | `left` / `center` / `right`；歌名与歌词 |
| 万象息屏歌名显示 | `custom_aod_song_info` | `all` | `all` / `hide_title` / `hide_artist` / `hide_all` |
| 万象息屏颜色模式 | `custom_aod_color_mode` | `white` | `white` / `album` / `preset` |
| 万象息屏推荐色 | `custom_aod_preset_color` | 默认蓝 | `preset` 模式下生效 |
| 万象息屏标题图标 | `custom_aod_title_icon_enabled` | 关 | AOD 歌名左侧显示音乐图标 |
| 万象息屏图标大小 | `custom_aod_title_icon_size` | `150` | 75 ~ 200 %；相对歌名字号 |
| 歌词字号 | `lyric_text_size` | `18` sp | 12 ~ 32 sp；锁屏样式 AOD |
| 文字颜色 | `lyric_text_color` | `white` | `white` / `black`；Monet 或文字取色开启时无效 |
| 歌词行数 | `lyric_max_lines` | `2` | 1 ~ 2；多行模式下不可用 |
| 翻译行数 | `translation_max_lines` | `1` | 1 ~ 2；多行模式下不可用 |
| 多行模式 | `multi_line_lyrics` | 关 | 锁屏/AOD 多行歌词 |
| 多行显示翻译 | `multi_line_show_translation` | 开 | 有翻译时原文与翻译交错填满 |
| 仅当前行翻译 | `multi_line_current_translation_only` | 关 | 开启后仅当前行下方显示翻译，其余只显示原文 |
| 多行通知高度 | `multi_line_height` | `400` | 200 ~ 450 dp |
| 多行行距 | `multi_line_line_spacing` | `50` | 0 ~ 100 dp（原文行间距；翻译紧跟固定 2dp） |
| 多行字号 | `multi_line_text_size` | `20` | 15 ~ 32 sp |
| 仅 AOD 多行 | `aod_multi_line_only` | 关 | 锁屏保持双行，仅 AOD 用多行 |
| 对齐方式 | `lyric_gravity` | `center` | `left` / `center` / `right`；锁屏样式 AOD |
| 焦点通知背景 | `focus_background` | `default` | `default` / `black` / `white`；Monet 开启时无效 |
| Monet 动态取色 | `monet_dynamic_color` | 关 | 专辑封面实时取背景+文字色 |
| 通知文字取色 | `lyric_color_extraction` | 关 | 仅文字取色；与 Monet 互斥 |

---

## 歌词源

| 源 | Provider | 说明 |
|----|----------|------|
| 网易云音乐 | `NetEaseLyricProvider` | 优先 `songId` 直取，否则搜索 `music.163.com` |
| QQ 音乐 | `QQMusicLyricProvider` | 优先 `songId` / `songMid` 直取；小米音乐用通知 `songmid` |
| SuperLyricApi | `SuperLyricBridge` | AIDL 实时推送，第三方歌词源（LGPL-2.1） |
| LyricInfo | `LyricInfo` | 通知栏读取 LRC（Xposed 注入） |
| 词幕 Lyricon | `LyriconBridge` | 完整歌词+翻译（Apache 2.0） |
| 本地 LRC | `LocalLrcLyricProvider` | SAF 选文件夹，支持三语同时间戳 LRC |
| AI 翻译 / 歌词净化 | `AiLyricTranslator` / `AiLyricPurification` | OpenAI 兼容 API；翻译和净化独立开关，净化同时清理原文与译文并校验纯删除结果 |
| AI 缓存管理 | `AiLyricCacheStore` / `AiCacheActivity` | 版本化缓存键、歌曲清单、歌词搜索、分类筛选与选择性删除 |

- **ID 优先**：`PlayingSongIdResolver` 从 MediaSession / 焦点通知解析平台 ID，命中则跳过搜索
- `auto`：按播放器包名优先匹配（网易→网易；QQ/小米→QQ），再链式回退
- `local` / `ai` / `super_lyric` / `lyric_info` / `lyricon`：指定单源
- 搜索仍按标题+艺术家，专辑名优先加分

`LrcParser` 支持标准 LRC、`[mm:ss:cc]` 网易格式、外部翻译合并、三语 LRC（原文 / 翻译 / 读音同时间戳合并）、跳过作词/作曲行。

---

## 进程间通信

**App → SystemUI**（`setPackage("com.android.systemui")`）：

| Action | 说明 |
|--------|------|
| `com.leowalk.LyricFocus.action.UPDATE_LYRIC` | 当前行、第二行、播放状态 |
| `com.leowalk.LyricFocus.action.LYRIC_DATA` | LRC JSON、position、offset |
| `com.leowalk.LyricFocus.action.PLAYBACK_STATE` | 播放/暂停 |
| `com.leowalk.LyricFocus.action.SETTINGS_CHANGED` | 设置变更（含样式、白名单、Monet 取色） |

**SystemUI → App**：

| Action | 说明 |
|--------|------|
| `com.leowalk.LyricFocus.action.REQUEST_RESYNC` | SystemUI 就绪，请求重推 |
| `com.leowalk.LyricFocus.action.RESTART_SERVICE` | 服务自启动/保活 |

---

## 外部歌词接入指南

开启「外部渲染」（设置里 aodchange 外部渲染开关）后，LyricFocus **只做搜词 / 对齐 / 推送**，不再输出焦点通知歌词。第三方模块按下列格式声明即可接收，**无需改 LyricFocus**。

完整说明见 [docs/external-lyric-protocol.md](docs/external-lyric-protocol.md)。

### 自研配套模块（外部渲染示例）

| 模块 | 系统 | 说明 |
|------|------|------|
| [Aodchange](https://github.com/leowalk0613/Aodchange) | HyperOS **3** | 万象息屏自渲染歌词 / 卡片样式；开启 LyricFocus「外部渲染」后由本模块上屏 |
| [HyperLockMusic](https://github.com/leowalk0613/HyperLockMusic) | HyperOS **4** | 音乐锁屏 / AOD 专辑壁纸与歌词；歌词数据同样走 LyricFocus 外部渲染推送 |
| [`externalLyricTest/`](externalLyricTest/) | 任意（调试） | **第三方接入最小可运行示例**：仅声明 meta-data + Provider，界面展示 `putlyric` / `putlyricfd` |

生产配套消费内置兼容 URI（或等价 Provider）；接入新模块请先对照 [`externalLyricTest`](externalLyricTest/README.md) 与下方协议。

### 1. Manifest 声明

```xml
<meta-data
    android:name="com.leowalk.LyricFocus.EXTERNAL_LYRIC"
    android:value="content://your.package.authority" />
```

并实现导出的 `ContentProvider`（authority 与上面对应）。

### 2. Provider 方法

| method | extras | 用途 |
|--------|--------|------|
| `putlyric` | `n` = JSON 字符串 | 换行（轻量，无全量 lines） |
| `putlyricfd` | `fd` = `ParcelFileDescriptor` | 切歌/加载（全量，读文件得 JSON） |
| `settings`（可选） | 返回 `n` = `{"lyric_advance_ms":200}` | 同步提前量 |

### 3. JSON（协议版本 `v: 1`）

```json
{
  "v": 1,
  "l": "当前行原文",
  "s": "副行",
  "t": 32000,
  "title": "歌名",
  "artist": "歌手",
  "pkg": "com.tencent.qqmusic",
  "playing": true,
  "ctx": {
    "idx": 12,
    "lines": [
      { "t": "原文", "tm": 32000, "r": "翻译", "isCur": true }
    ]
  }
}
```

- 轻量推送通常不含 `ctx`；全量含 `ctx.lines` 供多行排版
- 切歌清空：`l`/`s` 为空、`t = 0`
- 未知字段请忽略

内置兼容 URI（可不声明 meta-data）：

- `content://com.leowalk.aodchange.notifications` → [Aodchange](https://github.com/leowalk0613/Aodchange)
- `content://com.leowalk.musiclockscreen.lyric` → [HyperLockMusic](https://github.com/leowalk0613/HyperLockMusic)（锁屏音乐模块）

实现代码：`focus/.../service/ExternalLyricProtocol.kt`。  
最小接收端示例：[`externalLyricTest/`](externalLyricTest/)（`./gradlew :externalLyricTest:installDebug`）。

---

## Xposed Hook

入口：`com.leowalk.LyricFocus.xposed.FocusMainHook`

> **已完整迁移至 Modern Xposed API**（LSPosed 2.0 / API 102）。入口继承 `XposedModule`，使用 `module.hook(method).intercept { chain -> }` 拦截器链，`getRemotePreferences()` 替代 `XSharedPreferences`，不再依赖 legacy `de.robv.android.xposed`。

| 作用域 | 主要类 | 职责 |
|--------|--------|------|
| `com.android.systemui` | `SystemUIHyperFocusHook` | 广播、焦点通知、权限 bypass（**OS3/OS4 实现不同，禁止整文件互拷**） |
| | `FocusPinAboveHook` | 焦点通知数据层/视图层置顶歌词卡片 |
| | `SystemUIPluginHook` | 焦点/AOD 插件 ClassLoader bypass |
| | `FocusIslandSuppressHook` | 关闭超级岛兜底 |
| `com.miui.aod` | `AodFocusPluginHook` | AOD 进程焦点权限 bypass |

焦点通知构建见 `HyperFocusLyricStyle.kt`：`FocusApi.sendDiyFocus()`、渠道 `channel_id_focusNotifLyrics`。

**OS3 vs OS4 Hook 差异（摘要）**：

| 项 | OS3（`hyperos3`） | OS4（`main`） |
|----|-------------------|---------------|
| Application 入口 | `SystemUIApplication` | `SystemUIApplicationImpl` |
| 焦点权限 | `canShowFocus` / `canCustomFocus`（boolean，`miui.systemui`） | `canShowFocusState*`（int，`com.miui.systemui`） |
| 签名检查 | 无 OS4 那套强制 `SignatureChecker` hook | 需 hook `SignatureChecker` |

---

## 依赖

| 依赖 | 版本 | 用途 |
|------|------|------|
| [HyperFocusApi](https://github.com/ghhccghk/HyperFocusApi) | 2.0 | `miui.focus` 参数封装 |
| [SuperLyricApi](https://github.com/HChenX/SuperLyricApi) | 3.4 | 第三方歌词源（AIDL 实时推送，LGPL-2.1） |
| [Lyricon Subscriber](https://github.com/proify/lyricon) | 0.1.70 | 第三方歌词源（Apache 2.0） |
| [libxposed API](https://github.com/libxposed/api) | 102 (via module.prop) | LSPosed 2.0 Modern Xposed API 声明 |
| OkHttp | 4.12.0 | 歌词 HTTP、版本更新检测 |
| AndroidX Palette | 1.0.0 | 专辑封面取色 |
| AndroidX / Material / Coroutines | 见 `focus/build.gradle` | UI、MediaSession |

---

## 版本更新

### v1.9.8（OS3 / OS4 共用 Release）

> ⚠️ **同一 tag `v1.9.8` 挂两个 APK**；`versionName` 仍为 `1.9.8(OS4)` / `1.9.8(OS3)`。

> ⚠️ **费用提示**：开启歌词净化后，未命中缓存时会把整首歌词的原文和译文一次性发给 AI 校验是否需要净化，长歌与译文会消耗大量 Token；切换歌词源、Base URL、模型、附加要求或歌词内容变化（或删除缓存）都会重新请求。建议有量大实惠 AI 套餐的用户再开启，其他用户请酌情考虑花费。

- **新增 AI 歌词净化**：同时清理原文与译文中的演唱者 / 角色 / 声部标注、CV 与制作名单、翻译来源、水印、译文行首多余的 `/` 等非演唱内容；整行杂项会删除并保留原时间轴
- **严格只删不改**：净化提示词保护真实唱词、特殊符号、假名注音与双语回响；程序校验每个输出必须是输入的纯删除结果，出现新增或改写就整份拒绝
- **翻译与净化独立开关**：只开哪个就用哪个；两个都开时先净化原文和已有译文，再翻译净化后的原文
- **净化结果缓存**：净化后有改动会缓存；确认「无需修改」的歌曲也会记录为「无需净化」，同条件命中缓存时跳过请求
- **缓存管理页升级**：查看缓存歌曲信息；搜索歌名、歌手或歌词内容；「AI 翻译 / 歌词净化 / 无需净化」多选标签筛选（默认全选）；删除所选、全部删除；不提供歌词预览
- **缓存键升级**：纳入完整原文 / 译文、Base URL、模型、目标语言、附加要求与提示词版本；清理缓存同步让运行中的内存缓存失效；旧版缓存标为「旧版」可单独删除
- **版本号**：OS4 `1.9.8(OS4)`（versionCode 40）；OS3 `1.9.8(OS3)`（versionCode 42）
- [完整更新日志](release-notes/release-notes-v1.9.8.md)

### v1.9.7（OS3 / OS4 共用 Release）

> ⚠️ **同一 tag `v1.9.7` 挂两个 APK**；`versionName` 仍为 `1.9.7(OS4)` / `1.9.7(OS3)`。

- **二级页统一**：权限与兼容、焦点通知与锁屏、多行模式、万象息屏改为独立页面，顶栏、返回与进出动画和「歌词获取源 / 应用白名单」完全一致
- **过渡动画重做**：tab 切换改为淡出 + 缩放淡入，不再上下浮动；二级页统一 300ms 位移 + 淡入淡出；顶栏标题与返回箭头同步过渡，不再横跳
- **层级与返回**：二级页不显示底栏；返回键按「二级页 → 所属 tab → 退出」退层级；点当前 tab 回到该页顶部；旋转 / 切深色模式保留当前页、tab 与标题
- **折叠区域**：诊断卡、AI 配置、样式色板、多行参数改为高度 + 淡入的展开 / 收起
- **样式页清理**：移除「恢复默认样式」；去掉焦点通知与锁屏、万象息屏里与标题栏重复的「锁屏样式 AOD / 万象息屏 AOD」小标题
- **文字颜色**：手动区常驻，选「跟随封面」时按钮置灰不可选；白色 / 黑色 / 推荐按钮栏样式与其它按钮栏统一；推荐色板改为行布局，切换手动不再卡顿
- **引导页**：步骤之间淡入淡出，返回键先回上一步，完成后回到已有主界面（不再叠新实例）
- **细节**：修复多行模式开关文字重复显示；使用说明 / 系统要求图标缩小
- **版本号**：OS4 `1.9.7(OS4)`（versionCode 39）；OS3 `1.9.7(OS3)`（versionCode 41）
- [完整更新日志](release-notes/release-notes-v1.9.7.md)

### v1.9.6（OS3 / OS4 共用 Release）

> ⚠️ **同一 tag `v1.9.6` 挂两个 APK**；`versionName` 仍为 `1.9.6(OS4)` / `1.9.6(OS3)`。

- **歌词源设置页重构**：诊断信息（可折叠）→ 歌词源下拉 → 该源设置 → 翻译增强，一页到底；切换源只刷新下半部分
- **首页歌词源下拉**：直接切源即时生效；右侧按钮改为「设置」
- **悬浮底栏重做**：图标 + 文字常驻，选中项滑动胶囊、颜色渐变；下滑收起、上滑复原
- **页面过渡统一**：tab 淡入上浮，二级页与 Activity 从右侧推入
- **AI**：词幕 Lyricon 接入翻译 / 润色；新增风格指令；缓存只认歌；快速切歌取消请求；读超时放宽到 120 秒
- **版本号**：OS4 `1.9.6(OS4)`（versionCode 38）；OS3 `1.9.6(OS3)`（versionCode 40）
- [完整更新日志](release-notes/release-notes-v1.9.6.md)

### v1.9.5（OS3 / OS4 共用 Release）

> ⚠️ **同一 tag `v1.9.5` 挂两个 APK**；`versionName` 仍为 `1.9.5(OS4)` / `1.9.5(OS3)`。

- **UI 重构**：主页播放方式改为四选一；样式页拆为入口页 + 焦点通知与锁屏 / 多行模式 / 万象息屏；权限独立成页
- **颜色模型简化**：文字颜色与通知背景完全独立；一只封面取三色；移除「色彩模式」开关
- **多行歌词**：缺原文 / 缺翻译时用同一句顶替，不再空行
- **底栏**：悬浮胶囊样式
- **版本号**：OS4 `1.9.5(OS4)`（versionCode 37）；OS3 `1.9.5(OS3)`（versionCode 39）
- [完整更新日志](release-notes/release-notes-v1.9.5.md)

### v1.9.4（OS3 / OS4 共用 Release）

- **新增**：词幕 Lyricon 清除歌词缓存（空结果落盘后不再更新），一键清理各音乐 App 的 Lyricon 缓存
- **版本号**：OS4 `1.9.4(OS4)`（versionCode 36）；OS3 `1.9.4(OS3)`（versionCode 38）
- [完整更新日志](release-notes/release-notes-v1.9.4.md)

### v1.9.3（OS3 / OS4 共用 Release）

> ⚠️ **同一 tag `v1.9.3` 挂两个 APK**；`versionName` 仍为 `1.9.3(OS4)` / `1.9.3(OS3)`。

- **新增**：按播放器歌曲 ID 直取歌词（网易 / QQ / 小米）；多行「仅当前行显示翻译」；多行行距可调（0–100dp）
- **优化**：关于页链接居中、描述按渠道；更新检测忽略渠道后缀，下载优先本渠道 APK
- **版本号**：OS4 `1.9.3(OS4)`（versionCode 34）；OS3 `1.9.3(OS3)`（versionCode 36）
- [完整更新日志](release-notes/release-notes-v1.9.3.md)

### v1.9.2(OS4)

> ⚠️ **本包仅支持 HyperOS4 / Android 17；HyperOS3 请用 OS3 包。**（1.9.2 仍为分 tag 发行）

- **新增**：外部歌词推送协议（Manifest `EXTERNAL_LYRIC`，纯推送）；QQ 源原文+翻译；自动源按播放器包名匹配（QQ/小米同源）；多行槽位扩至 24 行
- **优化**：多端推送独立去重；当前行强调色/未播淡化；多行字号下限 15sp；欢迎页改版；系统要求标明 OS4
- **版本号**：`1.9.2(OS4)`（versionCode 32）
- [完整更新日志](release-notes/release-notes-v1.9.2-OS4.md) · [接入指南](docs/external-lyric-protocol.md)

### v1.9.1

> ⚠️ **本版本仅支持 HyperOS4 / Android 17，HyperOS3 及以下用户请勿更新！**

- **HyperOS4 / Android 17 适配（重点）**：焦点通知认证（`SignatureChecker.checkSignatures` Hook，XmsfAuthHook）、防闪烁 Hook 重写（`StatusBarFocusNotifUtils.needAnim`）、岛抑制 Hook 重写（`DynamicIslandController.hasCustomFocusView`）、AOD 状态检测（`MiuiDozeService` + `AodFocusControllerV2.mAodStart`）、RemoteViews 新 API（`setViewLayoutHeight`）
- **新增**：焦点通知背景专辑取色（独立于 Monet/文字取色）+ 透明度调节；通知高度滑块（200-450dp，默认 400dp）
- **修复**：歌词样式持续生效、焦点通知卡片圆角裁剪、样式设置崩溃/广播循环、AOD 多行歌词仅显示一行、多行歌词无翻译回退、aodchange 模式系统属性同步
- **优化**：删除样式预览窗口、AOD 多行歌词布局（固定高度/顶格/行距/固定 10 行）、多行模式性能缓存、关于页改版
- **版本号**：`1.9.1` (versionCode 31)
- [完整更新日志](release-notes/release-notes-v1.9.1.md)

### v1.8.7

- **尝试修复某些 HyperOS 3.0 焦点通知不显示**：`createPackageContext` data 目录缺失兜底 + 插件类名适配 + `param_v2` 协议补齐
- **AI 功能升级**：翻译/润色双独立开关，文件缓存（含开关），润色不改变原文
- **多行预览动画**：高度动画展开收起，拖拽跟随手指，回顶自动展开
- **版本号**：`1.8.7` (versionCode 27)
- [完整更新日志](release-notes/release-notes-v1.8.7.md)

### v1.8.5

- **多行歌词重设计**：行数滑块 3~8 替代固定选项，奇数隐藏首行已播；通知高度自适应；字号统一 0.65x；新增「仅 AOD 显示多行」开关
- **色彩模式**：从封面 Palette 挑 3 差异色（通知三色+文字两色）；HSL 保彩对比度，比 RGB 混合更鲜艳；+Monet 接管背景，+文字取色仅接管文字
- **状态实时化**：主界面 2 秒定时刷新歌曲信息；读取器直接拉 `MediaController.metadata`
- **LyricInfo 修复**：切歌用 stale 标记避免多行回退丢失原文
- **UI 细节**：主界面「运行中/未运行」加大加粗
- **版本号**：`1.8.5` (versionCode 25)
- [完整更新日志](release-notes/release-notes-v1.8.5.md)

### v1.8.4

- **锁屏切歌性能优化**：消除锁屏切歌掉帧，改为原地更新通知；AOD 息屏保留 cancel+repost 置顶；添加 600ms 防抖
- **致谢页更新**：与 README 对齐，全部项目名称可点击链接跳转 GitHub
- **歌词源 UI 重设计**：卡片式布局，图标+标题+描述+圆形选择器，选中自动展开详情
- **多行模式修复**：当前行翻译使用淡色（与其他翻译行一致）；Monet 取色下通过 `ensureContrast` 计算对比度避免同色不可读
- **切歌稳定性**：LyricInfo/Lyricon/SuperLyric 均增加歌名校验，旧回调不覆盖新歌；Bridge `stop()` 提前置空 callback
- **样式细节**：日语原文第二行字号缩小 12%；预览背景 16dp 圆角
- **版本号**：`1.8.4` (versionCode 24)
- [完整更新日志](release-notes/release-notes-v1.8.4.md)

### v1.8.3

- **全新歌词源**：SuperLyricApi（实时推送）、LyricInfo（通知栏读取 LRC）、词幕 Lyricon（完整歌词+翻译）
- **歌词源管理升级**：主页改为二级 Activity 管理界面，内嵌歌曲调试信息卡片
- **服务状态卡片**：独立卡片显示 AOD 模式/当前播放/歌词来源，运行中取色突出
- **多行模式重构**：当前行完全展开+强调色，其他行专辑取色，翻译稍大，当前行组独立间距；仅锁屏/AOD 展开
- **性能优化**：切歌移除「加载中」占位通知，长前奏不跳首句
- **歌词匹配**：专辑名优先加分，已知歌曲 ID 直绑；本地 LRC 精确文件名优先
- **构建系统**：Gradle 8.11 / AGP 8.9 / Kotlin 2.3.20 / compileSdk 36 / Java 21
- **版本号**：`1.8.3`（versionCode 23）
- [完整更新日志](release-notes/release-notes-v1.8.3.md)

### v1.8.2

- **样式预览**：样式设置页新增固定预览区，标题栏下方始终可见，实时反映所有样式改动（字号/颜色/取色/背景/行数/排版/多行/AOD 等），播放时同步显示真实歌词与翻译
- **取色统一**：预览区颜色逻辑与焦点通知完全一致，复用 `AlbumColorExtractor` 确保 Monet/文字取色预览与实际效果一致
- **性能优化**：Handler 轮询 100→250ms、notify 去重、LAYOUT_REFLOW 5000→2000ms
- **置顶重构**：通知中心仅靠 PRIORITY_MAX+sortKey=0，AOD/切歌时 cancel+repost 置顶，移除全部 ViewGroup/List 操作钩子（-1063 行），彻底消除通知中心卡顿
- **版本号**：`1.8.2`（versionCode 22）

### v1.8.0

#### ⚠️ 重要：LSPosed API 升级至 102
此版本完整迁移至 **Modern Xposed API**（LSPosed 2.0 / API 102），**必须更新 LSPosed 至 2.0 版本**。旧版 LSPosed (API 82) 无法加载此模块。

- 入口继承 `XposedModule`，使用 `module.hook(method).intercept { chain -> }` 拦截器链
- `XSharedPreferences` 替换为 `getRemotePreferences()`
- 移除所有 `de.robv.android.xposed` legacy 依赖
- 使用 `META-INF/xposed/module.prop` 声明 API 版本

#### 新功能

- **万象息屏仅显示歌词**：开启万象息屏模式后播放音乐时，AOD 自动隐藏其他焦点通知和普通通知，仅展示歌词通知
- **AOD 过渡动画保护**：Hook MiuiFocusNotification2 过渡状态，锁屏↔AOD 切换时保护歌词视图不被清除
- **Monet 图标适配**：应用图标背景随壁纸 Monet 动态取色（Android 13+）

#### 优化

- **通知刷新统一**：万象息屏和锁屏 AOD 统一使用 updatable notify-only 模式，不再 cancel+notify
- **窗口高度调整**：修复主页和样式设置底部按钮需滑至最底端的问题
- **歌词置顶增强**：Hook FocusedNotifPromptView 数据方法 + ShadeListBuilder 通知变更入口，播放时歌词通知确保第一位

- **版本号**：`1.8.0`（versionCode 20）

### v1.7.0

#### 新功能

- **多行歌词当前行高亮**：多行歌词模式下当前播放行字号增大 20% 并使用专辑主打色高亮；非当前播放行统一用默认白/黑色
- **AOD 实时刷新重构**：从原来的「每次换行 cancel+notify」改为仅首次息屏绑定时 cancel+notify，后续换行全走 `notify()` 原地更新 + Hook 强制 AOD 路由；锁屏不再有焦点通知闪烁

#### 优化

- **移除防闪烁 Hook**：`FocusAntiFlickerHook` 已删除——新的原地更新方案不再触发焦点通知入场动画
- **通知更新模式**：锁屏 / AOD 歌词换行不再重建通知会话，仅更新通知内 RemoteViews 内容

- **版本号**：`1.7.0`（versionCode 19）

### v1.6.2

#### 新功能

- **多行模式**：锁屏样式 AOD 新增多行歌词；可选 4 / 6 / 8 行；无翻译按页展示原文；有翻译时可交错填满所选行数（原文 + 更淡翻译），统一字号；可开关是否显示翻译

#### 优化

- **桌面图标**：前景缩小，桌面显示更紧凑
- **版本弹窗**：修复工具栏首次点击一点开就关

#### 说明

- 多行模式下「仅显示第一行」与锁屏「固定行数」不可用；「歌词与翻译位置互换」仍生效

- **版本号**：`1.6.2`（versionCode 18）

### v1.6.1

#### 新功能

- **AI 连通性检测**：配置页可对当前 Base URL / API Key / 模型发起轻量连通测试
- **翻译所有歌词**：可选覆盖在线源已有翻译（默认关闭，仅补全无译文）
- **自启动权限状态**：权限设置展示并跳转系统自启动页

#### 优化

- **权限设置**：必要 / 其他分组，用途说明 + 状态图标；补充读取应用列表、忽略电池优化
- **AI 配置说明**：兼容各类 OpenAI Chat Completions 格式 API
- **通知渠道文案**：系统界面「LyricFocus 焦点歌词」描述对齐锁屏 / 息屏
- **应用图标**：新图标 + Monet / 主题图标支持
- **样式设置**：焦点通知背景移入「通用」
- **更新弹窗**：日志可滑动；版本入口改为菜单项

- **版本号**：`1.6.1`（versionCode 17）

### v1.6.0

#### 新功能

- **歌词焦点通知永久置顶**：新增 `FocusPinAboveHook`，在焦点通知数据层与视图层将歌词卡片置顶，覆盖 HyperIsland 转换通知、倒计时焦点通知等场景；`pinAboveMedia` 默认始终开启
- **本地 LRC 歌词源**：新增「本地 LRC 文件」模式；应用内通过系统文件夹选择器（SAF）授权读取 `.lrc`；支持「歌名 - 歌手」/「歌手 - 歌名」文件名智能匹配；支持三语 LRC（同时间戳或续行的原文 / 翻译 / 读音合并为一条，第二行显示翻译与读音）
- **AI 翻译歌词源**：新增「AI 翻译（在线 + 翻译）」模式，兼容 OpenAI Chat Completions API；先拉取在线歌词，再为无译文歌曲生成翻译（需配置 API Key）

#### 修复

- **QQ 音乐歌词源失效**：搜索迁移至 `u.y.qq.com/cgi-bin/musicu.fcg`（旧 `client_search_cp` 已失效）；歌词接口改用 `i.y.qq.com` 明文拉取，保留 base64 回退；支持双搜索 payload 回退
- **网易云极短标题误匹配**：修复 `p.h.` 等带点短标题误匹配为同艺人其他歌曲（如「針」）；增加艺术家优先搜索词、标题零分排除、已知单曲 ID 兜底（1449599572）
- **歌词通知被其他焦点通知压在下方**：修复仅调整通知栈子 View 无法影响锁屏焦点卡片排序的问题；针对 `FocusedNotifPromptController` 及插件进程补 hook

#### 优化

- **焦点置顶 hook 稳定性**：缩小 `FocusedNotifPromptController` hook 范围，防重入，安全处理不可变列表，移除 hook 内 refresh 避免异常刷屏
- **三语 LRC 解析**：`LrcParser` 合并同时间戳多行，支持无时间戳续行与 `|` / `/` 行内分隔；按假名 / 汉字 / 罗马音自动分类
- **内置更新日志**：应用内点击版本按钮可查看当前版本说明，无需等待远程 Release
- **万象息屏标题图标文案**：「显示标题图标」说明去掉「或手动选择」，改为「支持自动识别」
- **歌词搜索关键词**：`LyricSearchHelper` 增加艺术家优先、拆分组合艺人、尾点变体等搜索词策略

- **版本号**：`1.6.0`（versionCode 16）

### v1.5.9

- **版本更新检测优化**：GitHub 与 Gitee Release 同步并行检测，取版本号更新的结果；检测完全在后台线程，不阻塞界面
- **更新按钮常驻显示**：工具栏版本信息按钮始终可见；有更新时图标变红并显示新版本日志与下载链接，无更新时为默认白色，点击可查看当前版本更新日志
- **关于页面系统要求按钮**：系统要求按钮从顶部工具栏移至关于页面第一个卡片的右上角，不再随页面切换显隐
- **服务自启动保活**：新增 `ServiceRestartReceiver`，监听 `BOOT_COMPLETED` 和 `USER_PRESENT` 广播自动拉起歌词服务；`MusicMonitorService` 使用 `AlarmManager` 周期性保活（30 秒间隔）
- **万象息屏歌名行对齐修复**：`focus_song_inner` 宽度改为 `match_parent`，`HyperFocusLyricStyle` 中 `setGravity` 作用对象从 `focus_song_row` 修正为 `focus_song_inner`，修复歌名行居左/居右对齐不生效的问题
- **版本号**：`1.5.9`（versionCode 15）

### v1.5.8

- **歌词匹配算法优化**：`normalizeTitleForSearch` 新增 `artist` 参数，支持自动剥离标题尾部的 `-ArtistName` 后缀（如 `"倒数 (Live)-G.E.M. 邓紫棋"` + `"邓紫棋"` → `"倒数"`）；新增 `VERSION_TAG` 正则匹配 `(Live)`、`(现场版)`、`(Acoustic)`、`(Remix)`、`(Demo)`、`(Instrumental)`、`(Cover)` 等版本标签；修复不同音乐应用（如酷狗、酷我）返回的标题格式不一致导致匹配到错误歌词的问题
- **艺术家黑名单**：新增艺术家黑名单机制，匹配到黑名单艺术家的歌曲会被直接排除；默认拉黑 `Sazablue`，防止翻唱版本干扰原版歌词匹配
- **万象息屏标题图标扩展**：新增 QQ 音乐、酷狗音乐、酷我音乐、汽水音乐、波点音乐、Spotify、Apple Music 共 7 个应用的图标支持，网易云音乐图标已在 v1.5.7 支持；`com.miui.player` 绑定 QQ 音乐图标；`com.kugou.android.lite` 绑定酷狗音乐图标
- **默认图标变更**：未识别的音乐应用默认显示 Apple Music 图标（原默认 `ic_music_note`）
- **版本号**：`1.5.8`（versionCode 14）

### v1.5.7

- **歌词匹配算法改进**：新增 `splitArtists` 与 `scoreArtistMatch` 函数，支持按 `/ & 、 ，` 和 `and / x / feat.` 多分隔符拆分歌手名并双向匹配，修复《心眼 (feat. 須田景凪)》等组合艺人歌曲匹配错误的问题；对 `Leo/need` 做特例处理不拆分
- **万象息屏标题图标**：AOD 歌名左侧显示音乐图标，网易云音乐播放时自动显示预设图标（`ic_app_icon_netease`），图标按歌词颜色整体染色（`PorterDuff.Mode.SRC_IN`）；图标大小可调（75%–200%，默认 150%）
- **主页使用说明优化**：移除主页使用说明卡片，改为「显示设置」卡片右上角感叹号图标，点击弹出使用说明；内容补充省电策略、通知管理、白名单与焦点通知白名单说明
- **关于页重构**：日志功能拆分为独立「获取日志」卡片（自动扫描 / 手动选择两个按钮）；「项目地址」改为「项目信息以及联系作者」；系统要求改为右上角小按钮弹窗；致谢与 MIT License 合并至「许可证与致谢」卡片，均改为可点击按钮查看完整内容
- **版本号**：`1.5.7`（versionCode 13）

### v1.5.6

- **Monet 动态取色与通知文字取色 UI 位置调整**：将这两个功能从「锁屏样式 AOD」卡片移到「通用（全部样式）」卡片中，更清晰地表明它们是通用设置；更新提示文字明确说明这两个功能仅影响通知中心和锁屏焦点通知
- **版本号**：`1.5.6`（versionCode 12）

### v1.5.5

- **Monet 动态取色与通知文字取色改为通用功能**：移除这两个功能与锁屏样式 AOD 的绑定关系，现在它们作为通用设置始终可用，不受万象息屏 AOD 开关影响；这两个功能仅作用于焦点通知（通知中心和锁屏界面），不影响万象息屏 AOD 歌词效果，也不与万象息屏 AOD 的专辑取色方式绑定
- **版本号**：`1.5.5`（versionCode 11）

### v1.5.4

- **编译错误修复**：修复 `StyleSettingsFragment.kt` 中因 `view` 非类属性导致的 `view?.findViewById` 空安全错误，新增 `lyricLinesGroup`、`translationLinesGroup`、`gravityGroup` 等6个类属性并在 `bindViews()` 中统一绑定
- **欢迎界面跳转修复**：`setWelcomeCompleted()` 中 `apply()` 改为 `commit()`，确保 SharedPreferences 同步写入后再启动主界面，避免因异步写入导致的循环跳转
- **主界面启动崩溃修复**：调整 `setupWindowInsets()` 调用顺序，移至 `bottomNav` 初始化之后，修复 `lateinit property bottomNav has not been initialized` 崩溃
- **版本号**：`1.5.4`（versionCode 10）

### v1.5.2

- **歌名显示选项布局**：万象息屏「歌名显示」改为两行（全部显示 / 隐藏歌名 · 隐藏歌手 / 全部隐藏），避免四字挤在一行
- **版本号**：`1.5.2`（versionCode 8）

### v1.5.1

- **锁屏样式 AOD 单卡片**：不可用项合并为一张卡片统一置灰，与万象息屏区块表现一致
- **万象息屏歌名显示**：新增全部显示 / 隐藏歌名 / 隐藏歌手 / 全部隐藏
- **万象息屏样式层级**：文字大小、固定行数、排版等区块与锁屏样式 AOD 对齐
- **版本号**：`1.5.1`（versionCode 7）

### v1.5.0

- **万象息屏（自定义）AOD 支持**：新增「万象息屏（自定义）AOD」开关；开启后使用横向 `rvAod` 布局（`focus_lyric_aod_custom`），修复万象/自定义息屏下歌词与翻译只显示首字的问题
- **万象息屏内容增强**：显示歌名 · 歌手（3:2 宽度、居中块布局）、完整歌词与翻译；长歌名在绑定前 `TextUtils.ellipsize`，避免 RemoteViews 截断失效
- **样式设置三类分区**：**通用**（互换/单行）、**锁屏样式 AOD**、**万象息屏 AOD**；两类 AOD 样式互斥置灰，并显示对应提示
- **万象息屏专用样式**：独立字号、歌词宽度、行数、排版、颜色（白 / 专辑取色 / 24 推荐色 + RGB 自定义）
- **主界面**：副标题「实现 HyperOS 锁屏息屏焦点歌词的 LSP 模块」；「样式设置」移至显示设置与权限设置之间；**重启 SystemUI** 改为工具栏图标按钮
- **默认行为不变**：万象息屏开关默认关闭，锁屏样式 AOD 仍使用原有竖排 `focus_lyric_aod` 布局
- **版本号**：`1.5.0`（versionCode 6）

### v1.4.0

- **焦点歌词通知优先级优化**：提升焦点通知渠道优先级至 HIGH，使用 CATEGORY_TRANSPORT 与媒体通知同类别，通过 sortKey 和 when 确保焦点歌词始终排在媒体控制通知上方
- **SystemUI 端排序增强**：新增通知栈主动重排逻辑，扫描并将媒体通知移到焦点通知下方，确保排序稳定
- **文字对比度算法改进**：提高主文字/副文字对比度标准，优化颜色计算逻辑，确保在深色/浅色背景下文字清晰可见
- **通知字体取色优化**：深色背景下若取色结果为黑色/接近黑色，强制改为灰白色（#E0E0E0）；浅色背景下若取色结果为白色/接近白色，强制改为灰黑色（#1F1F1F）；确保文字始终保持一定灰度，在任何背景下清晰可见
- **版本号**：`1.4.0`（versionCode 5）

### v1.3.0

- **样式设置页面**：新增独立「样式设置」入口，支持歌词字号、文字颜色、歌词/翻译行数、对齐方式、焦点通知背景
- **Monet 动态取色**：从当前播放专辑封面实时提取背景与文字色（Material You 风格），按 WCAG 对比度增强可读性；换歌自动更新；开启后文字颜色、焦点背景、通知文字取色选项置灰不可改
- **通知文字取色**：保留仅提取文字强调色的模式（背景仍用手动设置），与 Monet 互斥
- **专辑封面取色链路**：新增 `AlbumArtLoader`、`AlbumColorExtractor`、`FocusStyleSnapshot`；封面 URI/Bitmap 加载、换歌重同步、跨进程样式广播
- **应用白名单增强**：修复 Android 11+ 包可见性导致应用列表不全；声明 `QUERY_ALL_PACKAGES`；改用 `getInstalledApplications`；支持搜索选应用、手动添加包名
- **主界面 UI**：全部按钮统一为 Material 3 Tonal 风格；重启按钮文案简化为「重启」；Root 权限项增加「（用于系统界面重启）」说明
- **主界面精简**：移除「通知栏也显示」「超级岛显示歌词」开关，代码层固定为关闭
- **关于页优化**：按钮风格统一；联系邮箱改为弹窗（显示地址 + 发邮件）；日志复制按钮风格一致
- **版本号**：`1.3.0`（versionCode 4）

### v1.2.0

- **通知合并优化**：通知栏歌词与前台服务通知合并为一个，开启时显示歌词，关闭时显示服务状态
- **歌词显示优化**：歌词加载前或无歌词时，优先显示歌名和歌手信息
- **LSPosed 日志查看增强**：新增自动扫描模式（需 Root），支持扫描 `/data/adb/lspd/log/` 和 `/data/adb/lspd/log.old/` 目录，自动筛选 `modules_*.log` 文件；保留手动选择文件方式（无需 Root）
- **日志一键复制**：在日志查看器中添加复制按钮，便于反馈问题
- **定时健康检查**：添加 5 秒定时检查机制，自动检测并刷新歌词状态，修复歌词不刷新问题
- **酷安作者链接**：在关于界面添加酷安作者主页链接
- **默认同步偏移调整**：从 1300ms 改为 200ms

### v1.1.0

- **统一通知渠道**：后台服务通知合并为单一 `lyric_service` 渠道
- **关于界面**：添加软件详细信息、GitHub 链接、酷安作者链接、系统要求、致谢与开源许可证
- **LSPosed 日志查看**：应用内选择日志文件/ZIP压缩包，自动筛选 LyricFocus 相关日志，支持一键复制
- **包名变更**：改为 `com.leowalk.LyricFocus`

---

## 调试与反馈

### 日志标签

| Tag | 来源 |
|-----|------|
| `LyricFocus_Xposed` | Xposed 入口 |
| `SystemUIHyperFocusHook` | SystemUI Hook |
| `LyricService` | 歌词服务 |
| `MusicMonitorService` | 媒体监控服务 |

### 查看 LSPosed 日志

#### 方法一：自动扫描（推荐，需 Root）

1. 确保设备已获取 **Root 权限**
2. 打开 **LyricFocus** → 点击底部导航「关于」
3. 点击 **选择日志文件筛选**
4. 在弹出的选项中选择 **自动扫描 LSPosed 日志**
5. 应用会自动扫描以下路径：
   - `/data/adb/lspd/log/` — 当前日志目录
   - `/data/adb/lspd/log.old/` — 旧日志目录
6. 自动筛选 `modules_*.log` 文件中的 LyricFocus 相关日志
7. 如需反馈问题，点击 **复制日志** 将日志复制到剪贴板

#### 方法二：手动选择（无需 Root）

1. 打开 **LSPosed 管理器**
2. 点击右上角菜单 → **保存日志**（会导出为 zip 压缩包）
3. **解压**导出的 zip 压缩包，或直接从 `/data/adb/lspd/log/` 目录复制 `modules_*.log` 文件到手机存储（如 Download 文件夹）
4. 打开 **LyricFocus** → 点击底部导航「关于」
5. 点击 **选择日志文件筛选**
6. 在弹出的选项中选择 **手动选择日志文件**
7. 选择解压后的 `.log` 文件（支持多选）
8. 应用会自动筛选并显示 LyricFocus 相关日志
9. 如需反馈问题，点击 **复制日志** 将日志复制到剪贴板

#### 方法三：ADB 命令

```bash
# 查看所有 LyricFocus 相关日志
adb logcat | findstr "LyricFocus"

# 保存日志到文件
adb logcat -d > logcat.txt
```

### 日志文件说明

LSPosed 日志目录结构：

```
/data/adb/lspd/log/
├── modules_2026-06-28T15:30:37.775962.log  # 模块日志（按时间命名）
└── LSPosed_xxx.zip                          # 导出的 zip 压缩包（需解压后使用）

/data/adb/lspd/log.old/                      # 旧日志备份
```

**注意**：手动选择日志文件时，需要先解压 zip 压缩包，或直接复制 `modules_*.log` 文件到手机存储。

### 反馈问题

遇到问题时，请按以下步骤操作：

1. **确认问题场景**：记录问题发生的具体条件（如：播放某首歌时、锁屏时、AOD 时等）
2. **保存日志**：按照「查看 LSPosed 日志」方法一保存日志
3. **复制日志**：在应用内日志查看器中点击「复制日志」
4. **选择反馈渠道**：
   - **GitHub Issues**：[https://github.com/leowalk0613/LyricFocus/issues](https://github.com/leowalk0613/LyricFocus/issues)
   - **酷安作者**：[https://www.coolapk.com/u/551303](https://www.coolapk.com/u/551303)
   - **邮箱**：`walkalone9990613@gmail.com`（关于页 → 联系邮箱）
5. **描述问题**：详细描述问题现象，并附上复制的日志内容

### 常见问题排查

**Q：LSPosed 已启用，但完全没有歌词**

- 确认作用域是否同时勾选 `com.android.systemui` 与 `com.miui.aod`
- Root 重启 SystemUI 或重启手机
- 检查通知访问是否已授权
- 在应用内日志查看器中过滤 `LyricFocus_Xposed`、`SystemUIHyperFocusHook` 是否有报错

**Q：锁屏有歌词，AOD 没有**

- 确认 `com.miui.aod` 在作用域内
- 系统设置中 AOD 已开启且支持焦点通知样式
- HyperOS 焦点 updatable 会话约 **9 秒**超时，AOD 依赖周期性续期；若仍异常可查看 `LyricService` 日志

**Q：有通知但没有歌词文本 / 只显示占位**

- 当前歌曲可能在网易云 / QQ API 未搜到，尝试切换歌词源
- 检查网络与 DNS；部分区域需稳定网络访问 `music.163.com` / `c.y.qq.com`

**Q：歌词有时不会自动刷新**

- 已修复：添加了 5 秒定时健康检查，自动检测并刷新歌词状态

**Q：Hook 或设置改了不生效**

- 使用主界面右上角 **重启系统界面**（需 Root）
- 或重启手机

**Q：重启系统界面后万象息屏显示异常怎么办？**

- 重启 SystemUI 后，若万象息屏（自定义）AOD 出现样式错乱、不刷新或布局异常，一般属于重启后的短暂不同步，无需反复开关或再次重启。

- **切到下一首歌即可恢复**：换歌会重新推送歌词与焦点通知，万象息屏显示通常会立即回到正常状态。

**Q：万象息屏专辑取色发暗、在黑底上看不清？**

- 万象息屏「专辑取色」会按息屏黑底单独算对比度，与锁屏 Monet/文字取色的字色无关。
- 若仍偏暗，可在样式设置 → 万象息屏 AOD 中改用「白色」或「推荐色」。

**Q：非小米 / 非 HyperOS 能否使用？**

- **不能**。本应用依赖 HyperOS 焦点通知（`miui.focus.*`）与 SystemUI Hook，其他 ROM 不支持。

**Q：装错渠道包会怎样？**

- OS3 包装到 HyperOS 4、或 OS4 包装到 HyperOS 3，焦点通知常会异常或退化为普通通知。请从 [最新 Release](https://github.com/leowalk0613/LyricFocus/releases/latest) 按文件名选 `OS3` / `OS4` 包重装。

---

## 已知限制

- 仅适用于小米 HyperOS 焦点通知，其他 ROM 不可用
- **OS3 / OS4 渠道包不可混用**（SystemUI 入口类与焦点权限 API 不同）
- 系统大版本升级可能导致 Hook 类名变化，需适配
- 焦点 updatable 会话有约 9s 系统超时，AOD 靠周期性 notify 续期
- 歌词准确度取决于平台 ID / API 搜索与 LRC 质量

---

## 致谢

感谢下列项目提供框架、依赖与实现参考。

### 焦点通知

- **[HyperCeiler](https://github.com/ReChronoRain/HyperCeiler)** — 焦点歌词、`MusicBaseHook` / `FocusNotifLyric` 思路；渠道 ID、插件 ClassLoader bypass 等见 `HyperFocusLyricStyle`、`SystemUIHyperFocusHook`、`SystemUIPluginHook`
- **[FocusNotifLyric](https://github.com/ghhccghk/FocusNotifLyric)**（[wuyou-123](https://github.com/wuyou-123)）— 焦点歌词上游原型，已并入 HyperCeiler
- **[HyperFocusApi](https://github.com/ghhccghk/HyperFocusApi)** — Gradle 依赖；Demo：[HyperFocusNotifDemo](https://github.com/ghhccghk/HyperFocusNotifDemo)

### 框架与库

- **[LSPosed](https://github.com/LSPosed/LSPosed)** · **[XposedBridge](https://github.com/rovo89/XposedBridge)** · [AndroidX](https://github.com/androidx/androidx) · [OkHttp](https://github.com/square/okhttp) · [Kotlin](https://github.com/JetBrains/kotlin)

### 同生态

- [Lyric-Getter](https://github.com/xiaowine/Lyric-Getter) / [Lyric-Getter-Api](https://github.com/xiaowine/Lyric-Getter-Api) — FocusNotifLyric 常配合的歌词方案；本仓库歌词走网易云/QQ Provider
- [SuperLyricApi](https://github.com/HChenX/SuperLyricApi) — SuperLyric 歌词源（LGPL-2.1）
- [Lyricon](https://github.com/proify/lyricon) — 词幕 Lyricon 歌词源（Apache 2.0）
- [LyricInfo](https://github.com/limczhh/LyricInfo) — 通知栏 LRC 注入（Xposed）
- [HookTool](https://github.com/HChenX/HookTool) · [Cemiuiler](https://github.com/ReChronoRain/Cemiuiler)

歌词 Web API 版权归网易云、QQ 音乐各自平台所有。

---

## 许可证

MIT License

## 📷 效果图

### 主设置界面

<img width="600" height="1646" alt="Screenshot_2026-07-02-14-32-29-559_com leowalk LyricFocus" src="https://github.com/user-attachments/assets/dbc57162-bc35-490a-9a7a-a58365c9c8ce" />

### 样式设置界面

<img width="1200" height="7601" alt="Screenshot_2026-07-02-14-32-42-862_com leowalk LyricFocus (1)" src="https://github.com/user-attachments/assets/55dc4479-85f2-46ee-b513-cc64903a645f" />

### 关于界面

<img width="360" height="998" alt="Screenshot_2026-07-02-14-33-12-698_com leowalk LyricFocus" src="https://github.com/user-attachments/assets/de47c03a-5537-47a2-8498-4c23013c0738" />

### 焦点通知歌词（桌面状态）

<img width="360" height="801" alt="Screenshot_2026-07-02-14-33-35-703_com netease cloudmusic" src="https://github.com/user-attachments/assets/90f64745-185b-42f4-8f70-a0f7742b9c8a" />

### 锁屏歌词（锁屏样式 AOD 息屏）

<img width="360" height="801" alt="Screenshot_2026-07-02-14-35-22-141_com miui gallery" src="https://github.com/user-attachments/assets/144c1c34-2589-4d60-80e4-b550a8681bd0" />

### 锁屏歌词（锁屏样式 AOD 息屏）

<img width="360" height="801" alt="Screenshot_2026-07-02-14-34-10-149_com miui gallery" src="https://github.com/user-attachments/assets/ebaf3dc6-bfb9-47ea-8b90-637d43300e08" />

---

> 关于页面或许藏着点什么。
