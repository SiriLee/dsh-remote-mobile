# DSH Remote

[![Android CI](https://github.com/SiriLee/dsh-remote-mobile/actions/workflows/android.yml/badge.svg)](https://github.com/SiriLee/dsh-remote-mobile/actions/workflows/android.yml)
[![Latest release](https://img.shields.io/github/v/release/SiriLee/dsh-remote-mobile?label=release&color=18181B)](https://github.com/SiriLee/dsh-remote-mobile/releases)

**English** · [简体中文](README.zh-CN.md)

<p align="center">
  <img src="docs/screenshots/hero.png" alt="DSH Remote on Android: home screen and a DeepSeek Harness session" width="100%">
</p>

A full-screen Android shell for DeepSeek Harness. DSH Remote opens the DSH Web interface in a bundled Chromium WebView; sign-in, conversations, and file uploads stay inside DSH, and the client handles only connection, tabs, and the browser plumbing.

## Quick start

Install the latest signed APK from [Releases](https://github.com/SiriLee/dsh-remote-mobile/releases). Then run DSH Web on the host, listening on an address the phone can reach:

```bash
dsh web --host 192.168.1.108 --port 3080
```

1. Put the phone on the same network and enter `IP[:port]` in the app. Port `3080` is assumed when omitted.
2. Or scan the login QR code: in a signed-in DSH, open **Settings → Remote connection**.
3. Or paste the tokenised link printed by `dsh web`.

If the cookie expires or the device is signed out, return to the home screen and sign in again. When the phone cannot reach the host, allow the port through the host firewall. For a reverse proxy or HTTPS, configure `--public-url`, `--trusted-host`, and `--tls-cert` / `--tls-key` as described in the DSH documentation.

## Interface

- A draggable, edge-snapping floating ball opens Home, New tab, Tabs, Refresh, Close tab, and Settings. After a few idle seconds it tucks itself against the edge.
- Multiple tabs, recent connections, and attachments from the camera, gallery, or files.
- Keep screen on, clear history, clear login, and Material 3 light and dark themes.
- Same-origin navigation only; external HTTP(S) links are confirmed and opened in the system browser.

| Home | Session | Settings |
|:---:|:---:|:---:|
| [<img src="docs/screenshots/home.png" width="240" alt="Home screen">](docs/screenshots/home.png) | [<img src="docs/screenshots/session.png" width="240" alt="DeepSeek Harness session">](docs/screenshots/session.png) | [<img src="docs/screenshots/settings.png" width="240" alt="Settings">](docs/screenshots/settings.png) |

## Bundled WebView

The app ships Google WebView `146.0.7680.164` (Chromium 146, arm32 + arm64) and loads it in-process with [WebViewUpgrade](https://github.com/JonaNorman/WebViewUpgrade) 0.1.0. The system WebView is left untouched and is never used as a fallback.

During the build, the engine APK is downloaded from [WebViewPackage](https://github.com/JonaNorman/WebViewPackage) and checked against a pinned SHA-256 before it is packaged; it is checked again while being copied into app storage at runtime. WebViewUpgrade 0.1.0 keeps WebView single-process, which is what renders correctly on HarmonyOS 4.2. Newer releases enable multi-process WebView and break that device, so re-test before upgrading. Bundling the engine makes the APK large: about 115 MB for release and 135 MB for debug.

## Build

You need JDK 17, Android SDK packages `platforms;android-36`, `build-tools;36.0.0`, and `platform-tools`, plus network access on the first build for the WebView engine.

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Debug builds enable WebView content debugging. To reach DSH running on the development machine, forward the port and open `127.0.0.1:3080` in the app:

```bash
adb reverse tcp:3080 tcp:3080
```

## Security

- Navigation is restricted to the configured origin. External HTTP(S) links open in the system browser only after confirmation, and server-side cross-origin redirects are refused.
- HTTPS certificate errors are not bypassed.
- Android backup is disabled. Recent connections store base URLs only, never tokens.
- Only the camera permission is requested, and only when taking an attachment; no storage permission is needed.
- Cleartext HTTP is allowed so LAN hosts work without TLS. Use HTTPS on untrusted networks.

## Limitations

- Android 10 (API 29) or newer. Verified on a Huawei Pura 70 (ADY-AL00) running HarmonyOS 4.2.
- WebView runs in a single process (see above), so memory use is higher than with the system WebView.
- No in-app downloads or image editing.
- Tabs are restored by base URL only; scroll position and page state are not preserved.

## Releases

Pushing a `v*` tag runs the Android CI workflow, builds and signs the APK and AAB, and publishes a GitHub Release. The workflow expects the secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD`. Local release builds read `DSH_REMOTE_KEYSTORE_PATH`, `DSH_REMOTE_KEYSTORE_PASSWORD`, `DSH_REMOTE_KEY_ALIAS`, and `DSH_REMOTE_KEY_PASSWORD`; without them the release APK is unsigned.

## License

MIT. See [LICENSE](LICENSE).
