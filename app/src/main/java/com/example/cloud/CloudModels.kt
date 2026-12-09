package com.example.cloud

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val albumCount: Long = 0L,
    val photoCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudAlbum(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val subtitle: String = "",
    val category: String = "CUSTOM",
    val coverStyle: String = "BLUSH_PARIS",
    val coverPhotoPath: String? = null,
    val coverPreviewBase64: String? = null,
    val showCoverArtwork: Boolean = true,
    val yearTag: Long? = null,
    val locationTag: String? = null,
    val lastOpenedSpread: Long = 0L,
    val defaultPagePhotoCount: Long = 0L,
    val pageCount: Long = 0L,
    val photoCount: Long = 0L,
    val pagesJson: String = "[]",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> =
        mapOf(
            "userId" to userId,
            "title" to title.take(100).ifBlank { "Memory Album" },
            "subtitle" to subtitle.take(160),
            "category" to category,
            "coverStyle" to coverStyle,
            "coverPhotoPath" to coverPhotoPath,
            "coverPreviewBase64" to coverPreviewBase64,
            "showCoverArtwork" to showCoverArtwork,
            "yearTag" to yearTag,
            "locationTag" to locationTag?.take(100),
            "lastOpenedSpread" to lastOpenedSpread.coerceAtLeast(0L),
            "defaultPagePhotoCount" to defaultPagePhotoCount.coerceIn(0L, 5L),
            "pageCount" to pageCount.coerceAtLeast(0L),
            "photoCount" to photoCount.coerceAtLeast(0L),
            "pagesJson" to pagesJson.ifBlank { "[]" },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }

    fun toUpdateMap(): Map<String, Any> =
        mapOf(
            "userId" to userId,
            "title" to title.take(100).ifBlank { "Memory Album" },
            "subtitle" to subtitle.take(160),
            "category" to category,
            "coverStyle" to coverStyle,
            "coverPhotoPath" to coverPhotoPath,
            "coverPreviewBase64" to coverPreviewBase64,
            "showCoverArtwork" to showCoverArtwork,
            "yearTag" to yearTag,
            "locationTag" to locationTag?.take(100),
            "lastOpenedSpread" to lastOpenedSpread.coerceAtLeast(0L),
            "defaultPagePhotoCount" to defaultPagePhotoCount.coerceIn(0L, 5L),
            "pageCount" to pageCount.coerceAtLeast(0L),
            "photoCount" to photoCount.coerceAtLeast(0L),
            "pagesJson" to pagesJson.ifBlank { "[]" },
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }
}

@Keep
@IgnoreExtraProperties
data class CloudPhoto(
    @DocumentId val id: String = "",
    val userId: String = "",
    val albumId: String = "",
    val displayName: String = "",
    val locationName: String = "",
    val year: Long = 2025L,
    val takenTimestamp: Long = 0L,
    val aspectRatio: Double = 1.333,
    val caption: String = "",
    val storagePath: String = "",
    val previewBase64: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> =
        mapOf(
            "userId" to userId,
            "albumId" to albumId,
            "displayName" to displayName.take(160).ifBlank { "Memory Photo" },
            "locationName" to locationName.take(120).ifBlank { "Memories" },
            "year" to year.coerceIn(1900L, 2200L),
            "takenTimestamp" to takenTimestamp.coerceAtLeast(0L),
            "aspectRatio" to aspectRatio.coerceIn(0.1, 10.0),
            "caption" to caption.take(500),
            "storagePath" to storagePath.take(500),
            "previewBase64" to previewBase64,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }.mapValues { it.value!! }
}
