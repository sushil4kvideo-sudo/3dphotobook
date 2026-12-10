package com.example

import com.example.data.local.MemoryBookDao
import com.example.data.model.BookCategory
import com.example.data.model.BookEntity
import com.example.data.model.BookPageEntity
import com.example.data.model.CoverStyle
import com.example.data.model.PageLayoutType
import com.example.data.model.PhotoEntity
import com.example.data.model.photoIdList
import com.example.data.repository.MemoryBookRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeMemoryBookDao : MemoryBookDao {
    private val books = MutableStateFlow<List<BookEntity>>(emptyList())
    private val pages = MutableStateFlow<List<BookPageEntity>>(emptyList())
    private val photos = MutableStateFlow<List<PhotoEntity>>(emptyList())
    private var nextBookId = 1L
    private var nextPageId = 1L
    private var nextPhotoId = 1L

    override fun observeAllBooks(): Flow<List<BookEntity>> = books
    override suspend fun getAllBooksOnce(): List<BookEntity> = books.value
    override fun observeBook(bookId: Long): Flow<BookEntity?> = books.map { list -> list.find { it.id == bookId } }
    override suspend fun getBookById(bookId: Long): BookEntity? = books.value.find { it.id == bookId }

    override suspend fun findYearBook(year: Int): BookEntity? =
        books.value.find { it.category == BookCategory.YEAR && it.yearTag == year }

    override suspend fun findLocationBook(location: String): BookEntity? =
        books.value.find { it.category == BookCategory.LOCATION && it.locationTag.equals(location, ignoreCase = true) }

    override suspend fun insertBook(book: BookEntity): Long {
        val id = if (book.id == 0L) nextBookId++ else book.id
        books.value = books.value.filterNot { it.id == id } + book.copy(id = id)
        return id
    }

    override suspend fun updateBook(book: BookEntity) {
        books.value = books.value.map { if (it.id == book.id) book else it }
    }

    override suspend fun deleteBook(book: BookEntity) {
        books.value = books.value.filterNot { it.id == book.id }
        pages.value = pages.value.filterNot { it.bookId == book.id }
    }

    override suspend fun updateLastOpenedSpread(bookId: Long, spread: Int, updatedAt: Long) {
        books.value = books.value.map {
            if (it.id == bookId) it.copy(lastOpenedSpread = spread, updatedAt = updatedAt) else it
        }
    }

    override fun observePagesForBook(bookId: Long): Flow<List<BookPageEntity>> =
        pages.map { list -> list.filter { it.bookId == bookId }.sortedBy { it.pageIndex } }

    override suspend fun getPagesForBookOnce(bookId: Long): List<BookPageEntity> =
        pages.value.filter { it.bookId == bookId }.sortedBy { it.pageIndex }

    override fun observeAllPages(): Flow<List<BookPageEntity>> = pages

    override suspend fun insertPages(pages: List<BookPageEntity>) {
        val added = pages.map { p ->
            val id = if (p.id == 0L) nextPageId++ else p.id
            p.copy(id = id)
        }
        this.pages.value = this.pages.value + added
    }

    override suspend fun updatePage(page: BookPageEntity) {
        pages.value = pages.value.map { if (it.id == page.id) page else it }
    }

    override suspend fun deletePagesForBook(bookId: Long) {
        pages.value = pages.value.filterNot { it.bookId == bookId }
    }

    override fun observeAllPhotos(): Flow<List<PhotoEntity>> = photos
    override suspend fun getAllPhotosOnce(): List<PhotoEntity> = photos.value
    override suspend fun getPhotosByIds(ids: List<Long>): List<PhotoEntity> =
        photos.value.filter { it.id in ids }

    override suspend fun findPhotoByOriginalUri(uri: String): PhotoEntity? =
        photos.value.find { it.originalUri == uri }

    override suspend fun getAllOriginalUris(): List<String> =
        photos.value.map { it.originalUri }

    override suspend fun insertPhoto(photo: PhotoEntity): Long {
        val id = if (photo.id == 0L) nextPhotoId++ else photo.id
        photos.value = photos.value.filterNot { it.id == id } + photo.copy(id = id)
        return id
    }

    override suspend fun insertPhotos(photos: List<PhotoEntity>): List<Long> =
        photos.map { insertPhoto(it) }

    override suspend fun updatePhoto(photo: PhotoEntity) {
        photos.value = photos.value.map { if (it.id == photo.id) photo else it }
    }

    override suspend fun deletePhoto(photo: PhotoEntity) {
        photos.value = photos.value.filterNot { it.id == photo.id }
    }
}

class MemoryBookRepositoryTest {

    @Test
    fun startupCleanupRemovesDemoPhotosButKeepsRealPhotosAndBook() = runTest {
        val dao = FakeMemoryBookDao()
        val starter = PhotoEntity(
            storagePath = "drawable://demo_paris",
            originalUri = "starter://paris",
            displayName = "Demo Paris",
            takenTimestamp = 1735689600000L,
            year = 2025,
            locationName = "Paris"
        )
        val personal = PhotoEntity(
            storagePath = "/tmp/personal-trip.jpg",
            originalUri = "content://media/personal-trip",
            displayName = "Personal trip",
            takenTimestamp = 1735776000000L,
            year = 2025,
            locationName = "Jaipur"
        )
        val starterId = dao.insertPhoto(starter)
        val personalId = dao.insertPhoto(personal)
        val bookId = dao.insertBook(
            BookEntity(
                title = "My Trip",
                subtitle = "Personal photo memories",
                category = BookCategory.LOCATION,
                locationTag = "Jaipur",
                coverPhotoPath = starter.storagePath
            )
        )
        dao.insertPages(
            listOf(
                BookPageEntity(
                    bookId = bookId,
                    pageIndex = 0,
                    layoutType = PageLayoutType.TWO_SPLIT,
                    heading = "My Trip",
                    caption = "Personal memories",
                    dateLabel = "2025",
                    locationLabel = "Paris • Jaipur",
                    photoIdsCsv = "$starterId,$personalId"
                )
            )
        )

        val repo = MemoryBookRepository(dao)
        repo.removeStarterContent()

        val remainingBooks = repo.booksWithPages.first()
        assertEquals(1, remainingBooks.size)
        assertEquals(setOf(personalId), remainingBooks.single().pages.flatMap {
            it.photoIdList()
        }.toSet())
        assertEquals(personal.storagePath, remainingBooks.single().book.coverPhotoPath)
        assertTrue(dao.findPhotoByOriginalUri("starter://paris") == null)
        assertTrue(repo.hasPhotoUri("content://media/personal-trip"))
    }

    @Test
    fun importPhotosAutomaticallyGroupsByYearAndLocationAndPersistsCustomizations() = runTest {
        val repo = MemoryBookRepository(FakeMemoryBookDao())
        val photo = PhotoEntity(
            storagePath = "/tmp/jaipur.jpg",
            originalUri = "content://media/1",
            displayName = "AmberFort.jpg",
            takenTimestamp = 1735689600000L,
            year = 2025,
            latitude = 26.9855,
            longitude = 75.8513,
            locationName = "Jaipur",
            aspectRatio = 1.333f
        )

        val bookId = repo.addImportedPhotosAndOrganize(listOf(photo))
        assertNotNull(bookId)

        val allBooks = repo.booksWithPages.first()
        assertTrue(allBooks.any { it.book.category == BookCategory.YEAR && it.book.yearTag == 2025 })
        assertTrue(allBooks.any { it.book.category == BookCategory.LOCATION && it.book.locationTag == "Jaipur" })

        repo.saveLastOpenedSpread(bookId!!, 1)
        repo.updateBookCustomization(
            bookId = bookId,
            title = "JAIPUR GOLDEN",
            subtitle = "Winter 2025",
            coverStyle = CoverStyle.TERRACOTTA_CLOTH,
            coverPhotoPath = photo.storagePath,
            showCoverArtwork = false
        )

        val updated = repo.observeBookWithPages(bookId).first()
        assertNotNull(updated)
        assertEquals(1, updated!!.book.lastOpenedSpread)
        assertEquals("JAIPUR GOLDEN", updated.book.title)
        assertEquals(CoverStyle.TERRACOTTA_CLOTH, updated.book.coverStyle)

        val firstPage = updated.pages.first()
        repo.updatePageLayout(firstPage, PageLayoutType.TRAVEL_FEATURE, "Sunrise at Amber")
        val afterLayout = repo.observeBookWithPages(bookId).first()!!
        assertEquals(PageLayoutType.TRAVEL_FEATURE, afterLayout.pages.first().layoutType)
        assertEquals("Sunrise at Amber", afterLayout.pages.first().caption)
    }

    @Test
    fun organizeDevicePhotosEnforces100To1000CategoryBooks() = runTest {
        val repo = MemoryBookRepository(FakeMemoryBookDao())
        val baseTime = 1735689600000L
        val batch = buildList {
            // 1350 photos in Camera Roll -> split into 2 volumes (675 + 675)
            repeat(1350) { i ->
                add(
                    PhotoEntity(
                        storagePath = "content://media/external/images/media/${1000 + i}",
                        originalUri = "content://media/external/images/media/${1000 + i}",
                        displayName = "CAM_$i.jpg",
                        takenTimestamp = baseTime + i * 1000L,
                        year = 2025,
                        locationName = "Camera Roll"
                    )
                )
            }
            // 65 photos in WhatsApp + 55 in Screenshots = 120 (<100 each, merged >=100)
            repeat(65) { i ->
                add(
                    PhotoEntity(
                        storagePath = "content://media/external/images/media/${3000 + i}",
                        originalUri = "content://media/external/images/media/${3000 + i}",
                        displayName = "WA_$i.jpg",
                        takenTimestamp = baseTime + i * 1000L,
                        year = 2025,
                        locationName = "WhatsApp"
                    )
                )
            }
            repeat(55) { i ->
                add(
                    PhotoEntity(
                        storagePath = "content://media/external/images/media/${4000 + i}",
                        originalUri = "content://media/external/images/media/${4000 + i}",
                        displayName = "SS_$i.jpg",
                        takenTimestamp = baseTime + i * 1000L,
                        year = 2025,
                        locationName = "Screenshots"
                    )
                )
            }
        }

        val result = repo.organizeDevicePhotosIntoCategoryBooks(batch)
        assertEquals(1470, result.importedPhotoCount)
        assertEquals(3, result.affectedBookCount)

        val books = repo.booksWithPages.first()
        assertEquals(3, books.size)
        books.forEach { b ->
            assertTrue(
                "Book ${b.book.title} has ${b.totalPhotos} photos, expected 100..1000",
                b.totalPhotos in 100..1000
            )
        }
    }

    @Test
    fun googlePhotosCreatesAndDeduplicatesCategoryBooks() = runTest {
        val repo = MemoryBookRepository(FakeMemoryBookDao())
        val baseTime = 1735689600000L
        val gPhotos = (1..42).map { idx ->
            PhotoEntity(
                storagePath = "/tmp/gphotos_$idx.jpg",
                originalUri = "gphotos://media_$idx",
                displayName = "IMG_$idx.jpg",
                takenTimestamp = baseTime + idx * 1000L,
                year = 2025,
                locationName = "Google Photos",
                aspectRatio = 1.5f
            )
        }

        val firstImport = repo.organizeDevicePhotosIntoCategoryBooks(gPhotos)
        assertEquals(42, firstImport.importedPhotoCount)
        assertEquals(1, firstImport.affectedBookCount)

        val secondImport = repo.organizeDevicePhotosIntoCategoryBooks(gPhotos)
        assertEquals(0, secondImport.importedPhotoCount)
        assertEquals(0, secondImport.affectedBookCount)

        val books = repo.booksWithPages.first()
        assertEquals(1, books.size)
        assertEquals("GOOGLE PHOTOS", books.single().book.title)
        assertEquals(42, books.single().totalPhotos)
    }
}
