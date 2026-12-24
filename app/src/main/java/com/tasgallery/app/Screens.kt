package com.tasgallery.app

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tasgallery.app.data.BillEntity
import com.tasgallery.app.data.BillItemEntity
import com.tasgallery.app.data.FolderEntity
import com.tasgallery.app.data.PhotoEntity
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val UiBlue = Color(0xFF1565C0)
private val UiGrey = Color(0xFF6B6B6B)
private val UiRed = Color(0xFFD32F2F)

private fun fmtDate(ms: Long): String =
    SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(ms))

private fun folderLabel(names: Map<Long, String>, id: Long?): String =
    if (id == null) "Bina folder" else names[id] ?: "Bina folder"

@Composable
private fun PhotoTile(p: PhotoEntity) {
    Box(Modifier.aspectRatio(1f)) {
        AsyncImage(
            model = File(p.filePath),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Text(
            text = if (p.stock == 0) "OUT OF STOCK" else "Stock: ${p.stock}",
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .background(if (p.stock == 0) UiRed else Color(0x99000000))
                .padding(horizontal = 4.dp, vertical = 2.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SelectableTile(p: PhotoEntity, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    Box(Modifier.aspectRatio(1f).combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        AsyncImage(
            model = File(p.filePath),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Text(
            text = if (p.stock == 0) "OUT OF STOCK" else "Stock: ${p.stock}",
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .background(if (p.stock == 0) UiRed else Color(0x99000000))
                .padding(horizontal = 4.dp, vertical = 2.dp)
        )
        if (selected) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .background(UiBlue, RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Folder naam") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text) },
                colors = ButtonDefaults.buttonColors(containerColor = UiBlue)
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun AlbumsScreen(vm: GalleryViewModel) {
    val folders by vm.folders.collectAsState()
    val photos by vm.photos.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var openId by remember { mutableStateOf<Long?>(null) }
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<FolderEntity?>(null) }
    var deleting by remember { mutableStateOf<FolderEntity?>(null) }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }

    val open = folders.find { it.id == openId }

    if (open == null) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Albums", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Button(
                    onClick = { creating = true },
                    colors = ButtonDefaults.buttonColors(containerColor = UiBlue),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Folder")
                }
            }
            Spacer(Modifier.height(12.dp))
            if (folders.isEmpty()) {
                Text("Abhi koi folder nahi hai. Upar Folder dabakar banayein.", color = UiGrey)
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(folders, key = { it.id }) { f ->
                    val count = photos.count { it.folderId == f.id && it.stock > 0 }
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { openId = f.id },
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Folder, contentDescription = null, tint = UiBlue)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(f.name, fontWeight = FontWeight.SemiBold)
                                Text("$count photos", fontSize = 12.sp, color = UiGrey)
                            }
                            IconButton(onClick = { renaming = f }) { Icon(Icons.Default.Edit, contentDescription = "Naam badlein") }
                            IconButton(onClick = { deleting = f }) { Icon(Icons.Default.Delete, contentDescription = "Delete") }
                        }
                    }
                }
            }
        }
    } else {
        val inFolder = photos.filter { it.folderId == open.id && it.stock > 0 }
        Column(Modifier.fillMaxSize()) {
            if (selectedIds.isEmpty()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { openId = null; selectedIds = emptySet() }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Wapas")
                    }
                    Text(open.name, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { selectedIds = inFolder.map { it.id }.toSet() }) { Text("Select All") }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selectedIds = emptySet() }) {
                        Icon(Icons.Default.Close, contentDescription = "Band karein")
                    }
                    Text("${selectedIds.size} selected", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = {
                        scope.launch {
                            val list = vm.photosForShare(selectedIds)
                            sharePhotos(context, list.take(30))
                        }
                    }) { Icon(Icons.Default.Share, contentDescription = "Share") }
                    IconButton(onClick = {
                        vm.deletePhotos(selectedIds)
                        selectedIds = emptySet()
                    }) { Icon(Icons.Default.Delete, contentDescription = "Delete") }
                }
            }
            if (inFolder.isEmpty()) {
                Text("Is folder mein abhi photo nahi hai. Photos tab se Import karke yahan daal sakte hain.", color = UiGrey, modifier = Modifier.padding(16.dp))
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(inFolder, key = { it.id }) { p ->
                    SelectableTile(
                        p,
                        selected = p.id in selectedIds,
                        onClick = {
                            if (selectedIds.isNotEmpty()) {
                                selectedIds = if (p.id in selectedIds) selectedIds - p.id else selectedIds + p.id
                            }
                        },
                        onLongClick = { selectedIds = selectedIds + p.id }
                    )
                }
            }
        }
    }

    if (creating) {
        NameDialog(title = "Naya folder banayein", initial = "", onDismiss = { creating = false }) { name ->
            scope.launch {
                val id = vm.ensureFolder(name)
                creating = false
                if (id == null) Toast.makeText(context, "Folder ka naam likhein", Toast.LENGTH_SHORT).show()
            }
        }
    }

    renaming?.let { f ->
        NameDialog(title = "Folder ka naam badlein", initial = f.name, onDismiss = { renaming = null }) { newName ->
            scope.launch {
                val err = vm.renameFolder(f.id, newName)
                if (err == null) {
                    renaming = null
                } else {
                    Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    deleting?.let { f ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Folder delete karein?") },
            text = { Text("\"${f.name}\" folder delete hoga. Andar ki photos delete nahi hongi, sirf folder se hat jayengi.") },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch { vm.deleteFolder(f.id) }
                        if (openId == f.id) openId = null
                        deleting = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = UiRed)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun SearchScreen(vm: GalleryViewModel) {
    val photos by vm.photos.collectAsState()
    val folders by vm.folders.collectAsState()
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase()
    val names = folders.associate { it.id to it.name }

    val matchedFolders = if (q.isEmpty()) emptyList() else folders.filter { it.name.lowercase().contains(q) }
    val matchedPhotos = if (q.isEmpty()) {
        emptyList()
    } else {
        photos.filter { p ->
            folderLabel(names, p.folderId).lowercase().contains(q) ||
                ((q.startsWith("out") || q.startsWith("sold")) && p.stock == 0)
        }
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("Search", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Folder ya product search karein") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        if (q.isEmpty()) {
            Text("Folder ka naam likhein. Jaise 'Ajrakh' ya 'Bandhani'.", color = UiGrey, fontSize = 12.sp)
        } else {
            Text(
                "${matchedFolders.size} folder · ${matchedPhotos.size} photos mili",
                fontSize = 12.sp,
                color = UiGrey
            )
            matchedFolders.forEach { f ->
                Text("📁 ${f.name} (${photos.count { it.folderId == f.id }} photos)", fontSize = 13.sp, modifier = Modifier.padding(vertical = 2.dp))
            }
            Spacer(Modifier.height(8.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(matchedPhotos, key = { it.id }) { p -> PhotoTile(p) }
            }
        }
    }
}

/** Photo size ke options. M = pehle wala default size. */
enum class ThumbSize { S, M, L }

@Composable
fun SizeChips(selected: ThumbSize, onSelect: (ThumbSize) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Size:", fontSize = 12.sp, color = UiGrey)
        ThumbSize.values().forEach { s ->
            FilterChip(selected = selected == s, onClick = { onSelect(s) }, label = { Text(s.name) })
        }
    }
}

@Composable
private fun StockText(p: PhotoEntity, names: Map<Long, String>) {
    Text(folderLabel(names, p.folderId), fontWeight = FontWeight.SemiBold)
    Text(
        if (p.stock == 0) "OUT OF STOCK" else "${p.stock} pcs",
        color = if (p.stock == 0) UiRed else UiGrey,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun StockButtons(p: PhotoEntity, vm: GalleryViewModel, onDelete: () -> Unit) {
    IconButton(onClick = { vm.changeStock(p.id, -1) }, enabled = p.stock > 0) {
        Icon(Icons.Default.Remove, contentDescription = "Kam karein")
    }
    IconButton(onClick = { vm.changeStock(p.id, 1) }) {
        Icon(Icons.Default.Add, contentDescription = "Badhayein")
    }
    IconButton(onClick = onDelete) {
        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = UiRed)
    }
}

@Composable
fun StockScreen(vm: GalleryViewModel) {
    val photos by vm.photos.collectAsState()
    val folders by vm.folders.collectAsState()
    val names = folders.associate { it.id to it.name }
    var deleteTarget by remember { mutableStateOf<PhotoEntity?>(null) }
    var size by remember { mutableStateOf(ThumbSize.M) }

    if (photos.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Stock dekhne ke liye pehle photos import karein.", color = UiGrey)
        }
    } else {
        LazyColumn(
            Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                SizeChips(size) { size = it }
            }
            items(photos, key = { it.id }) { p ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (size == ThumbSize.L) {
                        // Bada size: photo poori chaudai mein, neeche info aur buttons
                        Column(Modifier.fillMaxWidth().padding(8.dp)) {
                            AsyncImage(
                                model = File(p.filePath),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                            )
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(start = 6.dp)) {
                                    StockText(p, names)
                                }
                                StockButtons(p, vm) { deleteTarget = p }
                            }
                        }
                    } else {
                        val thumb = if (size == ThumbSize.S) 110.dp else 150.dp
                        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = File(p.filePath),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(thumb).clip(RoundedCornerShape(12.dp))
                            )
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                StockText(p, names)
                            }
                            StockButtons(p, vm) { deleteTarget = p }
                        }
                    }
                }
            }
        }
    }
    deleteTarget?.let { t ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Photo delete karein?") },
            text = { Text("Ye photo app se delete ho jayegi. Phone ki gallery wali original photo nahi jayegi.") },
            confirmButton = {
                Button(
                    onClick = {
                        vm.deletePhotos(setOf(t.id))
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = UiRed)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun CashBillScreen(vm: GalleryViewModel) {
    val photos by vm.photos.collectAsState()
    val folders by vm.folders.collectAsState()
    val bills by vm.bills.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val names = folders.associate { it.id to it.name }
    val byId = photos.associateBy { it.id }

    var lines by remember { mutableStateOf(mapOf<Long, Int>()) }
    var saving by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<BillEntity?>(null) }
    var detailLines by remember { mutableStateOf<List<BillItemEntity>>(emptyList()) }
    var folderFilter by remember { mutableStateOf<Long?>(null) }
    var thumb by remember { mutableStateOf(ThumbSize.M) }
    val totalPieces = lines.values.sum()

    Column(Modifier.fillMaxSize()) {
        Text(
            "Cash Bill",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(12.dp)
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(selected = folderFilter == null, onClick = { folderFilter = null }, label = { Text("Sab") })
            folders.forEach { f ->
                FilterChip(selected = folderFilter == f.id, onClick = { folderFilter = f.id }, label = { Text(f.name) })
            }
        }
        Box(Modifier.padding(horizontal = 8.dp)) { SizeChips(thumb) { thumb = it } }
        LazyVerticalGrid(
            columns = GridCells.Fixed(when (thumb) { ThumbSize.S -> 3; ThumbSize.M -> 2; ThumbSize.L -> 1 }),
            contentPadding = PaddingValues(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.height(560.dp)
        ) {
            items(photos.filter { folderFilter == null || it.folderId == folderFilter }, key = { it.id }) { p ->
                val selected = p.id in lines
                Box(
                    Modifier
                        .aspectRatio(1f)
                        .clickable(enabled = p.stock > 0 || selected) {
                            lines = if (selected) lines - p.id else lines + (p.id to 1)
                        }
                ) {
                    AsyncImage(
                        model = File(p.filePath),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (selected) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(20.dp)
                                .background(UiBlue, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                        }
                    }
                    Text(
                        folderLabel(names, p.folderId),
                        color = Color.White,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .background(Color(0x99000000))
                            .padding(horizontal = 3.dp, vertical = 1.dp)
                    )
                    if (p.stock == 0) {
                        Text(
                            "SOLD OUT",
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.align(Alignment.BottomStart).background(UiRed).padding(2.dp)
                        )
                    }
                }
            }
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp)) {
            Text("${lines.size} products · $totalPieces pieces", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            lines.forEach { (id, qty) ->
                val p = byId[id]
                if (p != null) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = File(p.filePath),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(110.dp).clip(RoundedCornerShape(10.dp))
                        )
                        Column(Modifier.weight(1f).padding(start = 8.dp)) {
                            Text(folderLabel(names, p.folderId), fontSize = 13.sp)
                            Text("Available: ${p.stock}", fontSize = 11.sp, color = UiGrey)
                        }
                        IconButton(onClick = {
                            lines = if (qty <= 1) lines - id else lines + (id to qty - 1)
                        }) { Icon(Icons.Default.Remove, contentDescription = "Kam karein") }
                        Text("$qty", fontWeight = FontWeight.Bold)
                        IconButton(onClick = {
                            if (qty < p.stock) {
                                lines = lines + (id to qty + 1)
                            } else {
                                Toast.makeText(context, "Stock se zyada nahi ho sakta", Toast.LENGTH_SHORT).show()
                            }
                        }) { Icon(Icons.Default.Add, contentDescription = "Badhayein") }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    saving = true
                    scope.launch {
                        val err = vm.confirmBill(lines)
                        saving = false
                        if (err == null) {
                            lines = emptyMap()
                            Toast.makeText(context, "Bill save ho gaya, stock kam ho gaya", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                        }
                    }
                },
                enabled = lines.isNotEmpty() && !saving,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = UiBlue),
                shape = RoundedCornerShape(12.dp)
            ) { Text(if (saving) "Save ho raha hai..." else "Confirm Bill") }

            Spacer(Modifier.height(18.dp))
            Text("Bill history", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            if (bills.isEmpty()) Text("Abhi koi bill nahi hai.", color = UiGrey, fontSize = 12.sp)
            bills.forEach { b ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            scope.launch {
                                detailLines = vm.billLines(b.id)
                                detail = b
                            }
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(b.billNumber, fontWeight = FontWeight.SemiBold)
                        Text(fmtDate(b.createdAt), fontSize = 11.sp, color = UiGrey)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${b.totalPieces} pcs", fontWeight = FontWeight.SemiBold)
                        Text(b.status, fontSize = 11.sp, color = UiBlue)
                    }
                }
            }
        }
    }

    detail?.let { b ->
        AlertDialog(
            onDismissRequest = { detail = null },
            title = { Text(b.billNumber) },
            text = {
                Column {
                    Text(fmtDate(b.createdAt), fontSize = 12.sp, color = UiGrey)
                    Spacer(Modifier.height(8.dp))
                    detailLines.forEach { line ->
                        Text("${line.folderName}: ${line.qty} pcs")
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Total: ${b.totalPieces} pcs", fontWeight = FontWeight.Bold)
                }
            },
            confirmButton = { TextButton(onClick = { detail = null }) { Text("Band karein") } }
        )
    }
}
