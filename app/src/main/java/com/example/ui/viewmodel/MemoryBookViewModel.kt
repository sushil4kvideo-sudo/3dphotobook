package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.MemoryBookDatabase
import com.example.data.model.BookCategory
import com.example.data.model.BookEntity
import com.example.data.model.BookPageEntity
import com.example.data.model.BookWithPages
import com.example.data.model.CoverStyle
import com.example.data.model.PageLayoutType
import com.example.data.model.PhotoEntity
import com.example.data.repository.MemoryBookRepository
import com.example.media.ExtractedPhotoMetadata
import com.example.media.PhotoMetadataExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ShelfFilter(val label: String) {
    ALL("All Books"),
    YEAR("By Year"),
    LOCATION("By Location")
}

data class PendingImportItem(
    val metadata: ExtractedPhotoMetadata,
    val selectedYear: Int,
    val selectedLocation: String,
    val caption: String = ""
)

data class BookshelfUiState(
    val books: List<BookWithPages> = emptyList(),
    val selectedFilter: ShelfFilter = ShelfFilter.ALL,
    val isImporting: Boolean = false,
    val statusMessage: String? = null,
    val pendingImportItems: List<PendingImportItem> = emptyList(),
    val pendingTargetBookId: Long? = null
)

class MemoryBookViewModel(application: Application) : AndroidViewModel(application) {

    private val database = MemoryBookDatabase.getInstance(application)
    private val repository = MemoryBookRepository(database.memoryBookDao())
    private val extractor = PhotoMetadataExtractor(application)

    private val _selectedFilter = MutableStateFlow(ShelfFilter.ALL)
    private val _isImporting = MutableStateFlow(false)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _pendingImportItems = MutableStateFlow<List<PendingImportItem>>(emptyList())
    private val _pendingTargetBookId = MutableStateFlow<Long?>(null)

    val bookshelfState: StateFlow<BookshelfUiState> = combine(
        repository.booksWithPages,
        _selectedFilter,
        _isImporting,
        _statusMessage,
        _pendingImportItems
    ) { allBooks, filter, importing, msg, pending ->
        val filtered = when (filter) {
            ShelfFilter.ALL -> allBooks
            ShelfFilter.YEAR -> allBooks.filter { it.book.category == BookCategory.YEAR }
                .sortedByDescending { it.book.yearTag ?: 0 }
            ShelfFilter.LOCATION -> allBooks.filter {
                it.book.category == BookCategory.LOCATION || it.book.category == BookCategory.CUSTOM
            }
        }
        BookshelfUiState(
            books = filtered,
            selectedFilter = filter,
            isImporting = importing,
            statusMessage = msg,
            pendingImportItems = pending,
            pendingTargetBookId = _pendingTargetBookId.value
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = BookshelfUiState()
    )

    val allPhotos: StateFlow<List<PhotoEntity>> = repository.allPhotos.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val startupCleanupJob = viewModelScope.launch(Dispatchers.IO) {
        runCatching { repository.removeStarterContent() }
    }

    fun observeBook(bookId: Long): StateFlow<BookWithPages?> =
        repository.observeBookWithPages(bookId).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    fun selectFilter(filter: ShelfFilter) {
        _selectedFilter.value = filter
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun postStatusMessage(message: String) {
        _statusMessage.value = message
    }

    fun inspectPickedUris(uris: List<Uri>, targetBookId: Long? = null) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isImporting.value = true
            _pendingTargetBookId.value = targetBookId
            val items = uris.map { uri ->
                val meta = extractor.inspectUri(uri)
                PendingImportItem(
                    metadata = meta,
                    selectedYear = meta.year,
                    selectedLocation = meta.detectedLocation ?: ""
                )
            }
            val needsReview = items.any { it.metadata.needsManualMetadata }
            if (needsReview || targetBookId == null) {
                _pendingImportItems.value = items
            } else {
                // Directly persist into the target book if all metadata is complete
                confirmImport(items)
            }
            _isImporting.value = false
        }
    }

    fun scanAccessibleMediaStore() {
        if (_isImporting.value) return
        viewModelScope.launch {
            _isImporting.value = true
            try {
                startupCleanupJob.join()
                repository.removeStarterContent()
                val uris = extractor.queryAccessibleMediaStoreUris(limit = 10000)
                if (uris.isEmpty()) {
                    _statusMessage.value = "No accessible photos found. Choose Import Photos to select pictures."
                    return@launch
                }

                val imported = mutableListOf<PhotoEntity>()
                for (batch in uris.chunked(16)) {
                    val metadata = coroutineScope {
                        batch.map { uri ->
                            async {
                                if (repository.hasPhotoUri(uri.toString())) null
                                else runCatching { extractor.inspectUri(uri) }.getOrNull()
                            }
                        }.awaitAll()
                    }
                    metadata.filterNotNull().forEach { item ->
                        runCatching {
                            extractor.persistLocally(
                                meta = item,
                                overrideYear = item.year,
                                overrideLocation = item.detectedLocation ?: "My Memories",
                                caption = ""
                            )
                        }.onSuccess(imported::add)
                    }
                }

                if (imported.isNotEmpty()) {
                    repository.addImportedPhotosAndOrganize(imported)
                    _statusMessage.value =
                        "Created or updated Year and Location books from ${imported.size} device photos."
                } else {
                    _statusMessage.value = "Your device photo books are already up to date."
                }
            } catch (error: Exception) {
                _statusMessage.value = "Could not scan device photos. Use Import Photos to select them manually."
            } finally {
                _isImporting.value = false
            }
        }
    }

        fun updatePendingItem(index: Int, year: Int, location: String, caption: String) {
        val current = _pendingImportItems.value.toMutableList()
        if (index in current.indices) {
            current[index] = current[index].copy(
                selectedYear = year,
                selectedLocation = location,
                caption = caption
            )
            _pendingImportItems.value = current
        }
    }

    fun cancelPendingImport() {
        _pendingImportItems.value = emptyList()
        _pendingTargetBookId.value = null
    }

    fun confirmImport(itemsOverride: List<PendingImportItem>? = null) {
        val items = itemsOverride ?: _pendingImportItems.value
        if (items.isEmpty()) return
        val targetBookId = _pendingTargetBookId.value
        viewModelScope.launch {
            _isImporting.value = true
            _pendingImportItems.value = emptyList()
            _pendingTargetBookId.value = null
            val persisted = items.mapNotNull { item ->
                runCatching {
                    extractor.persistLocally(
                        meta = item.metadata,
                        overrideYear = item.selectedYear,
                        overrideLocation = item.selectedLocation.ifBlank { "My Travels" },
                        caption = item.caption
                    )
                }.getOrNull()
            }
            if (persisted.isNotEmpty()) {
                if (targetBookId != null) {
                    repository.addPhotosToExistingBook(targetBookId, persisted)
                    _statusMessage.value = "Added ${persisted.size} photo(s) to book."
                } else {
                    repository.addImportedPhotosAndOrganize(persisted)
                    _statusMessage.value = "Organized ${persisted.size} photo(s) into Year & Location 3D books."
                }
            } else {
                _statusMessage.value = "Could not import selected photos."
            }
            _isImporting.value = false
        }
    }

    fun createCustomBook(
        title: String,
        subtitle: String,
        coverStyle: CoverStyle,
        selectedPhotoIds: List<Long>
    ) {
        viewModelScope.launch {
            val all = allPhotos.value.associateBy { it.id }
            val chosen = selectedPhotoIds.mapNotNull { all[it] }
            repository.createCustomBook(title, subtitle, coverStyle, chosen)
            _statusMessage.value = "Created hardcover album \"$title\"."
        }
    }

    fun updateBookPagePhotoCount(bookId: Long, photosPerPage: Int) {
        viewModelScope.launch {
            repository.updateBookPagePhotoCount(bookId, photosPerPage)
            _statusMessage.value = "Set this book to $photosPerPage photo(s) per page."
        }
    }

    fun addExistingPhotosToBook(bookId: Long, photoIds: List<Long>) {
        if (photoIds.isEmpty()) return
        viewModelScope.launch {
            val selected = allPhotos.value.filter { photoIds.contains(it.id) }
            if (selected.isNotEmpty()) {
                repository.addPhotosToExistingBook(bookId, selected)
                _statusMessage.value = "Added " + selected.size + " photo(s) to book."
            }
        }
    }

    fun saveLastSpread(bookId: Long, spreadIndex: Int) {
        viewModelScope.launch {
            repository.saveLastOpenedSpread(bookId, spreadIndex)
        }
    }

    fun updateBookCustomization(
        bookId: Long,
        title: String,
        subtitle: String,
        coverStyle: CoverStyle,
        coverPhotoPath: String?,
        showCoverArtwork: Boolean
    ) {
        viewModelScope.launch {
            repository.updateBookCustomization(
                bookId = bookId,
                title = title,
                subtitle = subtitle,
                coverStyle = coverStyle,
                coverPhotoPath = coverPhotoPath,
                showCoverArtwork = showCoverArtwork
            )
        }
    }

    fun updatePageLayout(page: BookPageEntity, newLayout: PageLayoutType, newCaption: String) {
        viewModelScope.launch {
            repository.updatePageLayout(page, newLayout, newCaption)
        }
    }

    fun reorderBookPhotos(bookId: Long, orderedPhotoIds: List<Long>) {
        viewModelScope.launch {
            repository.reorderBookPhotos(bookId, orderedPhotoIds)
        }
    }

    fun deleteBook(book: BookEntity) {
        viewModelScope.launch {
            repository.deleteBook(book)
            _statusMessage.value = "Removed \"${book.title}\" from shelf."
        }
    }
}
