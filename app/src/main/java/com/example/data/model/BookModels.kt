package com.example.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class BookCategory {
    YEAR,
    LOCATION,
    CUSTOM
}

enum class CoverStyle(
    val displayName: String,
    val coverHex: Long,
    val spineHex: Long,
    val titleHex: Long,
    val accentHex: Long
) {
    BLUSH_PARIS(
        displayName = "Blush Rose",
        coverHex = 0xFFF39CB3,
        spineHex = 0xFFDC7E98,
        titleHex = 0xFFFFFFFF,
        accentHex = 0xFFD9A679
    ),
    SAGE_LINEN(
        displayName = "Sage Linen",
        coverHex = 0xFFA5BBB4,
        spineHex = 0xFF8AA29B,
        titleHex = 0xFF283531,
        accentHex = 0xFFE6DFD3
    ),
    TERRACOTTA_CLOTH(
        displayName = "Jaipur Terracotta",
        coverHex = 0xFFC85D53,
        spineHex = 0xFFA8483F,
        titleHex = 0xFFFFF8F0,
        accentHex = 0xFFE8C17D
    ),
    SAND_EDITORIAL(
        displayName = "Warm Sand",
        coverHex = 0xFFD8CFC2,
        spineHex = 0xFFBDB2A3,
        titleHex = 0xFF2B1D16,
        accentHex = 0xFF8C6D4F
    ),
    CHARCOAL_LEATHER(
        displayName = "Charcoal Leather",
        coverHex = 0xFF26292E,
        spineHex = 0xFF17191C,
        titleHex = 0xFFF4EDE3,
        accentHex = 0xFFCFA76E
    ),
    OCEAN_NAVY(
        displayName = "Coastal Navy",
        coverHex = 0xFF2A4158,
        spineHex = 0xFF1D2F40,
        titleHex = 0xFFF9F5EE,
        accentHex = 0xFFD9A679
    )
}

enum class PageLayoutType(val displayName: String, val slotCount: Int) {
    FULL_BLEED("Full Page", 1),
    TWO_SPLIT("Editorial Duo", 2),
    THREE_COLLAGE("Three-Photo Collage", 3),
    TRAVEL_FEATURE("Travel Feature", 3),
    GALLERY_GRID("Four-Frame Grid", 4),
    FIVE_COLLAGE("Magazine Mosaic • Five Photos", 5)
}

@Entity(tableName = "photos")
data class PhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Local file path (for imported photos) or "drawable://<resName>" for starter showcase photos */
    val storagePath: String,
    val originalUri: String,
    val displayName: String,
    val takenTimestamp: Long,
    val year: Int,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationName: String,
    val aspectRatio: Float = 1.333f,
    val caption: String = ""
)

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val subtitle: String,
    val category: BookCategory,
    val yearTag: Int? = null,
    val locationTag: String? = null,
    val coverStyle: CoverStyle = CoverStyle.BLUSH_PARIS,
    val coverPhotoPath: String? = null,
    val showCoverArtwork: Boolean = true,
    val lastOpenedSpread: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
    /** 0 = automatic layout rhythm; 1..5 = fixed photos per page. */
    val defaultPagePhotoCount: Int = 0
)

@Entity(
    tableName = "book_pages",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("bookId")]
)
data class BookPageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val pageIndex: Int,
    val layoutType: PageLayoutType,
    val heading: String,
    val caption: String,
    val dateLabel: String,
    val locationLabel: String,
    /** Comma-separated PhotoEntity IDs preserving order */
    val photoIdsCsv: String
)

data class BookWithPages(
    val book: BookEntity,
    val pages: List<BookPageEntity>,
    val photos: Map<Long, PhotoEntity>
) {
    val totalPhotos: Int
        get() = pages.flatMap { it.photoIdList() }.distinct().size

    val totalSpreads: Int
        get() = ((pages.size + 1) / 2).coerceAtLeast(1)
}

fun BookPageEntity.photoIdList(): List<Long> =
    photoIdsCsv.split(",")
        .mapNotNull { it.trim().toLongOrNull() }
