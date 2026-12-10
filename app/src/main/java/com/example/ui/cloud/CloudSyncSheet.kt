package com.example.ui.cloud

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.auth.findActivity
import com.example.auth.onGoogleSignInClicked
import com.example.auth.signOut
import com.example.cloud.CloudAlbumsUiState
import com.example.cloud.CloudSyncRepository
import com.example.cloud.CloudSyncViewModel
import com.example.cloud.GooglePhotosUiState
import com.example.cloud.GooglePhotosViewModel
import com.example.data.local.MemoryBookDatabase
import com.example.data.model.BookWithPages
import com.example.render.PageBitmapRenderer
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudSyncSheet(
    currentUser: FirebaseUser?,
    localBooks: List<BookWithPages>,
    onDismiss: () -> Unit,
    onStatusMessage: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val accountKey = currentUser?.uid ?: "guest"

    val googlePhotosViewModel: GooglePhotosViewModel = viewModel(
        key = "gphotos_$accountKey",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val dao = MemoryBookDatabase.getInstance(app).memoryBookDao()
                GooglePhotosViewModel(
                    appContext = app,
                    localDao = dao,
                    accountKey = accountKey,
                    accountEmail = currentUser?.email
                )
            }
        }
    )

    val gPhotosState by googlePhotosViewModel.uiState.collectAsStateWithLifecycle()

    val launchExternalPicker: (String) -> Unit = remember(context) {
        { uriString ->
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriString)).apply {
                putExtras(
                    Bundle().apply {
                        putBinder("android.support.customtabs.extra.SESSION", null)
                    }
                )
                putExtra("android.support.customtabs.extra.TITLE_VISIBILITY", 1)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            runCatching { context.startActivity(intent) }
                .onFailure {
                    onStatusMessage("No browser found to open Google Photos Picker.")
                }
        }
    }

    val hostContext = remember(context) { context.findActivity() ?: context }

    val resolutionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        googlePhotosViewModel.handleAuthorizationIntentResult(
            hostContext = hostContext,
            resultCode = activityResult.resultCode,
            intentData = activityResult.data,
            onLaunchPicker = launchExternalPicker
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, googlePhotosViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                googlePhotosViewModel.pollSessionOnceNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(gPhotosState.statusMessage) {
        gPhotosState.statusMessage?.let { msg ->
            onStatusMessage(msg)
            googlePhotosViewModel.clearMessages()
        }
    }

    val onLinkOrImportGooglePhotos: () -> Unit = {
        googlePhotosViewModel.startLinkOrImport(
            hostContext = hostContext,
            onNeedResolution = { sender ->
                resolutionLauncher.launch(IntentSenderRequest.Builder(sender).build())
            },
            onLaunchPicker = launchExternalPicker
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (currentUser == null) {
                SignedOutCloudContent(
                    gPhotosState = gPhotosState,
                    onSignedIn = {
                        onStatusMessage("Signed in with Google. Cloud Sync is ready.")
                    },
                    onLinkGooglePhotos = onLinkOrImportGooglePhotos,
                    onCheckSelection = googlePhotosViewModel::pollSessionOnceNow,
                    onReopenPicker = { gPhotosState.activePickerUri?.let(launchExternalPicker) },
                    onCancelPicker = googlePhotosViewModel::cancelActivePicker,
                    onUnlinkGooglePhotos = googlePhotosViewModel::unlinkGooglePhotos
                )
            } else {
                val uid = currentUser.uid
                key(uid) {
                    SignedInCloudContent(
                        user = currentUser,
                        localBooks = localBooks,
                        gPhotosState = gPhotosState,
                        onLinkGooglePhotos = onLinkOrImportGooglePhotos,
                        onCheckSelection = googlePhotosViewModel::pollSessionOnceNow,
                        onReopenPicker = { gPhotosState.activePickerUri?.let(launchExternalPicker) },
                        onCancelPicker = googlePhotosViewModel::cancelActivePicker,
                        onUnlinkGooglePhotos = googlePhotosViewModel::unlinkGooglePhotos,
                        onStatusMessage = onStatusMessage
                    )
                }
            }
        }
    }
}

@Composable
private fun GooglePhotosLinkCard(
    accountEmail: String?,
    state: GooglePhotosUiState,
    onLinkOrImport: () -> Unit,
    onCheckSelection: () -> Unit,
    onReopenPicker: () -> Unit,
    onCancelPicker: () -> Unit,
    onUnlink: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.48f),
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("google_photos_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Collections,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.cloud_google_photos_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        val sub = when {
                            state.linkStatus.isLinked && state.linkStatus.importedPhotosCount > 0 ->
                                "${state.linkStatus.importedPhotosCount} backed-up photo(s) imported"
                            state.linkStatus.isLinked ->
                                accountEmail ?: state.linkStatus.linkedEmail ?: "Linked to Google Photos"
                            else ->
                                "Backup photos -> 3D Books"
                        }
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (state.linkStatus.isLinked) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Linked",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Linked",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Text(
                text = stringResource(R.string.cloud_google_photos_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            state.errorMessage?.let { err ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            when {
                state.isImporting -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val progress = if (state.totalToDownload > 0) {
                            state.downloadedCount.toFloat() / state.totalToDownload.toFloat()
                        } else 0f
                        if (state.totalToDownload > 0) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Text(
                            text = if (state.totalToDownload > 0) {
                                "Downloading ${state.downloadedCount} / ${state.totalToDownload} photos & creating 3D books..."
                            } else {
                                "Preparing selected Google Photos..."
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                state.isWaitingForPicker -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = "Select backed-up photos in Google Photos, tap Done, then return here.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onCheckSelection,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("check_google_photos_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Check Selection", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onReopenPicker,
                                modifier = Modifier.height(44.dp)
                            ) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = "Reopen picker", modifier = Modifier.size(16.dp))
                            }
                            TextButton(
                                onClick = onCancelPicker,
                                modifier = Modifier.height(44.dp)
                            ) {
                                Text("Cancel")
                            }
                        }
                    }
                }

                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onLinkOrImport,
                            enabled = !state.isAuthorizing,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("link_google_photos_button")
                        ) {
                            if (state.isAuthorizing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Connecting...")
                            } else {
                                Icon(
                                    imageVector = if (state.linkStatus.isLinked) Icons.Rounded.AutoStories else Icons.Rounded.Link,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        if (state.linkStatus.isLinked) R.string.cloud_import_google_photos
                                        else R.string.cloud_link_google_photos
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (state.linkStatus.isLinked) {
                            IconButton(
                                onClick = onUnlink,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("unlink_google_photos_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LinkOff,
                                    contentDescription = stringResource(R.string.cloud_unlink_google_photos),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SignedOutCloudContent(
    gPhotosState: GooglePhotosUiState,
    onSignedIn: () -> Unit,
    onLinkGooglePhotos: () -> Unit,
    onCheckSelection: () -> Unit,
    onReopenPicker: () -> Unit,
    onCancelPicker: () -> Unit,
    onUnlinkGooglePhotos: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var isSigningIn by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary
            )
            Text(
                text = "Cloud Backup & Google Photos",
                style = MaterialTheme.typography.headlineMedium
            )
        }

        Text(
            text = "Sign in with your Google account to sync & restore 3D photo books from Cloud, or link Google Photos to craft books from your backed-up library.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        authError?.let { msg ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer
            ) {
                Text(
                    text = msg,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Button(
            onClick = {
                authError = null
                isSigningIn = true
                onGoogleSignInClicked(
                    context = context,
                    credentialManager = credentialManager,
                    onAuthSuccess = {
                        isSigningIn = false
                        onSignedIn()
                    },
                    onAuthError = { err ->
                        isSigningIn = false
                        authError = err
                    },
                    scope = scope,
                    onAuthCancelled = {
                        isSigningIn = false
                    }
                )
            },
            enabled = !isSigningIn,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("google_sign_in_button")
        ) {
            if (isSigningIn) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text("Sign in with Google")
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

        GooglePhotosLinkCard(
            accountEmail = null,
            state = gPhotosState,
            onLinkOrImport = onLinkGooglePhotos,
            onCheckSelection = onCheckSelection,
            onReopenPicker = onReopenPicker,
            onCancelPicker = onCancelPicker,
            onUnlink = onUnlinkGooglePhotos
        )
    }
}

@Composable
private fun SignedInCloudContent(
    user: FirebaseUser,
    localBooks: List<BookWithPages>,
    gPhotosState: GooglePhotosUiState,
    onLinkGooglePhotos: () -> Unit,
    onCheckSelection: () -> Unit,
    onReopenPicker: () -> Unit,
    onCancelPicker: () -> Unit,
    onUnlinkGooglePhotos: () -> Unit,
    onStatusMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val pageRenderer = remember(context) { PageBitmapRenderer(context.applicationContext) }

    val cloudViewModel: CloudSyncViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val dao = MemoryBookDatabase.getInstance(app).memoryBookDao()
                CloudSyncViewModel(
                    syncRepository = CloudSyncRepository(db),
                    localDao = dao,
                    currentUserId = user.uid
                )
            }
        }
    )

    val cloudState by cloudViewModel.cloudAlbumsState.collectAsStateWithLifecycle()
    val isSyncing by cloudViewModel.isSyncing.collectAsStateWithLifecycle()
    val syncMessage by cloudViewModel.syncMessage.collectAsStateWithLifecycle()

    LaunchedEffect(syncMessage) {
        syncMessage?.let {
            onStatusMessage(it)
            cloudViewModel.clearSyncMessage()
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = user.displayName?.takeIf { it.isNotBlank() } ?: "Google Account Connected",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                user.email?.let { mail ->
                    Text(
                        text = mail,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            TextButton(
                onClick = {
                    signOut(credentialManager, scope) {
                        onStatusMessage("Signed out of Cloud Sync.")
                    }
                },
                modifier = Modifier.testTag("google_sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Sign Out")
            }
        }

        GooglePhotosLinkCard(
            accountEmail = user.email,
            state = gPhotosState,
            onLinkOrImport = onLinkGooglePhotos,
            onCheckSelection = onCheckSelection,
            onReopenPicker = onReopenPicker,
            onCancelPicker = onCancelPicker,
            onUnlink = onUnlinkGooglePhotos
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = { cloudViewModel.backupAllBooks(localBooks, pageRenderer) },
                enabled = !isSyncing,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("backup_cloud_button")
            ) {
                Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isSyncing) "Syncing..." else "Backup (${localBooks.size})")
            }

            OutlinedButton(
                onClick = { cloudViewModel.restoreFromCloud(context.filesDir) },
                enabled = !isSyncing,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("restore_cloud_button")
            ) {
                Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Restore")
            }
        }

        when (val state = cloudState) {
            is CloudAlbumsUiState.Loading -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }

            is CloudAlbumsUiState.Error -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = state.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            is CloudAlbumsUiState.Success -> {
                val localKeys = remember(localBooks) {
                    localBooks.map { "${it.book.category.name}|${it.book.title.lowercase()}" }.toSet()
                }
                val missingCount = remember(state.albums, localKeys) {
                    state.albums.count { "${it.category}|${it.title.lowercase()}" !in localKeys }
                }

                if (missingCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "$missingCount backed-up album(s) ready to restore as 3D books",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { cloudViewModel.restoreFromCloud(context.filesDir) },
                                enabled = !isSyncing
                            ) {
                                Text("Restore Now")
                            }
                        }
                    }
                }

                Text(
                    text = "Backed-Up Cloud Albums (${state.albums.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (state.albums.isEmpty()) {
                    Text(
                        text = "No cloud backups yet. Tap Backup to save your local 3D photo albums to Firestore.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.albums, key = { it.id }) { album ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = album.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${album.pageCount} pages • ${album.photoCount} photos • ${album.subtitle}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { cloudViewModel.deleteCloudAlbum(album.id) },
                                        enabled = !isSyncing
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete cloud backup",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
