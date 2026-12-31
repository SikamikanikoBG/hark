package io.github.sikamikanikobg.hark.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.sikamikanikobg.hark.R
import io.github.sikamikanikobg.hark.data.Effect
import io.github.sikamikanikobg.hark.data.Night
import io.github.sikamikanikobg.hark.data.effects
import io.github.sikamikanikobg.hark.data.short
import io.github.sikamikanikobg.hark.hark
import io.github.sikamikanikobg.hark.report.Reports
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private fun signed(d: Double) = if (d.roundToInt() == 0) "0" else (if (d > 0) "+" else "−") + Math.abs(d.roundToInt())

@Composable
fun Trends(all: List<Night>, onNight: (String) -> Unit) = Column(Modifier.fillMaxSize()) {
    val app = LocalContext.current.hark
    var days by rememberSaveable { mutableIntStateOf(30) }
    var picked by remember { mutableStateOf<Night?>(null) }
    Top(stringResource(R.string.tab_trends))
    val nights = remember(all) { all.filter { !it.short } }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (nights.size < 2) { Card { Text(stringResource(R.string.trend_empty), style = T.body.copy(color = H.ink2)) } }
        else {
            Segments(listOf(14, 30, 90).map { it to stringResource(R.string.days_n, it) }, days) { days = it; picked = null }
            val last = nights.first().day
            val now = nights.filter { it.day.isAfter(last.minusDays(days.toLong())) }
            val before = nights.filter { !it.day.isAfter(last.minusDays(days.toLong())) && it.day.isAfter(last.minusDays(days * 2L)) }
            Card {
                Text(stringResource(R.string.trend_score), style = T.head, modifier = Modifier.padding(bottom = 14.dp))
                ScoreColumns(nights, days, picked?.id) { picked = if (picked?.id == it.id) null else it }
                picked?.let { n ->
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp).background(H.raised, cardShape).clickable { onNight(n.id) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(dayName(n.day), style = T.body)
                            Text("${stringResource(R.string.snoring)} ${hm(n.snoreMs)}", style = T.label.copy(color = H.ink2))
                        }
                        Text("${n.score}", style = T.title)
                    }
                }
            }
            Card {
                Text(stringResource(R.string.per_night), style = T.head, modifier = Modifier.padding(bottom = 12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Figure(stringResource(R.string.avg_score), "${now.map { it.score }.average().roundToInt()}")
                    Figure(stringResource(R.string.avg_snoring), hm(now.map { it.snoreMs }.average().toLong()))
                    Figure(stringResource(R.string.avg_pauses), "%.1f".format(now.map { it.pauses }.average()))
                }
                if (before.size >= 4) Text(stringResource(R.string.against_before, signed(now.map { it.score }.average() - before.map { it.score }.average())), style = T.label.copy(color = H.ink2), modifier = Modifier.padding(top = 14.dp))
            }
            Card {
                Text(stringResource(R.string.what_matters), style = T.head)
                val list = remember(nights) { effects(nights) }
                if (list.none { it.enough }) Text(stringResource(R.string.what_empty, Effect.MIN_NIGHTS), style = T.label.copy(color = H.ink2), modifier = Modifier.padding(top = 6.dp))
                list.forEach { EffectRow(it, list.filter { e -> e.enough }.maxOfOrNull { e -> Math.abs(e.change) } ?: 1.0) }
                if (list.any { it.enough }) Text(stringResource(R.string.effect_note), style = T.small.copy(color = H.ink3), modifier = Modifier.padding(top = 14.dp))
            }
        }
        if (all.isNotEmpty()) Card {
            val ctx = LocalContext.current
            @Composable fun line(title: Int, text: Int, go: () -> Unit) = Column(Modifier.fillMaxWidth().clickable(onClick = go).padding(vertical = 8.dp)) {
                Text(stringResource(title), style = T.body.copy(color = H.lamp)); Text(stringResource(text), style = T.label.copy(color = H.ink2))
            }
            line(R.string.report, R.string.report_text) { app.scope.launch { Reports.sharePdf(ctx, all) } }
            line(R.string.csv, R.string.csv_text) { app.scope.launch { Reports.shareCsv(ctx, all) } }
        }
        Spacer(Modifier.height(20.dp))
    }
}

/** Less snoring to the left, more to the right. */
@Composable
private fun EffectRow(e: Effect, biggest: Double) = Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(e.factor.label), style = T.body, modifier = Modifier.weight(1f), maxLines = 1)
        Text(if (e.enough) signed(e.change) else stringResource(R.string.effect_few), style = if (e.enough) T.head else T.label.copy(color = H.ink3))
    }
    if (e.enough && e.change.roundToInt() != 0) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        val w = (Math.abs(e.change) / biggest).toFloat().coerceIn(0.02f, 1f)
        val less = e.change < 0
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) { if (less) Box(Modifier.fillMaxWidth(w).height(8.dp).background(H.good, androidx.compose.foundation.shape.RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp))) }
        Row(Modifier.weight(1f)) { if (!less) Box(Modifier.fillMaxWidth(w).height(8.dp).background(H.loud, androidx.compose.foundation.shape.RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))) }
    }
    Text(stringResource(R.string.effect_nights, e.nWith, e.nWithout), style = T.small.copy(color = H.ink3))
}
