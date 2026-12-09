package com.example.cloud

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import com.example.R
import com.example.data.local.MemoryBookDao
import com.example.data.model.BookCategory
import com.example.data.model.BookEntity
import com.example.data.model.BookPageEntity
import com.example.data.model.BookWithPages
import com.example.data.model.CoverStyle
import com.example.data.model.PageLayoutType
import com.example.data.model.PhotoEntity
import com.example.data.model.photoIdList
import com.example.render.PageBitmapRenderer
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

class CloudSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    fun observeCloudAlbums(userId: String): Flow<List<CloudAlbum>> =
        db.collection("users")
            .document(userId)
            .collection("albums")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    CloudAlbum::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
            }

    suspend fun backupBooksToCloud(
        userId: String,
        books: List<BookWithPages>,
        pageRenderer: PageBitmapRenderer
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val user = auth.currentUser
                ?: error("User must be signed in with Google before backing up.")
            check(user.uid == userId) { "Signed-in user changed; refusing cross-user write." }

            val userRef = db.collection("users").document(userId)
            val totalPhotosCount = books.flatMap { it.photos.keys }.distinct().size.toLong()
            val profileSnapshot = userRef.get().await()
            val displayName = user.displayName?.takeIf { it.isNotBlank() } ?: "MemoryBook Traveler"
            val email = user.email

            if (profileSnapshot.exists()) {
                val updatePayload = mutableMapOf<String, Any>(
                    "userId" to userId,
                    "displayName" to displayName.take(120),
                    "albumCount" to books.size.toLong(),
                    "photoCount" to totalPhotosCount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!email.isNullOrBlank()) {
                    updatePayload["email"] = email.take(200)
                }
                userRef.update(updatePayload).await()
            } else {
                val createPayload = mutableMapOf<String, Any>(
                    "userId" to userId,
                    "displayName" to displayName.take(120),
                    "albumCount" to books.size.toLong(),
                    "photoCount" to totalPhotosCount,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!email.isNullOrBlank()) {
                    createPayload["email"] = email.take(200)
                }
                userRef.set(createPayload).await()
            }

            var syncedCount = 0
            for (item in books) {
                backupSingleBook(userId, item, pageRenderer)
                syncedCount++
            }
            Result.success(syncedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$userId/albums")
            Result.failure(e)
        }
    }

    private suspend fun backupSingleBook(
        userId: String,
        bookWithPages: BookWithPages,
        pageRenderer: PageBitmapRenderer
    ) {
        val book = bookWithPages.book
        val albumDocId = stableAlbumDocId(book)
        val albumRef = db.collection("users")
            .document(userId)
            .collection("albums")
            .document(albumDocId)

        val pagesArray = JSONArray()
        val referencedPhotos = linkedMapOf<String, PhotoEntity>()

        bookWithPages.pages.sortedBy { it.pageIndex }.forEach { page ->
            val photoKeys = JSONArray()
            page.photoIdList().forEach { pid ->
                val photo = bookWithPages.photos[pid]
                if (photo != null) {
                    val pKey = stablePhotoDocId(photo)
                    photoKeys.put(pKey)
                    referencedPhotos[pKey] = photo
                }
            }
            pagesArray.put(
                JSONObject().apply {
                    put("pageIndex", page.pageIndex)
                    put("layoutType", page.layoutType.name)
                    put("heading", page.heading)
                    put("caption", page.caption)
                    put("dateLabel", page.dateLabel)
                    put("locationLabel", page.locationLabel)
                    put("photoKeys", photoKeys)
                }
            )
        }

        val coverPreview = encodeCoverThumbnail(book, pageRenderer)
        val cloudAlbum = CloudAlbum(
            userId = userId,
            title = book.title,
            subtitle = book.subtitle,
            category = book.category.name,
            coverStyle = book.coverStyle.name,
            coverPhotoPath = book.coverPhotoPath,
            coverPreviewBase64 = coverPreview,
            showCoverArtwork = book.showCoverArtwork,
            yearTag = book.yearTag?.toLong(),
            locationTag = book.locationTag,
            lastOpenedSpread = book.lastOpenedSpread.toLong(),
            defaultPagePhotoCount = book.defaultPagePhotoCount.toLong(),
            pageCount = bookWithPages.pages.size.toLong(),
            photoCount = referencedPhotos.size.toLong(),
            pagesJson = pagesArray.toString()
        )

        val existing = albumRef.get().await()
        if (existing.exists()) {
            albumRef.update(cloudAlbum.toUpdateMap()).await()
        } else {
            albumRef.set(cloudAlbum.toCreateMap()).await()
        }

        referencedPhotos.forEach { (photoKey, photo) ->
            val photoRef = albumRef.collection("photos").document(photoKey)
            val photoSnap = photoRef.get().await()
            if (!photoSnap.exists()) {
                val preview = encodePhotoPreview(photo, pageRenderer)
                val cloudPhoto = CloudPhoto(
                    userId = userId,
                    albumId = albumDocId,
                    displayName = photo.displayName,
                    locationName = photo.locationName,
                    year = photo.year.toLong(),
                    takenTimestamp = photo.takenTimestamp.coerceAtLeast(0L),
                    aspectRatio = photo.aspectRatio.toDouble().coerceIn(0.1, 10.0),
                    caption = photo.caption,
                    storagePath = photo.storagePath,
                    previewBase64 = preview
                )
                photoRef.set(cloudPhoto.toCreateMap()).await()
            }
        }
    }

    suspend fun restoreMissingAlbumsToLocal(
        userId: String,
        cloudAlbums: List<CloudAlbum>,
        localDao: MemoryBookDao,
        filesDir: File
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val uid = auth.currentUser?.uid
                ?: error("User must be signed in with Google before restoring.")
            check(uid == userId) { "Signed-in user changed; refusing restore." }

            val existingLocal = localDao.getAllBooksOnce()
            val existingKeys = existingLocal.map { "${it.category.name}|${it.title.lowercase()}" }.toSet()
            var restoredCount = 0

            val photosFolder = File(filesDir, "memory_photos").apply { mkdirs() }

            for (album in cloudAlbums) {
                val key = "${album.category}|${album.title.lowercase()}"
                if (key in existingKeys) continue

                val photoSnaps = db.collection("users")
                    .document(userId)
                    .collection("albums")
                    .document(album.id)
                    .collection("photos")
                    .get()
                    .await()
                    .toObjects(CloudPhoto::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

                val restoredPhotoIdsByKey = mutableMapOf<String, Long>()
                var coverPathResolved = album.coverPhotoPath

                for (cp in photoSnaps) {
                    val resolvedPath = resolveRestoredPhotoPath(cp, photosFolder)
                    val insertedId = localDao.insertPhoto(
                        PhotoEntity(
                            storagePath = resolvedPath,
                            originalUri = cp.storagePath,
                            displayName = cp.displayName,
                            takenTimestamp = cp.takenTimestamp,
                            year = cp.year.toInt(),
                            locationName = cp.locationName,
                            aspectRatio = cp.aspectRatio.toFloat(),
                            caption = cp.caption
                        )
                    )
                    restoredPhotoIdsByKey[cp.id] = insertedId
                    if (coverPathResolved == cp.storagePath) {
                        coverPathResolved = resolvedPath
                    }
                }

                val category = runCatching { BookCategory.valueOf(album.category) }
                    .getOrDefault(BookCategory.CUSTOM)
                val coverStyle = runCatching { CoverStyle.valueOf(album.coverStyle) }
                    .getOrDefault(CoverStyle.SAND_EDITORIAL)

                val newBookId = localDao.insertBook(
                    BookEntity(
                        title = album.title,
                        subtitle = album.subtitle,
                        category = category,
                        yearTag = album.yearTag?.toInt(),
                        locationTag = album.locationTag,
                        coverStyle = coverStyle,
                        coverPhotoPath = coverPathResolved,
                        showCoverArtwork = album.showCoverArtwork,
                        lastOpenedSpread = album.lastOpenedSpread.toInt(),
                        defaultPagePhotoCount = album.defaultPagePhotoCount.toInt().coerceIn(0, 5)
                    )
                )

                val pageEntities = parseCloudPages(
                    bookId = newBookId,
                    pagesJson = album.pagesJson,
                    photoIdsByKey = restoredPhotoIdsByKey
                )
                if (pageEntities.isNotEmpty()) {
                    localDao.insertPages(pageEntities)
                }
                restoredCount++
            }

            Result.success(restoredCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "users/$userId/albums")
            Result.failure(e)
        }
    }

    suspend fun deleteCloudAlbum(userId: String, albumId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val uid = auth.currentUser?.uid
                    ?: error("User must be signed in with Google before deleting.")
                check(uid == userId) { "Signed-in user changed; refusing delete." }

                val albumRef = db.collection("users")
                    .document(userId)
                    .collection("albums")
                    .document(albumId)

                val photos = albumRef.collection("photos").get().await()
                for (docSnap in photos.documents) {
                    docSnap.reference.delete().await()
                }
                albumRef.delete().await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.DELETE, "users/$userId/albums/$albumId")
                Result.failure(e)
            }
        }

    private fun parseCloudPages(
        bookId: Long,
        pagesJson: String,
        photoIdsByKey: Map<String, Long>
    ): List<BookPageEntity> {
        return runCatching {
            val arr = JSONArray(pagesJson)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val keysArr = obj.optJSONArray("photoKeys") ?: JSONArray()
                val mappedIds = (0 until keysArr.length()).mapNotNull { k ->
                    photoIdsByKey[keysArr.optString(k)]
                }
                val layout = runCatching {
                    PageLayoutType.valueOf(obj.optString("layoutType"))
                }.getOrDefault(PageLayoutType.FULL_BLEED)

                BookPageEntity(
                    bookId = bookId,
                    pageIndex = obj.optInt("pageIndex", i),
                    layoutType = layout,
                    heading = obj.optString("heading", "Memories"),
                    caption = obj.optString("caption", ""),
                    dateLabel = obj.optString("dateLabel", ""),
                    locationLabel = obj.optString("locationLabel", ""),
                    photoIdsCsv = mappedIds.joinToString(",")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun resolveRestoredPhotoPath(photo: CloudPhoto, photosFolder: File): String {
        if (photo.storagePath.startsWith("drawable://")) {
            return photo.storagePath
        }
        val localFile = File(photo.storagePath)
        if (localFile.exists()) {
            return localFile.absolutePath
        }
        val b64 = photo.previewBase64
        if (!b64.isNullOrBlank()) {
            val outFile = File(photosFolder, "cloud_${photo.id}.jpg")
            runCatching {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                outFile.writeBytes(bytes)
                return outFile.absolutePath
            }
        }
        return photo.storagePath
    }

    private fun encodeCoverThumbnail(book: BookEntity, pageRenderer: PageBitmapRenderer): String? {
        return runCatching {
            val bmp = pageRenderer.renderCoverBitmap(book, width = 240, height = 300)
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 65, baos)
            bmp.recycle()
            val encoded = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            if (encoded.length <= 160_000) encoded else null
        }.getOrNull()
    }

    private fun encodePhotoPreview(photo: PhotoEntity, pageRenderer: PageBitmapRenderer): String? {
        if (photo.storagePath.startsWith("drawable://")) return null
        return runCatching {
            val bmp = pageRenderer.loadBitmap(photo.storagePath, maxDim = 420) ?: return null
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 65, baos)
            bmp.recycle()
            val encoded = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            if (encoded.length <= 160_000) encoded else null
        }.getOrNull()
    }

    private fun stableAlbumDocId(book: BookEntity): String {
        val cleanTitle = book.title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(32)
        return "alb_${book.category.name.lowercase()}_${cleanTitle.ifBlank { "book" }}_${book.id}"
    }

    private fun stablePhotoDocId(photo: PhotoEntity): String {
        val hash = photo.storagePath.hashCode().toUInt().toString(16)
        return "ph_${photo.year}_$hash"
    }
}
