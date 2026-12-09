package com.example.data.repository

import com.example.data.local.MemoryBookDao
import com.example.data.model.BookCategory
import com.example.data.model.BookEntity
import com.example.data.model.BookPageEntity
import com.example.data.model.BookWithPages
import com.example.data.model.CoverStyle
import com.example.data.model.PageLayoutType
import com.example.data.model.PhotoEntity
import com.example.data.model.photoIdList
import com.example.domain.BookPageGenerator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.io.File

class MemoryBookRepository(
    private val dao: MemoryBookDao
) {

    val booksWithPages: Flow<List<BookWithPages>> = combine(
        dao.observeAllBooks(),
        dao.observeAllPages(),
        dao.observeAllPhotos()
    ) { books, pages, photos ->
        val photoMap = photos.associateBy { it.id }
        val pagesByBook = pages.groupBy { it.bookId }
        books.map { book ->
            BookWithPages(
                book = book,
                pages = pagesByBook[book.id].orEmpty().sortedBy { it.pageIndex },
                photos = photoMap
            )
        }
    }

    val allPhotos: Flow<List<PhotoEntity>> = dao.observeAllPhotos()

    fun observeBookWithPages(bookId: Long): Flow<BookWithPages?> = combine(
        dao.observeBook(bookId),
        dao.observePagesForBook(bookId),
        dao.observeAllPhotos()
    ) { book, pages, photos ->
        book?.let {
            BookWithPages(
                book = it,
                pages = pages.sortedBy { p -> p.pageIndex },
                photos = photos.associateBy { photo -> photo.id }
            )
        }
    }

    suspend fun hasPhotoUri(uri: String): Boolean =
        dao.findPhotoByOriginalUri(uri) != null

    suspend fun removeStarterContent() {
        val starterPhotos = dao.getAllPhotosOnce()
            .filter { it.originalUri.startsWith("starter://") }
        if (starterPhotos.isEmpty()) return
        val starterIds = starterPhotos.map { it.id }.toSet()
        val starterPaths = starterPhotos.map { it.storagePath }.toSet()

        dao.getAllBooksOnce().forEach { book ->
            val referencedIds = dao.getPagesForBookOnce(book.id)
                .flatMap { it.photoIdList() }
                .distinct()
            if (referencedIds.isNotEmpty() && referencedIds.any { it in starterIds }) {
                val remainingIds = referencedIds.filterNot { it in starterIds }
                val remainingPhotos = if (remainingIds.isEmpty()) emptyList()
                    else dao.getPhotosByIds(remainingIds).sortedBy { it.takenTimestamp }
                if (remainingPhotos.isEmpty()) {
                    dao.deleteBook(book)
                } else {
                    dao.replaceBookPages(
                        book.id,
                        BookPageGenerator.generatePages(
                            book.id, book.title, remainingPhotos, book.defaultPagePhotoCount
                        )
                    )
                    if (book.coverPhotoPath in starterPaths) {
                        dao.updateBook(
                            book.copy(
                                coverPhotoPath = remainingPhotos.firstOrNull()?.storagePath,
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }
        }
        starterPhotos.forEach { dao.deletePhoto(it) }
    }

    private suspend fun createCuratedBook(
        title: String,
        subtitle: String,
        category: BookCategory,
        yearTag: Int?,
        locationTag: String?,
        coverStyle: CoverStyle,
        photos: List<PhotoEntity>,
        coverPhoto: PhotoEntity?,
        defaultPagePhotoCount: Int = 0
    ): Long {
        return dao.insertBookWithPages(
            BookEntity(
                title = title,
                subtitle = subtitle,
                category = category,
                yearTag = yearTag,
                locationTag = locationTag,
                coverStyle = coverStyle,
                coverPhotoPath = coverPhoto?.storagePath,
                showCoverArtwork = true,
                lastOpenedSpread = 0,
                defaultPagePhotoCount = defaultPagePhotoCount.coerceIn(0, 5)
            )
        ) { bookId ->
            BookPageGenerator.generatePages(bookId, title, photos, defaultPagePhotoCount)
        }
    }

    /**
     * Persists newly imported photos and automatically organizes them into BOTH
     * a Year Book (e.g., 2025) and a Location Book (e.g., Jaipur).
     */
    suspend fun addImportedPhotosAndOrganize(photos: List<PhotoEntity>): Long? {
        if (photos.isEmpty()) return null
        val savedPhotos = mutableListOf<PhotoEntity>()
        for (photo in photos) {
            if (dao.findPhotoByOriginalUri(photo.originalUri) == null) {
                val id = dao.insertPhoto(photo)
                savedPhotos.add(photo.copy(id = id))
            } else {
                File(photo.storagePath).delete()
            }
        }

        var lastAffectedBookId: Long? = null

        // Group by Year
        savedPhotos.groupBy { it.year }.forEach { (year, group) ->
            val existing = dao.findYearBook(year)
            if (existing != null) {
                appendPhotosToBook(existing, group)
                lastAffectedBookId = existing.id
            } else {
                val style = CoverStyle.entries[year % CoverStyle.entries.size]
                lastAffectedBookId = createCuratedBook(
                    title = year.toString(),
                    subtitle = "Year in Memories",
                    category = BookCategory.YEAR,
                    yearTag = year,
                    locationTag = null,
                    coverStyle = style,
                    photos = group,
                    coverPhoto = group.firstOrNull()
                )
            }
        }

        // Group by Location
        savedPhotos.groupBy { it.locationName.trim().ifBlank { "My Travels" } }
            .forEach { (location, group) ->
                val existing = dao.findLocationBook(location)
                if (existing != null) {
                    appendPhotosToBook(existing, group)
                    lastAffectedBookId = existing.id
                } else {
                    val style = pickStyleForLocation(location)
                    val years = group.map { it.year }.distinct().sorted().joinToString("–")
                    lastAffectedBookId = createCuratedBook(
                        title = location.uppercase(),
                        subtitle = "$years • Travel Album",
                        category = BookCategory.LOCATION,
                        yearTag = group.firstOrNull()?.year,
                        locationTag = location,
                        coverStyle = style,
                        photos = group,
                        coverPhoto = group.firstOrNull()
                    )
                }
            }

        return lastAffectedBookId
    }

    suspend fun createCustomBook(
        title: String,
        subtitle: String,
        coverStyle: CoverStyle,
        photos: List<PhotoEntity>
    ): Long {
        val saved = photos.map { p ->
            if (p.id == 0L) {
                val id = dao.insertPhoto(p)
                p.copy(id = id)
            } else p
        }
        return createCuratedBook(
            title = title.ifBlank { "Memory Album" },
            subtitle = subtitle.ifBlank { "Custom Collection" },
            category = BookCategory.CUSTOM,
            yearTag = saved.firstOrNull()?.year,
            locationTag = saved.firstOrNull()?.locationName,
            coverStyle = coverStyle,
            photos = saved,
            coverPhoto = saved.firstOrNull()
        )
    }

    suspend fun addPhotosToExistingBook(bookId: Long, newPhotos: List<PhotoEntity>) {
        val book = dao.getBookById(bookId) ?: return
        val saved = newPhotos.mapNotNull { photo ->
            if (dao.findPhotoByOriginalUri(photo.originalUri) != null) {
                File(photo.storagePath).delete()
                null
            } else if (photo.id == 0L) {
                photo.copy(id = dao.insertPhoto(photo))
            } else {
                photo
            }
        }
        appendPhotosToBook(book, saved)
    }

    private suspend fun appendPhotosToBook(book: BookEntity, newPhotos: List<PhotoEntity>) {
        val existingPages = dao.getPagesForBookOnce(book.id)
        val existingPhotoIds = existingPages.flatMap { it.photoIdList() }.distinct()
        val existingPhotos = if (existingPhotoIds.isNotEmpty()) {
            dao.getPhotosByIds(existingPhotoIds)
        } else emptyList()
        val combined = (existingPhotos + newPhotos).distinctBy { it.id }
        val regenerated = BookPageGenerator.generatePages(
            book.id, book.title, combined, book.defaultPagePhotoCount
        )
        dao.replaceBookPages(book.id, regenerated)
        dao.updateBook(
            book.copy(
                coverPhotoPath = book.coverPhotoPath ?: newPhotos.firstOrNull()?.storagePath,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun updateBookCustomization(
        bookId: Long,
        title: String,
        subtitle: String,
        coverStyle: CoverStyle,
        coverPhotoPath: String?,
        showCoverArtwork: Boolean
    ) {
        val current = dao.getBookById(bookId) ?: return
        dao.updateBook(
            current.copy(
                title = title.ifBlank { current.title },
                subtitle = subtitle,
                coverStyle = coverStyle,
                coverPhotoPath = coverPhotoPath,
                showCoverArtwork = showCoverArtwork,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun updatePageLayout(page: BookPageEntity, newLayout: PageLayoutType, newCaption: String) {
        dao.updatePage(
            page.copy(
                layoutType = newLayout,
                caption = newCaption
            )
        )
    }

    suspend fun updateBookPagePhotoCount(bookId: Long, photosPerPage: Int) {
        val book = dao.getBookById(bookId) ?: return
        val count = photosPerPage.coerceIn(1, 5)
        val ids = dao.getPagesForBookOnce(bookId).flatMap { it.photoIdList() }.distinct()
        val photos = if (ids.isEmpty()) emptyList() else dao.getPhotosByIds(ids)
            .sortedBy { it.takenTimestamp }
        dao.replaceBookPages(
            bookId,
            BookPageGenerator.generatePages(bookId, book.title, photos, count)
        )
        dao.updateBook(book.copy(defaultPagePhotoCount = count, updatedAt = System.currentTimeMillis()))
    }

    suspend fun reorderBookPhotos(bookId: Long, orderedPhotoIds: List<Long>) {
        val book = dao.getBookById(bookId) ?: return
        if (orderedPhotoIds.isEmpty()) {
            dao.deletePagesForBook(bookId)
            return
        }
        val photoMap = dao.getPhotosByIds(orderedPhotoIds).associateBy { it.id }
        val orderedPhotos = orderedPhotoIds.distinct().mapNotNull { photoMap[it] }
        val fixedCount = book.defaultPagePhotoCount.takeIf { it in 1..5 }
        val rhythm = listOf(
            PageLayoutType.FULL_BLEED,
            PageLayoutType.TWO_SPLIT,
            PageLayoutType.THREE_COLLAGE,
            PageLayoutType.TRAVEL_FEATURE,
            PageLayoutType.FIVE_COLLAGE
        )
        val pages = mutableListOf<BookPageEntity>()
        var cursor = 0
        var pageIndex = 0
        while (cursor < orderedPhotos.size) {
            val remaining = orderedPhotos.size - cursor
            val desired = rhythm[pageIndex % rhythm.size]
            val layout = if (fixedCount != null) {
                when (minOf(fixedCount, remaining)) {
                    1 -> PageLayoutType.FULL_BLEED
                    2 -> PageLayoutType.TWO_SPLIT
                    3 -> PageLayoutType.THREE_COLLAGE
                    4 -> PageLayoutType.GALLERY_GRID
                    else -> PageLayoutType.FIVE_COLLAGE
                }
            } else {
                when {
                    remaining == 1 -> PageLayoutType.FULL_BLEED
                    remaining == 2 -> PageLayoutType.TWO_SPLIT
                    desired.slotCount <= remaining -> desired
                    remaining >= 3 -> PageLayoutType.TRAVEL_FEATURE
                    else -> PageLayoutType.FULL_BLEED
                }
            }
            val count = if (fixedCount != null) minOf(fixedCount, remaining)
                else minOf(layout.slotCount, remaining)
            val chunk = orderedPhotos.subList(cursor, cursor + count)
            cursor += count
            val first = chunk.first()
            pages += BookPageEntity(
                bookId = bookId,
                pageIndex = pageIndex,
                layoutType = layout,
                heading = first.locationName,
                caption = first.caption.ifBlank { "${first.locationName} • ${first.year}" },
                dateLabel = first.year.toString(),
                locationLabel = chunk.map { it.locationName }.distinct().joinToString(" • "),
                photoIdsCsv = chunk.joinToString(",") { it.id.toString() }
            )
            pageIndex++
        }
        dao.replaceBookPages(bookId, pages)
        dao.updateBook(book.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun saveLastOpenedSpread(bookId: Long, spreadIndex: Int) {
        dao.updateLastOpenedSpread(bookId, spreadIndex.coerceAtLeast(0))
    }

    suspend fun deleteBook(book: BookEntity) {
        dao.deleteBook(book)
    }

    private fun pickStyleForLocation(location: String): CoverStyle {
        val lower = location.lowercase()
        return when {
            "paris" in lower -> CoverStyle.BLUSH_PARIS
            "jaipur" in lower || "udaipur" in lower -> CoverStyle.TERRACOTTA_CLOTH
            "mumbai" in lower || "amalfi" in lower || "goa" in lower -> CoverStyle.OCEAN_NAVY
            else -> CoverStyle.entries[kotlin.math.abs(lower.hashCode()) % CoverStyle.entries.size]
        }
    }
}
