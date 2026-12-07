package io.github.impostor343.luma.data.model

import androidx.compose.runtime.mutableStateMapOf

/**
 * Custom display names for the built-in categories. Only the text shown on screen changes.
 * The category identity (enum name) never changes, so saved events, reviews and scores stay intact.
 * Backed by snapshot state, so every screen that shows a label updates as soon as a name is saved.
 */
object CustomNames {
    private val names = mutableStateMapOf<String, String>()

    fun key(group: String, name: String): String = "$group:$name"

    fun get(group: String, name: String, default: String): String =
        names[key(group, name)]?.takeIf { it.isNotBlank() } ?: default

    fun custom(group: String, name: String): String = names[key(group, name)] ?: ""

    fun replaceAll(newNames: Map<String, String>) {
        names.clear()
        names.putAll(newNames.filterValues { it.isNotBlank() })
    }

    fun snapshot(): Map<String, String> = names.toMap()
}
