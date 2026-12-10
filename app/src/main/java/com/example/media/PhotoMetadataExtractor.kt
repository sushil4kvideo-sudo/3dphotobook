package com.example.media

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.location.Address
import android.location.Geocoder
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.example.data.model.PhotoEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class ExtractedPhotoMetadata(
    val sourceUri: Uri,
    val displayName: String,
    val takenTimestamp: Long,
    val hasExplicitDate: Boolean,
    val year: Int,
    val latitude: Double?,
    val longitude: Double?,
    val detectedLocation: String?,
    val aspectRatio: Float
) {
    val needsManualMetadata: Boolean
        get() = !hasExplicitDate || detectedLocation.isNullOrBlank()
}

class PhotoMetadataExtractor(private val context: Context) {

    private val exifDateFormats = listOf(
        SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US),
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US),
        SimpleDateFormat("yyyy:MM:dd", Locale.US)
    )

    suspend fun inspectUri(uri: Uri): ExtractedPhotoMetadata = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var displayName = queryDisplayName(resolver, uri) ?: "Memory_${System.currentTimeMillis()}"
        var mediaStoreDate = queryMediaStoreDate(resolver, uri)

        var exifDate: Long? = null
        var lat: Double? = null
        var lng: Double? = null
        var orientation = ExifInterface.ORIENTATION_NORMAL

        runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
                val dateStr = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                if (!dateStr.isNullOrBlank()) {
                    exifDate = parseExifDate(dateStr)
                }
                val latLong = FloatArray(2)
                if (exif.getLatLong(latLong)) {
                    val la = latLong[0].toDouble()
                    val lo = latLong[1].toDouble()
                    if (abs(la) > 0.0001 || abs(lo) > 0.0001) {
                        lat = la
                        lng = lo
                    }
                }
            }
        }

        val (width, height) = readDimensions(resolver, uri, orientation)
        val aspectRatio = if (height > 0) (width.toFloat() / height.toFloat()).coerceIn(0.45f, 2.2f) else 1.333f

        val resolvedDate = exifDate ?: mediaStoreDate ?: System.currentTimeMillis()
        val hasExplicitDate = exifDate != null || mediaStoreDate != null
        val calendar = Calendar.getInstance().apply { timeInMillis = resolvedDate }
        val year = calendar.get(Calendar.YEAR)

        val locationName = if (lat != null && lng != null) {
            reverseGeocode(lat!!, lng!!)
        } else {
            null
        }

        ExtractedPhotoMetadata(
            sourceUri = uri,
            displayName = displayName,
            takenTimestamp = resolvedDate,
            hasExplicitDate = hasExplicitDate,
            year = year,
            latitude = lat,
            longitude = lng,
            detectedLocation = locationName,
            aspectRatio = aspectRatio
        )
    }

    /**
     * Queries MediaStore for any images visible to this app without broad storage permissions
     * (compliant with Google Play Photo Picker policy; returns app-accessible MediaStore items).
     */
    suspend fun queryAccessibleMediaStoreUris(limit: Int = 15000): List<Uri> = withContext(Dispatchers.IO) {
        val uris = mutableListOf<Uri>()
        val projection = arrayOf(MediaStore.Images.Media._ID)
        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                while (cursor.moveToNext() && uris.size < limit) {
                    val id = cursor.getLong(idCol)
                    val contentUri = Uri.withAppendedPath(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        id.toString()
                    )
                    uris.add(contentUri)
                }
            }
        }
        uris
    }

    /**
     * Fast batch MediaStore scan that extracts date, aspect ratio, and album/folder category
     * directly from MediaStore columns so thousands of photos can be organized into books immediately
     * after storage permission is granted.
     */
    suspend fun scanMediaStorePhotos(limit: Int = 15000): List<PhotoEntity> = withContext(Dispatchers.IO) {
        val results = mutableListOf<PhotoEntity>()
        val projectionList = mutableListOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.SIZE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            projectionList.add(MediaStore.Images.Media.RELATIVE_PATH)
            projectionList.add(MediaStore.Images.Media.ORIENTATION)
        } else {
            @Suppress("DEPRECATION")
            projectionList.add(MediaStore.Images.Media.DATA)
            projectionList.add(MediaStore.Images.Media.ORIENTATION)
        }

        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        val selection = "${MediaStore.Images.Media.SIZE} > 0"

        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projectionList.toTypedArray(),
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                val takenCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                val addedCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)
                val modifiedCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
                val widthCol = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)
                val orientationCol = cursor.getColumnIndex(MediaStore.Images.Media.ORIENTATION)
                val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                } else -1
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
                } else -1
                @Suppress("DEPRECATION")
                val dataCol = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Images.Media.DATA)
                } else -1

                val cal = Calendar.getInstance()
                while (cursor.moveToNext() && results.size < limit) {
                    val id = cursor.getLong(idCol)
                    val contentUri = Uri.withAppendedPath(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        id.toString()
                    ).toString()

                    val displayName = if (nameCol >= 0) {
                        cursor.getString(nameCol)?.takeIf { it.isNotBlank() } ?: "Photo_$id.jpg"
                    } else "Photo_$id.jpg"

                    val takenMs = if (takenCol >= 0) cursor.getLong(takenCol) else 0L
                    val addedSec = if (addedCol >= 0) cursor.getLong(addedCol) else 0L
                    val modifiedSec = if (modifiedCol >= 0) cursor.getLong(modifiedCol) else 0L
                    val timestamp = when {
                        takenMs > 0L -> takenMs
                        addedSec > 0L -> addedSec * 1000L
                        modifiedSec > 0L -> modifiedSec * 1000L
                        else -> System.currentTimeMillis()
                    }
                    cal.timeInMillis = timestamp
                    val year = cal.get(Calendar.YEAR).coerceIn(1990, 2100)

                    val rawW = if (widthCol >= 0) cursor.getInt(widthCol) else 0
                    val rawH = if (heightCol >= 0) cursor.getInt(heightCol) else 0
                    val orient = if (orientationCol >= 0) cursor.getInt(orientationCol) else 0
                    val swap = orient == 90 || orient == 270
                    val w = if (swap) rawH else rawW
                    val h = if (swap) rawW else rawH
                    val aspectRatio = if (w > 0 && h > 0) {
                        (w.toFloat() / h.toFloat()).coerceIn(0.45f, 2.2f)
                    } else 1.333f

                    val rawBucket = when {
                        bucketCol >= 0 -> cursor.getString(bucketCol)
                        relPathCol >= 0 -> cursor.getString(relPathCol)
                            ?.trim('/')
                            ?.substringAfterLast('/')
                        dataCol >= 0 -> cursor.getString(dataCol)
                            ?.let { File(it).parentFile?.name }
                        else -> null
                    }
                    val categoryName = normalizeCategoryName(rawBucket)

                    results.add(
                        PhotoEntity(
                            storagePath = contentUri,
                            originalUri = contentUri,
                            displayName = displayName,
                            takenTimestamp = timestamp,
                            year = year,
                            latitude = null,
                            longitude = null,
                            locationName = categoryName,
                            aspectRatio = aspectRatio,
                            caption = ""
                        )
                    )
                }
            }
        }
        results
    }

    private fun normalizeCategoryName(rawBucket: String?): String {
        val trimmed = rawBucket?.trim().orEmpty()
        if (trimmed.isBlank()) return "My Photos"
        return when (trimmed.lowercase(Locale.US)) {
            "camera", "dcim" -> "Camera Roll"
            "whatsapp images", "whatsapp" -> "WhatsApp"
            "screenshots", "screenshot" -> "Screenshots"
            "download", "downloads" -> "Downloads"
            "pictures" -> "Pictures"
            else -> trimmed
        }
    }

    /**
     * Copies and normalizes orientation of an imported gallery photo into app-private offline storage
     * while preserving high quality and original aspect ratio.
     */
    suspend fun persistLocally(
        meta: ExtractedPhotoMetadata,
        overrideYear: Int,
        overrideLocation: String,
        caption: String = ""
    ): PhotoEntity = withContext(Dispatchers.IO) {
        val photosDir = File(context.filesDir, "memory_photos").apply { mkdirs() }
        val targetFile = File(photosDir, "img_${UUID.randomUUID()}.jpg")

        val resolver = context.contentResolver
        var orientation = ExifInterface.ORIENTATION_NORMAL
        runCatching {
            resolver.openInputStream(meta.sourceUri)?.use { stream ->
                orientation = ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(meta.sourceUri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sampleSize = 1
        while (maxDim / sampleSize > 2400) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val rawBitmap = resolver.openInputStream(meta.sourceUri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: throw IllegalStateException("Unable to decode selected image")

        val orientedBitmap = applyExifOrientation(rawBitmap, orientation)
        if (orientedBitmap !== rawBitmap) {
            rawBitmap.recycle()
        }

        val finalAspect = (orientedBitmap.width.toFloat() / orientedBitmap.height.toFloat())
            .coerceIn(0.45f, 2.2f)

        FileOutputStream(targetFile).use { out ->
            orientedBitmap.compress(Bitmap.CompressFormat.JPEG, 93, out)
        }
        orientedBitmap.recycle()

        val calendar = Calendar.getInstance().apply {
            timeInMillis = meta.takenTimestamp
            set(Calendar.YEAR, overrideYear)
        }

        PhotoEntity(
            storagePath = targetFile.absolutePath,
            originalUri = meta.sourceUri.toString(),
            displayName = meta.displayName,
            takenTimestamp = calendar.timeInMillis,
            year = overrideYear,
            latitude = meta.latitude,
            longitude = meta.longitude,
            locationName = overrideLocation.trim().ifBlank { "My Travels" },
            aspectRatio = finalAspect,
            caption = caption
        )
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? {
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    private fun queryMediaStoreDate(resolver: ContentResolver, uri: Uri): Long? {
        return runCatching {
            val cols = arrayOf(
                MediaStore.Images.Media.DATE_TAKEN,
                MediaStore.Images.Media.DATE_ADDED
            )
            resolver.query(uri, cols, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val taken = c.getLong(0)
                    if (taken > 0L) return@use taken
                    val addedSec = c.getLong(1)
                    if (addedSec > 0L) return@use addedSec * 1000L
                }
                null
            }
        }.getOrNull()
    }

    private fun parseExifDate(raw: String): Long? {
        for (fmt in exifDateFormats) {
            val parsed = runCatching { fmt.parse(raw)?.time }.getOrNull()
            if (parsed != null && parsed > 0L) return parsed
        }
        return null
    }

    private fun readDimensions(
        resolver: ContentResolver,
        uri: Uri,
        orientation: Int
    ): Pair<Int, Int> {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        }
        val rotated = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
        return if (rotated) opts.outHeight to opts.outWidth else opts.outWidth to opts.outHeight
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    suspend fun reverseGeocode(lat: Double, lng: Double): String? {
        if (Geocoder.isPresent()) {
            val geocoderResult = withTimeoutOrNull(1400L) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine<String?> { cont ->
                        runCatching {
                            val geocoder = Geocoder(context, Locale.getDefault())
                            geocoder.getFromLocation(lat, lng, 1) { addresses ->
                                val city = extractCityName(addresses.firstOrNull())
                                if (cont.isActive) cont.resume(city)
                            }
                        }.onFailure {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    runCatching {
                        val geocoder = Geocoder(context, Locale.getDefault())
                        val addresses = geocoder.getFromLocation(lat, lng, 1)
                        extractCityName(addresses?.firstOrNull())
                    }.getOrNull()
                }
            }
            if (!geocoderResult.isNullOrBlank()) return geocoderResult
        }
        return offlineNearestCity(lat, lng)
    }

    private fun extractCityName(address: Address?): String? {
        if (address == null) return null
        return address.locality
            ?: address.subAdminArea
            ?: address.adminArea
            ?: address.countryName
    }

    companion object {
        private data class KnownPlace(val name: String, val lat: Double, val lng: Double, val radiusKm: Double)

        private val knownCities = listOf(
            KnownPlace("Paris", 48.8566, 2.3522, 65.0),
            KnownPlace("Jaipur", 26.9124, 75.7873, 65.0),
            KnownPlace("Mumbai", 19.0760, 72.8777, 65.0),
            KnownPlace("New Delhi", 28.6139, 77.2090, 65.0),
            KnownPlace("Udaipur", 24.5854, 73.7125, 55.0),
            KnownPlace("Goa", 15.2993, 74.1240, 75.0),
            KnownPlace("Bengaluru", 12.9716, 77.5946, 60.0),
            KnownPlace("Amalfi Coast", 40.6340, 14.6027, 55.0),
            KnownPlace("Rome", 41.9028, 12.4964, 60.0),
            KnownPlace("London", 51.5074, -0.1278, 70.0),
            KnownPlace("New York", 40.7128, -74.0060, 75.0),
            KnownPlace("San Francisco", 37.7749, -122.4194, 65.0),
            KnownPlace("Tokyo", 35.6762, 139.6503, 75.0),
            KnownPlace("Kyoto", 35.0116, 135.7681, 55.0),
            KnownPlace("Barcelona", 41.3874, 2.1686, 60.0),
            KnownPlace("Singapore", 1.3521, 103.8198, 45.0),
            KnownPlace("Dubai", 25.2048, 55.2708, 65.0)
        )

        fun offlineNearestCity(lat: Double, lng: Double): String? {
            var best: KnownPlace? = null
            var bestDist = Double.MAX_VALUE
            for (place in knownCities) {
                val dist = haversineKm(lat, lng, place.lat, place.lng)
                if (dist <= place.radiusKm && dist < bestDist) {
                    best = place
                    bestDist = dist
                }
            }
            return best?.name
        }

        private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6371.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
            return 2 * r * atan2(sqrt(a), sqrt(1 - a))
        }
    }
}
