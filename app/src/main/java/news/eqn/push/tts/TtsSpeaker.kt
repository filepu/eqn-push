package news.eqn.push.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import news.eqn.push.data.NewsItem
import news.eqn.push.data.NewsStore
import java.util.Locale

/**
 * 用手机自带的系统 TTS 引擎朗读快讯标题。
 *
 * 只念「币种 + 标题」，最多 80 字；同时最多排 3 条，再多了就打断从头念最新的，避免积压几分钟。
 * 引擎初始化失败或缺少中文语音包时 [ready] 为 false，不影响通知推送。
 */
class TtsSpeaker(context: Context) {
    companion object {
        private const val MAX_CHARS = 80
        private const val MAX_PENDING = 3

        /** 引擎是否可用（初始化完成且支持中文）。 */
        val ready = MutableStateFlow(false)

        /** 不可用时的原因，界面可以显示。 */
        val error = MutableStateFlow<String?>(null)
    }

    private val appContext = context.applicationContext
    private var engine: TextToSpeech? = null
    private var initialized = false
    private var failed = false
    @Volatile
    private var pending = 0
    private var pendingText: String? = null

    fun start() {
        if (engine != null) return
        engine = TextToSpeech(appContext) { status -> onInit(status) }
    }

    private fun onInit(status: Int) {
        initialized = true
        val tts = engine
        if (status != TextToSpeech.SUCCESS || tts == null) {
            failed = true
            ready.value = false
            error.value = "系统 TTS 引擎初始化失败"
            return
        }
        val locale = pickLocale(tts)
        if (locale == null) {
            ready.value = false
            error.value = "系统缺少中文语音包"
            return
        }
        tts.setLanguage(locale)
        tts.setSpeechRate(NewsStore.ttsRate.value)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                pending = (pending - 1).coerceAtLeast(0)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                pending = (pending - 1).coerceAtLeast(0)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                pending = (pending - 1).coerceAtLeast(0)
            }
        })
        error.value = null
        ready.value = true
        pendingText?.let {
            pendingText = null
            speakText(it)
        }
    }

    private fun pickLocale(tts: TextToSpeech): Locale? {
        val candidates = listOf(
            Locale.SIMPLIFIED_CHINESE,
            Locale.CHINA,
            Locale.CHINESE,
            Locale.getDefault(),
        )
        for (locale in candidates) {
            if (tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) return locale
        }
        return null
    }

    /** 推送用的入口：受设置里的「语音播报」开关控制。 */
    fun speak(item: NewsItem) {
        if (!NewsStore.tts.value) return
        start()
        if (!initialized) {
            // 引擎刚启动，初始化完成后念这一条
            pendingText = buildText(item)
            return
        }
        if (!failed) speakText(buildText(item))
    }

    /** 设置页「试听」用：引擎还没初始化好就先记下，初始化完成后播。 */
    fun speakWhenReady(text: String) {
        start()
        if (!initialized) {
            pendingText = text
            return
        }
        if (!failed) speakText(text)
    }

    private fun speakText(text: String) {
        val tts = engine ?: return
        if (pending >= MAX_PENDING) {
            tts.stop()
            pending = 0
        }
        tts.setSpeechRate(NewsStore.ttsRate.value)
        val id = "eqn-" + System.nanoTime()
        pending++
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, id)
    }

    fun stop() {
        pending = 0
        engine?.stop()
    }

    fun shutdown() {
        ready.value = false
        pending = 0
        pendingText = null
        engine?.stop()
        engine?.shutdown()
        engine = null
        initialized = false
        failed = false
    }

    private fun buildText(item: NewsItem): String {
        val coins = if (item.coins.isEmpty()) "" else item.coins.joinToString("、") + "，"
        val title = item.title
            .replace("*", "")
            .replace("＊", "")
            .trim()
            .replace(Regex("\\s+"), " ")
        val clipped = if (title.length > MAX_CHARS) title.take(MAX_CHARS) + "。" else title
        return coins + clipped
    }
}
