package com.example.domain

import com.example.data.model.BookPageEntity
import com.example.data.model.PageLayoutType
import com.example.data.model.PhotoEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BookPageGenerator {
    private val dateFormatter = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())

    fun generatePages(bookId: Long, bookTitle: String, photos: List<PhotoEntity>, photosPerPage: Int = 0): List<BookPageEntity> {
        if (photos.isEmpty()) return emptyList()
        val sorted = photos.sortedBy { it.takenTimestamp }
        val pages = mutableListOf<BookPageEntity>()
        val rhythm = if (photos.size >= 60) {
            listOf(
                PageLayoutType.FIVE_COLLAGE,
                PageLayoutType.GALLERY_GRID,
                PageLayoutType.THREE_COLLAGE,
                PageLayoutType.TRAVEL_FEATURE,
                PageLayoutType.FIVE_COLLAGE,
                PageLayoutType.GALLERY_GRID
            )
        } else {
            listOf(
                PageLayoutType.FULL_BLEED,
                PageLayoutType.THREE_COLLAGE,
                PageLayoutType.TWO_SPLIT,
                PageLayoutType.TRAVEL_FEATURE,
                PageLayoutType.FULL_BLEED,
                PageLayoutType.GALLERY_GRID,
                PageLayoutType.FIVE_COLLAGE
            )
        }
        val fixed = photosPerPage.takeIf { it in 1..5 }
        var cursor = 0
        var index = 0
        while (cursor < sorted.size) {
            val remaining = sorted.size - cursor
            val desired = rhythm[index % rhythm.size]
            val layout = if (fixed != null) layoutFor(minOf(fixed, remaining)) else when {
                remaining == 1 -> PageLayoutType.FULL_BLEED
                remaining == 2 -> PageLayoutType.TWO_SPLIT
                remaining == 3 && desired.slotCount > 3 -> PageLayoutType.THREE_COLLAGE
                desired.slotCount <= remaining -> desired
                remaining >= 3 -> PageLayoutType.TRAVEL_FEATURE
                else -> PageLayoutType.FULL_BLEED
            }
            val count = if (fixed != null) minOf(fixed, remaining) else minOf(layout.slotCount, remaining)
            val chunk = sorted.subList(cursor, cursor + count)
            cursor += count
            val first = chunk.first()
            pages += BookPageEntity(
                bookId=bookId, pageIndex=index, layoutType=layout,
                heading=if (index == 0) bookTitle else first.locationName,
                caption=chunk.firstOrNull { it.caption.isNotBlank() }?.caption ?: editorialCaption(first.locationName, first.year, index),
                dateLabel=dateFormatter.format(Date(first.takenTimestamp)),
                locationLabel=chunk.map { it.locationName }.distinct().joinToString(" • "),
                photoIdsCsv=chunk.joinToString(",") { it.id.toString() }
            )
            index++
        }
        if (pages.size == 1) {
            val p=sorted.first()
            pages += BookPageEntity(
                bookId = bookId,
                pageIndex = 1,
                layoutType = PageLayoutType.FULL_BLEED,
                heading = p.locationName,
                caption = "Quiet moments preserved in print.",
                dateLabel = dateFormatter.format(Date(p.takenTimestamp)),
                locationLabel = p.locationName,
                photoIdsCsv = p.id.toString()
            )
        }
        return pages
    }
    private fun layoutFor(count:Int)=when(count) {
        1->PageLayoutType.FULL_BLEED
        2->PageLayoutType.TWO_SPLIT
        3->PageLayoutType.THREE_COLLAGE
        4->PageLayoutType.GALLERY_GRID
        else->PageLayoutType.FIVE_COLLAGE
    }
    private fun editorialCaption(location:String,year:Int,index:Int):String {
        val prompts=listOf("Golden light across $location — $year","Notes & frames from $location",
            "Afternoon walk through $location","Collected memories, $location $year","Unforgettable views in $location")
        return prompts[index%prompts.size]
    }
}
