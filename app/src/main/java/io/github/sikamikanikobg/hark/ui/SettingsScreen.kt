package io.github.sikamikanikobg.hark.ui

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sikamikanikobg.hark.BuildConfig
import io.github.sikamikanikobg.hark.R
import io.github.sikamikanikobg.hark.hark
import io.github.sikamikanikobg.hark.night.Reminder
import io.github.sikamikanikobg.hark.sync.Sync
import io.github.sikamikanikobg.hark.update.Updater
import kotlinx.coroutines.launch
import java.time.ZoneId

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.hark
    val s by app.prefs.flow.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val zone = ZoneId.systemDefault().id
    Column(Modifier.fillMaxSize().imePadding()) {
        Top(stringResource(R.string.settings), onBack, Icons.AutoMirrored.Rounded.ArrowBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            UpdateCard()
            Card {
                Text(stringResource(R.string.set_reminder), style = T.head)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (s.reminder < 0) stringResource(R.string.set_off) else "%02d:%02d".format(s.reminder / 60, s.reminder % 60), style = T.figure, modifier = Modifier.weight(1f))
                    if (s.reminder >= 0) Quiet(stringResource(R.string.set_off), color = H.ink2) { app.prefs.set { it.copy(reminder = -1) }; Reminder.set(ctx) }
                    Tap(androidx.compose.material.icons.Icons.Rounded.Schedule, stringResource(R.string.set_reminder), tint = H.lamp) {
                        val at = if (s.reminder < 0) 23 * 60 else s.reminder
                        TimePickerDialog(ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, h, m -> app.prefs.set { it.copy(reminder = h * 60 + m) }; Reminder.set(ctx) }, at / 60, at % 60, DateFormat.is24HourFormat(ctx)).show()
                    }
                }
            }
            Card {
                Text(stringResource(R.string.set_keep), style = T.head)
                Text(stringResource(R.string.set_keep_text), style = T.label.copy(color = H.ink2), modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
                Segments(listOf(30 to stringResource(R.string.keep_days, 30), 90 to stringResource(R.string.keep_days, 90), 0 to stringResource(R.string.keep_ever)), s.keepClips) { v -> app.prefs.set { it.copy(keepClips = v) } }
            }
            Card {
                Text(stringResource(R.string.talk), style = T.head)
                Text(stringResource(R.string.set_talk_text), style = T.label.copy(color = H.ink2), modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
                Segments(listOf(true to stringResource(R.string.set_talk_on), false to stringResource(R.string.set_talk_off)), s.talk) { v -> app.prefs.set { it.copy(talk = v) } }
            }
            Card {
                Text(stringResource(R.string.set_server), style = T.head)
                Text(stringResource(R.string.set_server_text), style = T.label.copy(color = H.ink2), modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
                var url by remember(s.serverUrl) { mutableStateOf(s.serverUrl) }
                var token by remember(s.serverToken) { mutableStateOf(s.serverToken) }
                val bad = url.isNotBlank() && !Sync.allowed(url.trim())
                OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), singleLine = true, textStyle = T.body, label = { Text(stringResource(R.string.set_url)) }, isError = bad, supportingText = if (bad) { { Text(stringResource(R.string.set_bad_url)) } } else null)
                OutlinedTextField(token, { token = it }, Modifier.fillMaxWidth().padding(top = 6.dp), singleLine = true, textStyle = T.body, label = { Text(stringResource(R.string.set_token)) }, visualTransformation = PasswordVisualTransformation())
                when {
                    s.serverUrl.isEmpty() -> Unit
                    s.syncError.isNotEmpty() -> Text(stringResource(R.string.not_synced, s.syncError), style = T.label.copy(color = H.pause), modifier = Modifier.padding(top = 10.dp))
                    s.lastSync > 0 -> Text(stringResource(R.string.synced, clock(s.lastSync, zone)), style = T.label.copy(color = H.good), modifier = Modifier.padding(top = 10.dp))
                }
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (url.isNotBlank() && !bad) Lamp(stringResource(R.string.set_save)) { scope.launch { connect(app, url.trim(), token.trim()) } }
                    if (s.serverUrl.isNotEmpty()) Quiet(stringResource(R.string.set_disconnect), color = H.ink2) { app.prefs.set { it.copy(serverUrl = "", serverToken = "", syncError = "", lastSync = 0) } }
                }
            }
            Updates()
            Card {
                Text(stringResource(R.string.set_about), style = T.head)
                Text(stringResource(R.string.about_text), style = T.label.copy(color = H.ink2), modifier = Modifier.padding(top = 6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Hark ${BuildConfig.VERSION_NAME}", style = T.label.copy(color = H.ink3), modifier = Modifier.weight(1f))
                    Quiet(stringResource(R.string.source)) { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/SikamikanikoBG/hark"))) }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** A new server gets every night there is, not only those to come. */
suspend fun connect(app: io.github.sikamikanikobg.hark.App, url: String, token: String) {
    app.prefs.set { it.copy(serverUrl = url, serverToken = token, syncError = "", lastSync = 0) }
    app.db.nights().allDirty()
    if (Sync.run(app) != null) io.github.sikamikanikobg.hark.sync.SyncJob.now(app)
}

@Composable
private fun Updates() = Card {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var look by remember { mutableIntStateOf(0) }
    var said by remember { mutableStateOf<Int?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { look++ }
    val can = remember(look) { Updater.canInstall(ctx) }
    Text(stringResource(R.string.set_updates), style = T.head)
    Text(stringResource(R.string.set_updates_text), style = T.label.copy(color = H.ink2), modifier = Modifier.padding(top = 4.dp))
    said?.let { Text(stringResource(it), style = T.label, modifier = Modifier.padding(top = 8.dp)) }
    Row {
        if (!can) Quiet(stringResource(R.string.set_updates_allow)) { Updater.askToInstall(ctx) }
        Quiet(stringResource(R.string.check_now), color = if (can) H.lamp else H.ink2) {
            scope.launch { val ok = Updater.check(); said = if (!ok) R.string.check_failed else if (Updater.available.value == null) R.string.up_to_date else null }
        }
    }
}

@Composable
fun UpdateCard() {
    val ctx = LocalContext.current
    val r by Updater.available.collectAsStateWithLifecycle()
    val progress by Updater.progress.collectAsStateWithLifecycle()
    val error by Updater.error.collectAsStateWithLifecycle()
    val release = r ?: return
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.update_ready, release.version_name), style = T.body)
                Text(error ?: release.notes, style = T.label.copy(color = if (error != null) H.pause else H.ink2), maxLines = 3)
            }
            val p = progress
            if (p != null) Text(stringResource(R.string.updating, (p * 100).toInt()), style = T.label.copy(color = H.ink2))
            else Quiet(stringResource(R.string.update_now)) { if (Updater.canInstall(ctx)) ctx.hark.scope.launch { Updater.install(ctx.hark) } else Updater.askToInstall(ctx) }
        }
    }
}
