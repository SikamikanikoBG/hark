package io.github.sikamikanikobg.hark.ui

import android.content.res.Resources
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sikamikanikobg.hark.R
import io.github.sikamikanikobg.hark.data.Factor
import io.github.sikamikanikobg.hark.data.Night
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

val cardShape = RoundedCornerShape(22.dp)

/** Filled as a shape and not clipped: a clipped node past 8192 px takes no touches in Compose. */
@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().background(H.card, cardShape).padding(18.dp), content = content)

@Composable
fun Lamp(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) = Row(
    modifier.clip(CircleShape).background(H.lamp).clickable(role = Role.Button, onClick = onClick).defaultMinSize(minHeight = 48.dp).padding(horizontal = 22.dp, vertical = 12.dp),
    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
) {
    if (icon != null) { Icon(icon, null, tint = H.onLamp, modifier = Modifier.size(20.dp)); Spacer(Modifier.size(8.dp)) }
    Text(text, style = T.body.copy(color = H.onLamp, fontWeight = androidx.compose.ui.text.font.FontWeight(600)), maxLines = 1)
}

@Composable
fun Quiet(text: String, modifier: Modifier = Modifier, color: Color = H.lamp, onClick: () -> Unit) = Box(
    modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).defaultMinSize(minHeight = 48.dp).padding(horizontal = 14.dp),
    contentAlignment = Alignment.Center,
) { Text(text, style = T.body.copy(color = color), maxLines = 1) }

@Composable
fun Tap(icon: ImageVector, label: String, modifier: Modifier = Modifier, tint: Color = H.ink2, onClick: () -> Unit) = Box(
    modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center,
) { Icon(icon, label, tint = tint) }

@Composable
fun Chip(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val bg by animateColorAsState(if (on) H.lamp else H.raised, label = "chip")
    Box(
        Modifier.clip(CircleShape).background(bg).toggleable(on, role = Role.Checkbox, onValueChange = onChange).defaultMinSize(minHeight = 42.dp).padding(horizontal = 15.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = T.label.copy(color = if (on) H.onLamp else H.ink), maxLines = 1) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FactorChips(chosen: Set<String>, onChange: (Set<String>) -> Unit) {
    @Composable fun row(remedy: Boolean) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Factor.entries.filter { it.remedy == remedy }.forEach { f -> Chip(stringResource(f.label), f.id in chosen) { onChange(if (it) chosen + f.id else chosen - f.id) } }
    }
    row(false)
    Text(stringResource(R.string.remedies), style = T.label.copy(color = H.ink2), modifier = Modifier.padding(top = 18.dp, bottom = 10.dp))
    row(true)
}

/** Choices of one kind side by side. */
@Composable
fun <V> Segments(options: List<Pair<V, String>>, value: V, onChange: (V) -> Unit) = Row(Modifier.fillMaxWidth().background(H.raised, CircleShape).padding(4.dp)) {
    options.forEach { (v, name) ->
        val on = v == value
        Box(
            Modifier.weight(1f).clip(CircleShape).background(if (on) H.lamp else Color.Transparent).clickable(role = Role.Tab) { onChange(v) }.defaultMinSize(minHeight = 40.dp),
            contentAlignment = Alignment.Center,
        ) { Text(name, style = T.label.copy(color = if (on) H.onLamp else H.ink2), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
fun RowScope.Figure(label: String, value: String, sub: String? = null, mark: Color? = null) = Column(Modifier.weight(1f)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (mark != null) { Box(Modifier.size(8.dp).background(mark, CircleShape)); Spacer(Modifier.size(6.dp)) }
        Text(label, style = T.label.copy(color = H.ink2), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Spacer(Modifier.height(3.dp))
    Text(value, style = T.figure, maxLines = 1)
    if (sub != null) Text(sub, style = T.small.copy(color = H.ink3), maxLines = 2)
}

@Composable
fun Top(title: String, onBack: (() -> Unit)? = null, backIcon: ImageVector? = null, end: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth().padding(start = if (onBack == null) 20.dp else 6.dp, end = 6.dp).defaultMinSize(minHeight = 60.dp), verticalAlignment = Alignment.CenterVertically,
) {
    if (onBack != null && backIcon != null) Tap(backIcon, stringResource(R.string.back), onClick = onBack)
    Text(title, style = T.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    end()
}

@Composable fun hm(ms: Long): String = LocalResources.current.hm(ms)
fun Resources.hm(ms: Long): String { val m = Math.round(ms / 60_000.0); return if (m < 60) getString(R.string.m_only, m) else getString(R.string.hm, m / 60, m % 60) }

val Factor.label get() = when (this) {
    Factor.ALCOHOL -> R.string.f_alcohol; Factor.LATE_MEAL -> R.string.f_late_meal; Factor.BLOCKED_NOSE -> R.string.f_blocked_nose
    Factor.ON_BACK -> R.string.f_on_back; Factor.EXHAUSTED -> R.string.f_exhausted; Factor.SEDATIVE -> R.string.f_sedative
    Factor.SMOKING -> R.string.f_smoking; Factor.ON_SIDE -> R.string.f_on_side; Factor.NASAL_STRIP -> R.string.f_nasal_strip
    Factor.NASAL_SPRAY -> R.string.f_nasal_spray; Factor.MOUTH_TAPE -> R.string.f_mouth_tape; Factor.MOUTHPIECE -> R.string.f_mouthpiece
    Factor.HIGH_PILLOW -> R.string.f_high_pillow; Factor.CPAP -> R.string.f_cpap
}

fun verdict(score: Int) = when { score < 5 -> R.string.score_0; score < 20 -> R.string.score_1; score < 45 -> R.string.score_2; else -> R.string.score_3 }

fun clock(ms: Long, zone: String): String = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(Instant.ofEpochMilli(ms).atZone(ZoneId.of(zone)))
fun Night.at(ms: Long) = clock(startMs + ms, zone)
@Composable fun dayName(d: LocalDate): String = DateTimeFormatter.ofPattern("EEEE, d MMMM", LocalConfiguration.current.locales[0]).format(d).replaceFirstChar { it.uppercase() }
@Composable fun dayTitle(d: LocalDate): String = DateTimeFormatter.ofPattern("EEE, d MMMM", LocalConfiguration.current.locales[0]).format(d).replaceFirstChar { it.uppercase() }
@Composable fun dayShort(d: LocalDate): String = DateTimeFormatter.ofPattern("d MMM", LocalConfiguration.current.locales[0]).format(d)

fun Modifier.outlined() = border(1.dp, H.line, cardShape)
