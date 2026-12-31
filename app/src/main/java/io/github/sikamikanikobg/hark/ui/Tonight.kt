package io.github.sikamikanikobg.hark.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Settings as Gear
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sikamikanikobg.hark.R
import io.github.sikamikanikobg.hark.data.Night
import io.github.sikamikanikobg.hark.hark
import io.github.sikamikanikobg.hark.night.Listening
import io.github.sikamikanikobg.hark.night.NightService
import kotlinx.coroutines.delay
import java.time.ZoneId

fun Context.has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
private fun Context.unlimited() = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

@SuppressLint("BatteryLife") // sideloaded, and recording all night is the one thing it does
@Composable
fun Tonight(last: Night?, onNight: (String) -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.hark.prefs
    val s by prefs.flow.collectAsStateWithLifecycle()
    var look by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { look++ }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        look++
        // Refused for good: Android shows no question any more, only its settings page does.
        if (!ok) ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
    }
    val mic = remember(look) { ctx.has(Manifest.permission.RECORD_AUDIO) }
    val notices = remember(look) { Build.VERSION.SDK_INT < 33 || ctx.has(Manifest.permission.POST_NOTIFICATIONS) }
    val battery = remember(look) { ctx.unlimited() }

    Column(Modifier.fillMaxSize()) {
        Top(stringResource(R.string.app_name)) { Tap(Icons.Rounded.Gear, stringResource(R.string.settings), onClick = onSettings) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            UpdateCard()
            if (last != null) LastNight(last) { onNight(last.id) }
            else Card {
                Text(stringResource(R.string.first_title), style = T.title)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.first_text), style = T.body.copy(color = H.ink2))
            }
            if (!mic) Need(R.string.need_mic, R.string.need_mic_text) { ask.launch(Manifest.permission.RECORD_AUDIO) }
            else if (!notices) Need(R.string.need_notices, R.string.need_notices_text) { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
            else if (!battery) Need(R.string.need_battery, R.string.need_battery_text) {
                ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
            }
            Card {
                Text(stringResource(R.string.tonight_marks), style = T.head, modifier = Modifier.padding(bottom = 12.dp))
                FactorChips(s.tonight) { v -> prefs.set { it.copy(tonight = v) } }
            }
            Spacer(Modifier.height(4.dp))
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Lamp(stringResource(R.string.good_night), Modifier.fillMaxWidth().height(60.dp), Icons.Rounded.Bedtime) {
                if (mic) NightService.start(ctx) else ask.launch(Manifest.permission.RECORD_AUDIO)
            }
            Text(stringResource(R.string.start_hint), style = T.small.copy(color = H.ink3), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

@Composable
private fun Need(title: Int, text: Int, onAllow: () -> Unit) = Row(Modifier.fillMaxWidth().outlined().padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(stringResource(title), style = T.body)
        Text(stringResource(text), style = T.label.copy(color = H.ink2))
    }
    Quiet(stringResource(R.string.allow), onClick = onAllow)
}

@Composable
private fun LastNight(n: Night, onClick: () -> Unit) {
    val dao = LocalContext.current.hark.db.nights()
    val minutes by remember(n.id) { dao.minutes(n.id) }.collectAsStateWithLifecycle(emptyList())
    val moments by remember(n.id) { dao.moments(n.id) }.collectAsStateWithLifecycle(emptyList())
    Card(Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(if (n.day == java.time.LocalDate.now()) stringResource(R.string.last_night) else dayName(n.day), style = T.label.copy(color = H.ink2))
                Text(stringResource(verdict(n.score)), style = T.title, modifier = Modifier.padding(top = 2.dp))
                Text("${hm(n.snoreMs)}, ${stringResource(R.string.of_night, Math.round(n.share * 100))}", style = T.label.copy(color = H.ink2), modifier = Modifier.padding(top = 4.dp))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${n.score}", style = T.huge.copy(fontSize = androidx.compose.ui.unit.TextUnit(52f, androidx.compose.ui.unit.TextUnitType.Sp), lineHeight = androidx.compose.ui.unit.TextUnit(54f, androidx.compose.ui.unit.TextUnitType.Sp)))
                Text(stringResource(R.string.score), style = T.small.copy(color = H.ink3))
            }
        }
        Spacer(Modifier.height(10.dp))
        if (minutes.isNotEmpty()) Skyline(n, minutes, moments, scrub = false)
    }
}

/** Almost nothing on a black screen: most of its life nobody looks at it. */
@Composable
fun Recording(l: Listening) {
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var sure by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1_000) } }
    LaunchedEffect(sure) { if (sure) { delay(4_000); sure = false } }
    val zone = ZoneId.systemDefault().id
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val glow = ((l.levelDb - 30f) / 45f).coerceIn(0.08f, 1f)
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf((if (l.snoring) H.lamp else H.light).copy(alpha = 0.22f * glow), Color.Transparent))))
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            Text(clock(now, zone), style = T.clock.copy(color = H.ink2), maxLines = 1)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.listening_title), style = T.body.copy(color = H.ink3))
            Text(stringResource(R.string.listening_since, clock(l.startMs, zone)), style = T.label.copy(color = H.ink3))
            Spacer(Modifier.height(28.dp))
            if (l.problem) Text(stringResource(R.string.mic_problem), style = T.label.copy(color = H.pause))
            else {
                if (l.levelDb > 0) Text(stringResource(R.string.room_level, Math.round(l.levelDb)), style = T.label.copy(color = H.ink3))
                if (l.snoreMs > 60_000) Text(stringResource(R.string.snored_so_far, hm(l.snoreMs)), style = T.label.copy(color = H.ink3))
            }
            Spacer(Modifier.weight(1f))
            // Two taps: a sleeve or a cat should not end the night.
            Box(
                Modifier.fillMaxWidth().height(60.dp).background(if (sure) H.lamp else H.raised, androidx.compose.foundation.shape.CircleShape)
                    .clickable { if (sure) NightService.stop(ctx) else sure = true },
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(if (sure) R.string.stop_sure else R.string.wake_up), style = T.body.copy(color = if (sure) H.onLamp else H.ink)) }
        }
    }
}
