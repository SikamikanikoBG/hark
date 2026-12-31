package io.github.sikamikanikobg.hark.ui

import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import java.io.File

/** One clip at a time. */
class Player {
    var playing by mutableStateOf<Long?>(null); private set
    var progress by mutableFloatStateOf(0f); private set
    private var mp: MediaPlayer? = null

    fun toggle(id: Long, file: File) {
        val same = playing == id
        stop()
        if (same || !file.exists()) return
        runCatching {
            mp = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                setDataSource(file.path); setOnCompletionListener { this@Player.stop() }; prepare(); start()
            }
            playing = id
        }.onFailure { stop() }
    }

    fun stop() { mp?.release(); mp = null; playing = null; progress = 0f }
    internal fun tick() { mp?.let { runCatching { progress = it.currentPosition.toFloat() / it.duration.coerceAtLeast(1) } } }
}

@Composable
fun rememberPlayer(): Player {
    val p = remember { Player() }
    DisposableEffect(Unit) { onDispose { p.stop() } }
    LaunchedEffect(p.playing) { while (p.playing != null) { withFrameNanos { }; p.tick() } }
    return p
}
