# PUI 信号助手 2.5

适配 PLZ110 的 ColorOS 17（Android API 37），仅作用于系统界面 com.android.systemui。其他机型或 API 版本不会加载挂钩。

- 隐藏双卡信号左上角的 4G / 5G 文字。
- 可将 VPN 钥匙合并到 Wi-Fi 右下角，颜色跟随状态栏。开启合并后，无 Wi-Fi 时不显示 VPN 标记，即使 VPN 仍连接。
- 分开监听 Wi-Fi 与 VPN。轻触预览卡片可模拟连接和断开，不改变网络状态。

## 安装

从 [v2.5 发布页](https://github.com/AieXile/PUI-Signal/releases/tag/v2.5) 下载 APK，在支持 libxposed API 102 的 LSPosed 中启用，仅勾选系统界面，重新加载 SystemUI。打开助手即可调整开关。预览中的信号造型参考配套主题，APK 不含 KSU 主题。

## 构建

Windows 下使用 PowerShell 7.4+、JDK 21、Android SDK Platform 37.0 和 Build Tools 37.0.0。SDK 默认位于 %LOCALAPPDATA%/Android/Sdk。运行 ./build.ps1，脚本优先读取本机 Gradle 缓存，缺少时从 Maven Central 下载 libxposed api、service、interface 102.0.0。

默认生成未签名的 aligned.apk。将环境变量 PUI_KEYSTORE 指向自己的密钥库再构建，按提示输入密码，生成 build/PUI-Signal-2.5.apk。覆盖安装需要相同签名。

发布 APK 的 SHA-256 为 7468c400163e2f00424231264e16f542b72aebc1933915d3bbf9595fbe5611fc。

发布页保留了经过实机验证的签名 APK。该包包含旧构建遗留的未使用类 Main$1。仓库脚本每次在独立目录编译，重新构建的 DEX 会少这个类。
