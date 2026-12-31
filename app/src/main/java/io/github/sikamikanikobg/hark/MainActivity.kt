package io.github.sikamikanikobg.hark

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sikamikanikobg.hark.night.NightService
import io.github.sikamikanikobg.hark.sync.Sync
import io.github.sikamikanikobg.hark.ui.H
import io.github.sikamikanikobg.hark.ui.HarkTheme
import io.github.sikamikanikobg.hark.ui.Journal
import io.github.sikamikanikobg.hark.ui.NightScreen
import io.github.sikamikanikobg.hark.ui.Quiet
import io.github.sikamikanikobg.hark.ui.Recording
import io.github.sikamikanikobg.hark.ui.SettingsScreen
import io.github.sikamikanikobg.hark.ui.T
import io.github.sikamikanikobg.hark.ui.Tonight
import io.github.sikamikanikobg.hark.ui.Trends
import io.github.sikamikanikobg.hark.ui.connect
import io.github.sikamikanikobg.hark.update.UpdateJob
import io.github.sikamikanikobg.hark.update.Updater
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var link by mutableStateOf<Pair<String, String>?>(null)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        if (state == null) take(intent)
        setContent { HarkTheme { Root() } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); take(intent) }
    private fun take(i: Intent) { i.data?.let { link = Sync.fromLink(it) } }

    override fun onStart() { super.onStart(); hark.visible = true; hark.scope.launch { Updater.check() } }
    override fun onStop() { super.onStop(); hark.visible = false; if (!isChangingConfigurations) UpdateJob.now(this) }

    @androidx.compose.runtime.Composable
    private fun Root() {
        val listening by NightService.state.collectAsStateWithLifecycle()
        val finished by NightService.finished.collectAsStateWithLifecycle()
        val nights by remember { hark.db.nights().nights() }.collectAsStateWithLifecycle(null)
        var tab by rememberSaveable { mutableStateOf(0) }
        /** "" = none, "settings", or a night's id. */
        var page by rememberSaveable { mutableStateOf("") }
        LaunchedEffect(finished) {
            when (val f = finished) { null -> return@LaunchedEffect; "" -> Toast.makeText(this@MainActivity, R.string.too_short, Toast.LENGTH_LONG).show(); else -> page = f }
            NightService.finished.value = null
        }
        listening?.let { Recording(it); return }
        BackHandler(page.isNotEmpty() || tab != 0) { if (page.isNotEmpty()) page = "" else tab = 0 }
        val list = nights ?: return Box(Modifier.fillMaxSize().background(H.night))
        Column(Modifier.fillMaxSize().background(H.night).statusBarsPadding()) {
            AnimatedContent(page to tab, Modifier.weight(1f), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "page") { (p, t) ->
                when {
                    p == "settings" -> SettingsScreen { page = "" }
                    p.isNotEmpty() -> NightScreen(p) { page = "" }
                    t == 0 -> Tonight(list.firstOrNull(), { page = it }) { page = "settings" }
                    t == 1 -> Journal(list) { page = it }
                    else -> Trends(list) { page = it }
                }
            }
            if (page.isEmpty()) NavigationBar(containerColor = H.night, tonalElevation = 0.dp) {
                listOf(Icons.Rounded.Bedtime to R.string.tab_tonight, Icons.Rounded.CalendarMonth to R.string.tab_journal, Icons.Rounded.Insights to R.string.tab_trends).forEachIndexed { i, (icon, name) ->
                    NavigationBarItem(
                        tab == i, { tab = i }, { Icon(icon, null) }, label = { Text(stringResource(name), style = T.small.copy(color = androidx.compose.ui.graphics.Color.Unspecified)) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = H.lamp, selectedTextColor = H.ink, indicatorColor = H.raised, unselectedIconColor = H.ink3, unselectedTextColor = H.ink3),
                    )
                }
            } else Box(Modifier.navigationBarsPadding())
        }
        link?.let { (url, token) ->
            AlertDialog(
                onDismissRequest = { link = null },
                title = { Text(stringResource(R.string.connect_ask, Uri.parse(url).host ?: url), style = T.head) },
                text = { Text(stringResource(R.string.set_server_text), style = T.label.copy(color = H.ink2)) },
                confirmButton = { Quiet(stringResource(R.string.connect)) { link = null; page = "settings"; hark.scope.launch { connect(hark, url, token) } } },
                dismissButton = { Quiet(stringResource(R.string.cancel), color = H.ink2) { link = null } },
            )
        }
    }
}
