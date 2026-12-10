package com.example

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.auth.safeCurrentUserFlow
import com.example.auth.safeFirebaseAuth
import com.example.ui.bookshelf.BookshelfScreen
import com.example.ui.cloud.CloudSyncSheet
import com.example.ui.library.AppBottomNavigation
import com.example.ui.library.GalleryScreen
import com.example.ui.library.LocationsScreen
import com.example.ui.library.SettingsScreen
import com.example.ui.organizer.CreateBookSheet
import com.example.ui.organizer.PhotoOrganizerSheet
import com.example.ui.reader.BookReaderScreen
import com.example.ui.theme.MemoryBookTheme
import com.example.ui.viewmodel.MemoryBookViewModel

private const val ROUTE_BOOKSHELF = "bookshelf"
private const val ROUTE_READER = "reader/{bookId}"
private const val ROUTE_GALLERY = "gallery"
private const val ROUTE_LOCATIONS = "locations"
private const val ROUTE_SETTINGS = "settings"

private fun requiredPhotoPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun hasPhotoLibraryPermission(context: Context): Boolean = when {
    Build.VERSION.SDK_INT >= 34 ->
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
    Build.VERSION.SDK_INT >= 33 ->
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
    else ->
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MemoryBookTheme { MemoryBookApp() }
        }
    }
}

@Composable
fun MemoryBookApp(viewModel: MemoryBookViewModel = viewModel()) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route ?: ROUTE_BOOKSHELF
    val bookshelfState by viewModel.bookshelfState.collectAsStateWithLifecycle()
    val allPhotos by viewModel.allPhotos.collectAsStateWithLifecycle()
    val initialUser = remember(context) { safeFirebaseAuth(context)?.currentUser }
    val currentUser by remember(context) { safeCurrentUserFlow(context) }
        .collectAsStateWithLifecycle(initialValue = initialUser)

    var pendingTargetBookIdForPicker by remember { mutableStateOf<Long?>(null) }
    var galleryTargetBookId by remember { mutableStateOf<Long?>(null) }
    var showCreateBookSheet by remember { mutableStateOf(false) }
    var showCloudSyncSheet by remember { mutableStateOf(false) }

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 30),
        onResult = { uris ->
            if (uris.isNotEmpty()) viewModel.inspectPickedUris(uris, targetBookId = pendingTargetBookIdForPicker)
            pendingTargetBookIdForPicker = null
        }
    )
    val launchGalleryPicker: (Long?) -> Unit = { targetBookId ->
        pendingTargetBookIdForPicker = targetBookId
        multiPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    val photoPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissionResults ->
        if (permissionResults.values.any { it } || hasPhotoLibraryPermission(context)) {
            viewModel.scanAccessibleMediaStore(silentIfUpToDate = false)
        } else {
            viewModel.postStatusMessage("Photo access was not granted. You can still choose photos with Import Photos.")
        }
    }
    val ensurePhotoAccessAndScan: () -> Unit = {
        if (hasPhotoLibraryPermission(context)) viewModel.scanAccessibleMediaStore(silentIfUpToDate = false)
        else photoPermissionLauncher.launch(requiredPhotoPermissions())
    }
    LaunchedEffect(Unit) { ensurePhotoAccessAndScan() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && hasPhotoLibraryPermission(context)) {
                viewModel.scanAccessibleMediaStore(silentIfUpToDate = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val rootSnackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(bookshelfState.statusMessage) {
        bookshelfState.statusMessage?.let { msg ->
            rootSnackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (currentRoute in setOf(ROUTE_BOOKSHELF, ROUTE_GALLERY, ROUTE_LOCATIONS, ROUTE_SETTINGS)) {
                AppBottomNavigation(
                    selectedRoute = currentRoute,
                    onNavigate = { route ->
                        if (route != currentRoute) {
                            navController.navigate(route) {
                                popUpTo(ROUTE_BOOKSHELF) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    onCreateBook = { showCreateBookSheet = true }
                )
            }
        }
    ) { scaffoldPadding ->
      Box(modifier = Modifier.fillMaxSize().padding(scaffoldPadding)) {
        NavHost(navController = navController, startDestination = ROUTE_BOOKSHELF) {
            composable(ROUTE_BOOKSHELF) {
                BookshelfScreen(
                    uiState = bookshelfState,
                    isCloudSignedIn = currentUser != null,
                    onSelectFilter = viewModel::selectFilter,
                    onOpenBook = { bookId -> navController.navigate("reader/$bookId") },
                    onImportPhotosClick = { launchGalleryPicker(null) },
                    onScanMediaStoreClick = ensurePhotoAccessAndScan,
                    onSetBookPagePhotoCount = viewModel::updateBookPagePhotoCount,
                    onCreateNewBookClick = { showCreateBookSheet = true },
                    onCloudSyncClick = { showCloudSyncSheet = true },
                    onDismissStatus = viewModel::clearStatusMessage
                )
            }
            composable(ROUTE_GALLERY) {
                GalleryScreen(
                    photos = allPhotos,
                    targetBookTitle = galleryTargetBookId?.let { id ->
                        bookshelfState.books.firstOrNull { it.book.id == id }?.book?.title
                    },
                    onImportPhotosClick = { launchGalleryPicker(galleryTargetBookId) },
                    onAddSelected = { photoIds ->
                        val targetId = galleryTargetBookId
                        if (targetId != null) {
                            viewModel.addExistingPhotosToBook(targetId, photoIds)
                            galleryTargetBookId = null
                            navController.popBackStack()
                        } else {
                            showCreateBookSheet = true
                        }
                    }
                )
            }
            composable(ROUTE_LOCATIONS) {
                LocationsScreen(
                    books = bookshelfState.books,
                    photos = allPhotos,
                    onOpenBook = { bookId -> navController.navigate("reader/" + bookId) }
                )
            }
            composable(ROUTE_SETTINGS) {
                SettingsScreen(onCloudBackupClick = { showCloudSyncSheet = true })
            }
            composable(
                route = ROUTE_READER,
                arguments = listOf(navArgument("bookId") { type = NavType.LongType })
            ) { backStackEntry ->
                val bookId = backStackEntry.arguments?.getLong("bookId") ?: return@composable
                val bookWithPages by remember(bookId) { viewModel.observeBook(bookId) }
                    .collectAsStateWithLifecycle()
                BookReaderScreen(
                    bookWithPages = bookWithPages,
                    isCloudSignedIn = currentUser != null,
                    onSpreadChanged = { viewModel.saveLastSpread(bookId, it) },
                    onAddPhotosToBook = {
                        galleryTargetBookId = bookId
                        navController.navigate(ROUTE_GALLERY)
                    },
                    onOpenCloudSync = { showCloudSyncSheet = true },
                    onUpdateCover = { title, subtitle, style, coverPath, showArt ->
                        viewModel.updateBookCustomization(bookId, title, subtitle, style, coverPath, showArt)
                    },
                    onUpdatePageLayout = viewModel::updatePageLayout,
                    onReorderPhotos = { orderedIds -> viewModel.reorderBookPhotos(bookId, orderedIds) },
                    onDeleteBook = { bookWithPages?.book?.let(viewModel::deleteBook) },
                    onCloseFinished = {
                        if (navController.previousBackStackEntry != null) navController.popBackStack()
                        else navController.navigate(ROUTE_BOOKSHELF) {
                            popUpTo(navController.graph.id) { inclusive = true }
                        }
                    }
                )
            }
        }

        SnackbarHost(
            hostState = rootSnackbarHostState,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding()
                .padding(top = 64.dp, start = 16.dp, end = 16.dp)
        )
      }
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
