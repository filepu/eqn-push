package news.eqn.push.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import news.eqn.push.data.NewsStore
import news.eqn.push.service.EqnPushService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun notifGranted(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

fun batteryUnrestricted(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)
        ?.isIgnoringBatteryOptimizations(context.packageName) ?: true

fun startPush(context: Context) {
    NewsStore.setEnabled(true)
    try {
        EqnPushService.start(context)
    } catch (e: Exception) {
        EqnPushService.status.value = "启动失败：${e.javaClass.simpleName} ${e.message.orEmpty()}".trim()
    }
}

/** 开关是开的但服务没在跑（进程被杀、划掉卡片、更新安装后）时，重新拉起服务。 */
fun ensurePushRunning(context: Context) {
    if (NewsStore.enabled.value && !EqnPushService.running.value) startPush(context)
}

fun stopPush(context: Context) {
    NewsStore.setEnabled(false)
    EqnPushService.stop(context)
}

fun openLink(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

fun openNotifSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        )
    }
}

fun requestBattery(context: Context) {
    runCatching {
        context.startActivity(
            Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${context.packageName}"),
            )
        )
    }
}

/** 打开系统的文字转语音设置（不同 ROM 的入口名不一样，逐个试）。 */
fun openTtsSettings(context: Context) {
    val intents = listOf(
        Intent("com.android.settings.TTS_SETTINGS"),
        Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA),
        Intent(Settings.ACTION_SETTINGS),
    )
    for (intent in intents) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isSuccess) return
    }
}

fun timeText(sec: Long): String {
    val now = System.currentTimeMillis() / 1000
    val pattern = if (now - sec < 86_400) "HH:mm:ss" else "MM-dd HH:mm"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(sec * 1000))
}
