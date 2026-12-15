# DSH Remote

专用于 DeepSeek Harness（DSH）Web 的安卓客户端。它本质上是一个只服务 DSH 的浏览器外壳：使用系统 WebView（Chromium 内核）渲染 DSH 页面，去掉地址栏和浏览器工具栏，让手机上的远程控制界面更干净、更宽。

认证、会话、模型访问和附件上传全部由 DSH Web 自己完成，客户端不实现也不代理任何业务协议。

## 特性

- **首页**：输入 `IP[:端口]`、粘贴登录链接或扫描登录二维码；不填端口时默认 `3080`。**任意端口都可以连接**，是否可达取决于电脑防火墙（例如只放行 `8080`、`18080`、`8888` 时，请填写对应端口）。
- **DSH 识别**：进入前先读取该地址的 `manifest.webmanifest`，只有 `name` 为 `DeepSeek Harness` 或 `short_name` 为 `DSH` 才创建标签页。这只是防误入检查，真正的访问控制仍由 DSH 的登录与 Host/Origin 校验负责。
- **登录**：支持 DSH 设置页生成的一次性登录二维码（`?login=qr#...`）和带 `?token=` 的启动链接。认证页、Cookie 交换和后续续期都由 DSH 完成，Cookie 保存在系统 WebView 中。
- **最近连接**：验证成功后只保存 `scheme://host:port/path` 这样的基础地址，不含 token、查询参数或片段；支持单条删除（可撤销）和全部清除。
- **Browser 标签页**：多标签、新建标签页、标签切换与关闭、保留各标签的 WebView 状态；返回键优先走页面历史。
- **悬浮菜单**：DSH 标签页内提供半透明可拖动按钮，展开后可回默认页、新建/切换/关闭标签页、刷新和打开设置；位置会被记住，输入法弹出时自动隐藏。首页右上角另有标签页与设置入口。
- **附件**：WebView 文件选择器接入系统相机、相册选择器和文档选择器，支持多选；不申请存储权限，与 DSH Web 原有的图片/文件上传能力直接衔接。
- **设置**：保持屏幕常亮、清除历史记录、清除登录状态（清除 Cookie/Web Storage 并重载标签页）。
- **界面**：Material 3、浅色/深色主题、状态栏与手势导航边缘适配，无地址栏、无底部工具栏。

## 使用

1. 在电脑上让 DSH Web 监听手机可以访问的地址，例如：

   ```bash
   dsh web --host 192.168.1.108 --port 8080
   ```

   并在系统防火墙中放行该端口。使用反向代理或 HTTPS 时，按 DSH 文档配置 `--public-url`、`--trusted-host` 或 `--tls-cert`/`--tls-key`。
2. 手机与电脑处于同一网络，打开应用，输入 `IP:端口` 或扫描 DSH 登录二维码。
3. 首次登录：
   - 在已登录的 DSH 设备上打开 **设置 → Remote connection**，生成登录二维码后用本应用扫描；或
   - 把 `dsh web` 启动时打印的带 token 链接粘贴到首页输入框（或 DSH 登录页的令牌输入框）。
4. 登录后 Cookie 由 WebView 持久化，下次可直接从历史记录进入。若 Cookie 失效或被执行了设备注销，回到首页重新扫码即可。

> 本应用不修改 DSH，也不绕过 DSH 的认证。该地址是否属于受信任的 DSH 主机、是否允许远程访问，由 DSH 侧的 `--host`、`--public-url`、`--trusted-host` 与防火墙决定。

## 安全边界

- 每个 WebView 只允许停留在创建它时的同源地址（scheme + host + 端口）；点击外部 http(s) 链接会先确认，再交给系统浏览器打开；服务端跨域重定向在客户端内被阻止。
- 不绕过 HTTPS 证书错误。
- 仅在用户操作时使用相机；附件选择不申请存储权限，使用系统 Photo Picker / SAF。
- 应用关闭 Android 备份，历史记录与登录状态只保存在本机。清除登录状态会清除本机 Cookie 与 Web Storage。
- 为了支持局域网 HTTP 形式运行的 DSH，应用允许明文流量；在不可信网络中请为 DSH 配置 HTTPS。

## 已知限制

- 依赖手机的系统 WebView；DSH 前端较新，建议使用较新的系统 WebView。本仓库在 Android 12 + 华为 WebView 114 上完成真机验证（首页、登录、会话首页、文件/相机附件、标签页、设置、错误页等）。
- 客户端内暂不支持下载文件（会提示不支持）。
- 附件支持拍照、相册和文件选择，但暂不包含应用内图片编辑。
- 标签页会在配置变化/进程重建时按基础地址恢复；手动从最近任务划掉应用后重新打开会回到默认首页。
- 二维码扫描页本机无法用真实二维码完成端到端验证；解码逻辑有单元测试覆盖，扫描界面与权限流程已真机验证。

## 构建

需要：

- JDK 17
- Android SDK：`platforms;android-36`、`build-tools;36.0.0`、`platform-tools`

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew assembleDebug
```

产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

运行测试与静态检查：

```bash
./gradlew testDebugUnitTest lintDebug
```

安装到已连接的设备：

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

本项目使用 Gradle Wrapper（Gradle 8.14.3 + Android Gradle Plugin 8.13.2 + Kotlin 2.2.21），不需要单独安装 Gradle 或 Kotlin 编译器。

## 代码结构

```
app/src/main/java/dev/slev/dshremote/
├── MainActivity.kt       首页、标签页、悬浮菜单、WebView 生命周期、外部链接策略
├── WebTab.kt             单个 DSH WebView 标签（同源限制、错误页、文件选择）
├── UrlTools.kt           地址解析/规范化、同源判断
├── DshProbe.kt           通过 manifest.webmanifest 识别 DSH
├── HistoryStore.kt       最近连接持久化
├── AppPrefs.kt           界面偏好（常亮、悬浮按钮位置）
├── AttachmentPicker.kt   WebView 文件选择器 → 相机/相册/文件
├── ScanActivity.kt       CameraX + ZXing 二维码扫描
├── QrDecoder.kt          可单测的 QR 解码封装
├── ScannerOverlayView.kt 取景框与扫描线
├── SettingsActivity.kt   设置页
├── ActionSheetDialog.kt  底部操作面板
├── TabSwitcherSheet.kt   标签切换面板
├── DraggableFab.kt       可拖动悬浮按钮
└── Tabs.kt               标签数据模型
```

单元测试位于 `app/src/test/java/dev/slev/dshremote/`，覆盖地址解析、同源判断、DSH manifest 识别与 QR 解码。

## CI/CD

`.github/workflows/android.yml` 提供两条流水线：

- **push / pull request / 手动触发**：运行单元测试、`lintDebug`、构建 debug APK，并上传 APK 与测试/lint 报告。
- **推送 `v*` 标签**：在测试通过后构建签名 release APK 与 AAB，并发布 GitHub Release。

Release 签名通过以下 GitHub Actions Secrets 提供：

| Secret | 含义 |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | release keystore 的 base64 文本 |
| `ANDROID_KEYSTORE_PASSWORD` | keystore 密码 |
| `ANDROID_KEY_ALIAS` | 密钥别名 |
| `ANDROID_KEY_PASSWORD` | 密钥密码 |

本地也可以传入对应的环境变量（`DSH_REMOTE_KEYSTORE_PATH`、`DSH_REMOTE_KEYSTORE_PASSWORD`、`DSH_REMOTE_KEY_ALIAS`、`DSH_REMOTE_KEY_PASSWORD`）来构建签名 release。没有签名配置时 `assembleRelease` 会生成未签名包，不能直接安装。

发布新版本：

```bash
git tag v1.0.1
git push origin v1.0.1
```

## 真机调试提示

在 WSL 中可以通过 adb 反向端口映射把手机上的端口转到本地 DSH：

```bash
adb reverse tcp:3080 tcp:3080
```

然后在应用首页填写 `127.0.0.1:3080`。这只是开发调试方式，不影响真实局域网使用。
