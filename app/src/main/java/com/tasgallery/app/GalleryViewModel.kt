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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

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
