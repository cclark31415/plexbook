package com.chrisclark.plexbook

import com.chrisclark.plexbook.domain.util.SortKey
import com.chrisclark.plexbook.domain.util.TimeFormatter
import kotlin.test.Test
import kotlin.test.assertEquals

class SortKeyAndTimeTest {

    @Test
    fun sortKeyStripsLeadingEnglishArticlesCaseInsensitively() {
        assertEquals("hunchback of notre dame", SortKey.compute("The Hunchback of Notre Dame"))
        assertEquals("tale of two cities", SortKey.compute("A Tale of Two Cities"))
        assertEquals("american tragedy", SortKey.compute("An American Tragedy"))
        assertEquals("dune", SortKey.compute("Dune"))
        assertEquals("theology 101", SortKey.compute("Theology 101"))
    }

    @Test
    fun alphabeticalSortPlacesTheHunchbackUnderH() {
        val titles = listOf(
            "The Hunchback of Notre Dame",
            "Dune",
            "A Game of Thrones",
            "An Echo of Things to Come",
            "Foundation"
        )
        val sorted = titles.sortedBy { SortKey.compute(it) }
        assertEquals(
            listOf(
                "Dune",
                "An Echo of Things to Come",
                "Foundation",
                "A Game of Thrones",
                "The Hunchback of Notre Dame"
            ),
            sorted
        )
    }

    @Test
    fun timeFormatterFormatsStandardAndRemainingDurations() {
        assertEquals("0:00", TimeFormatter.formatDurationMs(0L))
        assertEquals("5:09", TimeFormatter.formatDurationMs(309_000L))
        assertEquals("1:32:26", TimeFormatter.formatDurationMs(5_546_000L))
        assertEquals("-1:32:26", TimeFormatter.formatRemainingMs(5_546_000L))
    }

    @Test
    fun speedFormatterFormatsQuarterIncrements() {
        assertEquals("0.25x", TimeFormatter.formatSpeed(0.25f))
        assertEquals("1x", TimeFormatter.formatSpeed(1.0f))
        assertEquals("1.5x", TimeFormatter.formatSpeed(1.5f))
        assertEquals("2.75x", TimeFormatter.formatSpeed(2.75f))
        assertEquals("3x", TimeFormatter.formatSpeed(3.0f))
    }
}
