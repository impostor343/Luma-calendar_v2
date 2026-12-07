package io.github.impostor343.luma

import io.github.impostor343.luma.sync.BytewiseCurriculumIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards against the bug where the whole curriculum failed to parse and every module showed zero.
 * Reads the real asset file that ships with the app.
 */
class BytewiseCurriculumParseTest {

    private fun assetText(): String {
        val candidates = listOf(
            File("src/main/assets/bytewise_curriculum_index.json"),
            File("app/src/main/assets/bytewise_curriculum_index.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: throw AssertionError("curriculum asset not found")
        return file.readText(Charsets.UTF_8)
    }

    @Test
    fun `curriculum asset parses into 42 modules, 344 topics and 1179 sessions`() {
        val catalog = BytewiseCurriculumIndex.parse(assetText())
        assertEquals(42, catalog.modules.size)
        assertEquals(344, catalog.topics.size)
        assertEquals(1179, catalog.sessions.size)
    }

    @Test
    fun `every session belongs to a module that exists`() {
        val catalog = BytewiseCurriculumIndex.parse(assetText())
        val moduleIds = catalog.modules.map { it.id }.toSet()
        assertTrue(catalog.sessions.all { it.moduleId in moduleIds })
    }
}
