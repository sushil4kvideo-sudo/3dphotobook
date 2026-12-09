package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.auth.safeCurrentUserFlow
import com.example.auth.safeFirebaseAuth
import com.example.ui.bookshelf.BookshelfScreen
import com.example.ui.cloud.CloudSyncSheet
import com.example.ui.organizer.CreateBookSheet
import com.example.ui.organizer.PhotoOrganizerSheet
import com.example.ui.reader.BookReaderScreen
import com.example.ui.theme.MemoryBookTheme
import com.example.ui.viewmodel.MemoryBookViewModel

private const val ROUTE_BOOKSHELF = "bookshelf"
private const val ROUTE_READER = "reader/{bookId}"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MemoryBookTheme {
                MemoryBookApp()
            }
        }
    }
}

@Composable
fun MemoryBookApp(
    viewModel: MemoryBookViewModel = viewModel()
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val bookshelfState by viewModel.bookshelfState.collectAsStateWithLifecycle()
    val allPhotos by viewModel.allPhotos.collectAsStateWithLifecycle()
    val initialUser = remember(context) { safeFirebaseAuth(context)?.currentUser }
    val currentUser by remember(context) {
        safeCurrentUserFlow(context)
    }.collectAsStateWithLifecycle(initialValue = initialUser)

    var pendingTargetBookIdForPicker by remember { mutableStateOf<Long?>(null) }
    var showCreateBookSheet by remember { mutableStateOf(false) }
    var showCloudSyncSheet by remember { mutableStateOf(false) }
    var hasAutoOpenedInitialBook by rememberSaveable { mutableStateOf(false) }

    // Open straight into the realistic 3D book once starter pages are ready
    LaunchedEffect(bookshelfState.books) {
        if (!hasAutoOpenedInitialBook) {
            val readyBook = bookshelfState.books.firstOrNull {
                it.pages.isNotEmpty() && it.book.title.equals("PARIS", ignoreCase = true)
            } ?: bookshelfState.books.firstOrNull { it.pages.isNotEmpty() }
            if (readyBook != null && navController.currentDestination?.route == ROUTE_BOOKSHELF) {
                hasAutoOpenedInitialBook = true
                navController.navigate("reader/${readyBook.book.id}") {
                    launchSingleTop = true
                }
            }
        }
    }

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 30),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                viewModel.inspectPickedUris(uris, targetBookId = pendingTargetBookIdForPicker)
            }
            pendingTargetBookIdForPicker = null
        }
    )

    val launchGalleryPicker: (Long?) -> Unit = { targetBookId ->
        pendingTargetBookIdForPicker = targetBookId
        multiPhotoPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val rootSnackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(bookshelfState.statusMessage) {
        bookshelfState.statusMessage?.let { msg ->
            rootSnackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = ROUTE_BOOKSHELF
        ) {
            composable(ROUTE_BOOKSHELF) {
                BookshelfScreen(
                    uiState = bookshelfState,
                    isCloudSignedIn = currentUser != null,
                    onSelectFilter = viewModel::selectFilter,
                    onOpenBook = { bookId ->
                        navController.navigate("reader/$bookId")
                    },
                    onImportPhotosClick = { launchGalleryPicker(null) },
                    onScanMediaStoreClick = viewModel::scanAccessibleMediaStore,
                    onCreateNewBookClick = { showCreateBookSheet = true },
                    onCloudSyncClick = { showCloudSyncSheet = true },
                    onDismissStatus = viewModel::clearStatusMessage
                )
            }

            composable(
                route = ROUTE_READER,
                arguments = listOf(navArgument("bookId") { type = NavType.LongType })
            ) { backStackEntry ->
                val bookId = backStackEntry.arguments?.getLong("bookId") ?: return@composable
                val bookWithPages by remember(bookId) {
                    viewModel.observeBook(bookId)
                }.collectAsStateWithLifecycle()

                BookReaderScreen(
                    bookWithPages = bookWithPages,
                    isCloudSignedIn = currentUser != null,
                    onSpreadChanged = { spread -> viewModel.saveLastSpread(bookId, spread) },
                    onAddPhotosToBook = { launchGalleryPicker(bookId) },
                    onOpenCloudSync = { showCloudSyncSheet = true },
                    onUpdateCover = { title, subtitle, style, coverPath, showArt ->
                        viewModel.updateBookCustomization(
                            bookId = bookId,
                            title = title,
                            subtitle = subtitle,
                            coverStyle = style,
                            coverPhotoPath = coverPath,
                            showCoverArtwork = showArt
                        )
                    },
                    onUpdatePageLayout = viewModel::updatePageLayout,
                    onReorderPhotos = { orderedIds -> viewModel.reorderBookPhotos(bookId, orderedIds) },
                    onDeleteBook = {
                        bookWithPages?.book?.let { viewModel.deleteBook(it) }
                    },
                    onCloseFinished = {
                        if (navController.previousBackStackEntry != null) {
                            navController.popBackStack()
                        } else {
                            navController.navigate(ROUTE_BOOKSHELF) {
                                popUpTo(navController.graph.id) { inclusive = true }
                            }
                        }
                    }
                )
            }
        }

        SnackbarHost(
            hostState = rootSnackbarHostState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp, start = 16.dp, end = 16.dp)
        )
    }

    if (bookshelfState.pendingImportItems.isNotEmpty()) {
        PhotoOrganizerSheet(
            items = bookshelfState.pendingImportItems,
            onUpdateItem = viewModel::updatePendingItem,
            onConfirm = { viewModel.confirmImport() },
            onCancel = viewModel::cancelPendingImport
        )
    }

    if (showCreateBookSheet) {
        CreateBookSheet(
            availablePhotos = allPhotos,
            onCreateBook = viewModel::createCustomBook,
            onPickFromGallery = {
                showCreateBookSheet = false
                launchGalleryPicker(null)
            },
            onDismiss = { showCreateBookSheet = false }
        )
    }

    if (showCloudSyncSheet) {
        CloudSyncSheet(
            currentUser = currentUser,
            localBooks = bookshelfState.books,
            onDismiss = { showCloudSyncSheet = false },
            onStatusMessage = viewModel::postStatusMessage
        )
    }
}
