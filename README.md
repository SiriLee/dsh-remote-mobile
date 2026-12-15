# DSH Remote

[![Android CI](https://github.com/SiriLee/dsh-remote-mobile/actions/workflows/android.yml/badge.svg)](https://github.com/SiriLee/dsh-remote-mobile/actions/workflows/android.yml)

DeepSeek Harness（DSH）Web 的 Android 客户端。借助系统 WebView 全屏渲染 DSH，认证、会话与附件上传均由 DSH 完成；客户端只提供干净、专注的浏览外壳。

## 功能

- 输入 `IP[:端口]`、粘贴链接或扫描登录二维码；默认端口 `3080`，支持任意端口。
- 连接前读取 `manifest.webmanifest`，仅识别 DSH；支持登录二维码与 `?token=` 链接，Cookie 由系统 WebView 持久化。
- 多标签页、最近连接、可拖动悬浮菜单；附件支持拍照、相册与文件。
- 保持屏幕常亮、清除历史与清除登录；Material 3 浅色/深色主题，适配状态栏、手势导航与输入法。

## 快速开始

```bash
# 电脑端：监听手机可访问的地址
dsh web --host 192.168.1.108 --port 8080
```

1. 手机与电脑处于同一网络，在应用输入 `IP:端口` 或扫描登录二维码。
2. 扫码：在已登录的 DSH 中打开「设置 → Remote connection」生成二维码。
3. 粘贴链接：使用 `dsh web` 启动时打印的带 token 链接。
4. 在防火墙中放行端口；使用反向代理或 HTTPS 时，按 DSH 文档配置 `--public-url`、`--trusted-host`、`--tls-cert`/`--tls-key`。

Cookie 失效或设备被注销后，回首页重新扫码即可。

## 安全边界

- 标签页仅允许同源导航；外部 HTTP(S) 链接确认后交由系统浏览器打开，服务端跨域重定向会被拒绝。
- 不绕过 HTTPS 证书错误；仅在用户操作时使用相机，不申请存储权限。
- 关闭 Android 备份；历史只保存基础地址（不含 token）；清除登录会清除本机 Cookie 与 Web Storage。
- 为局域网 HTTP 支持而放行明文流量；不可信网络请使用 HTTPS。

## 构建

需要 JDK 17 与 Android SDK（`platforms;android-36`、`build-tools;36.0.0`、`platform-tools`）。

```bash
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

使用 Gradle Wrapper，无需单独安装 Gradle。单元测试覆盖地址解析、同源判断、DSH 识别与 QR 解码；`node tools/test-polyfills.mjs` 覆盖 WebView 兼容补丁。

## WebView 兼容性

客户端不内置浏览器内核，页面由系统 WebView（Chromium）渲染。DSH 客户端使用了一些较新的标准 Web API，例如 `Promise.withResolvers`（Chromium 119+）、`AbortSignal.any`（Chromium 116+）和 `URL.canParse`（Chromium 120+）。在较旧的系统 WebView 上（例如 Android 12 的华为 WebView 114），这些 API 缺失会使 DSH 的连接层在 WebSocket 接通后立刻失败并持续重连，而新版 Chrome 一切正常。

客户端在页面脚本执行前通过 AndroidX WebKit 注入 [dsh-compat.js](app/src/main/assets/dsh-compat.js)。补丁只安装浏览器缺少的 API，已有原生实现的内核完全不受影响。

已在 Android 12 / 华为 WebView 114 上通过 WebView DevTools 验证：注入后 `Promise.withResolvers`、`AbortSignal.any`、`URL.canParse` 可用，`/api/remote.mux` WebSocket 握手成功且连接保持，页面不再出现重连提示。

## 已知限制

- 页面运行在系统 WebView 上，需要支持 document-start script 的 WebView（Chromium 83+）才能注入兼容补丁；已在 Android 12 + 华为 WebView 114 真机验证主要功能。若设备上的系统 WebView 过旧，请先更新 Android System WebView。
- 不支持应用内下载与图片编辑。
- 标签页在配置变化/进程重建时按基础地址恢复；手动从最近任务划掉后重新打开会回到首页。
- 二维码扫描页的权限与界面已真机验证，解码逻辑由单元测试覆盖。

## 项目结构

```
app/src/main/java/dev/slev/dshremote/
├── MainActivity.kt / WebTab.kt    首页、标签页、WebView 生命周期
├── UrlTools.kt / DshProbe.kt      地址解析、DSH 识别
├── DshCompat.kt                   WebView 文档启动前兼容补丁注入
├── HistoryStore.kt / AppPrefs.kt  本地数据与偏好
├── ScanActivity.kt / QrDecoder.kt 扫码
├── SettingsActivity.kt            设置
└── *Sheet.kt / DraggableFab.kt / AttachmentPicker.kt 弹层、悬浮按钮与附件
```

## CI 与发布

`.github/workflows/android.yml`：

- push / PR / 手动触发：兼容补丁测试、单元测试、`lintDebug`、构建 debug APK，并上传 APK 与报告。
- 推送 `v*` 标签：测试通过后构建签名 release APK/AAB，并发布 GitHub Release。

签名 Secrets：`ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS`、`ANDROID_KEY_PASSWORD`。本地构建使用对应的 `DSH_REMOTE_KEYSTORE_PATH`、`DSH_REMOTE_KEYSTORE_PASSWORD`、`DSH_REMOTE_KEY_ALIAS`、`DSH_REMOTE_KEY_PASSWORD`；未配置签名时生成未签名包。

```bash
git tag v1.0.1
git push origin v1.0.1
```

## 调试

WSL 中可通过 adb 反向端口映射访问本地 DSH：

```bash
adb reverse tcp:3080 tcp:3080
```

然后在应用输入 `127.0.0.1:3080`。
