package news.eqn.push.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import news.eqn.push.data.NewsStore

/** 开机 / 应用更新后，如果之前开着推送就自动恢复服务。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (NewsStore.enabled.value) EqnPushService.start(context)
        }
    }
}
