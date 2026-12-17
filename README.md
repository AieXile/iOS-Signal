# PUI 信号助手 2.6

适配 PLZ110 的 ColorOS 17（Android API 37），仅作用于系统界面 `com.android.systemui`。其他机型或 API 版本不会加载挂钩。

[下载 v2.6 APK](https://github.com/AieXile/PUI-Signal/releases/tag/v2.6) · [历史版本 v2.5](https://github.com/AieXile/PUI-Signal/releases/tag/v2.5)

## 安装

在支持 libxposed API 102 的 LSPosed 中启用，仅勾选系统界面。安装或升级后重新加载 SystemUI。打开助手即可调整开关，轻触预览卡片可轮换五种模拟场景。APK 不含 KSU 主题，信号和电池外观由当前主题决定。

## 显示设置

| 开关 | 开启后的效果 |
| --- | --- |
| 隐藏左上角小字 | 隐藏双卡信号左上角的系统网络制式 |
| 纯流量时显示大号制式 | 使用移动数据且未连接 Wi-Fi 时，在信号右侧显示 4G 或 5G，大字出现时自动收起小字 |
| 隐藏流量上下箭头 | 隐藏移动信号的收发指示，保留信号格 |
| VPN 合并到 Wi-Fi | 连接 VPN 后在 Wi-Fi 右下角显示同色钥匙，隐藏独立 VPN 图标 |

开启合并后，未连接 Wi-Fi 时即使 VPN 仍在运行也不显示钥匙。钥匙反映 Android 的 VPN 连接状态，无法判断代理服务器是否可用。单纯的 HTTP 或 SOCKS 代理可能没有系统 VPN 标记。

## 实现与验证

- 读取 SystemUI 的 SecurityControllerImpl.isVpnEnabled()。控制器尚未就绪或查询失败时使用 VPN 网络状态。网络回调在独立线程处理，切网和亮屏后复核，亮屏期间每 12 秒重新检查。断开时移除钥匙绘制层。
- 复用系统双卡组件的网络制式模型和收发指示资源。将 NR、5G 等归为 5G，将 LTE、4G 等归为 4G。未知类型不显示大字。IMS、彩信等没有互联网能力的蜂窝连接不会触发大字。
- 给双卡组件预留横向空间，在 Wi-Fi 和信号图标分别做动画时按实际位置调整间距。修正量上限为 3.5 dp。
- PLZ110 实测覆盖 5G、Wi-Fi、两网同时在线、VPN 开关、流量箭头和大字开关。4G 已做类型映射，尚未在真实 4G 网络验证。系统升级可能改变相关类名或布局。

## 构建

Windows 下使用 PowerShell 7.4+、JDK 21、Android SDK Platform 37.0 和 Build Tools 37.0.0。SDK 默认位于 `%LOCALAPPDATA%/Android/Sdk`。执行 `./build.ps1`，脚本优先读取本机 Gradle 缓存，缺少时从 Maven Central 下载 libxposed api、service、interface 102.0.0。

默认生成未签名的 `aligned.apk`。将环境变量 `PUI_KEYSTORE` 指向自己的密钥库，按提示输入密码，或通过 `PUI_PASSWORD_FILE` 指向仓库外的密码文件。签名包输出到 `build/PUI-Signal-2.6.apk`。覆盖安装需要相同签名。

发布 APK 的 SHA-256 为 `ec75ed8714efc5ca78b69b70501a030bb1f89607d908c3e98e78d96c275b70bf`。

## 参考

VPN 状态判断参考 [AOSP SecurityControllerImpl](https://github.com/aosp-mirror/platform_frameworks_base/blob/master/packages/SystemUI/src/com/android/systemui/statusbar/policy/SecurityControllerImpl.java) 和 [Android 网络回调说明](https://developer.android.com/reference/android/net/ConnectivityManager.NetworkCallback.html)。大字和箭头功能参考 [OShin 发布记录](https://github.com/Xposed-Modules-Repo/com.suqi8.oshin/releases)，图标占位参考 [C17 的网络图标布局](https://github.com/SANWU5/c17-statusbar/blob/02e65c911ed042242a28dba6afcab20b1bf233b9/app/src/main/java/dev/puitheme/NetworkSharedSlotLayout.java)。
