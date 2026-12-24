package com.tasgallery.app

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.tasgallery.app.data.PhotoEntity
import kotlinx.coroutines.launch
import java.io.File

private val Cream = Color(0xFFFBF8F1)
private val Blue = Color(0xFF1565C0)
private val Charcoal = Color(0xFF1F1F1F)
private val Grey = Color(0xFF6B6B6B)
private val SoldOut = Color(0xFFD32F2F)

/** WhatsApp ek baar mein kitni photos bhejne deta hai, yeh aap device par test karke confirm karein. */
private const val MAX_SHARE = 30

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Crash hone par error ko file mein likh do, agli baar app kholne par dikhega
        val crashFile = File(filesDir, "crash.txt")
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { crashFile.appendText(throwable.stackTraceToString() + "\n") }
            previousHandler?.uncaughtException(thread, throwable)
        }
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Blue,
                    background = Cream,
                    surface = Color.White,
                    onSurface = Charcoal,
                    onBackground = Charcoal
                )
            ) {
                App()
            }
        }
    }
}

@Composable
fun App(vm: GalleryViewModel = viewModel()) {
    var tab by remember { mutableStateOf(0) }
    val appContext = LocalContext.current
    val crashFile = remember { File(appContext.filesDir, "crash.txt") }
    var crashText by remember {
        mutableStateOf(if (crashFile.exists()) crashFile.readText().take(3000) else null)
    }
    crashText?.let { text ->
        AlertDialog(
            onDismissRequest = { crashText = null },
            title = { Text("Pichhla crash ka error") },
            text = {
                Text(
                    text,
                    fontSize = 11.sp,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    crashFile.delete()
                    crashText = null
                }) { Text("Theek hai") }
            }
        )
    }
    // Back dabane par seedha band nahi, pehle poochhega
    var exitAsk by remember { mutableStateOf(false) }
    BackHandler { exitAsk = true }
    if (exitAsk) {
        AlertDialog(
            onDismissRequest = { exitAsk = false },
            title = { Text("App band karein?") },
            text = { Text("Kya aap TAS Smart Gallery band karna chahte hain?") },
            confirmButton = {
                TextButton(onClick = { (appContext as? Activity)?.finish() }) { Text("Haan, band karein") }
            },
            dismissButton = { TextButton(onClick = { exitAsk = false }) { Text("Nahi") } }
        )
    }
    val tabs = listOf("Photos", "Albums", "Search", "Cash Bill", "Stock")
    val icons = listOf(
        Icons.Default.PhotoLibrary,
        Icons.Default.Folder,
        Icons.Default.Search,
        Icons.Default.ReceiptLong,
        Icons.Default.Inventory2
    )

    Scaffold(
        containerColor = Cream,
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                tabs.forEachIndexed { i, title ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(icons[i], contentDescription = title) },
                        label = { Text(title, fontSize = 11.sp) }
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> PhotosScreen(vm)
                1 -> AlbumsScreen(vm)
                2 -> SearchScreen(vm)
                3 -> CashBillScreen(vm)
                else -> StockScreen(vm)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotosScreen(vm: GalleryViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photos by vm.photos.collectAsState()
    val progress by vm.importProgress.collectAsState()
    val folders by vm.folders.collectAsState()
    var showSoldOut by remember { mutableStateOf(false) }
    val visible = if (showSoldOut) photos else photos.filter { it.stock > 0 }

    var selected by remember { mutableStateOf(setOf<Long>()) }
    var viewingId by remember { mutableStateOf<Long?>(null) }
    var pendingImport by remember { mutableStateOf<List<android.net.Uri>?>(null) }
    var restoreConfirm by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) pendingImport = uris
    }

    val restorePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch { Toast.makeText(context, vm.restoreBackup(uri), Toast.LENGTH_LONG).show() }
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Top bar: normal mode ya selection mode
        if (selected.isEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Photos", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { showSoldOut = !showSoldOut }) {
                    Text(if (showSoldOut) "Sold out chhupayein" else "Sold out dikhayein", fontSize = 12.sp)
                }
                Button(
                    onClick = {
                        try {
                            picker.launch(
                                androidx.activity.result.PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly
                                )
                            )
                        } catch (e: Exception) {
                            Toast.makeText(context, "Photo picker nahi khul paya: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Blue),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Import") }
            }
            // Backup aur restore: data Downloads mein zip file ban jati hai
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = {
                    scope.launch { Toast.makeText(context, vm.exportBackup(), Toast.LENGTH_LONG).show() }
                }) { Text("Backup (Downloads)", fontSize = 12.sp) }
                TextButton(onClick = { restoreConfirm = true }) { Text("Restore", fontSize = 12.sp) }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Default.Close, "Band karo") }
                Text("${selected.size} selected", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = { selected = visible.map { it.id }.toSet() }) { Text("Select All") }
                TextButton(onClick = { selected = emptySet() }) { Text("Unselect") }
                IconButton(onClick = {
                    scope.launch {
                        val list = vm.photosForShare(selected).take(MAX_SHARE)
                        if (list.size < selected.size) {
                            Toast.makeText(context, "Ek baar mein $MAX_SHARE photos hi share hongi", Toast.LENGTH_LONG).show()
                        }
                        sharePhotos(context, list)
                    }
                }) { Icon(Icons.Default.Share, "Share") }
                IconButton(onClick = {
                    vm.deletePhotos(selected)
                    selected = emptySet()
                }) { Icon(Icons.Default.Delete, "Delete") }
            }
        }

        progress?.let { (done, total) ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Text("Import ho raha hai: $done / $total", fontSize = 12.sp, color = Grey)
                LinearProgressIndicator(
                    progress = { if (total == 0) 0f else done.toFloat() / total },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = Blue
                )
            }
        }

        if (visible.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Abhi koi photo nahi hai. Upar Import dabayein.", color = Grey)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(visible, key = { it.id }) { photo ->
                    val isSelected = photo.id in selected
                    Box(
                        Modifier
                            .aspectRatio(1f)
                            .combinedClickable(
                                onClick = {
                                    if (selected.isNotEmpty()) {
                                        selected = if (isSelected) selected - photo.id else selected + photo.id
                                    } else {
                                        viewingId = photo.id
                                    }
                                },
                                onLongClick = { selected = selected + photo.id }
                            )
                    ) {
                        AsyncImage(
                            model = File(photo.filePath),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        // Stock label
                        Text(
                            text = if (photo.stock == 0) "OUT OF STOCK" else "Stock: ${photo.stock}",
                            color = if (photo.stock == 0) Color.White else Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .background(if (photo.stock == 0) SoldOut else Color(0x99000000))
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                        if (isSelected) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(22.dp)
                                    .background(Blue, RoundedCornerShape(11.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    // Restore se pehle confirm: purana data replace hoga
    if (restoreConfirm) {
        AlertDialog(
            onDismissRequest = { restoreConfirm = false },
            title = { Text("Backup se restore karein?") },
            text = { Text("Abhi ka saara data (photos, stock, bills) hat kar backup wala data aayega.") },
            confirmButton = {
                Button(
                    onClick = {
                        restoreConfirm = false
                        restorePicker.launch(arrayOf("*/*"))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Blue)
                ) { Text("Backup chunein") }
            },
            dismissButton = { TextButton(onClick = { restoreConfirm = false }) { Text("Cancel") } }
        )
    }

    // Import ke baad: folder aur default stock poochna
    pendingImport?.let { uris ->
        ImportDialog(
            count = uris.size,
            folders = folders,
            onDismiss = { pendingImport = null },
            onConfirm = { folderName, stock ->
                pendingImport = null
                scope.launch {
                    val folderId = vm.ensureFolder(folderName)
                    vm.importPhotos(uris, folderId, stock)
                }
            }
        )
    }

    // Full screen viewer + stock + / -
    val viewing = photos.find { it.id == viewingId }
    if (viewing != null) {
        FullScreenViewer(
            photo = viewing,
            onStock = { delta -> vm.changeStock(viewing.id, delta) },
            onDismiss = { viewingId = null }
        )
    }
}

@Composable
fun ImportDialog(
    count: Int,
    folders: List<com.tasgallery.app.data.FolderEntity>,
    onDismiss: () -> Unit,
    onConfirm: (String, Int) -> Unit
) {
    var folder by remember { mutableStateOf("") }
    var stockText by remember { mutableStateOf("1") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$count photos import karein") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = folder,
                    onValueChange = { folder = it },
                    label = { Text("Folder naam (naya ya existing)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (folders.isNotEmpty()) {
                    Text("Ya bana hua folder chunein:", fontSize = 12.sp, color = Grey)
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        folders.forEach { f ->
                            TextButton(onClick = { folder = f.name }) { Text(f.name) }
                        }
                    }
                }
                OutlinedTextField(
                    value = stockText,
                    onValueChange = { stockText = it.filter(Char::isDigit) },
                    label = { Text("Default stock") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(folder, stockText.toIntOrNull() ?: 0) },
                colors = ButtonDefaults.buttonColors(containerColor = Blue)
            ) { Text("Import") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun FullScreenViewer(photo: PhotoEntity, onStock: (Int) -> Unit, onDismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxSize().background(Color.Black),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AsyncImage(
                model = File(photo.filePath),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
            Row(
                Modifier.fillMaxWidth().background(Color.White).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                IconButton(onClick = { onStock(-1) }, enabled = photo.stock > 0) {
                    Icon(Icons.Default.Remove, "Stock kam karein")
                }
                Text(
                    if (photo.stock == 0) "OUT OF STOCK" else "Stock: ${photo.stock}",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (photo.stock == 0) SoldOut else Charcoal,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                IconButton(onClick = { onStock(1) }) {
                    Icon(Icons.Default.Add, "Stock badhayein")
                }
            }
            TextButton(onClick = onDismiss) { Text("Band karein", color = Color.White) }
        }
    }
}

/**
 * Original files ko seedha share karta hai. Koi copy ya conversion nahi.
 * Pehle WhatsApp kholne ki koshish, na mile to Android ka share menu.
 */
fun sharePhotos(context: Context, photos: List<PhotoEntity>) {
    if (photos.isEmpty()) return
    val uris = photos.map { photo ->
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(photo.filePath))
    }
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, uris.first())
        }
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            clipData = ClipData.newRawUri("", uris.first()).apply {
                uris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
        }
    }.apply { addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }

    context.startActivity(Intent.createChooser(intent, "WhatsApp ya WhatsApp Business chunein"))
}
