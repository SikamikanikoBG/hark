package io.github.sikamikanikobg.hark.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sikamikanikobg.hark.R
import io.github.sikamikanikobg.hark.audio.MomentKind
import io.github.sikamikanikobg.hark.data.Moment
import io.github.sikamikanikobg.hark.data.Night
import io.github.sikamikanikobg.hark.hark
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun Journal(nights: List<Night>, onNight: (String) -> Unit) = Column(Modifier.fillMaxSize()) {
    Top(stringResource(R.string.tab_journal))
    if (nights.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.journal_empty), style = T.body.copy(color = H.ink2)) }
    else LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 20.dp)) {
        items(nights, key = { it.id }) { NightRow(it) { onNight(it.id) } }
    }
}

@Composable
private fun NightRow(n: Night, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(cardShape).background(H.card).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text("${n.score}", style = T.title, modifier = Modifier.width(52.dp))
    Column(Modifier.weight(1f)) {
        Text(dayName(n.day), style = T.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull("${hm(n.snoreMs)} (${Math.round(n.share * 100)}%)", n.pauses.takeIf { it > 0 }?.let { "${stringResource(R.string.pause).lowercase()} ×$it" }).joinToString("  "),
            style = T.label.copy(color = H.ink2), maxLines = 1,
        )
        Spacer(Modifier.height(8.dp))
        Mix(n)
    }
}

/** The recorded night as one bar: light, loud, very loud, and the quiet rest. */
@Composable
private fun Mix(n: Night) = Row(Modifier.fillMaxWidth().height(6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
    val all = n.recordedMs.coerceAtLeast(1).toFloat()
    listOf(n.lightMs to H.light, n.loudMs to H.loud, n.veryLoudMs to H.veryLoud, (n.recordedMs - n.snoreMs) to H.raised).forEach { (ms, c) ->
        if (ms / all > 0.005f) Box(Modifier.weight(ms / all).height(6.dp).background(c, CircleShape))
    }
}

@Composable
fun NightScreen(id: String, onBack: () -> Unit) {
    val app = LocalContext.current.hark
    val dao = app.db.nights()
    val night by remember(id) { dao.night(id) }.collectAsStateWithLifecycle(null)
    val minutes by remember(id) { dao.minutes(id) }.collectAsStateWithLifecycle(emptyList())
    val moments by remember(id) { dao.moments(id) }.collectAsStateWithLifecycle(emptyList())
    val player = rememberPlayer()
    var deleting by remember { mutableStateOf(false) }
    val n = night ?: return
    val edit: ((Night) -> Night) -> Unit = { change -> app.scope.launch { app.nights.edit(id, change) } }

    Column(Modifier.fillMaxSize().imePadding()) {
        Top(dayTitle(n.day), onBack, Icons.AutoMirrored.Rounded.ArrowBack) { Tap(Icons.Rounded.Delete, stringResource(R.string.delete_night)) { deleting = true } }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${n.score}", style = T.huge)
                Column(Modifier.padding(start = 18.dp)) {
                    Text(stringResource(verdict(n.score)), style = T.title)
                    Text("${stringResource(R.string.score)}, 0-100", style = T.label.copy(color = H.ink2))
                }
            }
            Card {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Figure(stringResource(R.string.snoring), hm(n.snoreMs), stringResource(R.string.of_night, Math.round(n.share * 100)))
                    Figure(stringResource(R.string.recorded), hm(n.recordedMs), n.batteryUsed?.let { stringResource(R.string.battery_used, it) } ?: stringResource(R.string.on_charger))
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Figure(stringResource(R.string.loudest), if (n.peakDb > 0) "${Math.round(n.peakDb)} dB" else "0", if (n.avgSnoreDb > 0) stringResource(R.string.average, Math.round(n.avgSnoreDb)) else null)
                    Figure(stringResource(R.string.pauses), "${n.pauses}", if (n.pauses == 0) stringResource(R.string.pauses_none) else stringResource(R.string.pauses_longest, n.longestPauseMs / 1000), if (n.pauses > 0) H.pause else null)
                }
                val more = listOfNotNull(
                    n.coughs.takeIf { it > 0 }?.let { stringResource(R.string.coughs, it) },
                    n.lostMs.takeIf { it > 120_000 }?.let { stringResource(R.string.lost_time, hm(it)) },
                    if (n.cutOff) stringResource(R.string.cut_off) else null,
                )
                if (more.isNotEmpty()) Text(more.joinToString("\n"), style = T.label.copy(color = H.ink2), modifier = Modifier.padding(top = 16.dp))
            }
            if (minutes.isNotEmpty()) Card {
                Text(stringResource(R.string.timeline), style = T.head)
                Skyline(n, minutes, moments, Modifier.padding(top = 4.dp))
                LoudnessLegend(n.pauses > 0, n.talks > 0)
            }
            val pauses = moments.filter { it.kind == MomentKind.PAUSE }
            val snores = moments.filter { it.kind == MomentKind.SNORE }
            val talks = moments.filter { it.kind == MomentKind.TALK }
            if (pauses.isNotEmpty()) Card {
                Text(stringResource(R.string.moments_pauses), style = T.head)
                Text(stringResource(R.string.pauses_note), style = T.label.copy(color = H.ink2), modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
                Clips(n, pauses.sortedByDescending { it.durationMs }, player)
            }
            if (talks.isNotEmpty()) Card {
                Text(stringResource(R.string.talk), style = T.head)
                Text(stringResource(R.string.talk_note), style = T.label.copy(color = H.ink2), modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
                Clips(n, talks, player)
            }
            Card {
                Text(stringResource(R.string.moments), style = T.head)
                if (snores.isEmpty()) Text(stringResource(R.string.moments_none), style = T.label.copy(color = H.ink2), modifier = Modifier.padding(top = 6.dp))
                Clips(n, snores.sortedByDescending { it.db }, player)
            }
            Card {
                Text(stringResource(R.string.feeling), style = T.head, modifier = Modifier.padding(bottom = 12.dp))
                val names = listOf(R.string.feel_1, R.string.feel_2, R.string.feel_3, R.string.feel_4, R.string.feel_5)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    names.forEachIndexed { i, name ->
                        val on = n.feeling == i + 1
                        Column(
                            Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).clickable(role = Role.RadioButton) { edit { it.copy(feeling = if (on) null else i + 1) } }.padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.size(40.dp).background(if (on) H.lamp else H.raised, CircleShape), contentAlignment = Alignment.Center) { Text("${i + 1}", style = T.body.copy(color = if (on) H.onLamp else H.ink)) }
                            Text(stringResource(name), style = T.small.copy(color = if (on) H.ink else H.ink2, fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp)), maxLines = 1, softWrap = false, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                NoteField(n, edit)
            }
            Card {
                Text(stringResource(R.string.marks), style = T.head, modifier = Modifier.padding(bottom = 12.dp))
                FactorChips(n.factorList.toSet()) { v -> edit { it.copy(factors = v.joinToString(",")) } }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        text = { Text(stringResource(R.string.delete_sure), style = T.body) },
        confirmButton = { Quiet(stringResource(R.string.delete), color = H.pause) { deleting = false; onBack(); app.scope.launch { app.nights.delete(n) } } },
        dismissButton = { Quiet(stringResource(R.string.cancel), color = H.ink2) { deleting = false } },
    )
}

@Composable
private fun NoteField(n: Night, edit: ((Night) -> Night) -> Unit) {
    var text by remember(n.id) { mutableStateOf(n.note) }
    val latest by rememberUpdatedState(text)
    // Saved when he leaves the page, not at every letter.
    DisposableEffect(n.id) { val before = n.note; onDispose { if (latest != before) edit { it.copy(note = latest.trim()) } } }
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), textStyle = T.body, label = { Text(stringResource(R.string.note)) }, placeholder = { Text(stringResource(R.string.note_hint)) }, shape = cardShape)
}

@Composable
private fun Clips(n: Night, moments: List<Moment>, player: Player) {
    val app = LocalContext.current.hark
    var all by remember { mutableStateOf(false) }
    var heard by remember { mutableStateOf<Long?>(null) }
    (if (all) moments else moments.take(5)).forEach { m ->
        val on = player.playing == m.id
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).defaultMinSize(minHeight = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            if (m.clip != null) Box(
                Modifier.size(48.dp).clip(CircleShape).background(if (on) H.lamp else H.raised).clickable(role = Role.Button) { player.toggle(m.id, File(app.nights.clips, m.clip)) },
                contentAlignment = Alignment.Center,
            ) { Icon(if (on) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, stringResource(if (on) R.string.stop else R.string.play), tint = if (on) H.onLamp else H.ink) }
            else Spacer(Modifier.size(48.dp))
            Column(Modifier.width(74.dp).padding(start = 12.dp)) {
                Text(n.at(m.atMs), style = T.label, maxLines = 1)
                Text(if (m.kind != MomentKind.SNORE) stringResource(R.string.sec, Math.round(m.durationMs / 1000f)) else "${Math.round(m.db)} dB", style = T.small.copy(color = H.ink2))
            }
            if (m.clip != null) {
                val wave = remember(m.wave) { m.wave.split(',').mapNotNull { it.toFloatOrNull() } }
                Wave(wave, if (on) player.progress else 0f, when (m.kind) { MomentKind.PAUSE -> H.pause; MomentKind.TALK -> H.talk; MomentKind.SNORE -> H.of(m.db) }, Modifier.weight(1f))
                Tap(if (m.starred) Icons.Rounded.Star else Icons.Rounded.StarBorder, stringResource(R.string.keep), tint = if (m.starred) H.lamp else H.ink3) { app.scope.launch { app.db.nights().update(m.copy(starred = !m.starred)) } }
            } else Text(stringResource(R.string.clip_gone), style = T.small.copy(color = H.ink3), modifier = Modifier.weight(1f))
        }
        // Once he has listened to it he knows better than the phone.
        if (m.kind != MomentKind.SNORE && (on || heard == m.id)) {
            LaunchedEffect(m.id) { heard = m.id }
            Quiet(stringResource(R.string.it_is_snoring)) { player.stop(); app.scope.launch { app.nights.itIsSnoring(m) } }
        }
    }
    if (moments.size > 5 && !all) Quiet("+${moments.size - 5}") { all = true }
}
