package news.eqn.push

import android.app.Application
import news.eqn.push.data.NewsStore
import news.eqn.push.notify.Notifier

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        NewsStore.init(this)
        Notifier.createChannels(this)
    }
}
