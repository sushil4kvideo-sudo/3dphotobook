package com.example.cloud

import android.graphics.BitmapFactory
import com.example.data.model.PhotoEntity
import com.example.data.repository.MemoryBookRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class PickerSession(
    val id: String,
    val pickerUri: String,
    val pollIntervalSeconds: Long,
    val mediaItemsSet: Boolean
)

data class PickedGooglePhoto(
    val id: String,
    val baseUrl: String,
    val mimeType: String,
    val filename: String,
    val createTimeIso: String?,
    val width: Int,
    val height: Int
)

data class GooglePhotosImportResult(
    val downloadedCount: Int,
    val skippedCount: Int,
    val affectedBookCount: Int
)

class GooglePhotosUnauthorizedException(message: String) : IllegalStateException(message)

class GooglePhotosRepository(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()
) {

    suspend fun createPickerSession(
        accessToken: String,
        maxItemCount: Int = MemoryBookRepository.MAX_PHOTOS_PER_BOOK
    ): Result<PickerSession> = withContext(Dispatchers.IO) {
        try {
            val bodyJson = JSONObject().apply {
                put(
                    "pickingConfig",
                    JSONObject().put("maxItemCount", maxItemCount.coerceIn(1, 2000))
                )
            }.toString()

            val request = Request.Builder()
                .url("$PICKER_BASE_URL/sessions")
                .addHeader("Authorization", "Bearer $accessToken")
                .addHeader("Accept", "application/json")
                .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (response.code == 401 || response.code == 403) {
                    throw GooglePhotosUnauthorizedException(
                        "Google Photos permission expired or missing (${response.code}). Please link again."
                    )
                }
                if (!response.isSuccessful) {
                    throw IllegalStateException(extractApiErrorMessage(raw, response.code))
                }
                Result.success(parsePickerSessionJson(raw))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getPickerSession(
        accessToken: String,
        sessionId: String
    ): Result<PickerSession> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$PICKER_BASE_URL/sessions/$sessionId")
                .addHeader("Authorization", "Bearer $accessToken")
                .addHeader("Accept", "application/json")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (response.code == 401 || response.code == 403) {
                    throw GooglePhotosUnauthorizedException(
                        "Google Photos authorization expired (${response.code})."
                    )
                }
                if (!response.isSuccessful) {
                    throw IllegalStateException(extractApiErrorMessage(raw, response.code))
                }
                Result.success(parsePickerSessionJson(raw))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun listSessionPhotos(
        accessToken: String,
        sessionId: String
    ): Result<List<PickedGooglePhoto>> = withContext(Dispatchers.IO) {
        try {
            val allPhotos = mutableListOf<PickedGooglePhoto>()
            var pageToken: String? = null
            var pagesFetched = 0

            do {
                val urlBuilder = StringBuilder("$PICKER_BASE_URL/mediaItems?sessionId=$sessionId&pageSize=100")
                if (!pageToken.isNullOrBlank()) {
                    urlBuilder.append("&pageToken=").append(java.net.URLEncoder.encode(pageToken, "UTF-8"))
                }

                val request = Request.Builder()
                    .url(urlBuilder.toString())
                    .addHeader("Authorization", "Bearer $accessToken")
                    .addHeader("Accept", "application/json")
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (response.code == 401 || response.code == 403) {
                        throw GooglePhotosUnauthorizedException(
                            "Google Photos session authorization failed (${response.code})."
                        )
                    }
                    if (!response.isSuccessful) {
                        throw IllegalStateException(extractApiErrorMessage(raw, response.code))
                    }
                    val (items, next) = parseMediaItemsResponseJson(raw)
                    allPhotos.addAll(items)
                    pageToken = next
                }
                pagesFetched++
            } while (!pageToken.isNullOrBlank() && pagesFetched < 30)

            Result.success(allPhotos)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deletePickerSession(accessToken: String, sessionId: String) =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url("$PICKER_BASE_URL/sessions/$sessionId")
                    .addHeader("Authorization", "Bearer $accessToken")
                    .delete()
                    .build()
                httpClient.newCall(request).execute().close()
            }
        }

    suspend fun importPickedPhotosAndCreateBooks(
        accessToken: String,
        sessionId: String,
        filesDir: File,
        bookRepository: MemoryBookRepository,
        onProgress: (downloaded: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<GooglePhotosImportResult> = withContext(Dispatchers.IO) {
        try {
            val items = listSessionPhotos(accessToken, sessionId).getOrThrow()
            if (items.isEmpty()) {
                deletePickerSession(accessToken, sessionId)
                return@withContext Result.success(GooglePhotosImportResult(0, 0, 0))
            }

            val existingUris = bookRepository.getAllOriginalUriSet()
            val photosFolder = File(filesDir, "memory_photos").apply { mkdirs() }

            val newEntities = mutableListOf<PhotoEntity>()
            var skipped = 0
            val total = items.size

            items.forEachIndexed { index, item ->
                val originalUri = "gphotos://${item.id}"
                if (originalUri in existingUris) {
                    skipped++
                    onProgress(index + 1, total)
                    return@forEachIndexed
                }

                val safeId = item.id.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64)
                val outFile = File(photosFolder, "gphotos_$safeId.jpg")
                val downloaded = downloadPhotoBytes(accessToken, item.baseUrl, outFile)
                if (!downloaded) {
                    skipped++
                    onProgress(index + 1, total)
                    return@forEachIndexed
                }

                val timestamp = parseIsoTimestampMillis(item.createTimeIso)
                val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
                val year = cal.get(Calendar.YEAR).coerceIn(1990, 2100)
                val aspectRatio = resolveAspectRatio(outFile, item.width, item.height)

                newEntities += PhotoEntity(
                    storagePath = outFile.absolutePath,
                    originalUri = originalUri,
                    displayName = item.filename.ifBlank { "GooglePhoto_${index + 1}.jpg" },
                    takenTimestamp = timestamp,
                    year = year,
                    latitude = null,
                    longitude = null,
                    locationName = "Google Photos",
                    aspectRatio = aspectRatio,
                    caption = ""
                )
                onProgress(index + 1, total)
            }

            val organizeResult = if (newEntities.isNotEmpty()) {
                bookRepository.organizeDevicePhotosIntoCategoryBooks(newEntities)
            } else {
                MemoryBookRepository.CategoryOrganizeResult(0, 0)
            }

            deletePickerSession(accessToken, sessionId)

            Result.success(
                GooglePhotosImportResult(
                    downloadedCount = organizeResult.importedPhotoCount,
                    skippedCount = skipped,
                    affectedBookCount = organizeResult.affectedBookCount
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun downloadPhotoBytes(accessToken: String, baseUrl: String, targetFile: File): Boolean {
        if (baseUrl.isBlank()) return false
        val sizedUrl = if ('=' in baseUrl.substringAfterLast('/')) baseUrl else "$baseUrl=w2048-h2048"
        val request = Request.Builder()
            .url(sizedUrl)
            .addHeader("Authorization", "Bearer $accessToken")
            .get()
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use false
                val body = response.body ?: return@use false
                targetFile.outputStream().use { out ->
                    body.byteStream().copyTo(out)
                }
                targetFile.exists() && targetFile.length() > 0L
            }
        }.getOrDefault(false)
    }

    private fun resolveAspectRatio(file: File, metaWidth: Int, metaHeight: Int): Float {
        if (metaWidth > 0 && metaHeight > 0) {
            return (metaWidth.toFloat() / metaHeight.toFloat()).coerceIn(0.45f, 2.2f)
        }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        return if (opts.outWidth > 0 && opts.outHeight > 0) {
            (opts.outWidth.toFloat() / opts.outHeight.toFloat()).coerceIn(0.45f, 2.2f)
        } else {
            1.333f
        }
    }

    companion object {
        private const val PICKER_BASE_URL = "https://photospicker.googleapis.com/v1"

        fun buildLaunchPickerUri(pickerUri: String): String {
            val trimmed = pickerUri.trimEnd('/')
            return if (trimmed.endsWith("/autoclose")) trimmed else "$trimmed/autoclose"
        }

        fun parsePickerSessionJson(jsonStr: String): PickerSession {
            val obj = JSONObject(jsonStr)
            val id = obj.optString("id")
            val pickerUri = obj.optString("pickerUri")
            val pollObj = obj.optJSONObject("pollingConfig")
            val pollSecondsRaw = pollObj?.optString("pollInterval").orEmpty()
                .removeSuffix("s")
                .toDoubleOrNull()
                ?.toLong()
                ?: 3L
            val mediaItemsSet = obj.optBoolean("mediaItemsSet", false)
            return PickerSession(
                id = id,
                pickerUri = pickerUri,
                pollIntervalSeconds = pollSecondsRaw.coerceIn(2L, 15L),
                mediaItemsSet = mediaItemsSet
            )
        }

        fun parseMediaItemsResponseJson(jsonStr: String): Pair<List<PickedGooglePhoto>, String?> {
            val obj = JSONObject(jsonStr)
            val arr = obj.optJSONArray("mediaItems")
            val photos = mutableListOf<PickedGooglePhoto>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    val type = item.optString("type", "PHOTO")
                    val mediaFile = item.optJSONObject("mediaFile") ?: continue
                    val baseUrl = mediaFile.optString("baseUrl")
                    val mimeType = mediaFile.optString("mimeType", "image/jpeg")
                    val isImage = type.equals("PHOTO", ignoreCase = true) ||
                        mimeType.startsWith("image/", ignoreCase = true)
                    if (!isImage || id.isBlank() || baseUrl.isBlank()) continue

                    val filename = mediaFile.optString("filename", "GooglePhoto_${i + 1}.jpg")
                    val createTime = item.optString("createTime").takeIf { it.isNotBlank() }
                    val meta = mediaFile.optJSONObject("mediaFileMetadata")
                    val photoMeta = meta?.optJSONObject("photoMetadata")
                    val width = (photoMeta?.optInt("width", 0) ?: meta?.optInt("width", 0) ?: 0)
                    val height = (photoMeta?.optInt("height", 0) ?: meta?.optInt("height", 0) ?: 0)

                    photos += PickedGooglePhoto(
                        id = id,
                        baseUrl = baseUrl,
                        mimeType = mimeType,
                        filename = filename,
                        createTimeIso = createTime,
                        width = width,
                        height = height
                    )
                }
            }
            val nextToken = obj.optString("nextPageToken").takeIf { it.isNotBlank() }
            return photos to nextToken
        }

        fun parseIsoTimestampMillis(isoString: String?): Long {
            if (isoString.isNullOrBlank()) return System.currentTimeMillis()
            val cleaned = isoString
                .replace(Regex("\\.\\d+"), "")
                .replace("Z", "+0000")
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ssZ",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd"
            )
            for (pattern in patterns) {
                val parsed = runCatching {
                    SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }.parse(cleaned)?.time
                }.getOrNull()
                if (parsed != null && parsed > 0L) return parsed
            }
            return System.currentTimeMillis()
        }

        private fun extractApiErrorMessage(rawJson: String, code: Int): String {
            val apiMsg = runCatching {
                JSONObject(rawJson).optJSONObject("error")?.optString("message")
            }.getOrNull()?.takeIf { it.isNotBlank() }
            return apiMsg ?: "Google Photos request failed (HTTP $code)."
        }
    }
}
