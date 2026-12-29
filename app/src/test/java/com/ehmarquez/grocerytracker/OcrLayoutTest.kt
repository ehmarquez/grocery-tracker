package com.ehmarquez.grocerytracker

import org.junit.Assert.assertEquals
import org.junit.Test

class OcrLayoutTest {

    @Test
    fun alignsPriceColumnWithItemColumn() {
        // ML Kit may return the left column and right column as separate
        // blocks; fragments arrive grouped by column, not by row. Prices are
        // offset a few pixels (receipt tilt) and must still join their row,
        // without merging neighbouring rows.
        val fragments = listOf(
            OcrFragment("4094722 WOOLITE DARK", 100, 200, 520, 224),
            OcrFragment("1704012 WELCH'S 60CT", 100, 240, 520, 264),
            OcrFragment("4788 LAC FREE 2%", 140, 280, 460, 304),
            OcrFragment("23.99 H", 760, 206, 860, 230),
            OcrFragment("15.99 H", 760, 246, 860, 270),
            OcrFragment("5.79", 780, 286, 850, 310),
        )
        assertEquals(
            "4094722 WOOLITE DARK 23.99 H\n" +
                "1704012 WELCH'S 60CT 15.99 H\n" +
                "4788 LAC FREE 2% 5.79",
            OcrLayout.reconstruct(fragments),
        )
    }

    @Test
    fun emptyOrBlankFragmentsReconstructToBlank() {
        assertEquals("", OcrLayout.reconstruct(emptyList()))
        assertEquals("", OcrLayout.reconstruct(listOf(OcrFragment("  ", 0, 0, 10, 10))))
    }
}
