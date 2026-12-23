package com.tasgallery.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.tasgallery.app.data.FolderEntity
import com.tasgallery.app.data.GalleryDao
import com.tasgallery.app.data.GalleryDb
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

    private val dao: GalleryDao = Room.databaseBuilder(app, GalleryDb::class.java, "gallery.db")
        .build()
        .dao()

    val photos: StateFlow<List<PhotoEntity>> = dao.photos()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val folders: StateFlow<List<FolderEntity>> = dao.folders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // (done, total) jab import chal raha ho, warna null
    private val _importProgress = MutableStateFlow<Pair<Int, Int>?>(null)
    val importProgress: StateFlow<Pair<Int, Int>?> = _importProgress.asStateFlow()

    private val originalsDir: File
        get() = File(getApplication<Application>().filesDir, "originals").apply { mkdirs() }

    /** Folder naam se dhoondo, nahi mila to banao. Duplicate folder nahi banta. */
    suspend fun ensureFolder(name: String): Long? = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isEmpty()) return@withContext null
        dao.insertFolder(FolderEntity(name = clean))
        dao.folderIdByName(clean)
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

    /** Original file ko ek hi baar copy karta hai aur SHA-256 se naam rakhta hai. */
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
}
