# V1.9.4

> **OS3 / OS4 共用同一 GitHub Release**（tag `v1.9.4`），附件含两个 APK。  
> `versionName` 仍区分渠道：`1.9.4(OS4)` / `1.9.4(OS3)`，请按系统安装对应包，勿交叉安装。

## 下载

| 渠道 | 适用系统 | APK |
|------|----------|-----|
| **OS4** | HyperOS 4 / Android 17 | `LyricFocus.v1.9.4(OS4).apk`（versionName `1.9.4(OS4)`） |
| **OS3** | HyperOS 3.x | `LyricFocus.v1.9.4(OS3).apk`（versionName `1.9.4(OS3)`） |

## 新增（两渠道）
- **词幕 Lyricon · 清除歌词缓存**：新歌曾无歌词时 LyricProvider 可能把空结果落盘，之后播放器已有歌词也不再更新。可在「歌词源 → 词幕 Lyricon」一键清除各音乐 App 的磁盘缓存：
  - 网易云 / 荣耀云音乐：`Android/data/…/files/LyriconDownload`
  - QQ 音乐 / HD / 波点：应用私有 `files/lyricon`
  - Spotify：应用私有 `cache/lyricon`
  - 清除其他应用私有目录通常需要 Root；清除后重新播放即可重新拉取

## 版本号
- OS4：`1.9.4(OS4)`（versionCode 36）
- OS3：`1.9.4(OS3)`（versionCode 38）
