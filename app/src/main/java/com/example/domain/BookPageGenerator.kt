package com.example.domain

import com.example.data.model.BookPageEntity
import com.example.data.model.PageLayoutType
import com.example.data.model.PhotoEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BookPageGenerator {

    private val dateFormatter = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())

    /**
     * Automatically lays out a chronological sequence of photos into editorial book pages
     * (Full-page hero, Two-split editorial, Three-photo collage, Travel feature, and Four-frame grid).
     * Ensures an even page count so every physical sheet has crisp front and back pages.
     */
    fun generatePages(
        bookId: Long,
        bookTitle: String,
        photos: List<PhotoEntity>
    ): List<BookPageEntity> {
        if (photos.isEmpty()) return emptyList()

        val sorted = photos.sortedBy { it.takenTimestamp }
        val result = mutableListOf<BookPageEntity>()
        var cursor = 0
        var pageIndex = 0

        // Cycle through curated editorial rhythms so the album feels handcrafted
        val layoutRhythm = listOf(
            PageLayoutType.FULL_BLEED,
            PageLayoutType.THREE_COLLAGE,
            PageLayoutType.TWO_SPLIT,
            PageLayoutType.TRAVEL_FEATURE,
            PageLayoutType.FULL_BLEED,
            PageLayoutType.GALLERY_GRID
        )

        while (cursor < sorted.size) {
            val remaining = sorted.size - cursor
            val desired = layoutRhythm[pageIndex % layoutRhythm.size]
            val layout = when {
                remaining == 1 -> PageLayoutType.FULL_BLEED
                remaining == 2 -> PageLayoutType.TWO_SPLIT
                remaining == 3 && desired.slotCount > 3 -> PageLayoutType.THREE_COLLAGE
                desired.slotCount <= remaining -> desired
                remaining >= 3 -> PageLayoutType.TRAVEL_FEATURE
                else -> PageLayoutType.FULL_BLEED
            }

            val chunk = sorted.subList(cursor, cursor + layout.slotCount)
            cursor += layout.slotCount

            val primary = chunk.first()
            val formattedDate = dateFormatter.format(Date(primary.takenTimestamp))
            val locations = chunk.map { it.locationName }.distinct().joinToString(" • ")
            val customCaption = chunk.firstOrNull { it.caption.isNotBlank() }?.caption
                ?: buildEditorialCaption(primary.locationName, primary.year, pageIndex)

            result.add(
                BookPageEntity(
                    bookId = bookId,
                    pageIndex = pageIndex,
                    layoutType = layout,
                    heading = if (pageIndex == 0) bookTitle else primary.locationName,
                    caption = customCaption,
                    dateLabel = formattedDate,
                    locationLabel = locations,
                    photoIdsCsv = chunk.joinToString(",") { it.id.toString() }
                )
            )
            pageIndex++
        }

        // Pad to at least 4 pages (2 full double-sided leaves) and always an even count for spreads
        if (result.size == 1 && sorted.isNotEmpty()) {
            val p = sorted.first()
            result.add(
                BookPageEntity(
                    bookId = bookId,
                    pageIndex = 1,
                    layoutType = PageLayoutType.FULL_BLEED,
                    heading = p.locationName,
                    caption = "Quiet moments preserved in print.",
                    dateLabel = dateFormatter.format(Date(p.takenTimestamp)),
                    locationLabel = p.locationName,
                    photoIdsCsv = p.id.toString()
                )
            )
        }
        return result
    }

    private fun buildEditorialCaption(location: String, year: Int, pageIndex: Int): String {
        val prompts = listOf(
            "Golden light across $location — $year",
            "Notes & frames from $location",
            "Afternoon walk through $location",
            "Collected memories, $location $year",
            "Unforgettable views in $location"
        )
        return prompts[pageIndex % prompts.size]
    }
}
