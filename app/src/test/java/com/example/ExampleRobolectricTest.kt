package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.MemoryBookDatabase
import com.example.data.model.BookCategory
import com.example.data.model.CoverStyle
import com.example.data.model.PageLayoutType
import com.example.data.model.PhotoEntity
import com.example.data.repository.MemoryBookRepository
import com.example.domain.BookPageGenerator
import com.example.media.PhotoMetadataExtractor
import com.example.render.PageBitmapRenderer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: MemoryBookDatabase
    private lateinit var repository: MemoryBookRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MemoryBookDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = MemoryBookRepository(db.memoryBookDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `app name matches MemoryBook 3D`() {
        val appName = context.getString(R.string.app_name)
        assertEquals("MemoryBook 3D", appName)
    }

    @Test
    fun `offline geocoder resolves Paris Jaipur Mumbai`() {
        assertEquals("Paris", PhotoMetadataExtractor.offlineNearestCity(48.8584, 2.2945))
        assertEquals("Jaipur", PhotoMetadataExtractor.offlineNearestCity(26.9239, 75.8267))
        assertEquals("Mumbai", PhotoMetadataExtractor.offlineNearestCity(18.9432, 72.8235))
    }

    @Test
    fun `starter books seed year and location albums`() = runTest {
        repository.ensureStarterBooksSeeded()
        val books = repository.booksWithPages.first()
        assertTrue(books.size >= 6)
        assertTrue(books.any { it.book.category == BookCategory.YEAR && it.book.yearTag == 2025 })
        assertTrue(books.any { it.book.category == BookCategory.LOCATION && it.book.locationTag == "Paris" })
        assertTrue(books.any { it.book.category == BookCategory.LOCATION && it.book.locationTag == "Jaipur" })
        assertTrue(books.any { it.book.category == BookCategory.LOCATION && it.book.locationTag == "Mumbai" })
    }

    @Test
    fun `importing photos organizes into year and location books and remembers spread`() = runTest {
        val imported = listOf(
            PhotoEntity(
                storagePath = "drawable://photo_jaipur_palace_1796818730699",
                originalUri = "content://test/1",
                displayName = "Palace.jpg",
                takenTimestamp = 1735689600000L,
                year = 2025,
                latitude = 26.9124,
                longitude = 75.7873,
                locationName = "Jaipur",
                aspectRatio = 1.333f
            )
        )
        val bookId = repository.addImportedPhotosAndOrganize(imported)
        assertNotNull(bookId)

        repository.saveLastOpenedSpread(bookId!!, 2)
        repository.updateBookCustomization(
            bookId = bookId,
            title = "JAIPUR MEMORIES",
            subtitle = "Royal Rajasthan",
            coverStyle = CoverStyle.TERRACOTTA_CLOTH,
            coverPhotoPath = imported.first().storagePath,
            showCoverArtwork = false
        )

        val updated = repository.observeBookWithPages(bookId).first()
        assertNotNull(updated)
        assertEquals(2, updated!!.book.lastOpenedSpread)
        assertEquals("JAIPUR MEMORIES", updated.book.title)
        assertEquals(CoverStyle.TERRACOTTA_CLOTH, updated.book.coverStyle)
    }

    @Test
    fun `page generator and bitmap renderer produce valid cover and page bitmaps`() {
        val photos = (1..5).map { idx ->
            PhotoEntity(
                id = idx.toLong(),
                storagePath = "drawable://photo_paris_eiffel_1796818730207",
                originalUri = "starter://$idx",
                displayName = "Frame $idx",
                takenTimestamp = 1700000000000L + idx * 10000L,
                year = 2025,
                locationName = "Paris",
                aspectRatio = 0.75f
            )
        }
        val pages = BookPageGenerator.generatePages(1L, "PARIS", photos)
        assertTrue(pages.isNotEmpty())
        assertEquals(PageLayoutType.FULL_BLEED, pages.first().layoutType)

        val renderer = PageBitmapRenderer(context)
        val pageBmp = renderer.renderPageBitmap(
            page = pages.first(),
            photosMap = photos.associateBy { it.id },
            isLeftSide = false,
            width = 320,
            height = 400
        )
        assertEquals(320, pageBmp.width)
        assertEquals(400, pageBmp.height)
        pageBmp.recycle()
    }
}
