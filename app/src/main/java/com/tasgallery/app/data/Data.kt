package com.tasgallery.app.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "folders", indices = [Index(value = ["name"], unique = true)])
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

// filePath: app ke andar ki original copy (phone storage). sha256 se duplicate rokta hai.
@Entity(
    tableName = "photos",
    foreignKeys = [
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("folderId"), Index(value = ["sha256"], unique = true)]
)
data class PhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val folderId: Long?,
    val filePath: String,
    val sha256: String,
    val stock: Int,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface GalleryDao {
    @Query("SELECT * FROM photos ORDER BY createdAt DESC")
    fun photos(): Flow<List<PhotoEntity>>

    @Query("SELECT * FROM folders ORDER BY name COLLATE NOCASE")
    fun folders(): Flow<List<FolderEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFolder(folder: FolderEntity): Long

    @Query("SELECT id FROM folders WHERE name = :name LIMIT 1")
    suspend fun folderIdByName(name: String): Long?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPhotos(photos: List<PhotoEntity>): List<Long>

    @Query("UPDATE photos SET stock = MAX(0, stock + :delta) WHERE id = :id")
    suspend fun changeStock(id: Long, delta: Int)

    @Query("UPDATE photos SET folderId = :folderId WHERE id IN (:ids)")
    suspend fun movePhotos(ids: List<Long>, folderId: Long?)

    @Query("SELECT * FROM photos WHERE id IN (:ids)")
    suspend fun photosByIds(ids: List<Long>): List<PhotoEntity>

    @Query("DELETE FROM photos WHERE id IN (:ids)")
    suspend fun deletePhotos(ids: List<Long>)
}

@Database(entities = [FolderEntity::class, PhotoEntity::class], version = 1, exportSchema = false)
abstract class GalleryDb : RoomDatabase() {
    abstract fun dao(): GalleryDao
}
