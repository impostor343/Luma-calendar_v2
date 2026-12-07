package io.github.impostor343.luma

import io.github.impostor343.luma.data.db.ReviewEntity
import io.github.impostor343.luma.data.model.ReviewCategory
import io.github.impostor343.luma.ui.screens.reviews.episodeRatingFor
import io.github.impostor343.luma.ui.screens.reviews.seasonRatingFor
import io.github.impostor343.luma.ui.screens.reviews.seriesRatingFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConsistencyChecksTest {

    @Test
    fun episodeRatingsDoNotCrossMatchDifferentSeries() {
        val reviews = listOf(
            ReviewEntity(
                id = "r1",
                title = "Dark",
                category = ReviewCategory.SERIES.name,
                dateIso = "2026-12-01",
                rating = 9.5f,
                episodeRef = "100001S01E01",
                seriesId = "100001"
            ),
            ReviewEntity(
                id = "r2",
                title = "Severance",
                category = ReviewCategory.SERIES.name,
                dateIso = "2026-12-02",
                rating = 8.0f,
                episodeRef = "S1E1",
                seriesId = "200002"
            )
        )

        assertEquals(9.5f, episodeRatingFor(reviews, "Dark", 1, 1, "100001")!!, 0.01f)
        assertEquals(8.0f, episodeRatingFor(reviews, "Severance", 1, 1, "200002")!!, 0.01f)
        assertNull(episodeRatingFor(reviews, "Andor", 1, 1, "300003"))
    }

    @Test
    fun legacyCaseInsensitiveSeriesTitleMatchesCleanly() {
        val reviews = listOf(
            ReviewEntity(
                id = "r1",
                title = "breaking bad",
                category = ReviewCategory.SERIES.name,
                dateIso = "2026-12-01",
                rating = 9.0f,
                episodeRef = "S01E01"
            ),
            ReviewEntity(
                id = "r2",
                title = "Breaking Bad",
                category = ReviewCategory.SERIES.name,
                dateIso = "2026-12-02",
                rating = 10.0f,
                episodeRef = "S1E2"
            )
        )

        assertEquals(9.5f, seasonRatingFor(reviews, "Breaking Bad", 1, 2, "400004")!!, 0.01f)
        assertEquals(9.5f, seriesRatingFor(reviews, "Breaking Bad", listOf(2), "400004")!!, 0.01f)
    }
}
