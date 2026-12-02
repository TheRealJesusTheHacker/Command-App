package net.sentinelsafeguard.app.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import net.sentinelsafeguard.app.data.DesktopStore
import net.sentinelsafeguard.app.ui.theme.SentinelTheme

/**
 * Desktop 1.1.0: the window now wears the phone's own Emerald
 * Depth system (the ui.theme port of the APK Theme.kt) — the
 * 1.0.x hand-rolled near-black/emerald scheme that merely
 * resembled it is gone. Same values, same tiers, zero purple.
 */
@Composable
fun CommandDesktopTheme(content: @Composable () -> Unit) {
    SentinelTheme {
        // F1 (hunt 2026-11-14): paint the scheme background at the
        // root. Without this Surface the window kept the default
        // white background and the dark theme's light text (and
        // the sign-in passphrase dots) rendered pale-on-white.
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            content = content,
        )
    }
}

fun main() = application {
    val store = DesktopStore()
    Window(
        onCloseRequest = ::exitApplication,
        title = "Command App",
        icon = painterResource("images/sentinel_logo.jpg"),
        state = rememberWindowState(width = 1280.dp, height = 820.dp),
    ) {
        CommandDesktopTheme {
            DesktopApp(store)
        }
    }
}
