package io.github.impostor343.luma.scoring

/**
 * Percentage cut-offs for the five editable mascot faces. Pure Kotlin.
 *
 *   score >= celebrate ............ Celebrating
 *   score >= happy ................ Happy
 *   score >= neutral .............. Neutral
 *   score >= sad .................. Sad
 *   below sad ..................... Crying
 *
 * Panicked and Sleepy are fixed rules in LumaScoring and are not editable here.
 */
data class MascotThresholds(val celebrate: Int, val happy: Int, val neutral: Int, val sad: Int)

object MascotRules {
    val DEFAULTS = MascotThresholds(celebrate = 85, happy = 70, neutral = 55, sad = 35)

    @Volatile var current: MascotThresholds = DEFAULTS
        private set

    /** Cut-offs must be whole percentages from 1 to 100, each lower than the one above. */
    fun isValid(t: MascotThresholds): Boolean =
        t.celebrate <= 100 && t.sad >= 1 &&
            t.celebrate > t.happy && t.happy > t.neutral && t.neutral > t.sad

    /** Returns false and keeps the current values when the new ones are not valid. */
    fun set(t: MascotThresholds): Boolean {
        if (!isValid(t)) return false
        current = t
        return true
    }

    fun reset() {
        current = DEFAULTS
    }
}
