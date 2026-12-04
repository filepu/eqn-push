# 方程式快讯（EqnPush）

把 [EquationNews 方程式新闻](https://eqn.news) 的 WebSocket 实时快讯推送到手机通知栏的 Android App。

- 原生 Kotlin + Jetpack Compose，无账号、无密钥、只读公开 API
- 前台服务常驻，熄屏 / 退后台也能第一时间收到
- WebSocket 不回放历史：每次连上后用 REST 补齐断线期间漏掉的快讯，并自动去重
- 可按币种、关键词过滤，可切换响铃 / 静音
- 语音播报：用手机自带的系统 TTS 引擎朗读快讯标题，离线、零成本，可调语速、可试听

## 云端编译

仓库推到 GitHub 后，Actions 自动编译出签名 APK：

- 手动触发：Actions → **Build APK** → Run workflow
- 推送 `main` 分支或 `v*` 标签也会触发

产物：

- Actions 运行页的 artifact `eqn-push-apk`
- 滚动 Release `latest`：<https://github.com/filepu/eqn-push/releases/latest/download/eqn-push.apk>（无需登录即可下载）

## 安装与使用

1. 下载 APK 安装（需要允许「安装未知来源应用」）。
2. 打开 App，主界面就是推送信息流；顶部提示条点「开启」给通知权限并启动后台推送。
3. 右上角齿轮进入设置：开关推送、按币种 / 关键词过滤、静音、语音播报（开关 / 语速 / 试听）、电池优化、发测试通知、清空信息流。

## 权限说明

| 权限 | 用途 | 类型 |
| --- | --- | --- |
| `INTERNET` / `ACCESS_NETWORK_STATE` | WebSocket 推送 + REST 补漏 | 普通 |
| `POST_NOTIFICATIONS` | 通知权限（Android 13+ 运行时授权） | 运行时 |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` | 前台服务常驻 | 普通 |
| `WAKE_LOCK` | 保持连接 | 普通 |
| `RECEIVE_BOOT_COMPLETED` | 开机后自动恢复推送 | 普通 |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 用户主动申请电池白名单 | 需用户操作 |

### 语音播报（系统 TTS）

用手机自带的 TTS 引擎（`android.speech.tts.TextToSpeech`）朗读「币种 + 标题」，最多 80 字，离线、零成本。引擎不可用或缺少中文语音包时只跳过朗读，不影响通知。

相关声明：

| 权限 / 声明 | 用途 |
| --- | --- |
| `MODIFY_AUDIO_SETTINGS` | 播报时的音量 / 音频路由 |
| `<queries>` 中的 `TTS_SERVICE` | Android 11+ 发现系统已安装的 TTS 引擎 |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | 预留：以后要做锁屏 / 通知栏媒体控制时改用媒体型前台服务 |
| `BLUETOOTH_CONNECT`（可选） | 预留：以后若要识别蓝牙耳机 / 车机连接状态再启用 |

代码入口：`app/src/main/java/news/eqn/push/tts/TtsSpeaker.kt`；通知渠道 `Notifier.CH_TTS`（预留）。

## 数据来源

- WebSocket：`wss://api.eqn.news/public/ws`（仅 main 频道快讯，每 30 秒 `ping`，指数退避重连）
- REST 补漏：`https://api.eqn.news/public/v1/news?channel=main&limit=20`
- 文档：<https://eqn.news/api-docs>

内容由对方自动采集、翻译和总结，可能有误，不构成投资建议。

## 签名说明

签名钥匙**不在仓库里**，由两个 GitHub Secrets 还原：

| Secret | 内容 |
| --- | --- |
| `KEYSTORE_BASE64` | `keystore/eqn-push.p12` 的 base64 |
| `KEYSTORE_PASSWORD` | keystore 口令 |

工作流在编译前把它们还原成 `keystore/eqn-push.p12` 和 `keystore.properties`（都在 `.gitignore` 里）。缺少这两个文件时 Gradle 会直接报错，不会产出未签名的 APK。

换钥匙或改口令后，旧 APK 签名不同，需要先卸载旧版再安装新版。

本地编译：在仓库根目录自备 `keystore/eqn-push.p12` 和 `keystore.properties`（`storeFile`、`storePassword`、`keyAlias`、`keyPassword` 四项）。
