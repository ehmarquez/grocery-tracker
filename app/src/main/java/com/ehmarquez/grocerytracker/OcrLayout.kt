package com.ehmarquez.grocerytracker

import kotlin.math.abs
import kotlin.math.max

/** One OCR line fragment with its position in the source image. */
data class OcrFragment(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val height: Int get() = max(1, bottom - top)
    val centerY: Double get() = (top + bottom) / 2.0
}

/**
 * Rebuilds receipt rows from OCR fragment positions.
 *
 * ML Kit's plain text often returns a receipt's left column (item names) and
 * right column (prices) as separate blocks, which loses which price belongs
 * to which item. Grouping fragments by vertical position and sorting each
 * row left-to-right restores lines like "4094722 WOOLITE DARK 23.99 H" for
 * [ReceiptParser]. The tolerance absorbs slight receipt tilt and folds.
 */
object OcrLayout {

    private class Row(first: OcrFragment) {
        val fragments = mutableListOf(first)
        var centerY: Double = first.centerY
        var averageHeight: Double = first.height.toDouble()

        fun add(fragment: OcrFragment) {
            fragments += fragment
            centerY = fragments.map { it.centerY }.average()
            averageHeight = fragments.map { it.height.toDouble() }.average()
        }
    }

    fun reconstruct(fragments: List<OcrFragment>): String {
        val usable = fragments
            .map { it.copy(text = it.text.trim()) }
            .filter { it.text.isNotEmpty() && it.right > it.left && it.bottom > it.top }
            .sortedWith(compareBy({ it.centerY }, { it.left }))
        if (usable.isEmpty()) return ""

        val rows = mutableListOf<Row>()
        for (fragment in usable) {
            // Best existing row whose vertical center is close enough that
            // the fragment plausibly sits on the same printed line. Adjacent
            // receipt lines are typically ~1.4 line-heights apart, so a
            // 0.65-height window joins tilted rows without merging neighbours.
            val match = rows
                .map { row -> row to abs(row.centerY - fragment.centerY) }
                .filter { (row, distance) ->
                    distance <= 0.65 * max(fragment.height.toDouble(), row.averageHeight)
                }
                .minByOrNull { (_, distance) -> distance }
                ?.first
            if (match != null) match.add(fragment) else rows += Row(fragment)
        }

        return rows
            .sortedBy { it.centerY }
            .joinToString("\n") { row ->
                row.fragments
                    .sortedBy { it.left }
                    .joinToString(" ") { it.text }
                    .replace(Regex("""\s+"""), " ")
                    .trim()
            }
    }
}
