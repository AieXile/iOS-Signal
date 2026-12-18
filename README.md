# iOS 信号助手 3.5 测试版

针对一加、OPPO 等采用相近 ColorOS 状态栏组件的设备，仅作用于系统界面 `com.android.systemui`。要求 Android 13 及以上、支持 libxposed API 102 的框架。2.9 根据运行时接口逐项适配，取消机型和 Android API 37 白名单。已在 PLZ110、ColorOS 17 上实测。其他设备的效果取决于 ROM、组件版本和当前布局。

[历史版本 v2.9](https://github.com/AieXile/iOS-Signal/releases/tag/v2.9) · [历史版本 v2.8](https://github.com/AieXile/iOS-Signal/releases/tag/v2.8) · [历史版本 v2.7](https://github.com/AieXile/iOS-Signal/releases/tag/v2.7) · [历史版本 v2.6](https://github.com/AieXile/iOS-Signal/releases/tag/v2.6) · [历史版本 v2.5](https://github.com/AieXile/iOS-Signal/releases/tag/v2.5)

## 安装

从 2.8 起，应用包名为 `cn.aiexile.iossignal`。从 2.7 或更早版本迁移时，Android 会把新版作为独立应用安装。请记下原有开关，在 LSPosed 停用旧版，只给新版勾选「系统界面」，再重启一次系统界面。确认新版生效后可卸载旧版。设置、诊断记录与 Root 授权不会自动迁移。

在支持 libxposed API 102 的 LSPosed 中启用，仅勾选系统界面。安装或升级助手后重新加载 SystemUI。打开助手即可调整开关，轻触预览卡片可轮换八种模拟场景。

3.5 继续使用独立 KSU 模块「iOS 27 状态栏」1.0.2 提供的信号、Wi-Fi、电池和闪电图形。已安装该模块的用户只需更新助手并重新加载系统界面。助手从 SystemUI 读取当前充电图标，控制内外置、数字位置和间距。未启用对应资源覆盖时，闪电外形随系统当前资源变化。PLZ110 临时 Root 环境中更新 KSU 模块后，使用 KernelSU 软重启加载，整机重启会丢失临时 Root。

右上角的重启按钮仅对 SystemUI 请求 Root 操作，需确认后执行。未获 Root 权限时会提示。应用内重启后有两分钟冷却时间。连续重启可能触发 LSPosed 安全模式，若多个模块一起失效，请先检查框架状态，避免反复重启。

## 适配诊断

签名一致的 2.8 至 3.4 可直接覆盖升级。首次加载后，主页会显示五个开关的接口匹配数量。收到当前版本反馈后，未匹配的开关会置灰，保留原有偏好。关闭自动检查后，可在收集页手动检查。接口匹配只说明找到了兼容方法，实际绘制还需要相应网络和视图出现。流体云避让的接口状态单独列在诊断报告中。

| 功能 | 运行时检查 |
| --- | --- |
| 充电图标 | 检查 `StatBatteryMeterView`、充电状态、横向电量绘制方法和外置闪电绑定方法。仅在横向电池内显示百分比时接管闪电。 |
| 隐藏小字 | 双卡 Compose 方法名、模型、颜色参数和重绘标记的位置。允许编译器生成的后缀变化 |
| 大号制式 | 读取制式模型，检查双卡图标的可见性接口和 `compose_view` 布局。缺少 Wi-Fi 类时仍可独立工作 |
| 隐藏箭头 | 单独检查收发图标资源方法是否为返回 int 的无参实例方法 |
| VPN 合并 | 检查 Wi-Fi 视图、VPN 图标接口和 `wifi_signal` 子视图。确认 Wi-Fi 布局之前保留系统图标 |

部分 Oplus 类在两个已知的 SystemUI 命名空间中查找。若厂商改了类名、签名或绘制方式，可能只匹配部分功能，甚至全部跳过。请在问题出现时收集报告，查看具体跳过原因、布局和绘制记录。

从「关于项目」底部进入收集页。检测更新暂时只提供入口。打开助手时默认自动检查，发现异常会在本地保存报告，可关闭自动检查。手动收集可更新报告并获取当前绘制信息。实时检查通过时不会自动覆盖历史报告。

- TXT 记录系统和框架版本、作用域、开关、接口探测结果、网络状态和可用的布局信息。若系统界面未加载模块，仍可尝试扫描系统界面 APK 的资源及 DEX 签名。系统权限、混淆和分包可能限制扫描结果。
- 需要进一步分析时，可另行确认导出 ZIP，包含报告和可读取的 SystemUI APK 及其分包。请先确认有权分享相关文件。助手不会自动上传，不需要联网权限。

## 显示设置

| 开关 | 开启后的效果 |
| --- | --- |
| 充电图标内置 | 默认关闭。开启后电量数字左移，闪电显示在电池内。关闭后恢复系统外置图标。切换即时生效。 |
| 隐藏左上角小字 | 隐藏双卡信号左上角的系统网络制式 |
| 纯流量时显示大号制式 | 使用移动数据且未连接 Wi-Fi 时，在信号右侧显示 4G、4G+、5G、5G+ 或 5GA，大字出现时自动收起小字 |
| 隐藏流量上下箭头 | 隐藏移动信号的收发指示，保留信号格 |
| VPN 合并到 Wi-Fi | 连接 VPN 后在 Wi-Fi 右下角显示同色钥匙，隐藏独立 VPN 图标 |

开启合并后，未连接 Wi-Fi 时即使 VPN 仍在运行也不显示钥匙。钥匙反映 Android 的 VPN 连接状态，无法判断代理服务器是否可用。单纯的 HTTP 或 SOCKS 代理可能没有系统 VPN 标记。

## 实现与验证

- 3.1 搭配 KSU 状态栏 1.0.2 在 PLZ110 的 ColorOS 17 上验证了 USB 普通充电、内外置切换和深浅背景显示。外置占位为 39 px，内置时收回。仅在内置绘制成功后隐藏外置图标。反向充电仍由系统显示。快充、无线充电、拔线和满电状态尚未实测。

- 读取 SystemUI 的 SecurityControllerImpl.isVpnEnabled()。控制器尚未就绪或查询失败时使用 VPN 网络状态。网络回调在独立线程处理，切网和亮屏后复核，亮屏期间每 12 秒重新检查。断开时移除钥匙绘制层。
- 复用系统双卡组件的网络制式模型和收发指示资源。按系统模型区分增强制式，例如 NR5GPlus 对应 5G+，FiveGA 对应 5GA，FourGPlus 对应 4G+。未知类型不显示大字。IMS、彩信等没有互联网能力的蜂窝连接不会触发大字。
- 3.2 根据同一行可见的 Wi-Fi 图像位置和信号组件边界，在绘制前双向调整间距。图标仍显示时，即使网络回调切到蜂窝也继续修正。目标布局间距 4 dp，图形自身另有透明边缘。超过 4 dp 的偏差不强行纠正，以免误跨其他图标。
- 纯流量时按 ColorOS 流体云的遮挡区域和目标位置判断是否收起大号制式。收起时释放 23 或 30 dp，空间恢复时按完整宽度加 1 dp 余量判断。信号格的最终可见性仍由系统决定。找不到兼容接口时保留原布局。
- 3.2 在 PLZ110 上经过两轮代理开关测试，802 帧内信号和 Wi-Fi 的间距保持在 18 至 19 px。普通流体云已测试，高铁和航班等超长场景尚未实测。
- 3.5 保留系统 Wi-Fi 图标及入场动画。大号制式单独占用双卡信号组件的末端空间，按 Wi-Fi 宽度加间距排版。增强制式较长时按可用宽度收窄。切网时移除旧图标副本和逐帧改宽，文字就绪后淡入。系统正在切换网络时会短暂保留空位，移动数据未就绪前不画 5G。流体云需要空间时，文字及其占位一并释放。
- 3.5 在 PLZ110 实测 Wi-Fi → 5G+ → Wi-Fi。右侧 Wi-Fi 稳定宽度 81 px，附加间距 5 px，切换后 5G+ 独立预留 86 px。此次录屏的 920 帧均检测到 4 根信号柱，左边缘落在 3 个相邻像素上。新版流体云仅复测了避让计算，超长场景没有实机样本。
- PLZ110 实测覆盖 5G、Wi-Fi、两网同时在线、VPN 开关、流量箭头和大字开关。2.7 已验证 NR5GPlus 模型识别及真实诊断回传。4G、4G+、5GA 做了类型映射测试，尚未在对应网络实测。系统升级可能改变相关类名或布局。

## 构建

Windows 下使用 PowerShell 7.4+、JDK 21、Android SDK Platform 37.0 和 Build Tools 37.0.0。SDK 默认位于 `%LOCALAPPDATA%/Android/Sdk`。执行 `./build.ps1`，脚本优先读取本机 Gradle 缓存，缺少时从 Maven Central 下载 libxposed api、service、interface 102.0.0。

默认生成未签名的 `aligned.apk`。将环境变量 `IOS_SIGNAL_KEYSTORE` 指向自己的密钥库，按提示输入密码，或通过 `IOS_SIGNAL_PASSWORD_FILE` 指向仓库外的密码文件。签名包输出到 `build/iOS-Signal-3.5.apk`。覆盖安装需要相同包名和签名。

3.5 测试 APK 的 SHA-256 为 `3c1a61a71cb056cb4c8aed394e83e5d1aa76f1c31e6d0930c90a1f1f83918445`。

## 参考

增强制式参照 [Apple 的状态栏图示](https://support.apple.com/zh-cn/108383) 绘制小号后缀，4G+ 沿用 5G+ 的加号比例。

VPN 状态判断参考 [AOSP SecurityControllerImpl](https://github.com/aosp-mirror/platform_frameworks_base/blob/master/packages/SystemUI/src/com/android/systemui/statusbar/policy/SecurityControllerImpl.java) 和 [Android 网络回调说明](https://developer.android.com/reference/android/net/ConnectivityManager.NetworkCallback.html)。大字和箭头功能参考 [OShin 发布记录](https://github.com/Xposed-Modules-Repo/com.suqi8.oshin/releases)，图标占位参考 [C17 的网络图标布局](https://github.com/SANWU5/c17-statusbar/blob/02e65c911ed042242a28dba6afcab20b1bf233b9/app/src/main/java/dev/puitheme/NetworkSharedSlotLayout.java)。
