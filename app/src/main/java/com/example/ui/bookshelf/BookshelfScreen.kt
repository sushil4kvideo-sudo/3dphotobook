package com.example.ui.bookshelf

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.data.model.BookCategory
import com.example.data.model.BookWithPages
import com.example.data.model.CoverStyle
import com.example.ui.theme.GalleryCream
import com.example.ui.theme.GallerySand
import com.example.ui.theme.PlayfairDisplayFontFamily
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.ShelfWoodDark
import com.example.ui.theme.ShelfWoodLight
import com.example.ui.theme.ShelfWoodMid
import com.example.ui.viewmodel.BookshelfUiState
import com.example.ui.viewmodel.ShelfFilter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun BookshelfScreen(
    uiState: BookshelfUiState,
    isCloudSignedIn: Boolean,
    onSelectFilter: (ShelfFilter) -> Unit,
    onOpenBook: (Long) -> Unit,
    onImportPhotosClick: () -> Unit,
    onScanMediaStoreClick: () -> Unit,
    onSetBookPagePhotoCount: (Long, Int) -> Unit,
    onCreateNewBookClick: () -> Unit,
    onCloudSyncClick: () -> Unit,
    onDismissStatus: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var openingBookId by remember { mutableStateOf<Long?>(null) }
    var densityBook by remember { mutableStateOf<BookWithPages?>(null) }
    var selectedDensity by remember(densityBook?.book?.id) {
        mutableIntStateOf(densityBook?.book?.defaultPagePhotoCount?.takeIf { it in 1..5 } ?: 3)
    }
    var use3DShelf by remember { mutableStateOf(true) }
    var web3DShelfUnavailable by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(uiState.statusMessage) {
        uiState.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            onDismissStatus()
        }
    }

    val shelfRows = remember(uiState.books) {
        uiState.books.chunked(3)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.background,
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            MaterialTheme.colorScheme.background
                        )
                    )
                )
                .padding(innerPadding)
        ) {
            BookshelfHeader(
                bookCount = uiState.books.size,
                totalPhotos = uiState.books.sumOf { it.totalPhotos },
                isImporting = uiState.isImporting,
                isCloudSignedIn = isCloudSignedIn,
                is3DShelf = use3DShelf && !web3DShelfUnavailable,
                onToggle3DShelf = {
                    if (!web3DShelfUnavailable) {
                        use3DShelf = !use3DShelf
                    }
                },
                onImportPhotosClick = onImportPhotosClick,
                onScanMediaStoreClick = onScanMediaStoreClick,
                onCloudSyncClick = onCloudSyncClick
            )

            FilterRibbon(
                selectedFilter = uiState.selectedFilter,
                onSelectFilter = onSelectFilter
            )

            if (uiState.books.isEmpty()) {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    item {
                        EmptyBookshelfState(onImportPhotosClick = onImportPhotosClick)
                    }
                }
            } else if (use3DShelf && !web3DShelfUnavailable) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    ThreeJsBookshelfWebView(
                        books = uiState.books,
                        onBookTapped = { bookId ->
                            onOpenBook(bookId)
                        },
                        onBookLongPressed = { bookId ->
                            uiState.books.firstOrNull { it.book.id == bookId }?.let {
                                densityBook = it
                            }
                        },
                        onRendererUnavailable = {
                            web3DShelfUnavailable = true
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("threejs_bookshelf_webview")
                    )

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xCC2B1D16),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp)
                    ) {
                        Text(
                            text = "Drag to tilt 3D shelf  •  Tap book to open  •  Hold for layout",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    itemsIndexed(shelfRows, key = { idx, row -> "${idx}_${row.first().book.id}" }) { _, pair ->
                        WoodenShelfRow(
                            books = pair,
                            openingBookId = openingBookId,
                            onBookTap = { bookId ->
                                if (openingBookId == null) {
                                    openingBookId = bookId
                                    scope.launch {
                                        delay(260)
                                        onOpenBook(bookId)
                                        delay(200)
                                        openingBookId = null
                                    }
                                }
                            },
                            onBookLongPress = { densityBook = it }
                        )
                    }
                }
            }
        }
    }

    densityBook?.let { selectedBook ->
        AlertDialog(
            onDismissRequest = { densityBook = null },
            title = { Text("Photos per page") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Choose how many photos each page of ${selectedBook.book.title} contains."
                    )
                    (1..5).forEach { count ->
                        FilterChip(
                            selected = selectedDensity == count,
                            onClick = { selectedDensity = count },
                            label = { Text("$count photo${if (count == 1) "" else "s"} per page") }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSetBookPagePhotoCount(selectedBook.book.id, selectedDensity)
                    densityBook = null
                }) { Text("Apply to all pages") }
            },
            dismissButton = {
                TextButton(onClick = { densityBook = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun BookshelfHeader(
    bookCount: Int,
    totalPhotos: Int,
    isImporting: Boolean,
    isCloudSignedIn: Boolean,
    is3DShelf: Boolean,
    onToggle3DShelf: () -> Unit,
    onImportPhotosClick: () -> Unit,
    onScanMediaStoreClick: () -> Unit,
    onCloudSyncClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.AutoStories,
            contentDescription = null,
            tint = Color(0xFFE7BF72),
            modifier = Modifier.size(28.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "MemoryBook 3D",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$bookCount books • $totalPhotos memories",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isImporting) {
            CircularProgressIndicator(
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(18.dp),
                strokeWidth = 2.dp
            )
        }
        IconButton(
            onClick = onToggle3DShelf,
            modifier = Modifier
                .size(40.dp)
                .testTag("toggle_3d_shelf_button")
        ) {
            Icon(
                imageVector = if (is3DShelf) Icons.Rounded.GridView else Icons.Rounded.ViewInAr,
                contentDescription = if (is3DShelf) "Switch to grid shelf" else "Switch to 3D shelf",
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(
            onClick = onCloudSyncClick,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = if (isCloudSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.CloudUpload,
                contentDescription = "Cloud backup",
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(
            onClick = onImportPhotosClick,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = "Import photos",
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(
            onClick = onScanMediaStoreClick,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                Icons.Rounded.Collections,
                contentDescription = "Scan device photos",
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun FilterRibbon(
    selectedFilter: ShelfFilter,
    onSelectFilter: (ShelfFilter) -> Unit
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(ShelfFilter.entries) { filter ->
            val icon = when (filter) {
                ShelfFilter.ALL -> Icons.Rounded.AutoStories
                ShelfFilter.YEAR -> Icons.Rounded.CalendarMonth
                ShelfFilter.LOCATION -> Icons.Rounded.CollectionsBookmark
            }
            FilterChip(
                selected = selectedFilter == filter,
                onClick = { onSelectFilter(filter) },
                leadingIcon = {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    Text(
                        text = filter.label,
                        maxLines = 1,
                        softWrap = false
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("filter_${filter.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun WoodenShelfRow(
    books: List<BookWithPages>,
    openingBookId: Long?,
    onBookTap: (Long) -> Unit,
    onBookLongPress: (BookWithPages) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            books.forEach { item ->
                HardcoverBook3DCard(
                    bookWithPages = item,
                    isOpening = openingBookId == item.book.id,
                    onClick = { onBookTap(item.book.id) },
                    onLongClick = { onBookLongPress(item) },
                    modifier = Modifier.weight(1f)
                )
            }
            if (books.size == 1) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }

        // Realistic 3D Warm Walnut Wood Shelf Plank
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .height(22.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                // Top bevel surface
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(ShelfWoodLight, ShelfWoodMid)
                    ),
                    size = androidx.compose.ui.geometry.Size(w, h * 0.45f)
                )
                // Front plank edge
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(ShelfWoodMid, ShelfWoodDark)
                    ),
                    topLeft = Offset(0f, h * 0.45f),
                    size = androidx.compose.ui.geometry.Size(w, h * 0.35f)
                )
                // Specular wood lip highlight
                drawLine(
                    color = Color.White.copy(alpha = 0.22f),
                    start = Offset(0f, h * 0.45f),
                    end = Offset(w, h * 0.45f),
                    strokeWidth = 2f
                )
                // Under-shelf soft cast shadow
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.28f), Color.Transparent)
                    ),
                    topLeft = Offset(0f, h * 0.80f),
                    size = androidx.compose.ui.geometry.Size(w, h * 0.20f)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HardcoverBook3DCard(
    bookWithPages: BookWithPages,
    isOpening: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val book = bookWithPages.book
    val style = book.coverStyle
    val coverColor = Color(style.coverHex)
    val spineColor = Color(style.spineHex)
    val titleColor = Color(style.titleHex)
    val accentColor = Color(style.accentHex)

    // Physical book opening hinge animation when tapped
    val openAnim by animateFloatAsState(
        targetValue = if (isOpening) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 260f),
        label = "book_open_anim"
    )

    val pageBlockThicknessDp = (7 + (bookWithPages.pages.size * 1.4f)).coerceIn(7f, 16f)

    Column(
        modifier = modifier
            .graphicsLayer {
                // Three-quarter perspective: show the binding edge and paper depth like a real hardcover.
                cameraDistance = 20f * density
                rotationY = -8f
                rotationZ = -0.7f
                scaleX = 1f + openAnim * 0.14f
                scaleY = 1f + openAnim * 0.14f
                translationY = -openAnim * 28f
            }
            .testTag("book_card_${book.id}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                // Tall hardcover proportions matching the reference shelf.
                .aspectRatio(0.64f)
        ) {
            // Soft cast drop shadow on shelf wall behind book
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .offset(x = 8.dp, y = 8.dp)
                    .clip(RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp, topStart = 3.dp, bottomStart = 3.dp))
                    .background(Color.Black.copy(alpha = 0.18f))
            )

            // Exposed left binding edge, visible in the three-quarter perspective.
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(y = 2.dp)
                    .width(10.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(topStart = 5.dp, bottomStart = 5.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color(0xFF332014), spineColor, spineColor.copy(alpha = 0.86f), Color(0xFF28180F))
                        )
                    )
            )

            // Thick ivory paper block with a clearly exposed fore-edge and lower stack.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 7.dp, top = 5.dp)
                    .clip(RoundedCornerShape(topEnd = 5.dp, bottomEnd = 5.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFFFFFCF5), Color(0xFFE9E1D5), Color(0xFFD8CABB))
                        )
                    )
            ) {
                // Page edge striations
                Canvas(modifier = Modifier.fillMaxSize()) {
                    var x = size.width - pageBlockThicknessDp.dp.toPx()
                    while (x < size.width) {
                        drawLine(
                            color = Color(0x28544333),
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = 1.2f
                        )
                        x += 2.5.dp.toPx()
                    }
                }
            }

            // Hardcover Front Board (rotates slightly open on tap!)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Inset the board slightly to expose the leather binding and page thickness.
                    .padding(start = 7.dp, end = pageBlockThicknessDp.dp * 0.72f, bottom = 3.dp)
                    .graphicsLayer {
                        cameraDistance = 12f * density
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        rotationY = -openAnim * 55f
                    }
                    .shadow(
                        elevation = 10.dp,
                        shape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 6.dp, bottomEnd = 6.dp)
                    )
                    .clip(RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 6.dp, bottomEnd = 6.dp))
                    .background(coverColor)
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = Color.White.copy(alpha = 0.3f)),
                        onClick = onClick,
                        onLongClick = onLongClick
                    )
            ) {
                // Subtle cloth weave & studio lighting gradient
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.16f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.14f)
                                )
                            )
                        )
                )

                // Left 3D Book Spine with crease highlight
                Box(
                    modifier = Modifier
                        .width(12.dp)
                        .fillMaxHeight()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    spineColor,
                                    Color.White.copy(alpha = 0.28f),
                                    Color.Black.copy(alpha = 0.22f),
                                    Color.Transparent
                                )
                            )
                        )
                )

                // Cover Content
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = book.title.uppercase(),
                        fontFamily = PlusJakartaSansFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (book.title.length <= 6) 16.sp else 12.sp,
                        lineHeight = 25.sp,
                        letterSpacing = 0.6.sp,
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Start
                    )

                    val badgeLabel = book.yearTag?.toString()
                        ?: if (book.category == BookCategory.LOCATION) "TRAVEL" else "ALBUM"
                    Text(
                        text = badgeLabel,
                        fontFamily = PlusJakartaSansFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        color = accentColor,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.End
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    // Center artwork or framed cover photo
                    val isParisEiffel = style == CoverStyle.BLUSH_PARIS &&
                        book.title.contains("PARIS", ignoreCase = true) &&
                        book.showCoverArtwork

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isParisEiffel) {
                            EiffelCoverVector(accentColor = accentColor)
                        } else {
                            CoverPhotoFrame(
                                coverPhotoPath = book.coverPhotoPath,
                                fallbackTint = accentColor
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "${bookWithPages.totalPhotos} PHOTOS • ${bookWithPages.pages.size} PAGES",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = titleColor.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun CoverPhotoFrame(
    coverPhotoPath: String?,
    fallbackTint: Color
) {
    val context = LocalContext.current
    if (coverPhotoPath == null) {
        Canvas(modifier = Modifier.size(64.dp)) {
            drawCircle(color = fallbackTint, style = Stroke(width = 3.dp.toPx()))
            drawCircle(color = fallbackTint.copy(alpha = 0.5f), radius = size.minDimension * 0.34f, style = Stroke(width = 1.5.dp.toPx()))
        }
        return
    }

    val model: Any? = remember(coverPhotoPath) {
        if (coverPhotoPath.startsWith("drawable://")) {
            val resName = coverPhotoPath.removePrefix("drawable://")
            context.resources.getIdentifier(resName, "drawable", context.packageName)
        } else {
            coverPhotoPath
        }
    }

    Surface(
        shape = RoundedCornerShape(4.dp),
        color = Color(0xFFFCF8F2),
        shadowElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth(0.86f)
            .fillMaxHeight(0.88f)
    ) {
        Image(
            painter = rememberAsyncImagePainter(model = model),
            contentDescription = "Book cover photo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
                .clip(RoundedCornerShape(2.dp))
        )
    }
}

@Composable
private fun EiffelCoverVector(accentColor: Color) {
    Canvas(
        modifier = Modifier
            .fillMaxHeight(0.92f)
            .aspectRatio(0.55f)
    ) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val path = Path().apply {
            moveTo(cx, 0f)
            lineTo(cx + w * 0.04f, h * 0.24f)
            quadraticTo(cx + w * 0.16f, h * 0.68f, cx + w * 0.48f, h)
            lineTo(cx + w * 0.24f, h)
            quadraticTo(cx, h * 0.78f, cx - w * 0.24f, h)
            lineTo(cx - w * 0.48f, h)
            quadraticTo(cx - w * 0.16f, h * 0.68f, cx - w * 0.04f, h * 0.24f)
            close()
        }
        drawPath(path, color = accentColor)
        drawPath(path, color = Color(0xFF4B3A32), style = Stroke(width = 1.8.dp.toPx()))

        // Decks
        drawRect(
            color = accentColor,
            topLeft = Offset(cx - w * 0.28f, h * 0.70f),
            size = androidx.compose.ui.geometry.Size(w * 0.56f, h * 0.04f)
        )
        drawRect(
            color = accentColor,
            topLeft = Offset(cx - w * 0.16f, h * 0.48f),
            size = androidx.compose.ui.geometry.Size(w * 0.32f, h * 0.035f)
        )
    }
}

@Composable
private fun EmptyBookshelfState(onImportPhotosClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoStories,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.empty_bookshelf_title),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.empty_bookshelf_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(18.dp))
            Button(onClick = onImportPhotosClick) {
                Text(stringResource(R.string.action_import_photos))
            }
        }
    }
}
