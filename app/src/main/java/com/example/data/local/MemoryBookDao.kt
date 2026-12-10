package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.Update
import com.example.data.model.BookCategory
import com.example.data.model.BookEntity
import com.example.data.model.BookPageEntity
import com.example.data.model.CoverStyle
import com.example.data.model.PageLayoutType
import com.example.data.model.PhotoEntity
import kotlinx.coroutines.flow.Flow

class MemoryConverters {
    @TypeConverter
    fun fromCategory(value: BookCategory): String = value.name

    @TypeConverter
    fun toCategory(value: String): BookCategory =
        runCatching { BookCategory.valueOf(value) }.getOrDefault(BookCategory.CUSTOM)

    @TypeConverter
    fun fromCoverStyle(value: CoverStyle): String = value.name

    @TypeConverter
    fun toCoverStyle(value: String): CoverStyle =
        runCatching { CoverStyle.valueOf(value) }.getOrDefault(CoverStyle.SAGE_LINEN)

    @TypeConverter
    fun fromPageLayout(value: PageLayoutType): String = value.name

    @TypeConverter
    fun toPageLayout(value: String): PageLayoutType =
        runCatching { PageLayoutType.valueOf(value) }.getOrDefault(PageLayoutType.FULL_BLEED)
}

@Dao
interface MemoryBookDao {
    @Query("SELECT * FROM books ORDER BY updatedAt DESC")
    fun observeAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books ORDER BY updatedAt DESC")
    suspend fun getAllBooksOnce(): List<BookEntity>

    @Query("SELECT * FROM books WHERE id = :bookId")
    fun observeBook(bookId: Long): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :bookId")
    suspend fun getBookById(bookId: Long): BookEntity?

    @Query("SELECT * FROM books WHERE category = 'YEAR' AND yearTag = :year LIMIT 1")
    suspend fun findYearBook(year: Int): BookEntity?

    @Query("SELECT * FROM books WHERE category = 'LOCATION' AND LOWER(locationTag) = LOWER(:location) LIMIT 1")
    suspend fun findLocationBook(location: String): BookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBook(book: BookEntity): Long

    @Update
    suspend fun updateBook(book: BookEntity)

    @Delete
    suspend fun deleteBook(book: BookEntity)

    @Query("UPDATE books SET lastOpenedSpread = :spread, updatedAt = :updatedAt WHERE id = :bookId")
    suspend fun updateLastOpenedSpread(bookId: Long, spread: Int, updatedAt: Long = System.currentTimeMillis())

    @Query("SELECT * FROM book_pages WHERE bookId = :bookId ORDER BY pageIndex ASC")
    fun observePagesForBook(bookId: Long): Flow<List<BookPageEntity>>

    @Query("SELECT * FROM book_pages WHERE bookId = :bookId ORDER BY pageIndex ASC")
    suspend fun getPagesForBookOnce(bookId: Long): List<BookPageEntity>

    @Query("SELECT * FROM book_pages")
    fun observeAllPages(): Flow<List<BookPageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPages(pages: List<BookPageEntity>)

    @Update
    suspend fun updatePage(page: BookPageEntity)

    @Query("DELETE FROM book_pages WHERE bookId = :bookId")
    suspend fun deletePagesForBook(bookId: Long)

    @Query("SELECT * FROM photos ORDER BY takenTimestamp DESC")
    fun observeAllPhotos(): Flow<List<PhotoEntity>>

    @Query("SELECT * FROM photos ORDER BY takenTimestamp DESC")
    suspend fun getAllPhotosOnce(): List<PhotoEntity>

    @Query("SELECT * FROM photos WHERE id IN (:ids)")
    suspend fun getPhotosByIds(ids: List<Long>): List<PhotoEntity>

    @Query("SELECT * FROM photos WHERE originalUri = :uri LIMIT 1")
    suspend fun findPhotoByOriginalUri(uri: String): PhotoEntity?

    @Query("SELECT originalUri FROM photos")
    suspend fun getAllOriginalUris(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPhoto(photo: PhotoEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPhotos(photos: List<PhotoEntity>): List<Long>

    @Update
    suspend fun updatePhoto(photo: PhotoEntity)

    @Delete
    suspend fun deletePhoto(photo: PhotoEntity)

    @Transaction
    suspend fun replaceBookPages(bookId: Long, newPages: List<BookPageEntity>) {
        deletePagesForBook(bookId)
        insertPages(newPages)
    }

    @Transaction
    suspend fun insertBookWithPages(book: BookEntity, pagesBuilder: (Long) -> List<BookPageEntity>): Long {
        val id = insertBook(book)
        val built = pagesBuilder(id)
        if (built.isNotEmpty()) {
            insertPages(built)
        }
        return id
    }
}
