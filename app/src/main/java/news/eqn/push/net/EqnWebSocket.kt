package news.eqn.push.net

import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import news.eqn.push.data.NewsItem
import news.eqn.push.data.NewsKeys
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.random.Random

/**
 * EquationNews WebSocket 客户端（wss://api.eqn.news/public/ws）。
 * - 每 30 秒发一次纯文本 `ping`，服务器回 `pong`；
 * - 75 秒内没有任何帧就判定连接僵死，主动断开；
 * - 断开后按 1、2、4、8 … 最多 30 秒 + 随机抖动重连；1008/1013 额外放慢。
 */
class EqnWebSocket(
    private val onNews: (NewsItem) -> Unit,
    private val onOpen: () -> Unit,
    private val onState: (String) -> Unit,
    private val isOnline: () -> Boolean,
) {
    companion object {
        const val URL = "wss://api.eqn.news/public/ws"
        private const val PING_INTERVAL_MS = 30_000L
        private const val STALE_TIMEOUT_MS = 75_000L
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    @Volatile
    private var socket: WebSocket? = null

    @Volatile
    private var lastFrameAt = 0L
    private var attempt = 0

    suspend fun run() {
        while (true) {
            if (!isOnline()) {
                onState("等待网络")
                while (!isOnline()) delay(2_000)
            }
            onState(if (attempt == 0) "连接中…" else "重连中（第 ${attempt + 1} 次）")
            val code = try {
                connectOnce()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                -1
            }
            val base = when (code) {
                1008, 1013 -> 30_000L
                1012 -> Random.nextLong(1_000, 5_000)
                else -> min(30_000L, 1_000L shl min(attempt, 5))
            }
            val wait = base + Random.nextLong(0, 1_000)
            attempt++
            onState("已断开，${(wait / 1000).coerceAtLeast(1)} 秒后重连")
            delay(wait)
        }
    }

    private suspend fun connectOnce(): Int = coroutineScope {
        val closed = CompletableDeferred<Int>()
        val request = Request.Builder().url(URL).build()
        lastFrameAt = SystemClock.elapsedRealtime()
        val ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                socket = webSocket
                attempt = 0
                onState("已连接")
                onOpen()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                lastFrameAt = SystemClock.elapsedRealtime()
                if (text == "pong") return
                parse(text)?.let(onNews)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                closed.complete(code)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                closed.complete(-1)
            }
        })

        val ping = launch {
            while (isActive) {
                delay(PING_INTERVAL_MS)
                ws.send("ping")
            }
        }
        val watchdog = launch {
            while (isActive) {
                delay(15_000)
                if (SystemClock.elapsedRealtime() - lastFrameAt > STALE_TIMEOUT_MS) {
                    ws.cancel()
                    break
                }
            }
        }
        try {
            closed.await()
        } finally {
            ping.cancel()
            watchdog.cancel()
            socket = null
            ws.cancel()
        }
    }

    private fun parse(text: String): NewsItem? = runCatching {
        val o = JSONObject(text)
        val title = o.optString("news_title").trim()
        if (title.isEmpty()) return@runCatching null
        val ts = o.optLong("timestamp", System.currentTimeMillis() / 1000)
        val coinsArr = o.optJSONArray("coins_included")
        val coins = if (coinsArr == null) emptyList() else (0 until coinsArr.length()).map { coinsArr.getString(it) }
        val url = if (o.isNull("url")) null else o.optString("url").takeIf { it.isNotBlank() }
        val id = NewsKeys.ws(ts, title)
        NewsItem(
            id = id,
            title = title,
            source = o.optString("source_name", "EquationNews").ifBlank { "EquationNews" },
            coins = coins,
            url = url,
            timestampSec = ts,
            keys = listOf(id),
        )
    }.getOrNull()
}
