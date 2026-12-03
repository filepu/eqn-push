package news.eqn.push

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import news.eqn.push.data.NewsStore
import news.eqn.push.service.EqnPushService
import news.eqn.push.ui.NewsRow
import news.eqn.push.ui.NoticeCard
import news.eqn.push.ui.ensurePushRunning
import news.eqn.push.ui.StatusStrip
import news.eqn.push.ui.notifGranted
import news.eqn.push.ui.openNotifSettings
import news.eqn.push.ui.startPush

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { EqnPushTheme { FeedScreen() } }
    }

    override fun onResume() {
        super.onResume()
        ensurePushRunning(this)
    }
}

/** 主界面：推送信息流。右上角齿轮进入设置。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen() {
    val context = LocalContext.current
    val items by NewsStore.items.collectAsState()
    val enabled by NewsStore.enabled.collectAsState()
    val status by EqnPushService.status.collectAsState()

    var hasNotif by remember { mutableStateOf(notifGranted(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasNotif = notifGranted(context)
        if (hasNotif) startPush(context)
    }

    fun enablePush() {
        when {
            hasNotif -> startPush(context)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> openNotifSettings(context)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) hasNotif = notifGranted(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("方程式快讯") },
                actions = {
                    IconButton(
                        onClick = { context.startActivity(Intent(context, SettingsActivity::class.java)) },
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = "设置")
                    }
                },
            )
        },
    ) { inner ->
        Column(modifier = Modifier.fillMaxSize().padding(inner)) {
            when {
                !enabled -> NoticeCard(
                    title = "后台推送未开启",
                    body = "开启后才会接收方程式新闻的实时快讯。",
                    actionLabel = "开启",
                    onAction = ::enablePush,
                )
                !hasNotif -> NoticeCard(
                    title = "未授予通知权限",
                    body = "没有通知权限就收不到推送。",
                    actionLabel = "授权",
                    onAction = ::enablePush,
                )
                status != "已连接" -> StatusStrip(status)
            }

            if (items.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "还没有快讯",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items, key = { it.id }) { NewsRow(it) }
                }
            }
        }
    }
}
