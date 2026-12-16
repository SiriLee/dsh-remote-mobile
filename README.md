# DSH Remote

[![Android CI](https://github.com/SiriLee/dsh-remote-mobile/actions/workflows/android.yml/badge.svg)](https://github.com/SiriLee/dsh-remote-mobile/actions/workflows/android.yml)

DeepSeek Harness（DSH）Web 的 Android 客户端。客户端内置现代 Chromium WebView 引擎并全屏渲染 DSH，认证、会话与附件上传均由 DSH 完成；客户端只提供干净、专注的浏览外壳。

## 功能

- 输入 `IP[:端口]`、粘贴链接或扫描登录二维码；默认端口 `3080`，支持任意端口。
- 连接前读取 `manifest.webmanifest`，仅识别 DSH；支持登录二维码与 `?token=` 链接，Cookie 由应用内 WebView 持久化。
- 多标签页、最近连接、可拖动悬浮菜单；附件支持拍照、相册与文件。
- 保持屏幕常亮、清除历史与清除登录；Material 3 浅色/深色主题，适配状态栏、手势导航与输入法。
- 内置 Google WebView 引擎，不依赖设备自带的旧系统 WebView。

## 快速开始

```bash
# 电脑端：监听手机可访问的地址
dsh web --host 192.168.1.108 --port 8080
```

1. 手机与电脑处于同一网络，在应用输入 `IP:端口` 或扫描登录二维码。
2. 扫码：在已登录的 DSH 中打开「设置 → 远程连接」生成二维码。
3. 粘贴链接：使用 `dsh web` 启动时打印的带 token 链接。
4. 在防火墙中放行端口；使用反向代理或 HTTPS 时，按 DSH 文档配置 `--public-url`、`--trusted-host`、`--tls-cert`/`--tls-key`。

Cookie 失效或设备被注销后，回首页重新扫码即可。

## 内置 WebView 引擎

客户端内置 Google WebView `146.0.7680.164`（Chromium 146，minSdk 29，arm32+64），通过 [WebViewUpgrade](https://github.com/JonaNorman/WebViewUpgrade) 在应用进程内加载；不修改系统 WebView、不需要 root，也不依赖系统 WebView 的版本。

- 引擎 APK 在构建时从 [WebViewPackage](https://github.com/JonaNorman/WebViewPackage) 的 `google` release 下载并校验 SHA-256，不提交到 Git；运行时复制到应用私有目录后再次校验。
- `Application` 在启动时安装 WebViewUpgrade provider。引擎就绪前不会创建 WebView，也不会调用 `CookieManager`/`WebStorage`；若准备失败，首页禁用连接入口并显示重试，不会静默回退到系统 WebView。
- 首次启动会复制引擎并解压其 native 库，后续进程启动复用已有文件；发布 APK 约 115 MB，debug APK 约 135 MB。
- 固定使用 WebViewUpgrade 0.1.0：该版本以单进程模式运行 WebView，这是 HarmonyOS 4.2 上正常渲染的前提；升级到默认多进程的新版本会破坏华为设备的兼容性。代价是 WebView 渲染在应用进程内，内存占用高于系统 WebView。
- 已在 Android 12 / HarmonyOS 4.2 的华为 P50（ADY-AL00）实测：UA 为 `Chrome/146.0.7680.164`，CSS Anchor Positioning 与 `Promise.withResolvers`、`AbortSignal.any`、`URL.canParse`、`Promise.try` 均为原生可用；DSH 的账号菜单、会话统计、Token 用量、上下文与本轮用量弹层均正常锚定；连接、登录、标签页、设置、清除登录、文件选择器以及进程重建后的标签恢复均正常。

## 安全边界

- 标签页仅允许同源导航；外部 HTTP(S) 链接确认后交由系统浏览器打开，服务端跨域重定向会被拒绝。
- 不绕过 HTTPS 证书错误；仅在用户操作时使用相机，不申请存储权限。
- 内置引擎在构建时校验 SHA-256，运行时复制后再次校验；WebViewUpgrade 只改变本应用的 WebView provider，不替换系统 WebView。
- 关闭 Android 备份；历史只保存基础地址（不含 token）；清除登录会清除本机 Cookie 与 Web Storage。
- 为局域网 HTTP 支持而放行明文流量；不可信网络请使用 HTTPS。

## 构建

需要 JDK 17、Android SDK（`platforms;android-36`、`build-tools;36.0.0`、`platform-tools`）以及首次构建时的网络连接（用于下载并校验 WebView 引擎 APK）。设备需为 Android 10（API 29）及以上。

```bash
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

使用 Gradle Wrapper，无需单独安装 Gradle。单元测试覆盖地址解析、同源判断与 DSH 识别。引擎下载任务为 `fetchWebViewEngine`，也可单独执行检查/预取：

```bash
./gradlew fetchWebViewEngine
```

## 已知限制

- 当前仅在 Android 12 / HarmonyOS 4.2 的华为 P50 上完整验证；其他系统版本与厂商设备尚未验证。
- 应用内 WebView 为单进程模式，内存占用高于系统 WebView。
- 不支持应用内下载与图片编辑。
- 标签页在配置变化/进程重建时按基础地址恢复；手动从最近任务划掉后重新打开会回到首页。
- 扫码复用 `zxing-android-embedded` 的相机页，客户端只校验扫描结果是否为 HTTP(S) 链接。
- DSH 页面自身的窄屏布局问题由 DSH/插件决定，不属于客户端修复范围。

## 项目结构

```
app/src/main/java/dev/slev/dshremote/
├── MainActivity.kt / WebTab.kt    首页、标签页、WebView 生命周期
├── DshApp.kt / DshEngine.kt       内置 WebView 引擎启动、就绪门槛与生命周期
├── UrlTools.kt / DshProbe.kt      地址解析、DSH 识别
├── HistoryStore.kt / AppPrefs.kt  本地数据与偏好
├── SettingsActivity.kt            设置
└── *Sheet.kt / DraggableFab.kt / AttachmentPicker.kt 弹层、悬浮按钮与附件
```

## CI 与发布

`.github/workflows/android.yml`：

- push / PR / 手动触发：单元测试、`lintDebug`、构建 debug APK，并上传 APK 与报告。
- 推送 `v*` 标签：测试通过后构建签名 release APK/AAB，并发布 GitHub Release。

构建时会下载并校验内置 WebView 引擎；因此 CI 需要能够访问 GitHub Releases。签名 Secrets：`ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS`、`ANDROID_KEY_PASSWORD`。本地构建使用对应的 `DSH_REMOTE_KEYSTORE_PATH`、`DSH_REMOTE_KEYSTORE_PASSWORD`、`DSH_REMOTE_KEY_ALIAS`、`DSH_REMOTE_KEY_PASSWORD`；未配置签名时生成未签名包。

```bash
git tag v1.2.0
git push origin v1.2.0
```

## 调试

WSL 中可通过 adb 反向端口映射访问本地 DSH：

```bash
adb reverse tcp:3080 tcp:3080
```

然后在应用输入 `127.0.0.1:3080`。Debug 构建已开启 WebView 内容调试，可通过 `chrome://inspect` 或 `adb forward tcp:9223 localabstract:webview_devtools_remote_<pid>` 检查页面与引擎版本。
