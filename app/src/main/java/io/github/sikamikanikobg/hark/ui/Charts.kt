package io.github.sikamikanikobg.hark.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.sikamikanikobg.hark.R
import io.github.sikamikanikobg.hark.audio.MomentKind
import io.github.sikamikanikobg.hark.data.MinuteRow
import io.github.sikamikanikobg.hark.data.Moment
import io.github.sikamikanikobg.hark.data.Night
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

private const val LOW_DB = 32f
private const val HIGH_DB = 78f

private fun of(kind: MomentKind) = if (kind == MomentKind.TALK) H.talk else H.pause

private fun DrawScope.column(x: Float, w: Float, base: Float, h: Float, color: Color) {
    val r = CornerRadius(minOf(4.dp.toPx(), w / 2, h))
    drawPath(Path().apply { addRoundRect(RoundRect(Rect(x, base - h, x + w, base), topLeft = r, topRight = r)) }, color)
}

private class Bar(val from: Int, val to: Int, val snoreMs: Long, val db: Float)

/**
 * The night as a skyline: each column a few minutes, its height and colour the loudest snore in
 * them; a dotted ground line where it was quiet. Pauses hang under the ground.
 */
@Composable
fun Skyline(night: Night, minutes: List<MinuteRow>, moments: List<Moment>, modifier: Modifier = Modifier, scrub: Boolean = true) {
    var touch by remember(night.id) { mutableStateOf<Float?>(null) }
    val measurer = rememberTextMeasurer()
    // Marked under the ground line: silent pauses and sleep talking.
    val marks = remember(moments) { moments.filter { it.kind != MomentKind.SNORE } }
    val total = max(1, minutes.size)
    val says = stringResource(R.string.snoring) + ": " + hm(night.snoreMs)
    Column(modifier) {
        if (scrub) {
            val i = touch?.let { (it * total).toInt().coerceIn(0, total - 1) }
            Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
                if (i == null) Text(stringResource(R.string.timeline_hint), style = T.small.copy(color = H.ink3))
                else {
                    val per = max(1, ceil(total / 80f).toInt()); val a = i / per * per
                    val part = minutes.subList(a, minOf(total, a + per).coerceAtMost(minutes.size))
                    val db = part.maxOfOrNull { it.snoreDb } ?: 0f
                    Text(night.at(a * 60_000L), style = T.label)
                    Spacer(Modifier.size(12.dp))
                    if (db > 0) { Box(Modifier.size(8.dp).background(H.of(db), CircleShape)); Spacer(Modifier.size(6.dp)) }
                    Text(if (db > 0) "${stringResource(R.string.snoring)} ${Math.round(db)} dB" else stringResource(R.string.quiet), style = T.label.copy(color = H.ink2))
                    marks.find { it.atMs / 60_000 in a until a + per }?.let {
                        Spacer(Modifier.size(12.dp))
                        Box(Modifier.size(8.dp).background(of(it.kind), CircleShape)); Spacer(Modifier.size(6.dp))
                        Text(stringResource(if (it.kind == MomentKind.TALK) R.string.talk_short else R.string.pause) + " " + stringResource(R.string.sec, it.durationMs / 1000), style = T.label.copy(color = H.ink2))
                    }
                }
            }
        }
        Canvas(
            Modifier.fillMaxWidth().height(if (scrub) 190.dp else 130.dp).semantics { contentDescription = says }.then(
                if (!scrub) Modifier else Modifier.pointerInput(night.id) {
                    awaitEachGesture {
                        // Sideways is ours, up and down stays the page's scrolling.
                        val down = awaitFirstDown(requireUnconsumed = false)
                        touch = (down.position.x / size.width).coerceIn(0f, 1f)
                        while (true) {
                            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) break
                            touch = (c.position.x / size.width).coerceIn(0f, 1f)
                            val d = c.positionChange()
                            if (abs(d.x) > abs(d.y)) c.consume()
                        }
                    }
                },
            ),
        ) {
            val axis = 20.dp.toPx(); val under = 14.dp.toPx()
            val base = size.height - axis - under
            val per = max(1, ceil(total / 80f).toInt())
            val n = ceil(total / per.toFloat()).toInt()
            val slot = size.width / n
            val gap = 2.dp.toPx().coerceAtMost(slot / 3)
            val w = (slot - gap).coerceAtMost(24.dp.toPx())
            for (b in 0 until n) {
                val from = b * per
                val part = minutes.subList(from.coerceAtMost(minutes.size), minOf(minutes.size, from + per))
                val db = part.maxOfOrNull { it.snoreDb } ?: 0f
                val x = b * slot + (slot - w) / 2
                if (db > 0f) column(x, w, base, max(6.dp.toPx(), (base - 4.dp.toPx()) * ((db - LOW_DB) / (HIGH_DB - LOW_DB)).coerceIn(0f, 1f)), H.of(db))
                else drawCircle(H.line, 1.2.dp.toPx(), Offset(x + w / 2, base - 1.5.dp.toPx()))
            }
            marks.forEach { p ->
                val x = (p.atMs / 60_000f / total * size.width).coerceIn(4.dp.toPx(), size.width - 4.dp.toPx())
                drawCircle(H.card, 5.dp.toPx(), Offset(x, base + 8.dp.toPx()))
                drawCircle(of(p.kind), 3.2.dp.toPx(), Offset(x, base + 8.dp.toPx()))
            }
            hours(night, total, measurer, size.height - axis + 3.dp.toPx())
            touch?.takeIf { scrub }?.let { drawLine(H.ink2, Offset(it * size.width, 0f), Offset(it * size.width, base), 1.dp.toPx()) }
        }
    }
}

private fun DrawScope.hours(night: Night, total: Int, measurer: TextMeasurer, y: Float) {
    val zone = ZoneId.of(night.zone)
    val first = Instant.ofEpochMilli(night.startMs).atZone(zone)
    var t = first.withMinute(0).withSecond(0).withNano(0).plusHours(1)
    val every = if (total > 420) 2 else 1
    var edge = -1f
    while (true) {
        val m = (t.toInstant().toEpochMilli() - night.startMs) / 60_000f
        if (m > total) break
        if (t.hour % every == 0) {
            val text = measurer.measure("%02d".format(t.hour), T.small.copy(color = H.ink3))
            val x = (m / total * size.width - text.size.width / 2).coerceIn(0f, size.width - text.size.width)
            if (x > edge) { drawText(text, topLeft = Offset(x, y)); edge = x + text.size.width + 8.dp.toPx() }
        }
        t = t.plusHours(1)
    }
}

@Composable
fun LoudnessLegend(pauses: Boolean, talks: Boolean) = FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    @Composable fun one(c: Color, name: Int) = Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(c, CircleShape)); Spacer(Modifier.size(5.dp)); Text(stringResource(name), style = T.small.copy(color = H.ink2), maxLines = 1)
    }
    one(H.light, R.string.light); one(H.loud, R.string.loud); one(H.veryLoud, R.string.very_loud)
    if (pauses) one(H.pause, R.string.pause)
    if (talks) one(H.talk, R.string.talk)
}

/** One column a night, the score 0..100. Nights not recorded stay empty. */
@Composable
fun ScoreColumns(nights: List<Night>, days: Int, picked: String?, onPick: (Night) -> Unit) {
    val measurer = rememberTextMeasurer()
    val last = nights.first().day
    val byDay = remember(nights) { nights.groupBy { it.day }.mapValues { (_, v) -> v.maxBy { it.recordedMs } } }
    val top = max(20, nights.maxOf { it.score }).let { (it + 19) / 20 * 20 }
    val from = dayShort(last.minusDays(days - 1L)); val to = dayShort(last)
    fun DrawScope.left() = 26.dp.toPx()
    Canvas(
        Modifier.fillMaxWidth().height(200.dp).semantics { contentDescription = "$from - $to" }.pointerInput(nights, days) {
            detectTapGestures { p ->
                val slot = (size.width - 26.dp.toPx()) / days
                val at = ((p.x - 26.dp.toPx()) / slot).toInt()
                // A thin column is hard to hit: the nearest night will do.
                byDay.values.filter { !it.day.isBefore(last.minusDays(days - 1L)) }
                    .minByOrNull { abs(days - 1 - java.time.temporal.ChronoUnit.DAYS.between(it.day, last) - at) }?.let(onPick)
            }
        },
    ) {
        val axis = 22.dp.toPx(); val base = size.height - axis; val head = 8.dp.toPx()
        for (v in listOf(0, top / 2, top)) {
            val y = base - (base - head) * v / top
            drawLine(H.line, Offset(left(), y), Offset(size.width, y), 1.dp.toPx())
            val text = measurer.measure("$v", T.small.copy(color = H.ink3))
            drawText(text, topLeft = Offset(0f, y - text.size.height / 2))
        }
        val slot = (size.width - left()) / days
        val w = (slot - 2.dp.toPx()).coerceAtMost(24.dp.toPx())
        for (i in 0 until days) {
            val n = byDay[last.minusDays(days - 1L - i)] ?: continue
            val x = left() + i * slot + (slot - w) / 2
            column(x, w, base, max(2.dp.toPx(), (base - head) * n.score / top), if (picked == null || picked == n.id) H.loud else H.light)
        }
        val a = measurer.measure(from, T.small.copy(color = H.ink3)); val b = measurer.measure(to, T.small.copy(color = H.ink3))
        drawText(a, topLeft = Offset(left(), base + 5.dp.toPx()))
        drawText(b, topLeft = Offset(size.width - b.size.width, base + 5.dp.toPx()))
    }
}

/** The clip as sound bars, filled up to where it plays. */
@Composable
fun Wave(wave: List<Float>, played: Float, color: Color, modifier: Modifier = Modifier) = Canvas(modifier.height(34.dp)) {
    if (wave.isEmpty()) return@Canvas
    val slot = size.width / wave.size
    val w = (slot - 2.dp.toPx()).coerceAtLeast(1.dp.toPx())
    wave.forEachIndexed { i, v ->
        val h = max(3.dp.toPx(), size.height * v)
        drawRoundRect(if ((i + 0.5f) / wave.size <= played) H.ink else color, Offset(i * slot, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
    }
}
