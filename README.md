# iOS 信号助手 2.9

针对一加、OPPO 等采用相近 ColorOS 状态栏组件的设备，仅作用于系统界面 `com.android.systemui`。要求 Android 13 及以上、支持 libxposed API 102 的框架。2.9 根据运行时接口逐项适配，取消机型和 Android API 37 白名单。已在 PLZ110、ColorOS 17 上实测。其他设备的效果取决于 ROM、组件版本和当前布局。

[下载 v2.9 APK](https://github.com/AieXile/iOS-Signal/releases/tag/v2.9) · [历史版本 v2.8](https://github.com/AieXile/iOS-Signal/releases/tag/v2.8) · [历史版本 v2.7](https://github.com/AieXile/iOS-Signal/releases/tag/v2.7) · [历史版本 v2.6](https://github.com/AieXile/iOS-Signal/releases/tag/v2.6) · [历史版本 v2.5](https://github.com/AieXile/iOS-Signal/releases/tag/v2.5)

## 安装

从 2.8 起，应用包名为 `cn.aiexile.iossignal`。从 2.7 或更早版本迁移时，Android 会把新版作为独立应用安装。请记下原有开关，在 LSPosed 停用旧版，只给新版勾选「系统界面」，再重启一次系统界面。确认新版生效后可卸载旧版。设置、诊断记录与 Root 授权不会自动迁移。

在支持 libxposed API 102 的 LSPosed 中启用，仅勾选系统界面。安装或升级后重新加载 SystemUI。打开助手即可调整开关，轻触预览卡片可轮换八种模拟场景。APK 不含 KSU 主题，信号和电池外观由当前主题决定。

右上角的重启按钮仅对 SystemUI 请求 Root 操作，需确认后执行。未获 Root 权限时会提示。应用内重启后有两分钟冷却时间。连续重启可能触发 LSPosed 安全模式，若多个模块一起失效，请先检查框架状态，避免反复重启。

## 适配诊断

2.8 可直接覆盖升级。首次加载后，主页会显示四个开关的接口匹配数量。收到当前版本反馈后，未匹配的开关会置灰，保留原有偏好。关闭自动检查后，可在收集页手动检查。接口匹配只说明找到了兼容方法，实际绘制还需要相应网络和视图出现。

| 功能 | 运行时检查 |
| --- | --- |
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
| 隐藏左上角小字 | 隐藏双卡信号左上角的系统网络制式 |
| 纯流量时显示大号制式 | 使用移动数据且未连接 Wi-Fi 时，在信号右侧显示 4G、4G+、5G、5G+ 或 5GA，大字出现时自动收起小字 |
| 隐藏流量上下箭头 | 隐藏移动信号的收发指示，保留信号格 |
| VPN 合并到 Wi-Fi | 连接 VPN 后在 Wi-Fi 右下角显示同色钥匙，隐藏独立 VPN 图标 |

开启合并后，未连接 Wi-Fi 时即使 VPN 仍在运行也不显示钥匙。钥匙反映 Android 的 VPN 连接状态，无法判断代理服务器是否可用。单纯的 HTTP 或 SOCKS 代理可能没有系统 VPN 标记。

## 实现与验证

- 读取 SystemUI 的 SecurityControllerImpl.isVpnEnabled()。控制器尚未就绪或查询失败时使用 VPN 网络状态。网络回调在独立线程处理，切网和亮屏后复核，亮屏期间每 12 秒重新检查。断开时移除钥匙绘制层。
- 复用系统双卡组件的网络制式模型和收发指示资源。按系统模型区分增强制式，例如 NR5GPlus 对应 5G+，FiveGA 对应 5GA，FourGPlus 对应 4G+。未知类型不显示大字。IMS、彩信等没有互联网能力的蜂窝连接不会触发大字。
- 给双卡组件预留横向空间，在 Wi-Fi 和信号图标分别做动画时按实际位置调整间距。修正量上限为 3.5 dp。
- PLZ110 实测覆盖 5G、Wi-Fi、两网同时在线、VPN 开关、流量箭头和大字开关。2.7 已验证 NR5GPlus 模型识别及真实诊断回传。4G、4G+、5GA 做了类型映射测试，尚未在对应网络实测。系统升级可能改变相关类名或布局。

## 构建

Windows 下使用 PowerShell 7.4+、JDK 21、Android SDK Platform 37.0 和 Build Tools 37.0.0。SDK 默认位于 `%LOCALAPPDATA%/Android/Sdk`。执行 `./build.ps1`，脚本优先读取本机 Gradle 缓存，缺少时从 Maven Central 下载 libxposed api、service、interface 102.0.0。

默认生成未签名的 `aligned.apk`。将环境变量 `IOS_SIGNAL_KEYSTORE` 指向自己的密钥库，按提示输入密码，或通过 `IOS_SIGNAL_PASSWORD_FILE` 指向仓库外的密码文件。签名包输出到 `build/iOS-Signal-2.9.apk`。覆盖安装需要相同包名和签名。

发布 APK 的 SHA-256 为 `cca77d0c247c08d371ac0cf8e27d82d3313e30a08e07ce6e110a96b82cef334d`。

## 参考

增强制式参照 [Apple 的状态栏图示](https://support.apple.com/zh-cn/108383) 绘制小号后缀，4G+ 沿用 5G+ 的加号比例。

VPN 状态判断参考 [AOSP SecurityControllerImpl](https://github.com/aosp-mirror/platform_frameworks_base/blob/master/packages/SystemUI/src/com/android/systemui/statusbar/policy/SecurityControllerImpl.java) 和 [Android 网络回调说明](https://developer.android.com/reference/android/net/ConnectivityManager.NetworkCallback.html)。大字和箭头功能参考 [OShin 发布记录](https://github.com/Xposed-Modules-Repo/com.suqi8.oshin/releases)，图标占位参考 [C17 的网络图标布局](https://github.com/SANWU5/c17-statusbar/blob/02e65c911ed042242a28dba6afcab20b1bf233b9/app/src/main/java/dev/puitheme/NetworkSharedSlotLayout.java)。
