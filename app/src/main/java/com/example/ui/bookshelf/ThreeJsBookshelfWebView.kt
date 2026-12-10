package com.example.ui.bookshelf

import android.annotation.SuppressLint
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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.BookWithPages
import com.example.render.PageBitmapRenderer
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicReference

private const val SHELF_ASSET_HOST = "appassets.androidplatform.net"
private const val SHELF_TAG = "ThreeJsBookshelfWebView"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ThreeJsBookshelfWebView(
    books: List<BookWithPages>,
    onBookTapped: (Long) -> Unit,
    onBookLongPressed: (Long) -> Unit,
    onRendererUnavailable: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDarkTheme = isSystemInDarkTheme()
    val latestBooksRef = remember { AtomicReference<List<BookWithPages>>(books) }
    latestBooksRef.set(books)

    val latestTapCallback by rememberUpdatedState(onBookTapped)
    val latestLongPressCallback by rememberUpdatedState(onBookLongPressed)
    val latestUnavailableCallback by rememberUpdatedState(onRendererUnavailable)

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var shelfReady by remember { mutableStateOf(false) }

    val visualSignature = remember(books, isDarkTheme) {
        buildString {
            append(isDarkTheme).append('|')
            books.forEach { item ->
                val b = item.book
                append(b.id).append(':')
                    .append(b.title).append(':')
                    .append(b.subtitle).append(':')
                    .append(b.coverStyle.name).append(':')
                    .append(b.coverPhotoPath).append(':')
                    .append(b.showCoverArtwork).append(':')
                    .append(b.updatedAt).append(':')
                    .append(item.pages.size).append(';')
            }
        }
    }

    LaunchedEffect(visualSignature, shelfReady) {
        if (shelfReady) {
            val json = buildShelfBooksJson(books)
            val escaped = JSONObject.quote(json)
            webViewRef?.evaluateJavascript(
                "window.MemoryShelf3D && window.MemoryShelf3D.setBooks($escaped, $isDarkTheme);",
                null
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewRef?.apply {
                    removeJavascriptInterface("AndroidShelfBridge")
                    stopLoading()
                    onPause()
                    destroy()
                }
            }
            webViewRef = null
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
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
                            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            useWideViewPort = true
                            loadWithOverviewMode = true
                        }

                        val bridge = object {
                            @JavascriptInterface
                            fun onShelfReady() {
                                mainHandler.post {
                                    shelfReady = true
                                    val json = buildShelfBooksJson(latestBooksRef.get())
                                    val escaped = JSONObject.quote(json)
                                    evaluateJavascript(
                                        "window.MemoryShelf3D && window.MemoryShelf3D.setBooks($escaped, $isDarkTheme);",
                                        null
                                    )
                                }
                            }

                            @JavascriptInterface
                            fun onBookTapped(bookId: Long) {
                                mainHandler.post {
                                    mainHandler.postDelayed({
                                        latestTapCallback(bookId)
                                        evaluateJavascript(
                                            "window.MemoryShelf3D && window.MemoryShelf3D.resetSelection();",
                                            null
                                        )
                                    }, 220L)
                                }
                            }

                            @JavascriptInterface
                            fun onBookLongPressed(bookId: Long) {
                                mainHandler.post {
                                    latestLongPressCallback(bookId)
                                }
                            }
                        }
                        addJavascriptInterface(bridge, "AndroidShelfBridge")

                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                                Log.d(
                                    SHELF_TAG,
                                    "Shelf WebGL [${consoleMessage.messageLevel()}]: ${consoleMessage.message()}"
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
                                if (uri.host != SHELF_ASSET_HOST) {
                                    return super.shouldInterceptRequest(view, request)
                                }
                                return handleShelfVirtualRequest(appCtx, pageRenderer, latestBooksRef.get(), uri)
                            }

                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: RenderProcessGoneDetail?
                            ): Boolean {
                                Log.e(SHELF_TAG, "Shelf WebGL render process gone; didCrash=${detail?.didCrash()}")
                                mainHandler.post {
                                    shelfReady = false
                                    view?.loadUrl("https://$SHELF_ASSET_HOST/threebook/shelf.html")
                                }
                                return true
                            }
                        }

                        webViewRef = this
                        loadUrl("https://$SHELF_ASSET_HOST/threebook/shelf.html")
                    }
                } catch (t: Throwable) {
                    Log.e(SHELF_TAG, "Failed to create 3D shelf WebView", t)
                    mainHandler.post { latestUnavailableCallback() }
                    View(ctx)
                }
            },
            update = { view ->
                if (view is WebView) {
                    webViewRef = view
                }
            }
        )
    }
}

private fun buildShelfBooksJson(books: List<BookWithPages>): String {
    val arr = JSONArray()
    books.forEach { item ->
        val book = item.book
        val version = "${book.id}_${book.updatedAt}_${item.pages.size}"
        arr.put(
            JSONObject().apply {
                put("id", book.id)
                put("title", book.title)
                put("subtitle", book.subtitle)
                put("pageCount", item.pages.size)
                put("totalPhotos", item.totalPhotos)
                put("coverHex", String.format("#%06X", 0xFFFFFF and book.coverStyle.coverHex.toInt()))
                put("spineHex", String.format("#%06X", 0xFFFFFF and book.coverStyle.spineHex.toInt()))
                put("coverUrl", "https://$SHELF_ASSET_HOST/shelftex/${book.id}/cover.jpg?v=$version")
            }
        )
    }
    return arr.toString()
}

private fun handleShelfVirtualRequest(
    context: android.content.Context,
    pageRenderer: PageBitmapRenderer,
    books: List<BookWithPages>,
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
                else -> "application/octet-stream"
            }
            WebResourceResponse(mime, "UTF-8", 200, "OK", corsHeaders, stream)
        }.getOrNull()
    }

    if (path.startsWith("shelftex/")) {
        return runCatching {
            val segments = uri.pathSegments // ["shelftex", bookId, "cover.jpg"]
            val bookId = segments.getOrNull(1)?.toLongOrNull() ?: return null
            val targetBook = books.firstOrNull { it.book.id == bookId } ?: return null
            val bitmap = pageRenderer.renderCoverBitmap(
                book = targetBook.book,
                width = 512,
                height = 640
            )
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
            Log.e(SHELF_TAG, "Error rendering 3D shelf cover texture: $path", err)
        }.getOrNull()
    }

    return null
}
