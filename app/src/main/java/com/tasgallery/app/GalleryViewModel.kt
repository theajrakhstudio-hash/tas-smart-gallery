package com.tasgallery.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.room.withTransaction
import com.tasgallery.app.data.BillEntity
import com.tasgallery.app.data.BillItemEntity
import com.tasgallery.app.data.FolderEntity
import com.tasgallery.app.data.GalleryDao
import com.tasgallery.app.data.GalleryDb
import com.tasgallery.app.data.MIGRATION_1_2
import com.tasgallery.app.data.PhotoEntity
import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** Backup zip ke andar ki data file ka naam. */
private const val BACKUP_JSON = "data.json"

class GalleryViewModel(app: Application) : AndroidViewModel(app) {

    private val db: GalleryDb = Room.databaseBuilder(app, GalleryDb::class.java, "gallery.db")
        .addMigrations(MIGRATION_1_2)
        .build()
    private val dao: GalleryDao = db.dao()

    val photos: StateFlow<List<PhotoEntity>> = dao.photos()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val folders: StateFlow<List<FolderEntity>> = dao.folders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val bills: StateFlow<List<BillEntity>> = dao.bills()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _importProgress = MutableStateFlow<Pair<Int, Int>?>(null)
    val importProgress: StateFlow<Pair<Int, Int>?> = _importProgress.asStateFlow()

    private val originalsDir: File
        get() = File(getApplication<Application>().filesDir, "originals").apply { mkdirs() }

    /** Naam se dhoondo, nahi mila to banao. Duplicate folder nahi banta. */
    suspend fun ensureFolder(name: String): Long? = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isEmpty()) return@withContext null
        dao.insertFolder(FolderEntity(name = clean))
        dao.folderIdByName(clean)
    }

    /** Naam badalne par error text return karta hai, sab theek ho to null. */
    suspend fun renameFolder(id: Long, newName: String): String? = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        if (clean.isEmpty()) return@withContext "Naam khali nahi ho sakta"
        val existing = dao.folderIdByName(clean)
        if (existing != null && existing != id) return@withContext "Yeh naam pehle se hai"
        dao.renameFolder(id, clean)
        null
    }

    /** Folder delete hota hai, lekin andar ki photos delete nahi hoti. */
    suspend fun deleteFolder(id: Long) = withContext(Dispatchers.IO) {
        dao.unassignFolder(id)
        dao.deleteFolder(id)
    }

    fun importPhotos(uris: List<Uri>, folderId: Long?, defaultStock: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val batch = mutableListOf<PhotoEntity>()
            uris.forEachIndexed { index, uri ->
                _importProgress.value = index to uris.size
                runCatching { copyAndHash(uri) }.onSuccess { file ->
                    batch += PhotoEntity(
                        folderId = folderId,
                        filePath = file.absolutePath,
                        sha256 = file.nameWithoutExtension,
                        stock = defaultStock.coerceAtLeast(0)
                    )
                }
                if (batch.size >= 50) {
                    dao.insertPhotos(batch)
                    batch.clear()
                }
            }
            if (batch.isNotEmpty()) dao.insertPhotos(batch)
            _importProgress.value = null
        }
    }

    private fun copyAndHash(uri: Uri): File {
        val dir = originalsDir
        val tmp = File(dir, "tmp_${System.nanoTime()}.part")
        val digest = MessageDigest.getInstance("SHA-256")
        getApplication<Application>().contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Photo nahi khul rahi" }
            tmp.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n <= 0) break
                    out.write(buffer, 0, n)
                    digest.update(buffer, 0, n)
                }
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        val target = File(dir, "$hash.jpg")
        if (target.exists()) tmp.delete() else tmp.renameTo(target)
        return target
    }

    fun changeStock(id: Long, delta: Int) {
        viewModelScope.launch(Dispatchers.IO) { dao.changeStock(id, delta) }
    }

    fun movePhotos(ids: Set<Long>, folderId: Long?) {
        viewModelScope.launch(Dispatchers.IO) { dao.movePhotos(ids.toList(), folderId) }
    }

    /** Sirf app se hatata hai. Phone ki gallery ki original photo ko nahi chhoota jaata. */
    fun deletePhotos(ids: Set<Long>) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.photosByIds(ids.toList()).forEach { File(it.filePath).delete() }
            dao.deletePhotos(ids.toList())
        }
    }

    suspend fun photosForShare(ids: Set<Long>): List<PhotoEntity> = withContext(Dispatchers.IO) {
        dao.photosByIds(ids.toList())
    }

    suspend fun billLines(billId: Long): List<BillItemEntity> = withContext(Dispatchers.IO) {
        dao.billItems(billId)
    }

    /**
     * Backup: ek zip file Phone ke Downloads folder mein banti hai (File manager mein dikhti hai).
     * Zip ke andar data.json + originals/ (asli photos, bina compression ke).
     * Return: result message.
     */
    suspend fun exportBackup(): String = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return@withContext "Backup ke liye Android 10 ya naya phone chahiye"
        }
        val app = getApplication<Application>()
        val resolver = app.contentResolver
        val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
        val fileName = "TAS_Backup_$stamp.zip"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "application/zip")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext "Downloads folder mein file nahi bani"
        try {
            val photos = dao.allPhotos()
            val folders = dao.allFolders()
            val bills = dao.allBills()
            val items = dao.allBillItems()

            val json = JSONObject()
            json.put("app", "TAS Smart Gallery")
            json.put("version", 1)
            json.put("folders", JSONArray().apply {
                folders.forEach { f ->
                    put(JSONObject().put("id", f.id).put("name", f.name).put("createdAt", f.createdAt))
                }
            })
            json.put("photos", JSONArray().apply {
                photos.forEach { p ->
                    put(
                        JSONObject()
                            .put("id", p.id)
                            .put("folderId", p.folderId ?: JSONObject.NULL)
                            .put("file", File(p.filePath).name)
                            .put("sha256", p.sha256)
                            .put("stock", p.stock)
                            .put("createdAt", p.createdAt)
                    )
                }
            })
            json.put("bills", JSONArray().apply {
                bills.forEach { b ->
                    put(
                        JSONObject()
                            .put("id", b.id)
                            .put("billNumber", b.billNumber)
                            .put("createdAt", b.createdAt)
                            .put("totalPieces", b.totalPieces)
                            .put("status", b.status)
                    )
                }
            })
            json.put("billItems", JSONArray().apply {
                items.forEach { it0 ->
                    put(
                        JSONObject()
                            .put("billId", it0.billId)
                            .put("photoId", it0.photoId)
                            .put("folderName", it0.folderName)
                            .put("qty", it0.qty)
                    )
                }
            })

            resolver.openOutputStream(uri)?.use { out ->
                ZipOutputStream(BufferedOutputStream(out)).use { zip ->
                    zip.putNextEntry(ZipEntry(BACKUP_JSON))
                    zip.write(json.toString().toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                    photos.forEach { p ->
                        val f = File(p.filePath)
                        if (f.exists()) {
                            zip.putNextEntry(ZipEntry("originals/${f.name}"))
                            f.inputStream().use { it.copyTo(zip) }
                            zip.closeEntry()
                        }
                    }
                }
            } ?: error("file khul nahi payi")
            "Backup Downloads mein save ho gaya: $fileName"
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            "Backup fail: ${e.message}"
        }
    }

    /**
     * Restore: backup zip se photos aur data wapas aata hai. Pehle ka data replace ho jata hai.
     * Sab kuch ek transaction mein hota hai, beech mein error ho to kuch change nahi hota.
     */
    suspend fun restoreBackup(uri: Uri): String = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        try {
            val dir = originalsDir
            var jsonText: String? = null
            app.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(BufferedInputStream(input)).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (entry.name == BACKUP_JSON) {
                            jsonText = zip.readBytes().toString(Charsets.UTF_8)
                        } else if (entry.name.startsWith("originals/")) {
                            val target = File(dir, File(entry.name).name)
                            if (!target.exists()) target.outputStream().use { zip.copyTo(it) }
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            } ?: return@withContext "Backup file khul nahi rahi"

            val root = JSONObject(jsonText ?: return@withContext "Ye TAS backup file nahi hai")
            val folderArr = root.getJSONArray("folders")
            val photoArr = root.getJSONArray("photos")
            val billArr = root.getJSONArray("bills")
            val itemArr = root.getJSONArray("billItems")

            db.withTransaction {
                dao.clearBillItems()
                dao.clearBills()
                dao.clearPhotos()
                dao.clearFolders()

                val folderMap = HashMap<Long, Long>()
                for (i in 0 until folderArr.length()) {
                    val o = folderArr.getJSONObject(i)
                    val newId = dao.insertFolder(
                        FolderEntity(name = o.getString("name"), createdAt = o.getLong("createdAt"))
                    )
                    folderMap[o.getLong("id")] = newId
                }

                val oldPhotoIds = LongArray(photoArr.length())
                val photoEntities = (0 until photoArr.length()).map { i ->
                    val o = photoArr.getJSONObject(i)
                    oldPhotoIds[i] = o.getLong("id")
                    PhotoEntity(
                        folderId = if (o.isNull("folderId")) null else folderMap[o.getLong("folderId")],
                        filePath = File(dir, o.getString("file")).absolutePath,
                        sha256 = o.getString("sha256"),
                        stock = o.getInt("stock"),
                        createdAt = o.getLong("createdAt")
                    )
                }
                val newPhotoIds = dao.insertPhotos(photoEntities)
                val photoMap = HashMap<Long, Long>()
                oldPhotoIds.forEachIndexed { i, oldId -> photoMap[oldId] = newPhotoIds[i] }

                val billMap = HashMap<Long, Long>()
                for (i in 0 until billArr.length()) {
                    val o = billArr.getJSONObject(i)
                    val newId = dao.insertBill(
                        BillEntity(
                            billNumber = o.getString("billNumber"),
                            createdAt = o.getLong("createdAt"),
                            totalPieces = o.getInt("totalPieces"),
                            status = o.getString("status")
                        )
                    )
                    billMap[o.getLong("id")] = newId
                }

                val items = (0 until itemArr.length()).mapNotNull { i ->
                    val o = itemArr.getJSONObject(i)
                    val newBill = billMap[o.getLong("billId")] ?: return@mapNotNull null
                    val newPhoto = photoMap[o.getLong("photoId")] ?: return@mapNotNull null
                    BillItemEntity(
                        billId = newBill,
                        photoId = newPhoto,
                        folderName = o.getString("folderName"),
                        qty = o.getInt("qty")
                    )
                }
                if (items.isNotEmpty()) dao.insertBillItems(items)
            }
            "Restore ho gaya: ${photoArr.length()} photos, ${billArr.length()} bills"
        } catch (e: Exception) {
            "Restore fail: ${e.message}"
        }
    }

    /**
     * Bill confirm: stock check, bill save aur stock deduction ek hi transaction mein.
     * Error ho to text return hota hai aur kuch bhi save nahi hota.
     */
    suspend fun confirmBill(lines: Map<Long, Int>): String? = withContext(Dispatchers.IO) {
        if (lines.isEmpty()) return@withContext "Pehle photos select karein"
        try {
            db.withTransaction {
                val photos = dao.photosByIds(lines.keys.toList())
                if (photos.size != lines.size) error("Kuch photos nahi mili, dobara select karein")
                val names = folders.value.associate { it.id to it.name }
                for (p in photos) {
                    val qty = lines[p.id] ?: 0
                    if (qty <= 0) error("Quantity 1 se kam nahi ho sakti")
                    if (p.stock < qty) error("Stock kam hai. Available: ${p.stock}")
                }
                val number = "BILL-" + (dao.billCount() + 1).toString().padStart(4, '0')
                val billId = dao.insertBill(
                    BillEntity(
                        billNumber = number,
                        createdAt = System.currentTimeMillis(),
                        totalPieces = lines.values.sum(),
                        status = "CONFIRMED"
                    )
                )
                dao.insertBillItems(
                    photos.map { p ->
                        BillItemEntity(
                            billId = billId,
                            photoId = p.id,
                            folderName = p.folderId?.let { names[it] } ?: "Bina folder",
                            qty = lines[p.id] ?: 0
                        )
                    }
                )
                for (p in photos) dao.changeStock(p.id, -(lines[p.id] ?: 0))
            }
            null
        } catch (e: Exception) {
            e.message ?: "Bill save nahi hua"
        }
    }
}
