package com.example.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.content.FileProvider
import com.example.data.model.BookWithPages
import com.example.data.model.PhotoEntity
import com.example.render.PageBitmapRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object AlbumShareHelper {

    suspend fun shareBookSpread(
        context: Context,
        bookWithPages: BookWithPages,
        spreadIndex: Int
    ) {
        val shareFile = withContext(Dispatchers.IO) {
            val renderer = PageBitmapRenderer(context.applicationContext)
            val cacheFolder = File(context.cacheDir, "shared_albums").apply { mkdirs() }
            val outFile = File(cacheFolder, "memorybook_${bookWithPages.book.id}_$spreadIndex.jpg")

            val leftIdx = spreadIndex * 2
            val rightIdx = leftIdx + 1
            val leftPage = bookWithPages.pages.getOrNull(leftIdx)
            val rightPage = bookWithPages.pages.getOrNull(rightIdx)

            val composite: Bitmap = if (leftPage != null || rightPage != null) {
                val leftBmp = leftPage?.let {
                    renderer.renderPageBitmap(it, bookWithPages.photos, isLeftSide = true)
                } ?: renderer.renderCoverBitmap(bookWithPages.book, width = 960, height = 1200)

                val rightBmp = rightPage?.let {
                    renderer.renderPageBitmap(it, bookWithPages.photos, isLeftSide = false)
                } ?: renderer.renderEndpaperBitmap(bookWithPages.book, width = 960, height = 1200)

                val joined = Bitmap.createBitmap(1920, 1200, Bitmap.Config.ARGB_8888)
                val c = Canvas(joined)
                c.drawColor(Color.rgb(248, 243, 236))
                c.drawBitmap(leftBmp, 0f, 0f, null)
                c.drawBitmap(rightBmp, 960f, 0f, null)
                // Soft center spine shadow
                c.drawRect(
                    954f,
                    0f,
                    966f,
                    1200f,
                    Paint().apply { color = Color.argb(45, 45, 30, 20) }
                )
                leftBmp.recycle()
                rightBmp.recycle()
                joined
            } else {
                renderer.renderCoverBitmap(bookWithPages.book)
            }

            FileOutputStream(outFile).use { fos ->
                composite.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
            composite.recycle()
            outFile
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            shareFile
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_TEXT,
                "Sharing \"${bookWithPages.book.title}\" (${bookWithPages.book.subtitle}) from MemoryBook 3D"
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share 3D Photo Album"))
    }

    suspend fun sharePhoto(context: Context, photo: PhotoEntity) {
        val shareFile = withContext(Dispatchers.IO) {
            val cacheFolder = File(context.cacheDir, "shared_albums").apply { mkdirs() }
            val safeName = photo.displayName.replace(Regex("[^A-Za-z0-9_-]"), "_").take(32)
            val outFile = File(cacheFolder, "photo_${safeName}_${photo.id}.jpg")

            val srcFile = File(photo.storagePath)
            if (srcFile.exists()) {
                srcFile.copyTo(outFile, overwrite = true)
            } else {
                val renderer = PageBitmapRenderer(context.applicationContext)
                val bmp = renderer.loadBitmap(photo.storagePath, maxDim = 1600)
                    ?: throw IllegalStateException("Photo could not be prepared for sharing.")
                FileOutputStream(outFile).use { fos ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos)
                }
                bmp.recycle()
            }
            outFile
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            shareFile
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_TEXT,
                "${photo.displayName} • ${photo.locationName} (${photo.year})"
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Photo"))
    }
}
