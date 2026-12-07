package io.github.impostor343.luma

import io.github.impostor343.luma.widgets.QuoteWidgetRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuoteWidgetFormatterTest {

    @Test
    fun formatsExampleQuoteWithCommaIntoFourPoeticLines() {
        val lines = QuoteWidgetRenderer.formatPoeticLines(
            "The world is cruel, yet it's also beautiful"
        )
        assertEquals(
            listOf("The world is", "Cruel", "Yet it's also", "Beautiful"),
            lines
        )
    }

    @Test
    fun formatsExampleQuoteWithoutCommaUsingPivotSplit() {
        val lines = QuoteWidgetRenderer.formatPoeticLines(
            "The world is cruel yet it's also beautiful"
        )
        assertEquals(
            listOf("The world is", "Cruel", "Yet it's also", "Beautiful"),
            lines
        )
    }

    @Test
    fun preservesExplicitManualLineBreaks() {
        val lines = QuoteWidgetRenderer.formatPoeticLines(
            "The world is\nCruel\nYet it's also\nBeautiful"
        )
        assertEquals(
            listOf("The world is", "Cruel", "Yet it's also", "Beautiful"),
            lines
        )
    }

    @Test
    fun handlesSingleWordAndBlankInputsSafely() {
        assertEquals(listOf("Breathe"), QuoteWidgetRenderer.formatPoeticLines("breathe"))
        assertEquals(listOf("Stay steady"), QuoteWidgetRenderer.formatPoeticLines("   "))
    }

    @Test
    fun wrapsLongQuoteIntoSpaciousReadableLines() {
        val lines = QuoteWidgetRenderer.formatPoeticLines(
            "Small steady steps taken every single morning build a life you are proud to wake up to."
        )
        assertTrue("Expected at least 3 spacious lines, got $lines", lines.size >= 3)
        assertTrue("Expected no blank lines", lines.all { it.isNotBlank() })
    }
}
