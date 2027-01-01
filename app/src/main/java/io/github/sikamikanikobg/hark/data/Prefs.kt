package io.github.sikamikanikobg.hark.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class Settings(
    val serverUrl: String = "",
    val serverToken: String = "",
    /** Minutes after midnight, or -1. */
    val reminder: Int = -1,
    /** Days a clip is kept; 0 = for good. */
    val keepClips: Int = 90,
    /** Whether talking in sleep is kept. */
    val talk: Boolean = true,
    val tonight: Set<String> = emptySet(),
    val lastSync: Long = 0,
    val syncError: String = "",
    val updateTold: Int = 0,
    /** By which rules the old nights were last judged (Nights.judgeOldNights). */
    val judged: Int = 0,
)

/** Settings live in the app's private storage and are left out of backups (the token is among them). */
class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("hark", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())
    val flow: StateFlow<Settings> = state
    val now get() = state.value

    private fun read() = Settings(
        p.getString("url", "")!!, p.getString("token", "")!!, p.getInt("reminder", -1), p.getInt("keep", 90), p.getBoolean("talk", true),
        p.getStringSet("tonight", emptySet())!!.toSet(), p.getLong("synced", 0), p.getString("syncError", "")!!, p.getInt("told", 0), p.getInt("judged", 0),
    )

    @Synchronized fun set(change: (Settings) -> Settings) {
        val s = change(state.value)
        p.edit {
            putString("url", s.serverUrl); putString("token", s.serverToken); putInt("reminder", s.reminder); putInt("keep", s.keepClips); putBoolean("talk", s.talk)
            putStringSet("tonight", s.tonight); putLong("synced", s.lastSync); putString("syncError", s.syncError); putInt("told", s.updateTold); putInt("judged", s.judged)
        }
        state.value = s
    }
}
