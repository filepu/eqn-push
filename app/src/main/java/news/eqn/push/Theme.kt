package news.eqn.push

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF1B5FD0),
    secondary = Color(0xFF0B1F3A),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8FB8FF),
    secondary = Color(0xFFFFC83D),
)

@Composable
fun EqnPushTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        content = content,
    )
}
