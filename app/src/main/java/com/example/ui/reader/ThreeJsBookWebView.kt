package com.example.ui.reader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.audio.BookSoundEngine
import com.example.data.model.BookWithPages
import com.example.render.CameraAngleState
import com.example.render.PageBitmapRenderer
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicReference

private const val ASSET_HOST = "appassets.androidplatform.net"
private const val TAG = "ThreeJsBookWebView"

class ThreeJsBookController(context: Context) {
    internal var webView: WebView? = null
    internal val soundEngine = BookSoundEngine(context.applicationContext)
    internal var isEngineReady: Boolean = false
    internal var pendingCloseCallback: (() -> Unit)? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    var isOrbitMode: Boolean = false
        set(value) {
            field = value
            evalJs("window.MemoryBook3D && window.MemoryBook3D.setOrbitMode($value);")
        }

    fun setMuted(muted: Boolean) {
        soundEngine.isMuted = muted
    }

    fun turnNext() {
        evalJs("window.MemoryBook3D && window.MemoryBook3D.turnNext();")
    }

    fun turnPrevious() {
        evalJs("window.MemoryBook3D && window.MemoryBook3D.turnPrevious();")
    }

    fun goToSpread(spreadIndex: Int) {
        evalJs("window.MemoryBook3D && window.MemoryBook3D.goToSpread($spreadIndex);")
    }

    fun closeBook(onClosed: () -> Unit) {
        pendingCloseCallback = onClosed
        soundEngine.playCoverClose()
        evalJs("window.MemoryBook3D && window.MemoryBook3D.closeCover();")
        mainHandler.postDelayed({
            pendingCloseCallback?.invoke()
            pendingCloseCallback = null
        }, 420L)
    }

    fun setCameraPreset(yawDeg: Float, pitchDeg: Float, zoom: Float = 1.0f) {
        val clampedZoom = zoom.coerceIn(0.6f, 2.0f)
        evalJs("window.MemoryBook3D && window.MemoryBook3D.setCameraPreset($yawDeg, $pitchDeg, $clampedZoom);")
    }

    fun setViewPreset(preset: String) {
        val safePreset = when (preset) {
            "HUMAN_READ",
            "TOP_READ",
            "STUDIO_FAN",
            "HERO",
            "DESK_3_4",
            "CLOSE_UP",
            "SUNLIT_DESK",
            "SUNLIT_HANDHELD",
            "FLOATING_STUDIO",
            "HANDHELD_READING",
            "WARM_DESK" -> preset
            else -> return
        }
        evalJs("window.MemoryBook3D && window.MemoryBook3D.setViewPreset('$safePreset');")
    }

    fun adjustZoom(factor: Float) {
        evalJs("window.MemoryBook3D && window.MemoryBook3D.adjustZoom($factor);")
    }

    internal fun loadAlbum(bookWithPages: BookWithPages) {
        if (!isEngineReady) return
        val json = buildAlbumJson(bookWithPages)
        val escaped = JSONObject.quote(json)
        evalJs("window.MemoryBook3D && window.MemoryBook3D.loadAlbum($escaped);")
    }

    private fun evalJs(script: String) {
        mainHandler.post {
            webView?.evaluateJavascript(script, null)
        }
    }

    private fun buildAlbumJson(data: BookWithPages): String {
        val book = data.book
        val version = "${book.id}_${book.updatedAt}_${data.pages.size}"
        val root = JSONObject().apply {
            put("bookId", book.id)
            put("title", book.title)
            put("subtitle", book.subtitle)
            put("coverHex", String.format("#%06X", 0xFFFFFF and book.coverStyle.coverHex.toInt()))
            put("spineHex", String.format("#%06X", 0xFFFFFF and book.coverStyle.spineHex.toInt()))
            put("initialSpread", book.lastOpenedSpread)
            put("coverUrl", "https://$ASSET_HOST/booktex/${book.id}/cover.jpg?v=$version")
            put("backCoverUrl", "https://$ASSET_HOST/booktex/${book.id}/backcover.jpg?v=$version")
            put("endpaperUrl", "https://$ASSET_HOST/booktex/${book.id}/endpaper.jpg?v=$version")
        }

        val pagesArr = JSONArray()
        data.pages.sortedBy { it.pageIndex }.forEachIndexed { idx, page ->
            pagesArr.put(
                JSONObject().apply {
                    put("pageIndex", idx)
                    put("title", page.heading)
                    put("caption", page.caption)
                    put("url", "https://$ASSET_HOST/booktex/${book.id}/page/$idx.jpg?v=$version")
                }
            )
        }
        root.put("pages", pagesArr)
        return root.toString()
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ThreeJsBookWebView(
    bookWithPages: BookWithPages,
    controller: ThreeJsBookController,
    onSpreadChanged: (Int) -> Unit,
    onCameraAngleChanged: (CameraAngleState) -> Unit,
    onPageLongPressed: (pageIndex: Int, normX: Float, normY: Float) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val latestBookRef = remember { AtomicReference<BookWithPages?>(bookWithPages) }
    latestBookRef.set(bookWithPages)

    val latestSpreadCallback by rememberUpdatedState(onSpreadChanged)
    val latestAngleCallback by rememberUpdatedState(onCameraAngleChanged)
    val latestPageLongPressCallback by rememberUpdatedState(onPageLongPressed)
    var engineReady by remember { mutableStateOf(false) }

    val visualSignature = remember(bookWithPages) {
        buildString {
            append(bookWithPages.book.id).append('|')
            append(bookWithPages.book.title).append('|')
            append(bookWithPages.book.subtitle).append('|')
            append(bookWithPages.book.coverStyle.name).append('|')
            append(bookWithPages.book.coverPhotoPath).append('|')
            append(bookWithPages.book.showCoverArtwork).append('|')
            bookWithPages.pages.forEach { p ->
                append(p.id).append(':')
                    .append(p.pageIndex).append(':')
                    .append(p.layoutType.name).append(':')
                    .append(p.caption).append(':')
                    .append(p.photoIdsCsv).append(';')
            }
        }
    }

    LaunchedEffect(visualSignature, engineReady) {
        if (engineReady) {
            controller.loadAlbum(bookWithPages)
        }
    }

    var webViewInitFailed by remember { mutableStateOf(false) }

    DisposableEffect(controller) {
        onDispose {
            runCatching {
                controller.webView?.apply {
                    removeJavascriptInterface("AndroidBookBridge")
                    stopLoading()
                    onPause()
                    destroy()
                }
            }
            controller.webView = null
            controller.isEngineReady = false
            controller.soundEngine.release()
        }
    }

    if (webViewInitFailed) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("3D WebGL renderer unavailable on this device.")
        }
        return
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val appCtx = ctx.applicationContext
            val pageRenderer = PageBitmapRenderer(appCtx)
            val mainHandler = Handler(Looper.getMainLooper())

            try {
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)

                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        allowFileAccess = false
                        allowContentAccess = false
                        mediaPlaybackRequiresUserGesture = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        useWideViewPort = true
                        loadWithOverviewMode = true
                    }

                    val bridge = object {
                        @JavascriptInterface
                        fun onEngineReady() {
                            mainHandler.post {
                                controller.isEngineReady = true
                                engineReady = true
                                latestBookRef.get()?.let { controller.loadAlbum(it) }
                            }
                        }

                        @JavascriptInterface
                        fun onSpreadChanged(spread: Int) {
                            mainHandler.post {
                                latestSpreadCallback(spread)
                            }
                        }

                        @JavascriptInterface
                        fun onPlayFlipSound() {
                            controller.soundEngine.playPageFlip()
                        }

                        @JavascriptInterface
                        fun onCameraAngle(yawDeg: Int, pitchDeg: Int) {
                            mainHandler.post {
                                latestAngleCallback(
                                    CameraAngleState(
                                        yawDeg = yawDeg.toFloat(),
                                        pitchDeg = pitchDeg.toFloat(),
                                        zoom = 1.0f
                                    )
                                )
                            }
                        }

                        @JavascriptInterface
                        fun onPageLongPressed(pageIndex: Int, normX: Float, normY: Float) {
                            mainHandler.post {
                                latestPageLongPressCallback(pageIndex, normX, normY)
                            }
                        }
                    }
                    addJavascriptInterface(bridge, "AndroidBookBridge")

                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                            Log.d(
                                TAG,
                                "WebGL Console [${consoleMessage.messageLevel()}]: ${consoleMessage.message()}"
                            )
                            return true
                        }
                    }

                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest
                        ): WebResourceResponse? {
                            val uri = request.url ?: return super.shouldInterceptRequest(view, request)
                            if (uri.host != ASSET_HOST) {
                                return super.shouldInterceptRequest(view, request)
                            }
                            return handleVirtualRequest(appCtx, pageRenderer, latestBookRef.get(), uri)
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?
                        ): Boolean {
                            Log.e(TAG, "WebGL render process gone; didCrash=${detail?.didCrash()}")
                            mainHandler.post {
                                controller.isEngineReady = false
                                engineReady = false
                                view?.loadUrl("https://$ASSET_HOST/threebook/index.html")
                            }
                            return true
                        }
                    }

                    controller.webView = this
                    loadUrl("https://$ASSET_HOST/threebook/index.html")
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to create WebView", t)
                mainHandler.post { webViewInitFailed = true }
                View(ctx)
            }
        },
        update = { webView ->
            if (webView is WebView) {
                controller.webView = webView
            }
        }
    )
}

private fun handleVirtualRequest(
    context: android.content.Context,
    pageRenderer: PageBitmapRenderer,
    bookWithPages: BookWithPages?,
    uri: Uri
): WebResourceResponse? {
    val path = uri.path.orEmpty().trimStart('/')
    val corsHeaders = mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Cache-Control" to "no-store"
    )

    if (path.startsWith("threebook/")) {
        return runCatching {
            val stream = context.assets.open(path)
            val mime = when {
                path.endsWith(".html") -> "text/html"
                path.endsWith(".js") || path.endsWith(".mjs") -> "application/javascript"
                path.endsWith(".css") -> "text/css"
                path.endsWith(".svg") -> "image/svg+xml"
                path.endsWith(".png") -> "image/png"
                path.endsWith(".jpg") || path.endsWith(".jpeg") -> "image/jpeg"
                else -> "application/octet-stream"
            }
            WebResourceResponse(mime, "UTF-8", 200, "OK", corsHeaders, stream)
        }.getOrNull()
    }

    if (path.startsWith("booktex/") && bookWithPages != null) {
        return runCatching {
            val segments = uri.pathSegments // ["booktex", bookId, type, ...]
            val texKind = segments.getOrNull(2)
            val sortedPages = bookWithPages.pages.sortedBy { it.pageIndex }
            val bitmap: Bitmap = when (texKind) {
                "cover.jpg" -> pageRenderer.renderCoverBitmap(bookWithPages.book, width = 768, height = 960)
                "backcover.jpg" -> pageRenderer.renderBackCoverBitmap(bookWithPages.book, width = 768, height = 960)
                "endpaper.jpg" -> pageRenderer.renderEndpaperBitmap(bookWithPages.book, width = 768, height = 1020)
                "page" -> {
                    val pageFile = segments.getOrNull(3).orEmpty().removeSuffix(".jpg")
                    val pageIdx = pageFile.toIntOrNull() ?: 0
                    val page = sortedPages.getOrNull(pageIdx)
                    if (page != null) {
                        pageRenderer.renderPageBitmap(
                            page = page,
                            photosMap = bookWithPages.photos,
                            isLeftSide = (pageIdx % 2 == 0),
                            width = 768,
                            height = 960
                        )
                    } else {
                        pageRenderer.renderEndpaperBitmap(bookWithPages.book, width = 768, height = 1020)
                    }
                }
                else -> pageRenderer.renderEndpaperBitmap(bookWithPages.book, width = 768, height = 1020)
            }

            val baos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 88, baos)
            bitmap.recycle()
            WebResourceResponse(
                "image/jpeg",
                null,
                200,
                "OK",
                corsHeaders,
                ByteArrayInputStream(baos.toByteArray())
            )
        }.onFailure { err ->
            Log.e(TAG, "Error rendering virtual book texture: $path", err)
        }.getOrNull()
    }

    return null
}
