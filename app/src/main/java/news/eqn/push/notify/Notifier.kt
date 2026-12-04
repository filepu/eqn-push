package news.eqn.push.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import news.eqn.push.MainActivity
import news.eqn.push.R
import news.eqn.push.data.NewsItem
import news.eqn.push.service.EqnPushService

object Notifier {
    const val CH_SERVICE = "service_status"
    const val CH_NEWS = "news_alert"
    const val CH_NEWS_SILENT = "news_silent"

    /** 预留：后续 TTS 语音播报用这个渠道，当前不发送任何通知。 */
    const val CH_TTS = "tts_speech"

    const val ID_SERVICE = 1001
    private const val ID_TEST = 2001
    private const val ID_SUMMARY = 2002

    private val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CH_SERVICE) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CH_SERVICE, "推送服务状态", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "显示 WebSocket 推送服务的运行状态"
                    setShowBadge(false)
                }
            )
        }
        if (nm.getNotificationChannel(CH_NEWS) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CH_NEWS, "新闻快讯", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "方程式新闻实时快讯（响铃 + 震动）"
                    enableVibration(true)
                }
            )
        }
        if (nm.getNotificationChannel(CH_NEWS_SILENT) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CH_NEWS_SILENT, "新闻快讯（静音）", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "方程式新闻实时快讯（不响铃、不震动）"
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        }
        if (nm.getNotificationChannel(CH_TTS) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CH_TTS, "语音播报", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "TTS 语音播报状态（预留）"
                    setShowBadge(false)
                }
            )
        }
    }

    /** 前台服务的常驻通知。 */
    fun serviceNotification(context: Context, status: String): Notification {
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            flags,
        )
        val stop = PendingIntent.getService(
            context, 1,
            Intent(context, EqnPushService::class.java).setAction(EqnPushService.ACTION_STOP),
            flags,
        )
        return NotificationCompat.Builder(context, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_eqn)
            .setContentTitle("方程式快讯")
            .setContentText(status)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
            .addAction(0, "停止", stop)
            .build()
    }

    fun showNews(context: Context, item: NewsItem, sound: Boolean) {
        val intent = if (!item.url.isNullOrBlank()) {
            Intent(Intent.ACTION_VIEW, Uri.parse(item.url))
        } else {
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }
        val pending = PendingIntent.getActivity(context, item.id.hashCode(), intent, flags)
        val text = bodyText(item)
        val notification = NotificationCompat.Builder(context, if (sound) CH_NEWS else CH_NEWS_SILENT)
            .setSmallIcon(R.drawable.ic_stat_eqn)
            .setContentTitle(item.source.ifBlank { "方程式新闻" })
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setWhen(item.timestampSec * 1000)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setPriority(if (sound) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pending)
            .build()
        post(context, item.id.hashCode(), notification)
    }

    /** 通知正文，也是语音要念的内容：币种 + 标题。 */
    fun bodyText(item: NewsItem): String {
        val coins = if (item.coins.isEmpty()) "" else item.coins.joinToString(" ") { "$$it" }
        return if (coins.isEmpty()) item.title else "$coins  ${item.title}"
    }

    /** 测试通知的正文；语音播报也念这一句，保证文案一致。 */
    const val TEST_TEXT = "通知权限正常，方程式快讯会推送到这里。"

    fun showTest(context: Context) {
        val pending = PendingIntent.getActivity(
            context, ID_TEST,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            flags,
        )
        val notification = NotificationCompat.Builder(context, CH_NEWS)
            .setSmallIcon(R.drawable.ic_stat_eqn)
            .setContentTitle("测试通知")
            .setContentText(TEST_TEXT)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pending)
            .build()
        post(context, ID_TEST, notification)
    }

    /** 离线期间漏掉的快讯超过 3 条时，合并成一条汇总通知。 */
    fun showSummary(context: Context, count: Int) {
        val pending = PendingIntent.getActivity(
            context, ID_SUMMARY,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            flags,
        )
        val notification = NotificationCompat.Builder(context, CH_NEWS)
            .setSmallIcon(R.drawable.ic_stat_eqn)
            .setContentTitle("方程式快讯")
            .setContentText("离线期间有 $count 条新快讯，点击查看")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pending)
            .build()
        post(context, ID_SUMMARY, notification)
    }

    private fun post(context: Context, id: Int, notification: Notification) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        runCatching { nm.notify(id, notification) }
    }
}
