package news.eqn.push.data

data class NewsItem(
    val id: String,
    val title: String,
    val source: String,
    val coins: List<String>,
    val url: String?,
    val timestampSec: Long,
    val backfilled: Boolean = false,
    /** 这个条目占用的全部去重键（WebSocket 帧 1 个，REST 条目 1–3 个）。 */
    val keys: List<String> = emptyList(),
)

/**
 * 去重键。
 * WebSocket 帧里没有新闻编号，只有「秒级时间戳 + 标题」，所以用 `w|秒|标题` 作为键；
 * REST 补漏的条目同时登记 `r|编号` 和 `w|秒|中/英标题`，两条来源因此能互相去重。
 */
object NewsKeys {
    fun ws(timestampSec: Long, title: String): String = "w|$timestampSec|${norm(title)}"
    fun rest(no: Long): String = "r|$no"

    private fun norm(s: String): String =
        s.trim().trimStart('*', '＊').trim().replace(Regex("\\s+"), " ")
}
