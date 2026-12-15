package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface ScanDao {
    @Query("SELECT * FROM scan_records ORDER BY createdAt DESC")
    fun observeAllScans(): Flow<List<ScanRecord>>

    @Query("SELECT * FROM scan_records WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ScanRecord?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScan(record: ScanRecord): Long

    @Update
    suspend fun updateScan(record: ScanRecord)

    @Query("DELETE FROM scan_records WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Database(entities = [ScanRecord::class], version = 2, exportSchema = false)
abstract class PageLensDatabase : RoomDatabase() {
    abstract fun scanDao(): ScanDao

    companion object {
        @Volatile
        private var instance: PageLensDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE scan_records ADD COLUMN sourcePathsData TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE scan_records ADD COLUMN outputsData TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): PageLensDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PageLensDatabase::class.java,
                    "pagelens.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
    }
}

class ScanRepository(private val scanDao: ScanDao) {
    val allScans: Flow<List<ScanRecord>> = scanDao.observeAllScans()

    suspend fun getScanById(id: Long): ScanRecord? = scanDao.getById(id)

    suspend fun saveScan(record: ScanRecord): Long = scanDao.insertScan(record)

    suspend fun updateScan(record: ScanRecord) = scanDao.updateScan(record)

    suspend fun deleteScan(id: Long) = scanDao.deleteById(id)
}
