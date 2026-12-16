# DSH Remote

[![Android CI](https://github.com/SiriLee/dsh-remote-mobile/actions/workflows/android.yml/badge.svg)](https://github.com/SiriLee/dsh-remote-mobile/actions/workflows/android.yml)

DeepSeek Harness（DSH）Web 的 Android 客户端。内置 Chromium WebView 全屏渲染 DSH，客户端只提供浏览外壳。

## 主机侧准备

在电脑上启动监听局域网地址的 DSH Web：

```bash
# 端口可自定义；应用未填写端口时默认使用 3080
dsh web --host 192.168.1.108 --port 3080
```

1. 手机与电脑处于同一网络，在应用输入 `IP:端口`（省略端口时使用默认 `3080`）。
2. 扫描登录二维码：在已登录的 DSH 中打开「设置 → 远程连接」生成二维码。
3. 粘贴登录链接：使用 `dsh web` 启动时打印的带 token 链接。
4. 无法连接时，在电脑防火墙放行所用端口；使用反向代理或 HTTPS 时，按 DSH 文档配置 `--public-url`、`--trusted-host`、`--tls-cert`/`--tls-key`。

Cookie 失效或设备被注销后，回到应用首页重新连接或重新扫码即可。

## 使用

- 输入 `IP[:端口]`、粘贴登录链接或扫描 DSH 登录二维码；默认端口 `3080`，支持任意端口。
- 多标签页、最近连接、可拖动吸边悬浮球（闲置自动半隐藏）；附件支持拍照、相册与文件。
- 支持保持屏幕常亮、清除历史与清除登录；Material 3 浅色/深色主题。

## 安全边界

- 仅允许同源导航；外部 HTTP(S) 链接确认后交给系统浏览器；拒绝服务端跨域重定向。
- 不绕过 HTTPS 证书错误；关闭 Android 备份；历史只保存基础地址，不保存 token。
- 内置 WebView 引擎构建时校验 SHA-256，运行时复制后再校验；不可信网络请使用 HTTPS。

## 构建

需要 JDK 17、Android SDK（`platforms;android-36`、`build-tools;36.0.0`、`platform-tools`）及首次构建时的网络连接（下载并校验内置 WebView 引擎）。

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

调试：`adb reverse tcp:3080 tcp:3080` 后可在应用访问 `127.0.0.1:3080`；Debug 构建启用 WebView 内容调试。

## 发布

推送 `v*` 标签触发签名 APK/AAB 构建并发布 GitHub Release。所需 Secrets：`ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS`、`ANDROID_KEY_PASSWORD`；本地签名使用对应的 `DSH_REMOTE_KEYSTORE_*` 变量，未配置时生成未签名包。

## 限制

- 仅支持 Android 10（API 29）及以上；已验证设备为 Android 12 / HarmonyOS 4.2 的华为 P50。
- 内置 WebView 以单进程运行（WebViewUpgrade 0.1.0）；升级该库需重新验证华为设备兼容性。
- 不支持应用内下载与图片编辑；标签页按基础地址恢复。

## 许可证

[MIT](LICENSE)
