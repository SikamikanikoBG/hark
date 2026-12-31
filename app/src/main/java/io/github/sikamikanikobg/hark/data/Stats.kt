package io.github.sikamikanikobg.hark.data

/** What a night is marked with. [remedy]: something done against snoring. The ids go to the server as they are. */
enum class Factor(val id: String, val remedy: Boolean = false) {
    ALCOHOL("alcohol"), LATE_MEAL("late_meal"), BLOCKED_NOSE("blocked_nose"), ON_BACK("on_back"),
    EXHAUSTED("exhausted"), SEDATIVE("sedative"), SMOKING("smoking"),
    ON_SIDE("on_side", true), NASAL_STRIP("nasal_strip", true), NASAL_SPRAY("nasal_spray", true),
    MOUTH_TAPE("mouth_tape", true), MOUTHPIECE("mouthpiece", true), HIGH_PILLOW("high_pillow", true), CPAP("cpap", true);
    companion object { fun of(id: String) = entries.find { it.id == id } }
}

/** A night too short to compare with others: under three hours recorded. */
val Night.short get() = recordedMs < 3 * 3_600_000L

data class Effect(val factor: Factor, val with: Double, val without: Double, val nWith: Int, val nWithout: Int) {
    val change get() = with - without
    /** Below this many nights on either side it is a coincidence as likely as not. */
    val enough get() = nWith >= MIN_NIGHTS && nWithout >= MIN_NIGHTS
    companion object { const val MIN_NIGHTS = 4 }
}

fun effects(nights: List<Night>): List<Effect> {
    val full = nights.filter { !it.short }
    return Factor.entries.mapNotNull { f ->
        val (w, wo) = full.partition { f.id in it.factorList }
        if (w.isEmpty()) null else Effect(f, w.map { it.score }.average(), if (wo.isEmpty()) 0.0 else wo.map { it.score }.average(), w.size, wo.size)
    }.sortedWith(compareByDescending<Effect> { it.enough }.thenByDescending { kotlin.math.abs(it.change) })
}
