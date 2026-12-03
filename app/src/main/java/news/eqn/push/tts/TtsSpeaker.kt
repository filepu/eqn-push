package news.eqn.push.tts

/**
 * 语音播报（预留，尚未接入）。
 *
 * 已就位的部分：
 * - AndroidManifest 里的权限：FOREGROUND_SERVICE_MEDIA_PLAYBACK、MODIFY_AUDIO_SETTINGS、
 *   WAKE_LOCK，以及可选的 BLUETOOTH_CONNECT；
 * - `<queries>` 里声明了 `android.intent.action.TTS_SERVICE`，Android 11+ 可以发现系统 TTS 引擎；
 * - 通知渠道 `Notifier.CH_TTS`（"语音播报"）已创建。
 *
 * 后续接入时在这里用 `android.speech.tts.TextToSpeech` 实现 `speak()`，
 * 并在 [news.eqn.push.service.EqnPushService.handleNews] 的通知之后调用即可。
 */
object TtsSpeaker {
    const val RESERVED = true

    val available: Boolean get() = false

    fun speak(title: String) {
        // TODO: 接入 TextToSpeech
    }
}
