package com.example

import com.example.data.model.BookCategory
import com.example.data.model.BookEntity
import com.example.data.model.BookWithPages
import com.example.data.model.CoverStyle
import com.example.data.model.PageLayoutType
import com.example.data.model.PhotoEntity
import com.example.data.model.photoIdList
import com.example.domain.BookPageGenerator
import com.example.media.PhotoMetadataExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun offlineGeocoderResolvesMajorDestinations() {
        assertEquals("Paris", PhotoMetadataExtractor.offlineNearestCity(48.8584, 2.2945))
        assertEquals("Jaipur", PhotoMetadataExtractor.offlineNearestCity(26.9239, 75.8267))
        assertEquals("Mumbai", PhotoMetadataExtractor.offlineNearestCity(18.9432, 72.8235))
        assertEquals("Amalfi Coast", PhotoMetadataExtractor.offlineNearestCity(40.6340, 14.6027))
        assertNull(PhotoMetadataExtractor.offlineNearestCity(0.0, 0.0))
    }

    @Test
    fun pageGeneratorCreatesVariedEditorialLayoutsAndPreservesPhotos() {
        val photos = (1..8).map { idx ->
            PhotoEntity(
                id = idx.toLong(),
                storagePath = "drawable://photo_paris_eiffel_1796818730207",
                originalUri = "starter://$idx",
                displayName = "Memory $idx",
                takenTimestamp = 1700000000000L + idx * 86400000L,
                year = 2025,
                locationName = "Paris",
                aspectRatio = if (idx % 2 == 0) 1.333f else 0.75f
            )
        }
        val pages = BookPageGenerator.generatePages(
            bookId = 10L,
            bookTitle = "PARIS",
            photos = photos
        )

        assertTrue(pages.size >= 3)
        assertEquals(PageLayoutType.FULL_BLEED, pages.first().layoutType)
        val assignedPhotoIds = pages.flatMap { it.photoIdList() }.toSet()
        assertEquals(photos.map { it.id }.toSet(), assignedPhotoIds)
    }

    @Test
    fun fixedFivePhotoLayoutCreatesFivePhotoMagazinePages() {
        val photos = (1..8).map { idx ->
            PhotoEntity(
                id = idx.toLong(),
                storagePath = "/tmp/photo-$idx.jpg",
                originalUri = "content://photos/$idx",
                displayName = "Photo $idx",
                takenTimestamp = 1700000000000L + idx * 1000L,
                year = 2025,
                locationName = "Jaipur"
            )
        }

        val pages = BookPageGenerator.generatePages(
            bookId = 99L,
            bookTitle = "JAIPUR",
            photos = photos,
            photosPerPage = 5
        )

        assertEquals(listOf(PageLayoutType.FIVE_COLLAGE, PageLayoutType.THREE_COLLAGE),
            pages.map { it.layoutType })
        assertEquals(listOf(5, 3), pages.map { it.photoIdList().size })
        assertEquals(photos.map { it.id }.toSet(), pages.flatMap { it.photoIdList() }.toSet())
    }

    @Test
    fun bookWithPagesComputesSpreadCountAndUniquePhotoCount() {
        val book = BookEntity(
            id = 1L,
            title = "JAIPUR",
            subtitle = "2024",
            category = BookCategory.LOCATION,
            yearTag = 2024,
            locationTag = "Jaipur",
            coverStyle = CoverStyle.TERRACOTTA_CLOTH
        )
        val photos = (1..4).map { idx ->
            PhotoEntity(
                id = idx.toLong(),
                storagePath = "drawable://photo_jaipur_palace_1796818730699",
                originalUri = "starter://jaipur_$idx",
                displayName = "Jaipur $idx",
                takenTimestamp = 1700000000000L + idx * 1000L,
                year = 2024,
                locationName = "Jaipur"
            )
        }
        val pages = BookPageGenerator.generatePages(1L, "JAIPUR", photos)
        val bookWithPages = BookWithPages(
            book = book,
            pages = pages,
            photos = photos.associateBy { it.id }
        )
        assertEquals(4, bookWithPages.totalPhotos)
        assertEquals(((pages.size + 1) / 2).coerceAtLeast(1), bookWithPages.totalSpreads)
    }
}
