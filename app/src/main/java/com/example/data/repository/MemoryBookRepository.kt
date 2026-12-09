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
import java.util.Calendar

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

    suspend fun ensureStarterBooksSeeded() {
        if (dao.getAllBooksOnce().isNotEmpty()) return

        val ts2025 = timestampFor(2025, Calendar.MAY, 14)
        val ts2025b = timestampFor(2025, Calendar.MAY, 15)
        val ts2024 = timestampFor(2024, Calendar.NOVEMBER, 10)
        val ts2024b = timestampFor(2024, Calendar.NOVEMBER, 12)
        val ts2024m = timestampFor(2024, Calendar.DECEMBER, 3)
        val ts2024m2 = timestampFor(2024, Calendar.DECEMBER, 4)
        val ts2023 = timestampFor(2023, Calendar.JULY, 19)
        val ts2023b = timestampFor(2023, Calendar.JULY, 21)

        val starterPhotos = listOf(
            PhotoEntity(
                storagePath = "drawable://photo_paris_eiffel_1796818730207",
                originalUri = "starter://paris_eiffel",
                displayName = "Rue Saint-Dominique, Paris",
                takenTimestamp = ts2025,
                year = 2025,
                latitude = 48.8584,
                longitude = 2.2945,
                locationName = "Paris",
                aspectRatio = 0.75f,
                caption = "Afternoon sun rising behind the Iron Lady"
            ),
            PhotoEntity(
                storagePath = "drawable://photo_cafe_paris_1796818732264",
                originalUri = "starter://paris_cafe",
                displayName = "Café du Coin, Le Marais",
                takenTimestamp = ts2025b,
                year = 2025,
                latitude = 48.8566,
                longitude = 2.3522,
                locationName = "Paris",
                aspectRatio = 1.333f,
                caption = "Morning espresso & warm croissants on cobblestones"
            ),
            PhotoEntity(
                storagePath = "drawable://photo_jaipur_palace_1796818730699",
                originalUri = "starter://jaipur_palace",
                displayName = "Hawa Mahal, Jaipur",
                takenTimestamp = ts2024,
                year = 2024,
                latitude = 26.9239,
                longitude = 75.8267,
                locationName = "Jaipur",
                aspectRatio = 1.333f,
                caption = "Terracotta honeycomb windows glowing at dusk"
            ),
            PhotoEntity(
                storagePath = "drawable://photo_jaipur_market_1796818730349",
                originalUri = "starter://jaipur_market",
                displayName = "Johari Bazaar, Jaipur",
                takenTimestamp = ts2024b,
                year = 2024,
                latitude = 26.9196,
                longitude = 75.8240,
                locationName = "Jaipur",
                aspectRatio = 0.75f,
                caption = "Lanterns, spices & hand-dyed textiles"
            ),
            PhotoEntity(
                storagePath = "drawable://photo_mumbai_coast_1796818730371",
                originalUri = "starter://mumbai_coast",
                displayName = "Marine Drive, Mumbai",
                takenTimestamp = ts2024m,
                year = 2024,
                latitude = 18.9432,
                longitude = 72.8235,
                locationName = "Mumbai",
                aspectRatio = 1.333f,
                caption = "Queen's Necklace bathed in Arabian Sea gold"
            ),
            PhotoEntity(
                storagePath = "drawable://photo_mumbai_gateway_1796818751616",
                originalUri = "starter://mumbai_gateway",
                displayName = "Gateway of India, Mumbai",
                takenTimestamp = ts2024m2,
                year = 2024,
                latitude = 18.9220,
                longitude = 72.8347,
                locationName = "Mumbai",
                aspectRatio = 0.75f,
                caption = "Early harbor boats at Apollo Bunder"
            ),
            PhotoEntity(
                storagePath = "drawable://photo_amalfi_village_1796818730613",
                originalUri = "starter://amalfi_village",
                displayName = "Positano Cliffs, Amalfi Coast",
                takenTimestamp = ts2023,
                year = 2023,
                latitude = 40.6281,
                longitude = 14.4850,
                locationName = "Amalfi Coast",
                aspectRatio = 1.333f,
                caption = "Pastel villas cascading into the Tyrrhenian Sea"
            ),
            PhotoEntity(
                storagePath = "drawable://photo_beach_palms_1796818759992",
                originalUri = "starter://beach_palms",
                displayName = "Golden Cove Sunset",
                takenTimestamp = ts2023b,
                year = 2023,
                latitude = 40.6340,
                longitude = 14.6027,
                locationName = "Amalfi Coast",
                aspectRatio = 1.333f,
                caption = "Last warm tide beneath the palms"
            )
        )

        val insertedIds = dao.insertPhotos(starterPhotos)
        val savedPhotos = starterPhotos.mapIndexed { idx, p -> p.copy(id = insertedIds[idx]) }

        // 1. Location Book: PARIS 2025 (Matches Screenshot 1 pink Eiffel cover!)
        createCuratedBook(
            title = "PARIS",
            subtitle = "2025 • Souvenirs",
            category = BookCategory.LOCATION,
            yearTag = 2025,
            locationTag = "Paris",
            coverStyle = CoverStyle.BLUSH_PARIS,
            photos = savedPhotos.filter { it.locationName == "Paris" } +
                savedPhotos.filter { it.locationName == "Amalfi Coast" }.take(1),
            coverPhoto = savedPhotos[0]
        )

        // 2. Location Book: Jaipur
        createCuratedBook(
            title = "JAIPUR",
            subtitle = "The Pink City • 2024",
            category = BookCategory.LOCATION,
            yearTag = 2024,
            locationTag = "Jaipur",
            coverStyle = CoverStyle.TERRACOTTA_CLOTH,
            photos = savedPhotos.filter { it.locationName == "Jaipur" } +
                savedPhotos.filter { it.locationName == "Mumbai" }.take(1),
            coverPhoto = savedPhotos[2]
        )

        // 3. Location Book: Mumbai
        createCuratedBook(
            title = "MUMBAI",
            subtitle = "By the Sea • 2024",
            category = BookCategory.LOCATION,
            yearTag = 2024,
            locationTag = "Mumbai",
            coverStyle = CoverStyle.OCEAN_NAVY,
            photos = savedPhotos.filter { it.locationName == "Mumbai" } +
                savedPhotos.filter { it.locationName == "Amalfi Coast" }.takeLast(1),
            coverPhoto = savedPhotos[4]
        )

        // 4. Year Book: 2025
        createCuratedBook(
            title = "2025",
            subtitle = "Year in Print • Paris & Beyond",
            category = BookCategory.YEAR,
            yearTag = 2025,
            locationTag = null,
            coverStyle = CoverStyle.SAGE_LINEN,
            photos = listOf(savedPhotos[0], savedPhotos[1], savedPhotos[7], savedPhotos[6]),
            coverPhoto = savedPhotos[1]
        )

        // 5. Year Book: 2024
        createCuratedBook(
            title = "2024",
            subtitle = "Jaipur & Mumbai Chronicles",
            category = BookCategory.YEAR,
            yearTag = 2024,
            locationTag = null,
            coverStyle = CoverStyle.SAND_EDITORIAL,
            photos = savedPhotos.filter { it.year == 2024 },
            coverPhoto = savedPhotos[2]
        )

        // 6. Year Book: 2023
        createCuratedBook(
            title = "2023",
            subtitle = "Coastal Summers",
            category = BookCategory.YEAR,
            yearTag = 2023,
            locationTag = null,
            coverStyle = CoverStyle.CHARCOAL_LEATHER,
            photos = savedPhotos.filter { it.year == 2023 } + listOf(savedPhotos[4], savedPhotos[0]),
            coverPhoto = savedPhotos[6]
        )
    }

    private suspend fun createCuratedBook(
        title: String,
        subtitle: String,
        category: BookCategory,
        yearTag: Int?,
        locationTag: String?,
        coverStyle: CoverStyle,
        photos: List<PhotoEntity>,
        coverPhoto: PhotoEntity?
    ): Long {
        val bookId = dao.insertBook(
            BookEntity(
                title = title,
                subtitle = subtitle,
                category = category,
                yearTag = yearTag,
                locationTag = locationTag,
                coverStyle = coverStyle,
                coverPhotoPath = coverPhoto?.storagePath,
                showCoverArtwork = true,
                lastOpenedSpread = 0
            )
        )
        val pages = buildSpreadPages(bookId, title, photos)
        dao.insertPages(pages)
        return bookId
    }

    private fun buildSpreadPages(
        bookId: Long,
        bookTitle: String,
        photos: List<PhotoEntity>
    ): List<BookPageEntity> {
        val base = BookPageGenerator.generatePages(bookId, bookTitle, photos).toMutableList()
        // Ensure every seeded book has at least 4 distinct rich pages (2 spreads) so page-turning is lush
        while (base.size < 4 && photos.isNotEmpty()) {
            val idx = base.size
            val chunk = if (photos.size >= 3) {
                listOf(photos[idx % photos.size], photos[(idx + 1) % photos.size], photos[(idx + 2) % photos.size])
            } else {
                listOf(photos[idx % photos.size])
            }
            val layout = when (chunk.size) {
                3 -> if (idx % 2 == 1) PageLayoutType.THREE_COLLAGE else PageLayoutType.TRAVEL_FEATURE
                2 -> PageLayoutType.TWO_SPLIT
                else -> PageLayoutType.FULL_BLEED
            }
            val p = chunk.first()
            base.add(
                BookPageEntity(
                    bookId = bookId,
                    pageIndex = idx,
                    layoutType = layout,
                    heading = p.locationName,
                    caption = p.caption.ifBlank { "${p.locationName} • ${p.year}" },
                    dateLabel = "Memorable Spread",
                    locationLabel = chunk.map { it.locationName }.distinct().joinToString(" • "),
                    photoIdsCsv = chunk.joinToString(",") { it.id.toString() }
                )
            )
        }
        return base
    }

    /**
     * Persists newly imported photos and automatically organizes them into BOTH
     * a Year Book (e.g., 2025) and a Location Book (e.g., Jaipur).
     */
    suspend fun addImportedPhotosAndOrganize(photos: List<PhotoEntity>): Long? {
        if (photos.isEmpty()) return null
        val savedPhotos = mutableListOf<PhotoEntity>()
        for (photo in photos) {
            val id = dao.insertPhoto(photo)
            savedPhotos.add(photo.copy(id = id))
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
        val saved = newPhotos.map { p ->
            if (p.id == 0L) p.copy(id = dao.insertPhoto(p)) else p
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
        val regenerated = BookPageGenerator.generatePages(book.id, book.title, combined)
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

    suspend fun reorderBookPhotos(bookId: Long, orderedPhotoIds: List<Long>) {
        val book = dao.getBookById(bookId) ?: return
        if (orderedPhotoIds.isEmpty()) {
            dao.deletePagesForBook(bookId)
            return
        }
        val photoMap = dao.getPhotosByIds(orderedPhotoIds).associateBy { it.id }
        val orderedPhotos = orderedPhotoIds.mapNotNull { photoMap[it] }
        // Preserve manual order instead of sorting by timestamp
        val pages = mutableListOf<BookPageEntity>()
        var cursor = 0
        var pageIdx = 0
        val rhythm = listOf(
            PageLayoutType.FULL_BLEED,
            PageLayoutType.TWO_SPLIT,
            PageLayoutType.THREE_COLLAGE,
            PageLayoutType.TRAVEL_FEATURE
        )
        while (cursor < orderedPhotos.size) {
            val remaining = orderedPhotos.size - cursor
            val desired = rhythm[pageIdx % rhythm.size]
            val layout = when {
                remaining == 1 -> PageLayoutType.FULL_BLEED
                remaining == 2 -> PageLayoutType.TWO_SPLIT
                desired.slotCount <= remaining -> desired
                else -> PageLayoutType.FULL_BLEED
            }
            val chunk = orderedPhotos.subList(cursor, cursor + layout.slotCount)
            cursor += layout.slotCount
            val first = chunk.first()
            pages.add(
                BookPageEntity(
                    bookId = bookId,
                    pageIndex = pageIdx,
                    layoutType = layout,
                    heading = first.locationName,
                    caption = first.caption.ifBlank { "${first.locationName} • ${first.year}" },
                    dateLabel = "${first.year}",
                    locationLabel = chunk.map { it.locationName }.distinct().joinToString(" • "),
                    photoIdsCsv = chunk.joinToString(",") { it.id.toString() }
                )
            )
            pageIdx++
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

    private fun timestampFor(year: Int, month: Int, day: Int): Long {
        return Calendar.getInstance().apply {
            set(year, month, day, 15, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
