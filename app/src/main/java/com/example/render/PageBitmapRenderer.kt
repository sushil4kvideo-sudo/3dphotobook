package com.example.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.model.BookEntity
import com.example.data.model.BookPageEntity
import com.example.data.model.CoverStyle
import com.example.data.model.PageLayoutType
import com.example.data.model.PhotoEntity
import com.example.data.model.photoIdList
import kotlin.math.max
import kotlin.math.min

class PageBitmapRenderer(private val context: Context) {

    private val playfairTypeface: Typeface by lazy {
        runCatching { ResourcesCompat.getFont(context, R.font.playfair_display) }.getOrNull() ?: Typeface.SERIF
    }

    private val sansTypeface: Typeface by lazy {
        runCatching { ResourcesCompat.getFont(context, R.font.plus_jakarta_sans) }.getOrNull() ?: Typeface.SANS_SERIF
    }

    private val monoTypeface: Typeface by lazy {
        runCatching { ResourcesCompat.getFont(context, R.font.jetbrains_mono) }.getOrNull() ?: Typeface.MONOSPACE
    }

    fun renderCoverBitmap(
        book: BookEntity,
        width: Int = 960,
        height: Int = 1200
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val style = book.coverStyle

        // 1. Base cloth/linen hardcover fill
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.coverHex.toInt()
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), basePaint)

        // 2. Subtle woven cloth micro-texture & soft directional studio lighting
        val lightingGradient = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(
                Color.argb(26, 255, 255, 255),
                Color.argb(0, 255, 255, 255),
                Color.argb(32, 0, 0, 0)
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply {
            shader = lightingGradient
        })

        // Subtle linen weave lines
        val weavePaint = Paint().apply {
            color = Color.argb(11, 255, 255, 255)
            strokeWidth = 1.5f
        }
        var y = 0f
        while (y < height) {
            canvas.drawLine(0f, y, width.toFloat(), y, weavePaint)
            y += 6f
        }

        // 3. Left spine binding crease & highlight (matches Screenshot 1)
        val spineWidth = width * 0.085f
        val spinePaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, spineWidth, 0f,
                intArrayOf(
                    style.spineHex.toInt(),
                    Color.argb(95, 255, 255, 255),
                    Color.argb(80, 0, 0, 0),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.58f, 0.85f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, spineWidth, height.toFloat(), spinePaint)

        // 4. Bold Cover Title & Year/Subtitle
        val contentLeft = spineWidth + width * 0.06f
        val contentRight = width * 0.92f
        val titleText = book.title.uppercase()

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.titleHex.toInt()
            typeface = Typeface.create(sansTypeface, Typeface.BOLD)
            textSize = when {
                titleText.length <= 5 -> width * 0.21f
                titleText.length <= 8 -> width * 0.145f
                titleText.length <= 12 -> width * 0.105f
                else -> width * 0.082f
            }
            letterSpacing = 0.03f
        }
        val titleY = height * 0.22f
        canvas.drawText(titleText, contentLeft, titleY, titlePaint)

        val yearOrSub = book.yearTag?.toString() ?: book.subtitle.take(18)
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.accentHex.toInt()
            typeface = Typeface.create(sansTypeface, Typeface.BOLD)
            textSize = width * 0.068f
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(yearOrSub, contentRight, titleY + height * 0.068f, accentPaint)

        // 5. Centerpiece Artwork or Cover Photograph
        val artTop = height * 0.33f
        val artBottom = height * 0.86f
        val artCenterX = (contentLeft + contentRight) * 0.5f

        val isParisEiffelCover = style == CoverStyle.BLUSH_PARIS &&
            book.title.contains("PARIS", ignoreCase = true) &&
            book.showCoverArtwork

        if (isParisEiffelCover) {
            drawEiffelIllustration(
                canvas = canvas,
                cx = artCenterX,
                top = artTop,
                bottom = artBottom,
                goldColor = style.accentHex.toInt()
            )
        } else {
            val coverBmp = book.coverPhotoPath?.let { loadBitmap(it, 720) }
            if (coverBmp != null) {
                val frameRect = RectF(
                    contentLeft + width * 0.03f,
                    artTop + height * 0.02f,
                    contentRight - width * 0.03f,
                    artBottom - height * 0.04f
                )
                // Matte border around cover inset photo
                val matRect = RectF(
                    frameRect.left - 18f,
                    frameRect.top - 18f,
                    frameRect.right + 18f,
                    frameRect.bottom + 18f
                )
                canvas.drawRoundRect(
                    matRect, 10f, 10f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(235, 252, 248, 242) }
                )
                drawBitmapCenterCrop(canvas, coverBmp, frameRect, cornerRadius = 4f)
                coverBmp.recycle()
            } else {
                drawMinimalistEmblem(canvas, artCenterX, (artTop + artBottom) * 0.5f, style.accentHex.toInt())
            }
        }

        // 6. Subtle bottom imprint
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(170, Color.red(style.titleHex.toInt()), Color.green(style.titleHex.toInt()), Color.blue(style.titleHex.toInt()))
            typeface = Typeface.create(playfairTypeface, Typeface.NORMAL)
            textSize = width * 0.028f
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.25f
        }
        val footerText = if (book.subtitle.isNotBlank()) book.subtitle.uppercase() else "SOUVENIRS"
        canvas.drawText(footerText, artCenterX, height * 0.93f, footerPaint)

        return bitmap
    }

    fun renderBackCoverBitmap(
        book: BookEntity,
        width: Int = 960,
        height: Int = 1200
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val style = book.coverStyle

        canvas.drawColor(style.coverHex.toInt())
        val weavePaint = Paint().apply {
            color = Color.argb(12, 0, 0, 0)
            strokeWidth = 1.5f
        }
        var y = 0f
        while (y < height) {
            canvas.drawLine(0f, y, width.toFloat(), y, weavePaint)
            y += 6f
        }

        val imprintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(165, Color.red(style.titleHex.toInt()), Color.green(style.titleHex.toInt()), Color.blue(style.titleHex.toInt()))
            typeface = Typeface.create(playfairTypeface, Typeface.NORMAL)
            textSize = width * 0.032f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("MEMORYBOOK EDITIONS", width * 0.5f, height * 0.50f, imprintPaint)
        imprintPaint.textSize = width * 0.022f
        canvas.drawText(book.subtitle.ifBlank { book.title }, width * 0.5f, height * 0.54f, imprintPaint)

        return bitmap
    }

    fun renderPageBitmap(
        page: BookPageEntity,
        photosMap: Map<Long, PhotoEntity>,
        isLeftSide: Boolean,
        width: Int = 960,
        height: Int = 1200
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Warm archival semi-gloss photo paper base
        canvas.drawColor(Color.rgb(252, 249, 244))

        // Subtle paper grain & vignette
        val paperShade = LinearGradient(
            if (isLeftSide) width.toFloat() else 0f, 0f,
            if (isLeftSide) 0f else width.toFloat(), 0f,
            intArrayOf(
                Color.argb(26, 40, 28, 18),
                Color.argb(6, 40, 28, 18),
                Color.TRANSPARENT,
                Color.argb(10, 40, 28, 18)
            ),
            floatArrayOf(0f, 0.08f, 0.35f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply {
            shader = paperShade
        })

        val photos = page.photoIdList().mapNotNull { photosMap[it] }
        val loadedBitmaps = photos.mapNotNull { photo ->
            loadBitmap(photo.storagePath, maxDim = 960)?.let { photo to it }
        }

        val innerMargin = width * 0.075f
        val outerMargin = width * 0.055f
        val leftPad = if (isLeftSide) outerMargin else innerMargin
        val rightPad = if (isLeftSide) innerMargin else outerMargin
        val topPad = height * 0.055f
        val footerHeight = height * 0.115f
        val contentRect = RectF(
            leftPad,
            topPad,
            width - rightPad,
            height - footerHeight
        )
        val gap = width * 0.022f

        when {
            loadedBitmaps.isEmpty() -> {
                drawEmptyMemoryPlate(canvas, contentRect, page)
            }
            page.layoutType == PageLayoutType.FULL_BLEED || loadedBitmaps.size == 1 -> {
                val (photo, bmp) = loadedBitmaps.first()
                // Preserve aspect ratio gracefully within the archival mat
                drawPhotoAspectPreserved(canvas, bmp, photo.aspectRatio, contentRect, fillFrame = false)
            }
            page.layoutType == PageLayoutType.TWO_SPLIT || loadedBitmaps.size == 2 -> {
                val splitHorizontal = loadedBitmaps[0].first.aspectRatio < 1.0f &&
                    loadedBitmaps[1].first.aspectRatio < 1.0f
                if (splitHorizontal) {
                    val midX = contentRect.centerX()
                    val leftRect = RectF(contentRect.left, contentRect.top, midX - gap / 2f, contentRect.bottom)
                    val rightRect = RectF(midX + gap / 2f, contentRect.top, contentRect.right, contentRect.bottom)
                    drawBitmapCenterCrop(canvas, loadedBitmaps[0].second, leftRect, 6f)
                    drawBitmapCenterCrop(canvas, loadedBitmaps[1].second, rightRect, 6f)
                } else {
                    val midY = contentRect.centerY()
                    val topRect = RectF(contentRect.left, contentRect.top, contentRect.right, midY - gap / 2f)
                    val botRect = RectF(contentRect.left, midY + gap / 2f, contentRect.right, contentRect.bottom)
                    drawBitmapCenterCrop(canvas, loadedBitmaps[0].second, topRect, 6f)
                    drawBitmapCenterCrop(canvas, loadedBitmaps[1].second, botRect, 6f)
                }
            }
            page.layoutType == PageLayoutType.THREE_COLLAGE ||
                (page.layoutType == PageLayoutType.TRAVEL_FEATURE && loadedBitmaps.size >= 3) -> {
                // Matches Screenshot 3: Hero wide frame on top + 2 balanced frames on bottom
                val topSplitY = contentRect.top + contentRect.height() * (
                    if (page.layoutType == PageLayoutType.TRAVEL_FEATURE) 0.50f else 0.54f
                )
                val topRect = RectF(contentRect.left, contentRect.top, contentRect.right, topSplitY - gap / 2f)
                val botTop = topSplitY + gap / 2f
                val midX = contentRect.left + contentRect.width() * 0.48f
                val botLeft = RectF(contentRect.left, botTop, midX - gap / 2f, contentRect.bottom)
                val botRight = RectF(midX + gap / 2f, botTop, contentRect.right, contentRect.bottom)

                drawBitmapCenterCrop(canvas, loadedBitmaps[0].second, topRect, 6f)
                drawBitmapCenterCrop(canvas, loadedBitmaps[1].second, botLeft, 6f)
                drawBitmapCenterCrop(canvas, loadedBitmaps[2].second, botRight, 6f)

                if (page.layoutType == PageLayoutType.TRAVEL_FEATURE) {
                    drawTravelStampBadge(canvas, contentRect.right - 22f, contentRect.top + 22f, page.locationLabel)
                }
            }
            page.layoutType == PageLayoutType.FIVE_COLLAGE && loadedBitmaps.size >= 5 -> {
                val heroRight = contentRect.left + contentRect.width() * 0.47f
                val hero = RectF(contentRect.left, contentRect.top, heroRight - gap / 2f, contentRect.bottom)
                val gridLeft = heroRight + gap / 2f
                val gridMidX = gridLeft + (contentRect.right - gridLeft) / 2f
                val gridMidY = contentRect.centerY()
                val cells = listOf(
                    RectF(gridLeft, contentRect.top, gridMidX - gap / 2f, gridMidY - gap / 2f),
                    RectF(gridMidX + gap / 2f, contentRect.top, contentRect.right, gridMidY - gap / 2f),
                    RectF(gridLeft, gridMidY + gap / 2f, gridMidX - gap / 2f, contentRect.bottom),
                    RectF(gridMidX + gap / 2f, gridMidY + gap / 2f, contentRect.right, contentRect.bottom)
                )
                drawBitmapCenterCrop(canvas, loadedBitmaps[0].second, hero, 6f)
                cells.forEachIndexed { index, rect ->
                    drawBitmapCenterCrop(canvas, loadedBitmaps[index + 1].second, rect, 5f)
                }
            }
            else -> {
                // GALLERY_GRID (4 frames)
                val midX = contentRect.centerX()
                val midY = contentRect.centerY()
                val rects = listOf(
                    RectF(contentRect.left, contentRect.top, midX - gap / 2f, midY - gap / 2f),
                    RectF(midX + gap / 2f, contentRect.top, contentRect.right, midY - gap / 2f),
                    RectF(contentRect.left, midY + gap / 2f, midX - gap / 2f, contentRect.bottom),
                    RectF(midX + gap / 2f, midY + gap / 2f, contentRect.right, contentRect.bottom)
                )
                loadedBitmaps.take(4).forEachIndexed { i, pair ->
                    drawBitmapCenterCrop(canvas, pair.second, rects[i], 5f)
                }
            }
        }

        loadedBitmaps.forEach { it.second.recycle() }

        // Editorial footer: Location, Caption & Page Number
        drawPageFooter(
            canvas = canvas,
            page = page,
            isLeftSide = isLeftSide,
            leftPad = leftPad,
            rightEdge = width - rightPad,
            footerTop = height - footerHeight + 14f,
            width = width
        )

        return bitmap
    }

    private fun drawPhotoAspectPreserved(
        canvas: Canvas,
        bmp: Bitmap,
        aspectRatio: Float,
        bounds: RectF,
        fillFrame: Boolean
    ) {
        if (fillFrame) {
            drawBitmapCenterCrop(canvas, bmp, bounds, 6f)
            return
        }
        val frameAspect = bounds.width() / bounds.height()
        val imgAspect = if (bmp.height > 0) bmp.width.toFloat() / bmp.height.toFloat() else aspectRatio
        val drawRect = if (imgAspect > frameAspect) {
            val h = bounds.width() / imgAspect
            val top = bounds.centerY() - h / 2f
            RectF(bounds.left, top, bounds.right, top + h)
        } else {
            val w = bounds.height() * imgAspect
            val left = bounds.centerX() - w / 2f
            RectF(left, bounds.top, left + w, bounds.bottom)
        }
        // Soft drop shadow behind mounted print
        canvas.drawRoundRect(
            RectF(drawRect.left + 4f, drawRect.top + 6f, drawRect.right + 4f, drawRect.bottom + 8f),
            6f, 6f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(28, 30, 20, 12) }
        )
        drawBitmapCenterCrop(canvas, bmp, drawRect, 4f)
    }

    private fun drawBitmapCenterCrop(
        canvas: Canvas,
        bmp: Bitmap,
        dest: RectF,
        cornerRadius: Float
    ) {
        val srcWidth = bmp.width.toFloat()
        val srcHeight = bmp.height.toFloat()
        if (srcWidth <= 0f || srcHeight <= 0f || dest.width() <= 0f || dest.height() <= 0f) return

        val scale = max(dest.width() / srcWidth, dest.height() / srcHeight)
        if (scale <= 0f) return
        val cropW = dest.width() / scale
        val cropH = dest.height() / scale
        val srcLeft = ((srcWidth - cropW) / 2f).toInt().coerceIn(0, bmp.width - 1)
        val srcTop = ((srcHeight - cropH) / 2f).toInt().coerceIn(0, bmp.height - 1)
        val srcRect = Rect(
            srcLeft,
            srcTop,
            (srcLeft + cropW).toInt().coerceIn(srcLeft + 1, bmp.width),
            (srcTop + cropH).toInt().coerceIn(srcTop + 1, bmp.height)
        )

        canvas.save()
        val clipPath = Path().apply {
            addRoundRect(dest, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        canvas.clipPath(clipPath)
        canvas.drawBitmap(bmp, srcRect, dest, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        canvas.restore()

        // Subtle satin print border hairline
        canvas.drawRoundRect(
            dest,
            cornerRadius,
            cornerRadius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.5f
                color = Color.argb(26, 60, 45, 30)
            }
        )
    }

    private fun drawPageFooter(
        canvas: Canvas,
        page: BookPageEntity,
        isLeftSide: Boolean,
        leftPad: Float,
        rightEdge: Float,
        footerTop: Float,
        width: Int
    ) {
        val dividerPaint = Paint().apply {
            color = Color.argb(35, 90, 70, 50)
            strokeWidth = 1.5f
        }
        canvas.drawLine(leftPad, footerTop, rightEdge, footerTop, dividerPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(42, 30, 23)
            typeface = Typeface.create(playfairTypeface, Typeface.BOLD)
            textSize = width * 0.028f
            textAlign = if (isLeftSide) Paint.Align.LEFT else Paint.Align.RIGHT
        }
        val anchorX = if (isLeftSide) leftPad else rightEdge
        canvas.drawText(page.locationLabel.ifBlank { page.heading }, anchorX, footerTop + 34f, titlePaint)

        val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(112, 95, 82)
            typeface = Typeface.create(sansTypeface, Typeface.NORMAL)
            textSize = width * 0.021f
            textAlign = if (isLeftSide) Paint.Align.LEFT else Paint.Align.RIGHT
        }
        canvas.drawText(page.caption.take(44), anchorX, footerTop + 62f, captionPaint)

        val pageNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(148, 130, 115)
            typeface = monoTypeface
            textSize = width * 0.020f
            textAlign = if (isLeftSide) Paint.Align.RIGHT else Paint.Align.LEFT
        }
        val numX = if (isLeftSide) rightEdge else leftPad
        val pageNumStr = "${page.pageIndex + 1}  •  ${page.dateLabel}"
        canvas.drawText(pageNumStr, numX, footerTop + 34f, pageNumPaint)
    }

    private fun drawTravelStampBadge(canvas: Canvas, rightX: Float, topY: Float, label: String) {
        val pillWidth = min(240f, max(120f, label.length * 14f + 44f))
        val rect = RectF(rightX - pillWidth, topY, rightX, topY + 46f)
        canvas.drawRoundRect(
            rect, 23f, 23f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(215, 255, 252, 246) }
        )
        val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(44, 31, 24)
            typeface = Typeface.create(monoTypeface, Typeface.BOLD)
            textSize = 20f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(label.uppercase().take(16), rect.centerX(), rect.centerY() + 7f, txtPaint)
    }

    private fun drawEmptyMemoryPlate(canvas: Canvas, rect: RectF, page: BookPageEntity) {
        canvas.drawRoundRect(
            rect, 12f, 12f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(241, 235, 226) }
        )
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(110, 94, 82)
            typeface = playfairTypeface
            textSize = 36f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(page.heading, rect.centerX(), rect.centerY(), p)
    }

    private fun drawEiffelIllustration(
        canvas: Canvas,
        cx: Float,
        top: Float,
        bottom: Float,
        goldColor: Int
    ) {
        val h = bottom - top
        val w = h * 0.56f
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(65, 50, 42)
            style = Paint.Style.STROKE
            strokeWidth = 5f
            strokeJoin = Paint.Join.ROUND
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = goldColor
            style = Paint.Style.FILL
        }

        // Outer silhouette path of Eiffel Tower
        val path = Path().apply {
            moveTo(cx, top)
            lineTo(cx + w * 0.03f, top + h * 0.25f)
            quadTo(cx + w * 0.14f, top + h * 0.68f, cx + w * 0.48f, bottom)
            lineTo(cx + w * 0.24f, bottom)
            quadTo(cx, bottom - h * 0.22f, cx - w * 0.24f, bottom)
            lineTo(cx - w * 0.48f, bottom)
            quadTo(cx - w * 0.14f, top + h * 0.68f, cx - w * 0.03f, top + h * 0.25f)
            close()
        }
        canvas.drawPath(path, fill)
        canvas.drawPath(path, stroke)

        // Two horizontal observation decks
        val deck1Y = top + h * 0.72f
        val deck2Y = top + h * 0.50f
        canvas.drawRect(cx - w * 0.29f, deck1Y - 10f, cx + w * 0.29f, deck1Y + 10f, fill)
        canvas.drawRect(cx - w * 0.29f, deck1Y - 10f, cx + w * 0.29f, deck1Y + 10f, stroke)
        canvas.drawRect(cx - w * 0.16f, deck2Y - 8f, cx + w * 0.16f, deck2Y + 8f, fill)
        canvas.drawRect(cx - w * 0.16f, deck2Y - 8f, cx + w * 0.16f, deck2Y + 8f, stroke)

        // Lattice crossbeams
        val lattice = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(65, 50, 42)
            strokeWidth = 2.6f
        }
        for (i in 0..8) {
            val t0 = 0.26f + i * 0.05f
            val t1 = t0 + 0.05f
            val y0 = top + h * t0
            val y1 = top + h * t1
            val hw0 = w * (0.04f + (t0 - 0.25f) * 0.36f)
            val hw1 = w * (0.04f + (t1 - 0.25f) * 0.36f)
            canvas.drawLine(cx - hw0, y0, cx + hw1, y1, lattice)
            canvas.drawLine(cx + hw0, y0, cx - hw1, y1, lattice)
        }
    }

    private fun drawMinimalistEmblem(canvas: Canvas, cx: Float, cy: Float, color: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        canvas.drawCircle(cx, cy, 120f, paint)
        canvas.drawCircle(cx, cy, 94f, paint.apply { strokeWidth = 2.5f })
    }

    fun renderEndpaperBitmap(
        book: BookEntity,
        width: Int = 1024,
        height: Int = 1360
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(250, 245, 236))

        // Inner gutter shadow
        canvas.drawRect(0f, 0f, 52f, height.toFloat(), Paint().apply {
            shader = LinearGradient(
                0f, 0f, 52f, 0f,
                intArrayOf(Color.argb(38, 40, 28, 18), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        })

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(35, 110, 88, 65)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRect(72f, 72f, width - 72f, height - 72f, borderPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(43, 29, 22)
            typeface = Typeface.create(playfairTypeface, Typeface.BOLD)
            textSize = 54f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(book.title, width / 2f, height * 0.46f, titlePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(120, 96, 76)
            typeface = Typeface.create(sansTypeface, Typeface.NORMAL)
            textSize = 26f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(book.subtitle, width / 2f, height * 0.52f, subPaint)

        val colophonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(155, 132, 110)
            typeface = Typeface.create(monoTypeface, Typeface.NORMAL)
            textSize = 20f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("MEMORYBOOK • ARCHIVAL EDITION", width / 2f, height * 0.84f, colophonPaint)
        return bitmap
    }

    /**
     * Resolves which PhotoEntity lies under normalized page coordinates (normX, normY in [0..1])
     * using the exact same layout geometry as renderPageBitmap.
     */
    fun findPhotoAtNormalizedPoint(
        page: BookPageEntity,
        photosMap: Map<Long, PhotoEntity>,
        isLeftSide: Boolean,
        normX: Float,
        normY: Float
    ): PhotoEntity? {
        val photos = page.photoIdList().mapNotNull { photosMap[it] }
        if (photos.isEmpty()) return null
        if (photos.size == 1 || page.layoutType == PageLayoutType.FULL_BLEED) {
            return photos.first()
        }

        val width = 1000f
        val height = 1250f
        val innerMargin = width * 0.075f
        val outerMargin = width * 0.055f
        val leftPad = if (isLeftSide) outerMargin else innerMargin
        val rightPad = if (isLeftSide) innerMargin else outerMargin
        val topPad = height * 0.055f
        val footerHeight = height * 0.115f
        val contentRect = RectF(leftPad, topPad, width - rightPad, height - footerHeight)
        val gap = width * 0.022f

        val px = (normX.coerceIn(0f, 1f) * width).coerceIn(contentRect.left, contentRect.right)
        val py = (normY.coerceIn(0f, 1f) * height).coerceIn(contentRect.top, contentRect.bottom)

        val rects: List<RectF> = when {
            page.layoutType == PageLayoutType.TWO_SPLIT || photos.size == 2 -> {
                val splitHorizontal = photos[0].aspectRatio < 1.0f && photos[1].aspectRatio < 1.0f
                if (splitHorizontal) {
                    val midX = contentRect.centerX()
                    listOf(
                        RectF(contentRect.left, contentRect.top, midX - gap / 2f, contentRect.bottom),
                        RectF(midX + gap / 2f, contentRect.top, contentRect.right, contentRect.bottom)
                    )
                } else {
                    val midY = contentRect.centerY()
                    listOf(
                        RectF(contentRect.left, contentRect.top, contentRect.right, midY - gap / 2f),
                        RectF(contentRect.left, midY + gap / 2f, contentRect.right, contentRect.bottom)
                    )
                }
            }
            page.layoutType == PageLayoutType.THREE_COLLAGE ||
                (page.layoutType == PageLayoutType.TRAVEL_FEATURE && photos.size >= 3) -> {
                val topSplitY = contentRect.top + contentRect.height() * (
                    if (page.layoutType == PageLayoutType.TRAVEL_FEATURE) 0.50f else 0.54f
                )
                val botTop = topSplitY + gap / 2f
                val midX = contentRect.left + contentRect.width() * 0.48f
                listOf(
                    RectF(contentRect.left, contentRect.top, contentRect.right, topSplitY - gap / 2f),
                    RectF(contentRect.left, botTop, midX - gap / 2f, contentRect.bottom),
                    RectF(midX + gap / 2f, botTop, contentRect.right, contentRect.bottom)
                )
            }
            page.layoutType == PageLayoutType.FIVE_COLLAGE && photos.size >= 5 -> {
                val heroRight = contentRect.left + contentRect.width() * 0.47f
                val gridLeft = heroRight + gap / 2f
                val gridMidX = gridLeft + (contentRect.right - gridLeft) / 2f
                val gridMidY = contentRect.centerY()
                listOf(
                    RectF(contentRect.left, contentRect.top, heroRight - gap / 2f, contentRect.bottom),
                    RectF(gridLeft, contentRect.top, gridMidX - gap / 2f, gridMidY - gap / 2f),
                    RectF(gridMidX + gap / 2f, contentRect.top, contentRect.right, gridMidY - gap / 2f),
                    RectF(gridLeft, gridMidY + gap / 2f, gridMidX - gap / 2f, contentRect.bottom),
                    RectF(gridMidX + gap / 2f, gridMidY + gap / 2f, contentRect.right, contentRect.bottom)
                )
            }
            else -> {
                val midX = contentRect.centerX()
                val midY = contentRect.centerY()
                listOf(
                    RectF(contentRect.left, contentRect.top, midX - gap / 2f, midY - gap / 2f),
                    RectF(midX + gap / 2f, contentRect.top, contentRect.right, midY - gap / 2f),
                    RectF(contentRect.left, midY + gap / 2f, midX - gap / 2f, contentRect.bottom),
                    RectF(midX + gap / 2f, midY + gap / 2f, contentRect.right, contentRect.bottom)
                )
            }
        }

        val hitIdx = rects.indexOfFirst { it.contains(px, py) }
        if (hitIdx in photos.indices) return photos[hitIdx]

        // Nearest frame center fallback if user long-pressed slightly on a gap
        var bestIdx = 0
        var bestDist = Float.MAX_VALUE
        rects.forEachIndexed { i, r ->
            if (i < photos.size) {
                val dx = px - r.centerX()
                val dy = py - r.centerY()
                val d = dx * dx + dy * dy
                if (d < bestDist) {
                    bestDist = d
                    bestIdx = i
                }
            }
        }
        return photos.getOrNull(bestIdx)
    }

    fun loadBitmap(storagePath: String, maxDim: Int): Bitmap? {
        return runCatching {
            when {
                storagePath.startsWith("drawable://") -> {
                    val resName = storagePath.removePrefix("drawable://")
                    val resId = context.resources.getIdentifier(resName, "drawable", context.packageName)
                    if (resId == 0) return null
                    val opts = BitmapFactory.Options().apply {
                        inJustDecodeBounds = true
                        inScaled = false
                    }
                    BitmapFactory.decodeResource(context.resources, resId, opts)
                    val largest = max(opts.outWidth, opts.outHeight).coerceAtLeast(1)
                    var sample = 1
                    while (largest / sample > maxDim) sample *= 2
                    BitmapFactory.decodeResource(
                        context.resources,
                        resId,
                        BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inScaled = false
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        }
                    )
                }
                storagePath.startsWith("content://") -> {
                    val uri = Uri.parse(storagePath)
                    val resolver = context.contentResolver
                    var orientation = ExifInterface.ORIENTATION_NORMAL
                    runCatching {
                        resolver.openInputStream(uri)?.use { stream ->
                            orientation = ExifInterface(stream).getAttributeInt(
                                ExifInterface.TAG_ORIENTATION,
                                ExifInterface.ORIENTATION_NORMAL
                            )
                        }
                    }
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    resolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, opts)
                    }
                    val largest = max(opts.outWidth, opts.outHeight).coerceAtLeast(1)
                    var sample = 1
                    while (largest / sample > maxDim) sample *= 2
                    val raw = resolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(
                            stream,
                            null,
                            BitmapFactory.Options().apply {
                                inSampleSize = sample
                                inPreferredConfig = Bitmap.Config.ARGB_8888
                            }
                        )
                    } ?: return null
                    rotateBitmapByExif(raw, orientation)
                }
                else -> {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(storagePath, opts)
                    val largest = max(opts.outWidth, opts.outHeight).coerceAtLeast(1)
                    var sample = 1
                    while (largest / sample > maxDim) sample *= 2
                    BitmapFactory.decodeFile(
                        storagePath,
                        BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        }
                    )
                }
            }
        }.getOrNull()
    }

    private fun rotateBitmapByExif(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) {
            bitmap.recycle()
        }
        return rotated
    }
}
