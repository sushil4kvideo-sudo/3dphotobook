package com.example.ui.reader

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.data.model.BookPageEntity
import com.example.data.model.BookWithPages
import com.example.data.model.CoverStyle
import com.example.data.model.PageLayoutType
import com.example.data.model.PhotoEntity
import com.example.data.model.photoIdList
import com.example.render.CameraAngleState
import com.example.render.PageBitmapRenderer
import com.example.share.AlbumShareHelper
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun BookReaderScreen(
    bookWithPages: BookWithPages?,
    isCloudSignedIn: Boolean,
    onSpreadChanged: (Int) -> Unit,
    onAddPhotosToBook: () -> Unit,
    onOpenCloudSync: () -> Unit,
    onUpdateCover: (title: String, subtitle: String, style: CoverStyle, coverPhotoPath: String?, showArtwork: Boolean) -> Unit,
    onUpdatePageLayout: (BookPageEntity, PageLayoutType, String) -> Unit,
    onReorderPhotos: (List<Long>) -> Unit,
    onDeleteBook: () -> Unit,
    onCloseFinished: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember(context) { ThreeJsBookController(context.applicationContext) }
    val pageRenderer = remember(context) { PageBitmapRenderer(context.applicationContext) }
    var activeSpread by remember(bookWithPages?.book?.id) {
        mutableIntStateOf(bookWithPages?.book?.lastOpenedSpread ?: 0)
    }
    var showCustomizeSheet by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var isOrbitMode by remember { mutableStateOf(false) }
    var cameraAngle by remember { mutableStateOf(CameraAngleState()) }
    var isBookmarked by remember { mutableStateOf(false) }
    var showMoreActions by remember { mutableStateOf(false) }
    var showQuickPresets by remember { mutableStateOf(false) }
    var activePresetKey by remember { mutableStateOf("FLOATING_STUDIO") }
    var fullScreenViewerPhotos by remember { mutableStateOf<List<PhotoEntity>>(emptyList()) }
    var fullScreenViewerIndex by remember { mutableIntStateOf(0) }

    val triggerClose: () -> Unit = {
        if (!isClosing) {
            isClosing = true
            controller.closeBook {
                onCloseFinished()
            }
        }
    }

    BackHandler(enabled = !showCustomizeSheet && fullScreenViewerPhotos.isEmpty()) {
        triggerClose()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFEADBC8))
    ) {
        if (bookWithPages != null) {
            ThreeJsBookWebView(
                bookWithPages = bookWithPages,
                controller = controller,
                onSpreadChanged = { newSpread ->
                    activeSpread = newSpread
                    onSpreadChanged(newSpread)
                },
                onCameraAngleChanged = { angle ->
                    cameraAngle = angle
                },
                onPageLongPressed = { pageIndex, normX, normY ->
                    val sortedPages = bookWithPages.pages.sortedBy { it.pageIndex }
                    val page = sortedPages.getOrNull(pageIndex)
                    if (page != null) {
                        val pagePhotos = page.photoIdList().mapNotNull { bookWithPages.photos[it] }
                        if (pagePhotos.isNotEmpty()) {
                            val tapped = pageRenderer.findPhotoAtNormalizedPoint(
                                page = page,
                                photosMap = bookWithPages.photos,
                                isLeftSide = (pageIndex % 2 == 0),
                                normX = normX,
                                normY = normY
                            )
                            val startIdx = pagePhotos.indexOfFirst { it.id == tapped?.id }.coerceAtLeast(0)
                            fullScreenViewerPhotos = pagePhotos
                            fullScreenViewerIndex = startIdx
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("threejs_book_webview")
            )

            // Screenshot-style dark translucent navigation and quick actions
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = CircleShape, color = Color(0xD92B1D16), shadowElevation = 4.dp) {
                        IconButton(onClick = triggerClose, modifier = Modifier.testTag("close_book_button")) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = stringResource(R.string.action_close_book), tint = Color.White)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xD92B1D16),
                        shadowElevation = 4.dp,
                        modifier = Modifier.weight(1f, fill = false).padding(horizontal = 8.dp)
                    ) {
                        Text(
                            text = bookWithPages.book.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = CircleShape, color = Color(0xD92B1D16)) {
                            IconButton(onClick = { isBookmarked = !isBookmarked }) {
                                Icon(
                                    imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                    contentDescription = "Bookmark",
                                    tint = if (isBookmarked) Color(0xFFE5B84F) else Color.White
                                )
                            }
                        }
                        Surface(shape = CircleShape, color = Color(0xD92B1D16)) {
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            AlbumShareHelper.shareBookSpread(
                                                context = context,
                                                bookWithPages = bookWithPages,
                                                spreadIndex = activeSpread
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("share_book_button")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share photo album", tint = Color.White)
                            }
                        }
                        Box {
                            Surface(shape = CircleShape, color = Color(0xD92B1D16)) {
                                IconButton(onClick = { showMoreActions = true }) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = "More book options", tint = Color.White)
                                }
                            }
                            DropdownMenu(expanded = showMoreActions, onDismissRequest = { showMoreActions = false }) {
                                DropdownMenuItem(
                                    text = { Text("Edit Book") },
                                    onClick = { showMoreActions = false; showCustomizeSheet = true },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Add Photos") },
                                    onClick = { showMoreActions = false; onAddPhotosToBook() },
                                    leadingIcon = { Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Cloud Backup") },
                                    onClick = { showMoreActions = false; onOpenCloudSync() },
                                    leadingIcon = { Icon(if (isCloudSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.CloudUpload, contentDescription = null) }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isMuted) "Turn Page Sound On" else "Turn Page Sound Off") },
                                    onClick = { isMuted = !isMuted; controller.setMuted(isMuted); showMoreActions = false },
                                    leadingIcon = { Icon(if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp, contentDescription = null) }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isOrbitMode) "Turn 3D Rotate Off" else "Turn 3D Rotate On") },
                                    onClick = { isOrbitMode = !isOrbitMode; controller.isOrbitMode = isOrbitMode; showMoreActions = false },
                                    leadingIcon = { Icon(Icons.Rounded.ViewInAr, contentDescription = null) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Zoom In") },
                                    onClick = { controller.adjustZoom(1.14f); showMoreActions = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Zoom Out") },
                                    onClick = { controller.adjustZoom(0.88f); showMoreActions = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Studio Fan View") },
                                    onClick = {
                                        activePresetKey = "STUDIO_FAN"
                                        controller.setViewPreset("STUDIO_FAN")
                                        showMoreActions = false
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                                    trailingIcon = if (activePresetKey == "STUDIO_FAN") {
                                        { Icon(Icons.Rounded.Check, contentDescription = "Active") }
                                    } else null
                                )
                                DropdownMenuItem(
                                    text = { Text("Sunlit Desk View") },
                                    onClick = {
                                        activePresetKey = "SUNLIT_DESK"
                                        controller.setViewPreset("SUNLIT_DESK")
                                        showMoreActions = false
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.LocalCafe, contentDescription = null) },
                                    trailingIcon = if (activePresetKey == "SUNLIT_DESK") {
                                        { Icon(Icons.Rounded.Check, contentDescription = "Active") }
                                    } else null
                                )
                                DropdownMenuItem(
                                    text = { Text("Sunlit Held View") },
                                    onClick = {
                                        activePresetKey = "SUNLIT_HANDHELD"
                                        controller.setViewPreset("SUNLIT_HANDHELD")
                                        showMoreActions = false
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.WbSunny, contentDescription = null) },
                                    trailingIcon = if (activePresetKey == "SUNLIT_HANDHELD") {
                                        { Icon(Icons.Rounded.Check, contentDescription = "Active") }
                                    } else null
                                )
                                DropdownMenuItem(
                                    text = { Text("Floating Studio • Open Book") },
                                    onClick = {
                                        activePresetKey = "FLOATING_STUDIO"
                                        controller.setViewPreset("FLOATING_STUDIO")
                                        showMoreActions = false
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.ViewInAr, contentDescription = null) },
                                    trailingIcon = if (activePresetKey == "FLOATING_STUDIO") {
                                        { Icon(Icons.Rounded.Check, contentDescription = "Active") }
                                    } else null
                                )
                                DropdownMenuItem(
                                    text = { Text("Handheld Reading • Close-up") },
                                    onClick = {
                                        activePresetKey = "HANDHELD_READING"
                                        controller.setViewPreset("HANDHELD_READING")
                                        showMoreActions = false
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.CameraAlt, contentDescription = null) },
                                    trailingIcon = if (activePresetKey == "HANDHELD_READING") {
                                        { Icon(Icons.Rounded.Check, contentDescription = "Active") }
                                    } else null
                                )
                                DropdownMenuItem(
                                    text = { Text("Warm Wooden Desk • Photo Book") },
                                    onClick = {
                                        activePresetKey = "WARM_DESK"
                                        controller.setViewPreset("WARM_DESK")
                                        showMoreActions = false
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.CollectionsBookmark, contentDescription = null) },
                                    trailingIcon = if (activePresetKey == "WARM_DESK") {
                                        { Icon(Icons.Rounded.Check, contentDescription = "Active") }
                                    } else null
                                )
                                DropdownMenuItem(
                                    text = { Text("3/4 Desk View") },
                                    onClick = {
                                        activePresetKey = "DESK_3_4"
                                        controller.setCameraPreset(-14f, 32f, 1.0f)
                                        showMoreActions = false
                                    },
                                    trailingIcon = if (activePresetKey == "DESK_3_4") {
                                        { Icon(Icons.Rounded.Check, contentDescription = "Active") }
                                    } else null
                                )
                                DropdownMenuItem(
                                    text = { Text("Hero View") },
                                    onClick = {
                                        activePresetKey = "HERO"
                                        controller.setCameraPreset(0f, 22f, 1.08f)
                                        showMoreActions = false
                                    },
                                    trailingIcon = if (activePresetKey == "HERO") {
                                        { Icon(Icons.Rounded.Check, contentDescription = "Active") }
                                    } else null
                                )
                                DropdownMenuItem(
                                    text = { Text("Top Read View") },
                                    onClick = {
                                        activePresetKey = "TOP_READ"
                                        controller.setCameraPreset(0f, 66f, 1.15f)
                                        showMoreActions = false
                                    },
                                    trailingIcon = if (activePresetKey == "TOP_READ") {
                                        { Icon(Icons.Rounded.Check, contentDescription = "Active") }
                                    } else null
                                )
                            }
                        }
                    }
                }
            }

            // Bottom quick view presets + dark walnut spread counter
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AnimatedVisibility(visible = showQuickPresets) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        val presets = listOf(
                            Triple("STUDIO_FAN", "Studio Fan", { controller.setViewPreset("STUDIO_FAN") }),
                            Triple("SUNLIT_DESK", "Sunlit Desk", { controller.setViewPreset("SUNLIT_DESK") }),
                            Triple("SUNLIT_HANDHELD", "Sunlit Held", { controller.setViewPreset("SUNLIT_HANDHELD") }),
                            Triple("HERO", "Hero View", { controller.setCameraPreset(0f, 22f, 1.08f) }),
                            Triple("TOP_READ", "Top Read", { controller.setCameraPreset(0f, 66f, 1.15f) }),
                            Triple("DESK_3_4", "3/4 Desk", { controller.setCameraPreset(-14f, 32f, 1.0f) })
                        )
                        items(presets, key = { it.first }) { (key, label, action) ->
                            AnglePresetChip(
                                label = label,
                                selected = activePresetKey == key,
                                onClick = {
                                    activePresetKey = key
                                    action()
                                }
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color(0xE62B1D16),
                    shadowElevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(onClick = { controller.turnPrevious() }, modifier = Modifier.testTag("prev_page_button")) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = stringResource(R.string.action_prev_page), tint = Color.White)
                        }
                        Text(
                            text = (activeSpread + 1).toString() + " / " + bookWithPages.totalSpreads,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                        IconButton(onClick = { controller.turnNext() }, modifier = Modifier.testTag("next_page_button")) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = stringResource(R.string.action_next_page), tint = Color.White)
                        }
                        IconButton(
                            onClick = { showQuickPresets = !showQuickPresets },
                            modifier = Modifier.testTag("toggle_view_presets_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = "3D View Presets",
                                tint = if (showQuickPresets) Color(0xFFE5B84F) else Color.White.copy(alpha = 0.9f)
                            )
                        }
                    }
                }
            }

            if (showCustomizeSheet) {
                BookCustomizeSheet(
                    bookWithPages = bookWithPages,
                    onDismiss = { showCustomizeSheet = false },
                    onSaveCover = { title, subtitle, style, coverPath, showArt ->
                        onUpdateCover(title, subtitle, style, coverPath, showArt)
                    },
                    onUpdatePageLayout = onUpdatePageLayout,
                    onReorderPhotos = onReorderPhotos,
                    onAddPhotos = {
                        showCustomizeSheet = false
                        onAddPhotosToBook()
                    },
                    onDeleteBook = {
                        showCustomizeSheet = false
                        onDeleteBook()
                        onCloseFinished()
                    }
                )
            }

            if (fullScreenViewerPhotos.isNotEmpty()) {
                FullScreenPhotoViewerDialog(
                    photos = fullScreenViewerPhotos,
                    initialIndex = fullScreenViewerIndex,
                    onDismiss = { fullScreenViewerPhotos = emptyList() }
                )
            }
        }
    }
}

@Composable
private fun FullScreenPhotoViewerDialog(
    photos: List<PhotoEntity>,
    initialIndex: Int,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var currentIndex by remember(photos, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, (photos.size - 1).coerceAtLeast(0)))
    }
    val photo = photos.getOrNull(currentIndex) ?: return

    var scale by remember(photo.id) { mutableStateOf(1f) }
    var offset by remember(photo.id) { mutableStateOf(Offset.Zero) }

    val model: Any = remember(photo.storagePath) {
        when {
            photo.storagePath.startsWith("drawable://") -> {
                val resName = photo.storagePath.removePrefix("drawable://")
                context.resources.getIdentifier(resName, "drawable", context.packageName)
            }
            photo.storagePath.startsWith("content://") -> Uri.parse(photo.storagePath)
            else -> photo.storagePath
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler { onDismiss() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF120E0C))
                .testTag("fullscreen_photo_viewer")
        ) {
            Image(
                painter = rememberAsyncImagePainter(model = model),
                contentDescription = photo.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(photo.id) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4.5f)
                            scale = newScale
                            offset = if (newScale > 1.01f) {
                                offset + pan
                            } else {
                                Offset.Zero
                            }
                        }
                    }
                    .pointerInput(photo.id) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.4f
                                }
                            }
                        )
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )

            // Top action bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(shape = CircleShape, color = Color(0xAA2B1D16)) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_photo_viewer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close photo",
                            tint = Color.White
                        )
                    }
                }

                if (photos.size > 1) {
                    Surface(shape = RoundedCornerShape(18.dp), color = Color(0xAA2B1D16)) {
                        Text(
                            text = "${currentIndex + 1} / ${photos.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }

                Surface(shape = CircleShape, color = Color(0xAA2B1D16)) {
                    IconButton(
                        onClick = {
                            scope.launch {
                                runCatching { AlbumShareHelper.sharePhoto(context, photo) }
                            }
                        },
                        modifier = Modifier.testTag("share_single_photo_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share photo",
                            tint = Color.White
                        )
                    }
                }
            }

            // Bottom metadata & multi-photo page switcher
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color(0xCC221712),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (photos.size > 1) {
                        IconButton(
                            onClick = { if (currentIndex > 0) currentIndex-- },
                            enabled = currentIndex > 0
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "Previous photo on page",
                                tint = if (currentIndex > 0) Color.White else Color.White.copy(alpha = 0.3f)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f, fill = false)) {
                        Text(
                            text = photo.locationName.ifBlank { "Memory" } + " • " + photo.year,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = photo.caption.ifBlank { photo.displayName },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (photos.size > 1) {
                        IconButton(
                            onClick = { if (currentIndex < photos.lastIndex) currentIndex++ },
                            enabled = currentIndex < photos.lastIndex
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Next photo on page",
                                tint = if (currentIndex < photos.lastIndex) Color.White else Color.White.copy(alpha = 0.3f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnglePresetChip(
    label: String,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) Color(0xFFE5B84F) else Color(0xE62B1D16),
        shadowElevation = 4.dp,
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color(0xFF2B1D16) else Color.White,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookCustomizeSheet(
    bookWithPages: BookWithPages,
    onDismiss: () -> Unit,
    onSaveCover: (String, String, CoverStyle, String?, Boolean) -> Unit,
    onUpdatePageLayout: (BookPageEntity, PageLayoutType, String) -> Unit,
    onReorderPhotos: (List<Long>) -> Unit,
    onAddPhotos: () -> Unit,
    onDeleteBook: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFFF7F2EA)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Back to book")
                    }
                    Text("Edit Book", style = MaterialTheme.typography.titleLarge, color = Color(0xFF2B1D16))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Check, contentDescription = "Close editor")
                    }
                }
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Cover") })
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Pages") })
                    Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Photos") })
                }
                when (selectedTab) {
                    0 -> CoverEditorTab(
                        bookWithPages = bookWithPages,
                        onSave = { title, sub, style, photoPath, showArt ->
                            onSaveCover(title, sub, style, photoPath, showArt)
                            onDismiss()
                        },
                        onDeleteBook = onDeleteBook
                    )
                    1 -> PageLayoutsTab(pages = bookWithPages.pages, onUpdatePageLayout = onUpdatePageLayout)
                    else -> PhotoReorderTab(
                        bookWithPages = bookWithPages,
                        onReorderPhotos = onReorderPhotos,
                        onAddPhotos = onAddPhotos
                    )
                }
            }
        }
    }
}

@Composable
private fun CoverEditorTab(
    bookWithPages: BookWithPages,
    onSave: (String, String, CoverStyle, String?, Boolean) -> Unit,
    onDeleteBook: () -> Unit
) {
    val book = bookWithPages.book
    var title by remember(book.id) { mutableStateOf(book.title) }
    var subtitle by remember(book.id) { mutableStateOf(book.subtitle) }
    var style by remember(book.id) { mutableStateOf(book.coverStyle) }
    var coverPath by remember(book.id) { mutableStateOf(book.coverPhotoPath) }
    var showArtwork by remember(book.id) { mutableStateOf(book.showCoverArtwork) }

    val availablePhotos = remember(bookWithPages) {
        bookWithPages.photos.values.toList()
    }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.height(600.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(218.dp)
                    .padding(horizontal = 70.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(style.coverHex)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                    Text(title.ifBlank { "Your Memories" }, color = Color(style.titleHex), style = MaterialTheme.typography.headlineMedium, maxLines = 2)
                    Spacer(Modifier.height(6.dp))
                    Text(subtitle, color = Color(style.titleHex).copy(alpha = 0.82f), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(14.dp))
                    Text("✦", color = Color(style.accentHex), style = MaterialTheme.typography.headlineMedium)
                }
            }
        }
        item {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Book Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            OutlinedTextField(
                value = subtitle,
                onValueChange = { subtitle = it },
                label = { Text("Subtitle / Year") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Text("Cloth & Leather Binding", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(CoverStyle.entries) { candidate ->
                    val selected = candidate == style
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { style = candidate }
                            .padding(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(candidate.coverHex))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.2f),
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color(candidate.titleHex)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(candidate.displayName, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        if (availablePhotos.isNotEmpty()) {
            item {
                Text("Cover Photograph", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(availablePhotos, key = { it.id }) { photo ->
                        val isChosen = coverPath == photo.storagePath
                        PhotoThumbItem(
                            photo = photo,
                            selected = isChosen,
                            onClick = {
                                coverPath = photo.storagePath
                                showArtwork = false
                            }
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Editorial Cover Illustration (if available)", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = showArtwork, onCheckedChange = { showArtwork = it })
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = onDeleteBook) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(4.dp))
                    Text("Delete Album", color = MaterialTheme.colorScheme.error)
                }
                Button(
                    onClick = { onSave(title, subtitle, style, coverPath, showArtwork) },
                    modifier = Modifier.testTag("save_cover_button")
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
}

@Composable
private fun PageLayoutsTab(
    pages: List<BookPageEntity>,
    onUpdatePageLayout: (BookPageEntity, PageLayoutType, String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.height(440.dp)
    ) {
        items(pages, key = { it.id }) { page ->
            var captionText by remember(page.id, page.caption) { mutableStateOf(page.caption) }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Page ${page.pageIndex + 1} • ${page.locationLabel}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PageLayoutType.entries) { layout ->
                            FilterChip(
                                selected = page.layoutType == layout,
                                onClick = { onUpdatePageLayout(page, layout, captionText) },
                                label = { Text(layout.displayName) }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = captionText,
                            onValueChange = { captionText = it },
                            label = { Text("Caption") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { onUpdatePageLayout(page, page.layoutType, captionText) }) {
                            Text("Set")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoReorderTab(
    bookWithPages: BookWithPages,
    onReorderPhotos: (List<Long>) -> Unit,
    onAddPhotos: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initialIds = remember(bookWithPages) {
        bookWithPages.pages.flatMap { it.photoIdList() }.distinct()
    }
    val orderedIds = remember(initialIds) {
        mutableStateListOf<Long>().apply { addAll(initialIds) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(440.dp)
            .padding(20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("${orderedIds.size} photos in book", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = onAddPhotos) {
                Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_add_photos))
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(orderedIds, key = { idx, id -> "${idx}_$id" }) { index, photoId ->
                val photo = bookWithPages.photos[photoId]
                if (photo != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PhotoThumbItem(photo = photo, selected = false, onClick = {})
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = photo.locationName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${photo.year} • ${photo.displayName}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        runCatching { AlbumShareHelper.sharePhoto(context, photo) }
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share photo")
                            }
                            IconButton(
                                onClick = {
                                    if (index > 0) {
                                        val item = orderedIds.removeAt(index)
                                        orderedIds.add(index - 1, item)
                                    }
                                },
                                enabled = index > 0
                            ) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                            }
                            IconButton(
                                onClick = {
                                    if (index < orderedIds.lastIndex) {
                                        val item = orderedIds.removeAt(index)
                                        orderedIds.add(index + 1, item)
                                    }
                                },
                                enabled = index < orderedIds.lastIndex
                            ) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                            }
                            IconButton(
                                onClick = { orderedIds.removeAt(index) }
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove photo",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = { onReorderPhotos(orderedIds.toList()) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Apply Photo Order & Rebuild Pages")
        }
    }
}

@Composable
private fun PhotoThumbItem(
    photo: PhotoEntity,
    selected: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val model: Any = remember(photo.storagePath) {
        if (photo.storagePath.startsWith("drawable://")) {
            val resName = photo.storagePath.removePrefix("drawable://")
            context.resources.getIdentifier(resName, "drawable", context.packageName)
        } else {
            photo.storagePath
        }
    }
    Image(
        painter = rememberAsyncImagePainter(model),
        contentDescription = photo.displayName,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(58.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.15f),
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
    )
}
