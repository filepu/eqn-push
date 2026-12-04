package news.eqn.push

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import news.eqn.push.notify.Notifier
import news.eqn.push.service.EqnPushService
import news.eqn.push.ui.SettingsCard
import news.eqn.push.ui.batteryUnrestricted
import news.eqn.push.ui.notifGranted
import news.eqn.push.ui.openNotifSettings
import news.eqn.push.ui.openTtsSettings
import news.eqn.push.ui.requestBattery
import news.eqn.push.ui.startPush
import news.eqn.push.ui.stopPush
import news.eqn.push.tts.TtsSpeaker

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { EqnPushTheme { SettingsScreen(onBack = { finish() }) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val enabled by NewsStore.enabled.collectAsState()
    val status by EqnPushService.status.collectAsState()
    val coins by NewsStore.coins.collectAsState()
    val keyword by NewsStore.keyword.collectAsState()
    val sound by NewsStore.sound.collectAsState()
    val tts by NewsStore.tts.collectAsState()
    val ttsRate by NewsStore.ttsRate.collectAsState()

    var hasNotif by remember { mutableStateOf(notifGranted(context)) }
    var batteryOk by remember { mutableStateOf(batteryUnrestricted(context)) }

    // 试听用的独立引擎实例，离开设置页就释放。
    val tester = remember { TtsSpeaker(context) }
    DisposableEffect(Unit) {
        tester.start()
        onDispose { tester.shutdown() }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasNotif = notifGranted(context)
        if (hasNotif) startPush(context)
    }

    fun requestNotif() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotifSettings(context)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotif = notifGranted(context)
                batteryOk = batteryUnrestricted(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                SettingsCard("推送") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("后台推送")
                            Text(
                                if (enabled) status else "已关闭",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = enabled,
                            onCheckedChange = { want ->
                                if (!want) stopPush(context) else if (hasNotif) startPush(context) else requestNotif()
                            },
                        )
                    }
                }
            }

            if (!hasNotif) {
                item {
                    SettingsCard("通知权限") {
                        Text(
                            "没有通知权限就收不到快讯推送。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = ::requestNotif) { Text("授权") }
                            OutlinedButton(onClick = { openNotifSettings(context) }) { Text("去系统设置") }
                        }
                    }
                }
            }

            if (!batteryOk) {
                item {
                    SettingsCard("电池优化") {
                        Text(
                            "建议把本应用设为「无限制 / 允许后台运行」，否则系统可能杀掉后台连接。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(onClick = { requestBattery(context) }) { Text("去设置") }
                    }
                }
            }

            item {
                SettingsCard("过滤与提醒") {
                    OutlinedTextField(
                        value = coins,
                        onValueChange = NewsStore::setCoins,
                        label = { Text("只看这些币种（逗号分隔，留空=全部）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = keyword,
                        onValueChange = NewsStore::setKeyword,
                        label = { Text("标题包含关键词（留空=全部）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("响铃 + 震动", modifier = Modifier.weight(1f))
                        Switch(checked = sound, onCheckedChange = NewsStore::setSound)
                    }
                }
            }

            item {
                SettingsCard("语音播报") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("朗读快讯标题")
                            Text(
                                "用手机自带的 TTS 引擎",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = tts, onCheckedChange = NewsStore::setTts)
                    }
                    if (tts) {
                        Text(
                            "语速 ${"%.1f".format(ttsRate)}×",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Slider(
                            value = ttsRate,
                            onValueChange = NewsStore::setTtsRate,
                            valueRange = 0.6f..1.6f,
                            steps = 9,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                tester.speakWhenReady("这是方程式快讯的语音播报测试")
                            }) { Text("试听") }
                            OutlinedButton(onClick = { openTtsSettings(context) }) {
                                Text("系统语音设置")
                            }
                        }
                        Text(
                            "没声音时点「系统语音设置」检查是否装了中文语音包。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                SettingsCard("工具") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                Notifier.showTest(context)
                                // 测通知顺带测语音；念的就是通知正文，不用等真的来一条快讯
                                if (tts) tester.speakWhenReady(Notifier.TEST_TEXT)
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("发测试通知") }
                        OutlinedButton(
                            onClick = { NewsStore.clearHistory() },
                            modifier = Modifier.weight(1f),
                        ) { Text("清空信息流") }
                    }
                }
            }

            item {
                SettingsCard("关于") {
                    Text(
                        "数据来源：EquationNews 方程式新闻（eqn.news）公开接口。" +
                            "内容由对方自动采集、翻译和总结，可能有误，不构成投资建议。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "版本 ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
