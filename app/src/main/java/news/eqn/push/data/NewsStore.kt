package news.eqn.push.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** 进程内单例：历史快讯、已见键集合、过滤与开关设置（持久化到 SharedPreferences）。 */
object NewsStore {
    private const val PREFS = "eqn_push"
    private const val KEY_HISTORY = "history"
    private const val KEY_SEEN = "seen"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_COINS = "coins"
    private const val KEY_KEYWORD = "keyword"
    private const val KEY_SOUND = "sound"
    private const val KEY_PRIMED = "primed"
    private const val KEY_TTS = "tts"
    private const val KEY_TTS_RATE = "tts_rate"
    private const val MAX_HISTORY = 300
    private const val MAX_SEEN = 1500

    private var prefs: SharedPreferences? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val seen = LinkedHashSet<String>()

    /** 去重键 → 信息流里对应条目的 id，用来判断「这条已经在列表里了」。 */
    private val keyToItemId = HashMap<String, String>()

    private val _items = MutableStateFlow<List<NewsItem>>(emptyList())
    val items: StateFlow<List<NewsItem>> = _items.asStateFlow()

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _coins = MutableStateFlow("")
    val coins: StateFlow<String> = _coins.asStateFlow()

    private val _keyword = MutableStateFlow("")
    val keyword: StateFlow<String> = _keyword.asStateFlow()

    private val _sound = MutableStateFlow(true)
    val sound: StateFlow<Boolean> = _sound.asStateFlow()

    /** 首次启动时只记录 REST 补漏的旧快讯，不弹通知；之后补漏到的才推送。 */
    private val _primed = MutableStateFlow(false)
    val primed: StateFlow<Boolean> = _primed.asStateFlow()

    /** 语音播报（系统 TTS）。 */
    private val _tts = MutableStateFlow(false)
    val tts: StateFlow<Boolean> = _tts.asStateFlow()

    /** 语速，0.6–1.6，默认 1.0。 */
    private val _ttsRate = MutableStateFlow(1.0f)
    val ttsRate: StateFlow<Float> = _ttsRate.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _enabled.value = p.getBoolean(KEY_ENABLED, false)
        _coins.value = p.getString(KEY_COINS, "").orEmpty()
        _keyword.value = p.getString(KEY_KEYWORD, "").orEmpty()
        _sound.value = p.getBoolean(KEY_SOUND, true)
        _primed.value = p.getBoolean(KEY_PRIMED, false)
        _tts.value = p.getBoolean(KEY_TTS, false)
        _ttsRate.value = p.getFloat(KEY_TTS_RATE, 1.0f)
        runCatching {
            val arr = JSONArray(p.getString(KEY_SEEN, "[]"))
            for (i in 0 until arr.length()) seen.add(arr.getString(i))
        }
        runCatching {
            val arr = JSONArray(p.getString(KEY_HISTORY, "[]"))
            val list = ArrayList<NewsItem>()
            for (i in 0 until arr.length()) {
                val item = fromJson(arr.getJSONObject(i))
                list.add(item)
                item.keys.ifEmpty { listOf(item.id) }.forEach { keyToItemId[it] = item.id }
            }
            _items.value = list
        }
    }

    fun setEnabled(value: Boolean) = putBoolean(KEY_ENABLED, value, _enabled)
    fun setSound(value: Boolean) = putBoolean(KEY_SOUND, value, _sound)
    fun setPrimed(value: Boolean) = putBoolean(KEY_PRIMED, value, _primed)
    fun setTts(value: Boolean) = putBoolean(KEY_TTS, value, _tts)

    fun setTtsRate(value: Float) {
        val rate = value.coerceIn(0.6f, 1.6f)
        _ttsRate.value = rate
        prefs?.edit()?.putFloat(KEY_TTS_RATE, rate)?.apply()
    }

    fun setCoins(value: String) {
        _coins.value = value
        prefs?.edit()?.putString(KEY_COINS, value)?.apply()
    }

    fun setKeyword(value: String) {
        _keyword.value = value
        prefs?.edit()?.putString(KEY_KEYWORD, value)?.apply()
    }

    private fun putBoolean(key: String, value: Boolean, flow: MutableStateFlow<Boolean>) {
        flow.value = value
        prefs?.edit()?.putBoolean(key, value)?.apply()
    }

    /** 币种白名单和关键词都为空 = 全部推送。 */
    fun matchesFilter(item: NewsItem): Boolean {
        val coinSet = _coins.value.split(',', '，', ' ', '\n')
            .map { it.trim().removePrefix("$").uppercase() }
            .filter { it.isNotEmpty() }
            .toSet()
        if (coinSet.isNotEmpty() && item.coins.none { it.uppercase() in coinSet }) return false
        val kw = _keyword.value.trim()
        if (kw.isNotEmpty() && !item.title.contains(kw, ignoreCase = true)) return false
        return true
    }

    /**
     * 记下这条快讯。返回值表示「之前从没见过，应该推送通知」。
     * 之前见过、但不在信息流里的条目（比如旧版本只登记未入列表的补漏条目）也会补进列表，只是不再通知。
     */
    @Synchronized
    fun add(item: NewsItem, keys: Collection<String>): Boolean {
        val isNew = keys.none { it in seen }
        addSeen(keys)
        val existingId = keys.firstNotNullOfOrNull { keyToItemId[it] }
        if (existingId == null) {
            val list = ArrayList(_items.value)
            val pos = list.indexOfFirst { it.timestampSec < item.timestampSec }
            if (pos < 0) list.add(item) else list.add(pos, item)
            while (list.size > MAX_HISTORY) list.removeAt(list.size - 1)
            _items.value = list
        }
        keys.forEach { keyToItemId[it] = item.id }
        persist()
        return isNew && existingId == null
    }

    @Synchronized
    fun markSeen(keys: Collection<String>) {
        addSeen(keys)
        persist()
    }

    @Synchronized
    fun clearHistory() {
        _items.value = emptyList()
        persist()
    }

    private fun addSeen(keys: Collection<String>) {
        seen.addAll(keys)
        while (seen.size > MAX_SEEN) {
            val it = seen.iterator()
            it.next()
            it.remove()
        }
    }

    private fun persist() {
        val p = prefs ?: return
        val history = JSONArray()
        _items.value.forEach { history.put(toJson(it)) }
        val seenArr = JSONArray()
        seen.forEach { seenArr.put(it) }
        val historyStr = history.toString()
        val seenStr = seenArr.toString()
        scope.launch { p.edit().putString(KEY_HISTORY, historyStr).putString(KEY_SEEN, seenStr).apply() }
    }

    private fun toJson(i: NewsItem) = JSONObject().apply {
        put("id", i.id)
        put("title", i.title)
        put("source", i.source)
        put("coins", JSONArray(i.coins))
        put("url", i.url ?: JSONObject.NULL)
        put("ts", i.timestampSec)
        put("bf", i.backfilled)
        put("keys", JSONArray(i.keys))
    }

    private fun fromJson(o: JSONObject): NewsItem {
        val coinsArr = o.optJSONArray("coins")
        val coins = if (coinsArr == null) emptyList() else (0 until coinsArr.length()).map { coinsArr.getString(it) }
        val keysArr = o.optJSONArray("keys")
        val keys = if (keysArr == null) emptyList() else (0 until keysArr.length()).map { keysArr.getString(it) }
        val url = if (o.isNull("url")) null else o.optString("url").takeIf { it.isNotBlank() }
        return NewsItem(
            id = o.getString("id"),
            title = o.getString("title"),
            source = o.optString("source"),
            coins = coins,
            url = url,
            timestampSec = o.optLong("ts"),
            backfilled = o.optBoolean("bf"),
            keys = keys,
        )
    }
}
