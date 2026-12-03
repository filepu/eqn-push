package news.eqn.push.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import news.eqn.push.data.NewsItem
import news.eqn.push.data.NewsKeys
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.time.Instant

/**
 * WebSocket 不回放历史，断线期间漏掉的快讯用 REST 补齐（main 频道，最近 20 条）。
 * 文档要求轮询不超过 1 次/秒；这里只在每次连接建立后拉一次。
 */
object Backfill {
    private const val BASE_URL = "https://api.eqn.news/public/v1/news?channel=main&limit="
    private val client = OkHttpClient()

    data class Entry(val news: NewsItem, val keys: List<String>)

    /** 返回按时间从旧到新排列的条目，方便按顺序入库。 */
    suspend fun fetch(limit: Int = 20): List<Entry> = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(BASE_URL + limit.coerceIn(1, 50)).build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext emptyList()
            val body = resp.body?.string() ?: return@withContext emptyList()
            val arr = JSONObject(body).optJSONArray("items") ?: return@withContext emptyList()
            val out = ArrayList<Entry>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val zh = o.optString("zh").takeIf { it.isNotBlank() }
                val en = o.optString("en").takeIf { it.isNotBlank() }
                val title = zh ?: en ?: continue
                val sec = parseIsoSeconds(o.optString("time"))
                val no = o.optLong("no")
                val coinsArr = o.optJSONArray("coins")
                val coins = if (coinsArr == null) emptyList() else (0 until coinsArr.length()).map { coinsArr.getString(it) }
                val url = o.optString("source_url").takeIf { !o.isNull("source_url") && it.isNotBlank() }
                    ?: o.optString("url").takeIf { it.isNotBlank() }
                val keys = buildList {
                    add(NewsKeys.rest(no))
                    zh?.let { add(NewsKeys.ws(sec, it)) }
                    en?.let { add(NewsKeys.ws(sec, it)) }
                }
                val item = NewsItem(
                    id = NewsKeys.rest(no),
                    title = title,
                    source = o.optString("source").ifBlank { "EquationNews" },
                    coins = coins,
                    url = url,
                    timestampSec = sec,
                    backfilled = true,
                    keys = keys,
                )
                out.add(Entry(item, keys))
            }
            out.asReversed().toList()
        }
    }

    private fun parseIsoSeconds(s: String): Long =
        runCatching { Instant.parse(s).epochSecond }.getOrDefault(System.currentTimeMillis() / 1000)
}
