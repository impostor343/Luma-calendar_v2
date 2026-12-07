package io.github.impostor343.luma.sync

import android.content.Context
import android.util.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class BytewiseCatalogMeta(
    val version: String = "v7",
    val totalSessions: Int = 1179,
    val moduleCount: Int = 42,
    val topicCount: Int = 344
)

@Serializable
data class BytewiseModuleCatalog(
    val id: String,
    val name: String,
    val phase: String = "",
    val semester: String = "",
    val domain: String = "",
    val days: Int = 0,
    val startDay: Int = 0,
    val endDay: Int = 0,
    val topicIds: List<String> = emptyList()
)

@Serializable
data class BytewiseTopicCatalog(
    val id: String,
    val name: String,
    val moduleId: String = "",
    // The curriculum file stores this as a list of day numbers, e.g. [1, 2, 3].
    val days: List<Int> = emptyList()
)

@Serializable
data class BytewiseSessionCatalog(
    val day: Int,
    val id: String,
    val title: String,
    val moduleId: String = "",
    val topicId: String = "",
    val phase: String = ""
)

@Serializable
data class BytewiseCurriculumCatalog(
    val meta: BytewiseCatalogMeta = BytewiseCatalogMeta(),
    val modules: List<BytewiseModuleCatalog> = emptyList(),
    val topics: List<BytewiseTopicCatalog> = emptyList(),
    val sessions: List<BytewiseSessionCatalog> = emptyList()
)

/**
 * Loads the read-only Bytewise curriculum structure (1,179 sessions, 42 modules, 344 topics)
 * extracted directly from Bytewise's data/curriculum.json.
 */
object BytewiseCurriculumIndex {
    private const val TAG = "BytewiseCatalog"
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var cached: BytewiseCurriculumCatalog? = null

    /** Parses the curriculum JSON text. Throws if the file does not match the models. */
    fun parse(rawJson: String): BytewiseCurriculumCatalog =
        json.decodeFromString<BytewiseCurriculumCatalog>(rawJson)

    fun load(context: Context): BytewiseCurriculumCatalog {
        cached?.let { return it }
        return synchronized(this) {
            cached ?: runCatching {
                val raw = context.assets.open("bytewise_curriculum_index.json").bufferedReader().use { it.readText() }
                parse(raw)
            }.getOrElse { error ->
                // Logged so a broken curriculum file is visible in logcat instead of showing zeros silently.
                Log.e(TAG, "Could not read bytewise_curriculum_index.json", error)
                BytewiseCurriculumCatalog()
            }.also { cached = it }
        }
    }
}
