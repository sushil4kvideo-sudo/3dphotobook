package com.example.ui.organizer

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.example.data.model.CoverStyle
import com.example.data.model.PhotoEntity
import com.example.ui.viewmodel.PendingImportItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoOrganizerSheet(
    items: List<PendingImportItem>,
    onUpdateItem: (index: Int, year: Int, location: String, caption: String) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val quickPlaces = listOf("Paris", "Jaipur", "Mumbai", "Amalfi Coast", "Home", "Travel")
    val hasMissing = items.any { it.metadata.needsManualMetadata }

    ModalBottomSheet(
        onDismissRequest = onCancel,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text(
                text = stringResource(R.string.organizer_title),
                style = MaterialTheme.typography.headlineMedium
            )
            if (hasMissing) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.organizer_missing_meta_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(380.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(items) { index, item ->
                    var yearStr by remember(index, item.selectedYear) {
                        mutableStateOf(item.selectedYear.toString())
                    }
                    var locationStr by remember(index, item.selectedLocation) {
                        mutableStateOf(item.selectedLocation)
                    }
                    var captionStr by remember(index, item.caption) {
                        mutableStateOf(item.caption)
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    painter = rememberAsyncImagePainter(item.metadata.sourceUri),
                                    contentDescription = item.metadata.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.metadata.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val gpsBadge = if (item.metadata.latitude != null) {
                                        "EXIF GPS & Date found"
                                    } else if (item.metadata.hasExplicitDate) {
                                        "Date found • Choose location"
                                    } else {
                                        "Assign year & location manually"
                                    }
                                    Text(
                                        text = gpsBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = yearStr,
                                    onValueChange = { raw ->
                                        yearStr = raw.filter { it.isDigit() }.take(4)
                                        val parsed = yearStr.toIntOrNull()
                                        if (parsed != null && parsed in 1970..2099) {
                                            onUpdateItem(index, parsed, locationStr, captionStr)
                                        }
                                    },
                                    label = { Text("Year") },
                                    singleLine = true,
                                    modifier = Modifier.width(100.dp)
                                )
                                OutlinedTextField(
                                    value = locationStr,
                                    onValueChange = { loc ->
                                        locationStr = loc
                                        onUpdateItem(
                                            index,
                                            yearStr.toIntOrNull() ?: item.selectedYear,
                                            loc,
                                            captionStr
                                        )
                                    },
                                    label = { Text("Location (e.g. Paris)") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(quickPlaces) { place ->
                                    FilterChip(
                                        selected = locationStr.equals(place, ignoreCase = true),
                                        onClick = {
                                            locationStr = place
                                            onUpdateItem(
                                                index,
                                                yearStr.toIntOrNull() ?: item.selectedYear,
                                                place,
                                                captionStr
                                            )
                                        },
                                        label = { Text(place) }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = captionStr,
                                onValueChange = { cap ->
                                    captionStr = cap
                                    onUpdateItem(
                                        index,
                                        yearStr.toIntOrNull() ?: item.selectedYear,
                                        locationStr,
                                        cap
                                    )
                                },
                                label = { Text("Memory caption (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = onConfirm,
                    modifier = Modifier
                        .weight(1.4f)
                        .testTag("confirm_organize_button")
                ) {
                    Text("Create 3D Books")
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateBookSheet(
    availablePhotos: List<PhotoEntity>,
    onCreateBook: (title: String, subtitle: String, coverStyle: CoverStyle, selectedPhotoIds: List<Long>) -> Unit,
    onPickFromGallery: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    var title by remember { mutableStateOf("") }
    var subtitle by remember { mutableStateOf("2025 • Travel Memories") }
    var style by remember { mutableStateOf(CoverStyle.SAGE_LINEN) }
    val selectedIds = remember { mutableStateListOf<Long>() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Craft Custom 3D Album",
                style = MaterialTheme.typography.headlineMedium
            )

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Album Title (e.g. FAMILY ADVENTURES)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("new_book_title_input")
            )

            OutlinedTextField(
                value = subtitle,
                onValueChange = { subtitle = it },
                label = { Text("Subtitle") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Select Cover Linen", style = MaterialTheme.typography.titleMedium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(CoverStyle.entries) { candidate ->
                    val chosen = candidate == style
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(candidate.coverHex))
                            .border(
                                width = if (chosen) 3.dp else 1.dp,
                                color = if (chosen) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.2f),
                                shape = CircleShape
                            )
                            .clickable { style = candidate },
                        contentAlignment = Alignment.Center
                    ) {
                        if (chosen) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color(candidate.titleHex))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Select Photos (${selectedIds.size})", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = onPickFromGallery) {
                    Text("Pick from Gallery")
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                items(availablePhotos, key = { it.id }) { photo ->
                    val isSelected = selectedIds.contains(photo.id)
                    val model: Any = remember(photo.storagePath) {
                        if (photo.storagePath.startsWith("drawable://")) {
                            val resName = photo.storagePath.removePrefix("drawable://")
                            context.resources.getIdentifier(resName, "drawable", context.packageName)
                        } else {
                            photo.storagePath
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                width = if (isSelected) 3.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.secondary else Color.Transparent,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                if (isSelected) selectedIds.remove(photo.id) else selectedIds.add(photo.id)
                            }
                    ) {
                        Image(
                            painter = rememberAsyncImagePainter(model),
                            contentDescription = photo.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val chosenIds = if (selectedIds.isEmpty()) {
                        availablePhotos.take(4).map { it.id }
                    } else {
                        selectedIds.toList()
                    }
                    onCreateBook(title.ifBlank { "My Memories" }, subtitle, style, chosenIds)
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("confirm_create_book_button")
            ) {
                Text("Bind 3D Book", fontWeight = FontWeight.SemiBold)
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
