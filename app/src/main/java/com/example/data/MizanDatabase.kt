package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction

@Entity(tableName = "import_dataset")
data class ImportDatasetEntity(
    @PrimaryKey val id: Int = 1,
    val sourceLabel: String,
    val currentPeriodLabel: String,
    val previousPeriodLabel: String?,
    val importedAtEpochMillis: Long,
    val sourceAccountCount: Int,
    val importedAccountCount: Int
)

@Entity(
    tableName = "trial_balance_rows",
    foreignKeys = [
        ForeignKey(
            entity = ImportDatasetEntity::class,
            parentColumns = ["id"],
            childColumns = ["datasetId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["datasetId"]),
        Index(value = ["sortOrder"]),
        Index(value = ["accountCode"])
    ]
)
data class TrialBalanceRowEntity(
    @PrimaryKey val rowId: String,
    val datasetId: Int = 1,
    val accountCode: String,
    val accountName: String,
    val debit: Double,
    val credit: Double,
    val previousDebit: Double,
    val previousCredit: Double,
    val hasPrevious: Boolean,
    val categoryName: String,
    val isCashAccount: Boolean,
    val isManuallyClassified: Boolean,
    val sortOrder: Int
)

@Dao
abstract class MizanDao {
    @Query("SELECT * FROM import_dataset WHERE id = 1 LIMIT 1")
    abstract suspend fun getDataset(): ImportDatasetEntity?

    @Query("SELECT * FROM trial_balance_rows WHERE datasetId = 1 ORDER BY sortOrder ASC")
    abstract suspend fun getRows(): List<TrialBalanceRowEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertDataset(dataset: ImportDatasetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertRows(rows: List<TrialBalanceRowEntity>)

    @Query("DELETE FROM trial_balance_rows WHERE datasetId = 1")
    protected abstract suspend fun deleteRows()

    @Query("DELETE FROM import_dataset WHERE id = 1")
    protected abstract suspend fun deleteDataset()

    @Transaction
    open suspend fun replaceDataset(
        dataset: ImportDatasetEntity,
        rows: List<TrialBalanceRowEntity>
    ) {
        deleteRows()
        deleteDataset()
        insertDataset(dataset)
        if (rows.isNotEmpty()) insertRows(rows)
    }

    @Transaction
    open suspend fun clearDataset() {
        deleteRows()
        deleteDataset()
    }
}

@Database(
    entities = [ImportDatasetEntity::class, TrialBalanceRowEntity::class],
    version = 1,
    exportSchema = false
)
abstract class MizanDatabase : RoomDatabase() {
    abstract fun mizanDao(): MizanDao

    companion object {
        private const val DATABASE_NAME = "mizan.db"

        @Volatile
        private var INSTANCE: MizanDatabase? = null

        fun getInstance(context: Context): MizanDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MizanDatabase::class.java,
                    DATABASE_NAME
                ).build().also { INSTANCE = it }
            }
    }
}
