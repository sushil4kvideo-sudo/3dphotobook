package com.example.ui.library

import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.rememberAsyncImagePainter
import com.example.data.model.BookWithPages
import com.example.data.model.PhotoEntity
import com.example.ui.theme.GalleryCream
import com.example.ui.theme.GalleryPaper
import com.example.ui.theme.GallerySand
import com.example.ui.theme.WarmOchre
import com.example.ui.theme.WarmWalnut

@Composable
fun GalleryScreen(
    photos: List<PhotoEntity>,
    targetBookTitle: String?,
    onImportPhotosClick: () -> Unit,
    onAddSelected: (List<Long>) -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val selectedIds = remember { mutableStateListOf<Long>() }
    val favoriteIds = remember { mutableStateListOf<Long>() }
    val visiblePhotos = when (selectedTab) {
        1 -> photos.filter { favoriteIds.contains(it.id) }
        2 -> photos.sortedByDescending { it.takenTimestamp }
        else -> photos
    }

    Column(
        modifier = Modifier.fillMaxSize().background(GalleryCream).navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 18.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Select Photos", style = MaterialTheme.typography.headlineMedium, color = WarmWalnut)
                Text(
                    targetBookTitle?.let { "Add memories to " + it } ?: "Your memories, beautifully",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF806F63)
                )
            }
            IconButton(onClick = onImportPhotosClick) {
                Icon(Icons.Rounded.Add, contentDescription = "Import photos", tint = WarmWalnut)
            }
        }

        TabRow(selectedTabIndex = selectedTab, containerColor = GalleryCream, contentColor = WarmWalnut) {
            listOf("All", "Favorites", "Recent").forEachIndexed { index, label ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(label, fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Medium) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(visiblePhotos.size.toString() + " photos", style = MaterialTheme.typography.labelMedium, color = Color(0xFF806F63))
            Text(selectedIds.size.toString() + " selected", style = MaterialTheme.typography.labelMedium, color = WarmWalnut)
        }

        if (visiblePhotos.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = WarmOchre, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(if (photos.isEmpty()) "Your gallery is waiting" else "No photos in this tab", style = MaterialTheme.typography.titleMedium)
                    Text("Import photos to make your first memory book.", color = Color(0xFF806F63), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = onImportPhotosClick, colors = ButtonDefaults.buttonColors(containerColor = WarmOchre)) {
                        Text("Import Photos", color = WarmWalnut)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(visiblePhotos.chunked(3)) { rowPhotos ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        rowPhotos.forEach { photo ->
                            GalleryPhotoTile(
                                photo = photo,
                                selected = selectedIds.contains(photo.id),
                                favorite = favoriteIds.contains(photo.id),
                                onClick = {
                                    if (selectedIds.contains(photo.id)) selectedIds.remove(photo.id)
                                    else selectedIds.add(photo.id)
                                },
                                onLongClick = {
                                    if (favoriteIds.contains(photo.id)) favoriteIds.remove(photo.id)
                                    else favoriteIds.add(photo.id)
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(3 - rowPhotos.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        if (selectedIds.isNotEmpty()) {
            Surface(color = WarmWalnut, shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp), shadowElevation = 12.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(selectedIds.size.toString() + " selected", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Button(
                        onClick = { onAddSelected(selectedIds.toList()); selectedIds.clear() },
                        colors = ButtonDefaults.buttonColors(containerColor = WarmOchre),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Text(if (targetBookTitle == null) "Create Book" else "Add", color = WarmWalnut)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GalleryPhotoTile(
    photo: PhotoEntity,
    selected: Boolean,
    favorite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.height(122.dp).clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Image(painter = photoPainter(photo), contentDescription = photo.displayName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xAA211710))))
                .padding(horizontal = 7.dp, vertical = 6.dp)
        ) {
            Text(photo.locationName.ifBlank { photo.displayName }, color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (favorite) {
            Icon(Icons.Rounded.Favorite, contentDescription = "Favorite", tint = Color(0xFFE65C6F), modifier = Modifier.align(Alignment.TopStart).padding(7.dp).size(17.dp))
        }
        if (selected) {
            Box(
                modifier = Modifier.align(Alignment.TopEnd).padding(7.dp).size(23.dp).clip(CircleShape).background(WarmOchre),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
fun LocationsScreen(books: List<BookWithPages>, photos: List<PhotoEntity>, onOpenBook: (Long) -> Unit) {
    val locationGroups = photos.groupBy { it.locationName.ifBlank { "My Travels" } }.entries.sortedByDescending { it.value.size }
    val yearGroups = photos.groupBy { it.year }.entries.sortedByDescending { it.key }

    Column(modifier = Modifier.fillMaxSize().background(GalleryCream)) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp)) {
            Text("My Books", style = MaterialTheme.typography.headlineMedium, color = WarmWalnut)
            Text("Memories by place and year", style = MaterialTheme.typography.bodyMedium, color = Color(0xFF806F63))
        }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SectionHeading("By Location", locationGroups.size.toString() + " places") }
            if (locationGroups.isEmpty()) {
                item { EmptyGroupMessage("Location books appear when photos are imported.") }
            } else {
                items(locationGroups.chunked(2)) { rowGroups ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        rowGroups.forEach { group ->
                            val photo = group.value.firstOrNull()
                            val matchingBook = books.firstOrNull {
                                it.book.locationTag.equals(group.key, ignoreCase = true) ||
                                    it.pages.any { page -> page.locationLabel.equals(group.key, ignoreCase = true) }
                            }
                            MemoryGroupCard(
                                title = group.key,
                                count = group.value.size,
                                photo = photo,
                                modifier = Modifier.weight(1f),
                                onClick = { matchingBook?.let { onOpenBook(it.book.id) } }
                            )
                        }
                        repeat(2 - rowGroups.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                SectionHeading("By Year", yearGroups.size.toString() + " years")
            }
            if (yearGroups.isEmpty()) {
                item { EmptyGroupMessage("Year books appear when photos are imported.") }
            } else {
                items(yearGroups.chunked(3)) { rowGroups ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        rowGroups.forEach { group ->
                            val photo = group.value.firstOrNull()
                            val matchingBook = books.firstOrNull {
                                it.book.yearTag == group.key || it.book.title.contains(group.key.toString())
                            }
                            YearMemoryCard(
                                year = group.key,
                                count = group.value.size,
                                photo = photo,
                                onClick = { matchingBook?.let { onOpenBook(it.book.id) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(3 - rowGroups.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeading(title: String, detail: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = WarmWalnut)
        Text(detail, style = MaterialTheme.typography.labelSmall, color = Color(0xFF8B7667))
    }
}

@Composable
private fun MemoryGroupCard(title: String, count: Int, photo: PhotoEntity?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(modifier = modifier.padding(bottom = 8.dp).clickable(onClick = onClick), shape = RoundedCornerShape(14.dp), color = GalleryPaper, shadowElevation = 3.dp) {
        Column {
            if (photo != null) {
                Image(photoPainter(photo), contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(112.dp))
            } else {
                Box(Modifier.fillMaxWidth().height(112.dp).background(GallerySand), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = WarmOchre, modifier = Modifier.size(30.dp))
                }
            }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(count.toString() + " Photos", style = MaterialTheme.typography.labelSmall, color = Color(0xFF806F63))
            }
        }
    }
}

@Composable
private fun YearMemoryCard(year: Int, count: Int, photo: PhotoEntity?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.padding(bottom = 8.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = when ((year % 3)) { 0 -> Color(0xFFE7B7C2); 1 -> Color(0xFFA8CBEA); else -> Color(0xFFD9D0A6) },
        shadowElevation = 2.dp
    ) {
        Box {
            if (photo != null) Image(photoPainter(photo), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(104.dp))
            Column(modifier = Modifier.fillMaxWidth().background(Color(0xDDF8EEE6)).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(year.toString(), style = MaterialTheme.typography.titleLarge, color = WarmWalnut)
                Text(count.toString() + " Photos", style = MaterialTheme.typography.labelSmall, color = Color(0xFF806F63))
            }
        }
    }
}

@Composable
private fun EmptyGroupMessage(message: String) {
    Surface(shape = RoundedCornerShape(12.dp), color = GalleryPaper, modifier = Modifier.fillMaxWidth()) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = Color(0xFF806F63), modifier = Modifier.padding(16.dp))
    }
}

@Composable
fun SettingsScreen(onCloudBackupClick: () -> Unit) {
    var theme by rememberSaveable { mutableStateOf("Light") }
    var animation by rememberSaveable { mutableStateOf("Smooth") }
    var coverStyle by rememberSaveable { mutableStateOf("Classic") }
    var autoOrganize by rememberSaveable { mutableStateOf(true) }
    var dialogTitle by rememberSaveable { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(GalleryCream)) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, color = WarmWalnut, modifier = Modifier.padding(start = 22.dp, top = 20.dp, bottom = 16.dp))
        Surface(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp), shape = RoundedCornerShape(18.dp), color = GalleryPaper, shadowElevation = 3.dp) {
            Column {
                SettingRow({ Icon(Icons.Rounded.WbSunny, contentDescription = null, tint = WarmOchre) }, "App Theme", theme) { dialogTitle = "App Theme" }
                Divider(color = GallerySand)
                SettingRow({ Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color(0xFF21A98E)) }, "Page Animation", animation) { dialogTitle = "Page Animation" }
                Divider(color = GallerySand)
                SettingRow({ Icon(Icons.Rounded.Palette, contentDescription = null, tint = WarmOchre) }, "Cover Style", coverStyle) { dialogTitle = "Cover Style" }
                Divider(color = GallerySand)
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = Color(0xFFC38A35), modifier = Modifier.size(23.dp))
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text("Auto Organize", style = MaterialTheme.typography.titleSmall)
                        Text("By Year & Location", style = MaterialTheme.typography.bodySmall, color = Color(0xFF806F63))
                    }
                    Switch(checked = autoOrganize, onCheckedChange = { autoOrganize = it })
                }
                Divider(color = GallerySand)
                SettingRow({ Icon(Icons.Rounded.CloudUpload, contentDescription = null, tint = Color(0xFF1689D7)) }, "Backup Books", "Export to Storage / Cloud", onCloudBackupClick)
                Divider(color = GallerySand)
                SettingRow({ Icon(Icons.Rounded.Info, contentDescription = null, tint = Color(0xFF1689D7)) }, "About App", "Version 1.0.0") { dialogTitle = "About App" }
            }
        }
        Spacer(Modifier.height(22.dp))
        Text("Keep Your Memories Alive ♥", style = MaterialTheme.typography.headlineMedium.copy(fontSize = 22.sp), color = Color(0xFFB84E68), modifier = Modifier.fillMaxWidth().padding(horizontal = 30.dp, vertical = 22.dp))
    }

    dialogTitle?.let { title ->
        val options = when (title) {
            "App Theme" -> listOf("Light", "Dark", "System")
            "Page Animation" -> listOf("Smooth", "Realistic", "Quick")
            "Cover Style" -> listOf("Classic", "Modern", "Minimal")
            else -> emptyList()
        }
        if (options.isEmpty()) {
            AlertDialog(onDismissRequest = { dialogTitle = null }, title = { Text("3D Memory Book") }, text = { Text("A beautiful place for your photos, travels and family moments.") }, confirmButton = { TextButton(onClick = { dialogTitle = null }) { Text("OK") } })
        } else {
            AlertDialog(
                onDismissRequest = { dialogTitle = null },
                title = { Text(title) },
                text = {
                    Column {
                        options.forEach { option ->
                            TextButton(onClick = {
                                when (title) {
                                    "App Theme" -> theme = option
                                    "Page Animation" -> animation = option
                                    "Cover Style" -> coverStyle = option
                                }
                                dialogTitle = null
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text(option, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { dialogTitle = null }) { Text("Close") } }
            )
        }
    }
}

@Composable
private fun SettingRow(icon: @Composable () -> Unit, title: String, subtitle: String, onClick: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { icon() }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = WarmWalnut)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color(0xFF806F63))
        }
        Text("›", color = Color(0xFF9A8779), fontSize = 22.sp)
    }
}

@Composable
private fun photoPainter(photo: PhotoEntity) = run {
    val context = LocalContext.current
    val model: Any = remember(photo.storagePath) {
        if (photo.storagePath.startsWith("drawable://")) {
            val name = photo.storagePath.removePrefix("drawable://")
            context.resources.getIdentifier(name, "drawable", context.packageName)
        } else photo.storagePath
    }
    rememberAsyncImagePainter(model)
}

@Composable
fun AppBottomNavigation(selectedRoute: String, onNavigate: (String) -> Unit, onCreateBook: () -> Unit) {
    Surface(color = Color(0xF52B1D16), shadowElevation = 10.dp, shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)) {
        Row(modifier = Modifier.fillMaxWidth().navigationBarsPadding().height(68.dp), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
            BottomNavItem("Home", "bookshelf", Icons.Rounded.Home, selectedRoute, onNavigate)
            BottomNavItem("Gallery", "gallery", Icons.Rounded.PhotoLibrary, selectedRoute, onNavigate)
            Box(modifier = Modifier.size(52.dp).clip(CircleShape).background(WarmOchre).clickable(onClick = onCreateBook), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Add, contentDescription = "Create book", tint = WarmWalnut, modifier = Modifier.size(30.dp))
            }
            BottomNavItem("Locations", "locations", Icons.Rounded.LocationOn, selectedRoute, onNavigate)
            BottomNavItem("Settings", "settings", Icons.Rounded.Settings, selectedRoute, onNavigate)
        }
    }
}

@Composable
private fun BottomNavItem(label: String, route: String, icon: ImageVector, selectedRoute: String, onNavigate: (String) -> Unit) {
    val selected = selectedRoute == route
    Column(modifier = Modifier.clickable { onNavigate(route) }.padding(horizontal = 4.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, contentDescription = label, tint = if (selected) WarmOchre else Color.White.copy(alpha = 0.84f), modifier = Modifier.size(21.dp))
        Text(label, color = if (selected) WarmOchre else Color.White.copy(alpha = 0.84f), fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}
