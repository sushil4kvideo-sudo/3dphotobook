package com.example.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.data.model.BookPageEntity
import com.example.data.model.BookWithPages
import com.example.data.model.CoverStyle
import com.example.data.model.PageLayoutType
import com.example.data.model.PhotoEntity
import com.example.data.model.photoIdList
import com.example.render.CameraAngleState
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
    val controller = remember { ThreeJsBookController() }
    var activeSpread by remember(bookWithPages?.book?.id) {
        mutableIntStateOf(bookWithPages?.book?.lastOpenedSpread ?: 0)
    }
    var showCustomizeSheet by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var isOrbitMode by remember { mutableStateOf(false) }
    var cameraAngle by remember { mutableStateOf(CameraAngleState()) }

    val triggerClose: () -> Unit = {
        if (!isClosing) {
            isClosing = true
            controller.closeBook {
                onCloseFinished()
            }
        }
    }

    BackHandler(enabled = !showCustomizeSheet) {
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
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("threejs_book_webview")
            )

            // Top floating toolbar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        shadowElevation = 4.dp
                    ) {
                        IconButton(
                            onClick = triggerClose,
                            modifier = Modifier.testTag("close_book_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CollectionsBookmark,
                                contentDescription = stringResource(R.string.action_close_book)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        shadowElevation = 4.dp,
                        modifier = Modifier.weight(1f, fill = false).padding(horizontal = 8.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = bookWithPages.book.title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Spread ${activeSpread + 1} of ${bookWithPages.totalSpreads}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            shadowElevation = 4.dp
                        ) {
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
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = "Share photo album"
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            shadowElevation = 4.dp
                        ) {
                            IconButton(
                                onClick = onOpenCloudSync,
                                modifier = Modifier.testTag("reader_cloud_sync_button")
                            ) {
                                Icon(
                                    imageVector = if (isCloudSignedIn) {
                                        Icons.Rounded.CloudDone
                                    } else {
                                        Icons.Rounded.CloudUpload
                                    },
                                    contentDescription = "Cloud backup and sync",
                                    tint = if (isCloudSignedIn) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }
                }

                // Secondary quick actions row (Sound, Add Photos, Customize Cover & Pages)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                        shadowElevation = 3.dp
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    isMuted = !isMuted
                                    controller.setMuted(isMuted)
                                },
                                modifier = Modifier.testTag("toggle_sound_button")
                            ) {
                                Icon(
                                    imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                    contentDescription = if (isMuted) "Unmute book sound" else "Mute book sound"
                                )
                            }

                            IconButton(
                                onClick = onAddPhotosToBook,
                                modifier = Modifier.testTag("reader_add_photos_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AddPhotoAlternate,
                                    contentDescription = stringResource(R.string.action_add_photos)
                                )
                            }

                            IconButton(
                                onClick = { showCustomizeSheet = true },
                                modifier = Modifier.testTag("customize_book_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = stringResource(R.string.action_edit_book)
                                )
                            }
                        }
                    }
                }
            }

            // Bottom floating 3D Angle Controls + Page Navigation Pill
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 3D Space Angle & Orbit Controls Row
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) {
                    item {
                        FilterChip(
                            selected = isOrbitMode,
                            onClick = {
                                isOrbitMode = !isOrbitMode
                                controller.isOrbitMode = isOrbitMode
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.ViewInAr,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = if (isOrbitMode) "3D Rotate ON" else "Rotate 3D",
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                                selectedContainerColor = MaterialTheme.colorScheme.secondary,
                                selectedLabelColor = Color.White,
                                selectedLeadingIconColor = Color.White
                            ),
                            modifier = Modifier.testTag("orbit_3d_toggle")
                        )
                    }

                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                            shadowElevation = 3.dp
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            ) {
                                IconButton(
                                    onClick = { controller.adjustZoom(0.88f) },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out", modifier = Modifier.size(18.dp))
                                }
                                Text(
                                    text = "${cameraAngle.yawDeg.roundToInt()}° / ${cameraAngle.pitchDeg.roundToInt()}°",
                                    style = MaterialTheme.typography.labelSmall
                                )
                                IconButton(
                                    onClick = { controller.adjustZoom(1.14f) },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    item {
                        AnglePresetChip("3/4 Desk") {
                            controller.setCameraPreset(yawDeg = -14f, pitchDeg = 32f, zoom = 1.0f)
                        }
                    }
                    item {
                        AnglePresetChip("Hero Arch") {
                            controller.setCameraPreset(yawDeg = 0f, pitchDeg = 22f, zoom = 1.08f)
                        }
                    }
                    item {
                        AnglePresetChip("Top Read") {
                            controller.setCameraPreset(yawDeg = 0f, pitchDeg = 66f, zoom = 1.15f)
                        }
                    }
                }

                // Page Turn Navigation Pill
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = { controller.turnPrevious() },
                            modifier = Modifier.testTag("prev_page_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = stringResource(R.string.action_prev_page)
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        ) {
                            Icon(
                                imageVector = if (isOrbitMode) Icons.Rounded.ViewInAr else Icons.Rounded.TouchApp,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = if (isOrbitMode) {
                                    "Drag to rotate 3D book • Pinch to zoom"
                                } else {
                                    "Drag page to curl • Tap to flip"
                                },
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(
                            onClick = { controller.turnNext() },
                            modifier = Modifier.testTag("next_page_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.action_next_page)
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
        }
    }
}

@Composable
private fun AnglePresetChip(label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        shadowElevation = 3.dp,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Text(
                text = stringResource(R.string.cover_customize_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
            )

            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Hardcover") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Pages") }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Photos") }
                )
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
                1 -> PageLayoutsTab(
                    pages = bookWithPages.pages,
                    onUpdatePageLayout = onUpdatePageLayout
                )
                else -> PhotoReorderTab(
                    bookWithPages = bookWithPages,
                    onReorderPhotos = onReorderPhotos,
                    onAddPhotos = onAddPhotos
                )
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
        modifier = Modifier.height(440.dp)
    ) {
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
