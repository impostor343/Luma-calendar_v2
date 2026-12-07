package io.github.impostor343.luma.scoring

/**
 * Points the user changed inside the app (Settings > Customize > Points).
 * Pure Kotlin. Empty means every value uses the default in PointRules.
 */
object PointOverrides {
    @Volatile private var values: Map<String, Double> = emptyMap()

    /** Goes up every time the overrides change, so cached rate tables know to rebuild. */
    @Volatile var revision: Int = 0
        private set

    fun set(newValues: Map<String, Double>) {
        values = newValues.toMap()
        revision++
    }

    fun snapshot(): Map<String, Double> = values

    fun get(key: String, default: Double): Double = values[key] ?: default
}
