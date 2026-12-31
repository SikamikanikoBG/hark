package io.github.sikamikanikobg.hark.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.sikamikanikobg.hark.audio.MomentKind
import io.github.sikamikanikobg.hark.audio.Totals
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Entity
data class Night(
    @PrimaryKey val id: String,
    val startMs: Long,
    /** null while it is being recorded. */
    val endMs: Long? = null,
    val zone: String,
    val recordedMs: Long = 0,
    val lostMs: Long = 0,
    val lightMs: Long = 0,
    val loudMs: Long = 0,
    val veryLoudMs: Long = 0,
    val score: Int = 0,
    val peakDb: Float = 0f,
    val avgSnoreDb: Float = 0f,
    val noiseDb: Float = 0f,
    val pauses: Int = 0,
    val longestPauseMs: Long = 0,
    val coughs: Int = 0,
    /** Talking in sleep: how many times, and how long the words lasted. */
    @ColumnInfo(defaultValue = "0") val talks: Int = 0,
    @ColumnInfo(defaultValue = "0") val talkMs: Long = 0,
    /** Percent of battery used, or null on the charger. */
    val batteryUsed: Int? = null,
    /** The recording was cut off (the phone died, Android closed the app). */
    val cutOff: Boolean = false,
    /** Factor ids, comma separated. */
    val factors: String = "",
    /** 1 (awful) .. 5 (great). */
    val feeling: Int? = null,
    val note: String = "",
    /** Not yet at the owner's server in this form. */
    val dirty: Boolean = true,
) {
    val snoreMs get() = lightMs + loudMs + veryLoudMs
    val share get() = if (recordedMs <= 0) 0f else (snoreMs.toFloat() / recordedMs).coerceAtMost(1f)
    /** The morning it ended on, the day Garmin and others file a night under. */
    val day: LocalDate get() = Instant.ofEpochMilli(endMs ?: startMs).atZone(ZoneId.of(zone)).toLocalDate()
    val factorList get() = factors.split(',').filter { it.isNotEmpty() }

    fun with(t: Totals) = copy(
        recordedMs = t.recordedMs, lostMs = t.lostMs, lightMs = t.lightMs, loudMs = t.loudMs, veryLoudMs = t.veryLoudMs,
        score = t.score, peakDb = t.peakDb, avgSnoreDb = t.avgSnoreDb, noiseDb = t.noiseDb,
        pauses = t.pauses, longestPauseMs = t.longestPauseMs, coughs = t.coughs,
        talks = t.talks, talkMs = t.talkMs,
    )
}

@Entity(primaryKeys = ["nightId", "idx"])
data class MinuteRow(val nightId: String, val idx: Int, val noiseDb: Float, val peakDb: Float, val snoreMs: Long, val snoreDb: Float)

@Entity(indices = [Index("nightId")])
data class Moment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nightId: String,
    val kind: MomentKind,
    /** Since the start of the night. */
    val atMs: Long,
    val durationMs: Long,
    val db: Float,
    /** Where the clip begins, and its file name; null once it was cleaned up. */
    val clipFromMs: Long,
    val clip: String?,
    /** 0..1 bars, comma separated. */
    val wave: String = "",
    val starred: Boolean = false,
)

@Dao
interface NightDao {
    @Query("SELECT * FROM Night WHERE endMs IS NOT NULL ORDER BY startMs DESC") fun nights(): Flow<List<Night>>
    @Query("SELECT * FROM Night WHERE endMs IS NOT NULL ORDER BY startMs DESC") suspend fun all(): List<Night>
    @Query("SELECT * FROM Night WHERE id = :id") fun night(id: String): Flow<Night?>
    @Query("SELECT * FROM Night WHERE id = :id") suspend fun get(id: String): Night?
    @Query("SELECT * FROM Night WHERE endMs IS NULL") suspend fun open(): List<Night>
    @Query("SELECT * FROM Night WHERE dirty = 1 AND endMs IS NOT NULL ORDER BY startMs") suspend fun dirty(): List<Night>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(n: Night)
    @Update suspend fun update(n: Night)
    @Query("UPDATE Night SET dirty = 1") suspend fun allDirty()
    @Query("DELETE FROM Night WHERE id = :id") suspend fun delete(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putMinutes(m: List<MinuteRow>)
    @Query("SELECT * FROM MinuteRow WHERE nightId = :id ORDER BY idx") fun minutes(id: String): Flow<List<MinuteRow>>
    @Query("SELECT * FROM MinuteRow WHERE nightId = :id ORDER BY idx") suspend fun minutesOf(id: String): List<MinuteRow>
    @Query("DELETE FROM MinuteRow WHERE nightId = :id") suspend fun deleteMinutes(id: String)

    @Insert suspend fun putMoment(m: Moment)
    @Update suspend fun update(m: Moment)
    @Query("SELECT * FROM Moment WHERE nightId = :id ORDER BY atMs") fun moments(id: String): Flow<List<Moment>>
    @Query("SELECT * FROM Moment WHERE nightId = :id ORDER BY atMs") suspend fun momentsOf(id: String): List<Moment>
    @Query("SELECT m.* FROM Moment m JOIN Night n ON n.id = m.nightId WHERE m.clip IS NOT NULL AND m.starred = 0 AND n.startMs < :before")
    suspend fun oldClips(before: Long): List<Moment>
    @Query("DELETE FROM Moment WHERE nightId = :id") suspend fun deleteMoments(id: String)
}

@Database(entities = [Night::class, MinuteRow::class, Moment::class], version = 2)
abstract class Db : RoomDatabase() {
    abstract fun nights(): NightDao
    companion object { fun open(ctx: Context) = Room.databaseBuilder(ctx, Db::class.java, "hark.db").addMigrations(TALK).build()

        /** 1.1.0 */
        private val TALK = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Night ADD COLUMN talks INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE Night ADD COLUMN talkMs INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
