# iOS 27 状态栏

为 ColorOS 设计的 LSPosed 模块。用圆角信号格、扇形 Wi-Fi 和横向电池搭配出简洁的状态栏，还可以单独调整网络制式、流量箭头、VPN 和充电图标。

[下载最新 APK](https://github.com/AieXile/iOS-Signal/releases/latest) · [全部版本](https://github.com/AieXile/iOS-Signal/releases)

## 显示效果

| 功能 | 显示方式 |
| --- | --- |
| 信号与 Wi-Fi | 使用内置的单卡、双卡信号和 Wi-Fi 图标。可隐藏信号格旁的 4G、5G 小字及漫游 R，也可单独隐藏流量箭头。 |
| 大号网络制式 | 仅使用移动数据时，在信号格右侧显示 4G、4G+、5G、5G+ 或 5GA。流体云需要空间时自动收起。 |
| VPN 角标 | 把钥匙合并到 Wi-Fi 图标右下角。开启后，未连接 Wi-Fi 时不显示 VPN 标记。 |
| 充电闪电 | 横向电池内显示百分比时，可将闪电放在数字右侧，也可以保留在电池外。 |

轻触首页预览卡片，可轮换查看八种网络场景。预览会随开关变化，方便对照不同组合。

## 安装与使用

适用于 Android 13 及以上、使用 ColorOS 17 系统界面的 OPPO 和一加等设备。需要支持 libxposed API 102 的 LSPosed 框架。不同机型和系统版本可用的功能可能有所不同。

1. 安装 APK，在 LSPosed 中启用「iOS 27 状态栏」，作用域只勾选「系统界面」。
2. 重启系统界面，打开应用确认连接状态。应用右上角的重启按钮需要 Root 授权。
3. 按喜好调整开关。切换「iOS 27 内置图标」后需要重启系统界面。使用内置闪电时，请在系统设置中选择横向电池，并将百分比设为电池内显示。

## 更新与诊断

打开应用时会自动检查 GitHub 上的最新正式版。检查成功后，6 小时内不会再次自动检查。随时可以在「关于项目」中点「检测更新」。发现新版本后，按提示下载 APK，覆盖安装并重启系统界面。

如果图标显示异常，进入「关于项目」→「收集适配信息」→「立即收集」，查看框架连接、作用域和功能匹配情况。诊断报告仅保存在本机，不会自动上传。

## 本地开发

用 Android Studio 打开项目，或在已配置 JDK 17（或更新版本）、Android SDK 37.0 和 Build Tools 37.0.0 的终端中运行以下命令。

```powershell
.\gradlew.bat :app:assembleDebug :app:check
```

macOS 和 Linux 使用 `./gradlew :app:assembleDebug :app:check`。调试 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`，正式构建使用 `:app:assembleRelease`，生成的 APK 可用发布密钥签名。

资源校验可选用 `-PsystemUiApk=<路径>` 检查 ColorOS SystemUI 中的资源名，或用 `-PstyleReferenceApk=<路径>` 对比原版覆盖层 APK。
