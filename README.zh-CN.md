# DSH Remote

[![Android CI](https://github.com/SiriLee/dsh-remote-mobile/actions/workflows/android.yml/badge.svg)](https://github.com/SiriLee/dsh-remote-mobile/actions/workflows/android.yml)
[![Latest release](https://img.shields.io/github/v/release/SiriLee/dsh-remote-mobile?label=release&color=18181B)](https://github.com/SiriLee/dsh-remote-mobile/releases)

[English](README.md) · **简体中文**

<p align="center">
  <img src="docs/screenshots/hero.png" alt="Android 上的 DSH Remote：首页与 DeepSeek Harness 会话" width="100%">
</p>

DeepSeek Harness 的 Android 全屏客户端。DSH Remote 用内置 Chromium WebView 打开 DSH Web：登录、会话和文件上传都在 DSH 内完成，客户端只提供连接、标签页以及浏览器所需的底层支持。

## 快速开始

从 [Releases](https://github.com/SiriLee/dsh-remote-mobile/releases) 安装最新的签名 APK。然后在电脑上启动 DSH Web，监听手机可以访问的地址：

```bash
dsh web --host 192.168.1.108 --port 3080
```

1. 手机与电脑接入同一网络，在应用里输入 `IP[:端口]`；省略端口时使用 `3080`。
2. 或扫描登录二维码：在已登录的 DSH 中打开 **设置 → 远程连接**。
3. 或粘贴 `dsh web` 启动时打印的带 token 链接。

Cookie 失效或设备被注销后，回到首页重新登录即可。手机无法连接时，先在电脑防火墙放行端口；使用反向代理或 HTTPS 时，按 DSH 文档配置 `--public-url`、`--trusted-host` 和 `--tls-cert` / `--tls-key`。

## 界面

- 可拖动、靠近屏幕边缘自动吸附的悬浮球，可用于首页、新标签页、标签页、刷新、关闭标签页和设置；闲置几秒后自动收到屏幕边缘。
- 多标签页、最近连接，附件支持拍照、相册和文件。
- 保持屏幕常亮、清除历史、清除登录，以及 Material 3 浅色/深色主题。
- 仅允许同源导航；外部 HTTP(S) 链接确认后交给系统浏览器打开。

| 首页 | 会话 | 设置 |
|:---:|:---:|:---:|
| [<img src="docs/screenshots/home.png" width="240" alt="首页">](docs/screenshots/home.png) | [<img src="docs/screenshots/session.png" width="240" alt="DeepSeek Harness 会话">](docs/screenshots/session.png) | [<img src="docs/screenshots/settings.png" width="240" alt="设置">](docs/screenshots/settings.png) |

## 内置 WebView

应用内置 Google WebView `146.0.7680.164`（Chromium 146，arm32 + arm64），通过 [WebViewUpgrade](https://github.com/JonaNorman/WebViewUpgrade) 0.1.0 在应用进程内加载，不改动系统 WebView，也不会在失败时回退到系统 WebView。

构建时会从 [WebViewPackage](https://github.com/JonaNorman/WebViewPackage) 下载引擎 APK，与固定的 SHA-256 比对后再打包；运行时复制到应用私有目录时还会再校验一次。WebViewUpgrade 0.1.0 以单进程模式运行 WebView，这是 HarmonyOS 4.2 上正常渲染的前提；新版本会启用多进程模式并破坏该设备的兼容性，升级前需要重新验证。内置引擎让安装包偏大：发布包约 115 MB，调试包约 135 MB。

## 构建

需要 JDK 17、Android SDK 包 `platforms;android-36`、`build-tools;36.0.0`、`platform-tools`，首次构建还需要联网下载 WebView 引擎。

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

调试构建已开启 WebView 内容调试。要访问开发机上的 DSH，先转发端口，再在应用里打开 `127.0.0.1:3080`：

```bash
adb reverse tcp:3080 tcp:3080
```

## 安全边界

- 导航限制在已配置的同源地址内。外部 HTTP(S) 链接经确认后交给系统浏览器，服务端跨域重定向会被拒绝。
- 不绕过 HTTPS 证书错误。
- 关闭 Android 备份；最近连接只保存基础地址，不保存 token。
- 仅在拍摄附件时申请相机权限，不需要存储权限。
- 为支持局域网 HTTP 访问而放行明文流量；不可信网络请使用 HTTPS。

## 已知限制

- 支持 Android 10（API 29）及以上；已在 HarmonyOS 4.2 的华为 Pura 70（ADY-AL00）上验证。
- WebView 以单进程运行（见上文），内存占用高于系统 WebView。
- 不支持应用内下载与图片编辑。
- 标签页只按基础地址恢复，不保留滚动位置和页面状态。

## 发布

推送 `v*` 标签会触发 Android CI，构建并签名 APK 和 AAB，然后发布 GitHub Release。工作流需要 `ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS`、`ANDROID_KEY_PASSWORD` 四个 Secrets。本地发布构建读取 `DSH_REMOTE_KEYSTORE_PATH`、`DSH_REMOTE_KEYSTORE_PASSWORD`、`DSH_REMOTE_KEY_ALIAS`、`DSH_REMOTE_KEY_PASSWORD`；未配置时生成未签名包。

## 许可证

MIT，见 [LICENSE](LICENSE)。
