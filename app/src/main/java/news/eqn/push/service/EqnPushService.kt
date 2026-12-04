package news.eqn.push.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import news.eqn.push.data.NewsItem
import news.eqn.push.data.NewsStore
import news.eqn.push.net.Backfill
import news.eqn.push.net.EqnWebSocket
import news.eqn.push.notify.Notifier
import news.eqn.push.tts.TtsSpeaker

/** 前台服务：常驻 WebSocket，收到快讯就发通知。 */
class EqnPushService : Service() {
    companion object {
        const val ACTION_STOP = "news.eqn.push.STOP"

        val running = MutableStateFlow(false)
        val status = MutableStateFlow("未启动")

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, EqnPushService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, EqnPushService::class.java))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loopJob: Job? = null
    private var tts: TtsSpeaker? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            NewsStore.setEnabled(false)
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            promote(status.value)
        } catch (e: Exception) {
            // 前台服务起不来（比如系统限制）：把原因写到状态里，界面能看到。
            status.value = "启动失败：${e.javaClass.simpleName} ${e.message.orEmpty()}".trim()
            stopSelf()
            return START_NOT_STICKY
        }
        running.value = true
        if (loopJob == null) {
            loopJob = scope.launch {
                EqnWebSocket(
                    onNews = ::handleNews,
                    onOpen = ::backfill,
                    onState = ::updateStatus,
                    isOnline = ::isOnline,
                ).run()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running.value = false
        status.value = "未启动"
        tts?.shutdown()
        tts = null
        loopJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun promote(text: String) {
        val notification = Notifier.serviceNotification(this, text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this, Notifier.ID_SERVICE, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(Notifier.ID_SERVICE, notification)
        }
    }

    private fun updateStatus(text: String) {
        status.value = text
        if (running.value) {
            runCatching {
                NotificationManagerCompat.from(this)
                    .notify(Notifier.ID_SERVICE, Notifier.serviceNotification(this, text))
            }
        }
    }

    private fun handleNews(item: NewsItem) {
        if (!NewsStore.add(item, listOf(item.id))) return
        if (!NewsStore.matchesFilter(item)) return
        Notifier.showNews(this, item, NewsStore.sound.value)
        if (NewsStore.tts.value) {
            runCatching {
                val speaker = tts ?: TtsSpeaker(this).also { tts = it; it.start() }
                speaker.speak(item)
            }
        }
    }

    /**
     * 每次连上后用 REST 补齐断线期间漏掉的快讯。
     * - 第一次启动，或信息流是空的：拉最近 50 条只补进信息流，不弹通知；
     * - 之后：拉最近 20 条，没见过的才通知；漏得超过 3 条就合并成一条汇总通知。
     */
    private fun backfill() {
        scope.launch {
            val filling = !NewsStore.primed.value || NewsStore.items.value.isEmpty()
            val entries = runCatching { Backfill.fetch(if (filling) 50 else 20) }.getOrDefault(emptyList())
            val missed = ArrayList<NewsItem>()
            for (entry in entries) {
                val isNew = NewsStore.add(entry.news, entry.keys)
                if (!filling && isNew && NewsStore.matchesFilter(entry.news)) missed.add(entry.news)
            }
            when {
                filling -> if (entries.isNotEmpty()) NewsStore.setPrimed(true)
                missed.size > 3 -> Notifier.showSummary(this@EqnPushService, missed.size)
                else -> missed.forEach { Notifier.showNews(this@EqnPushService, it, NewsStore.sound.value) }
            }
        }
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
