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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "folders", indices = [Index(value = ["name"], unique = true)])
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

// filePath: app ke andar ki original copy. sha256 se duplicate rokta hai.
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

@Entity(tableName = "bills")
data class BillEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val billNumber: String,
    val createdAt: Long,
    val totalPieces: Int,
    val status: String
)

@Entity(tableName = "bill_items")
data class BillItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val billId: Long,
    val photoId: Long,
    val folderName: String,
    val qty: Int
)

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `bills` (`id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, " +
                "`billNumber` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "`totalPieces` INTEGER NOT NULL, `status` TEXT NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `bill_items` (`id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, " +
                "`billId` INTEGER NOT NULL, `photoId` INTEGER NOT NULL, " +
                "`folderName` TEXT NOT NULL, `qty` INTEGER NOT NULL)"
        )
    }
}

@Dao
interface GalleryDao {
    @Query("SELECT * FROM photos ORDER BY createdAt DESC")
    fun photos(): Flow<List<PhotoEntity>>

    @Query("SELECT * FROM folders ORDER BY name COLLATE NOCASE")
    fun folders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM bills ORDER BY createdAt DESC")
    fun bills(): Flow<List<BillEntity>>

    @Query("SELECT * FROM bill_items WHERE billId = :billId")
    suspend fun billItems(billId: Long): List<BillItemEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFolder(folder: FolderEntity): Long

    @Query("SELECT id FROM folders WHERE name = :name LIMIT 1")
    suspend fun folderIdByName(name: String): Long?

    @Query("UPDATE folders SET name = :name WHERE id = :id")
    suspend fun renameFolder(id: Long, name: String)

    @Query("UPDATE photos SET folderId = NULL WHERE folderId = :id")
    suspend fun unassignFolder(id: Long)

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun deleteFolder(id: Long)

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

    @Query("SELECT COUNT(*) FROM bills")
    suspend fun billCount(): Int

    @Insert
    suspend fun insertBill(bill: BillEntity): Long

    @Insert
    suspend fun insertBillItems(items: List<BillItemEntity>)

    // Backup/restore ke liye: sab data ek baar mein
    @Query("SELECT * FROM photos")
    suspend fun allPhotos(): List<PhotoEntity>

    @Query("SELECT * FROM folders")
    suspend fun allFolders(): List<FolderEntity>

    @Query("SELECT * FROM bills")
    suspend fun allBills(): List<BillEntity>

    @Query("SELECT * FROM bill_items")
    suspend fun allBillItems(): List<BillItemEntity>

    @Query("DELETE FROM bill_items")
    suspend fun clearBillItems()

    @Query("DELETE FROM bills")
    suspend fun clearBills()

    @Query("DELETE FROM photos")
    suspend fun clearPhotos()

    @Query("DELETE FROM folders")
    suspend fun clearFolders()
}

@Database(
    entities = [FolderEntity::class, PhotoEntity::class, BillEntity::class, BillItemEntity::class],
    version = 2,
    exportSchema = false
)
abstract class GalleryDb : RoomDatabase() {
    abstract fun dao(): GalleryDao
}
