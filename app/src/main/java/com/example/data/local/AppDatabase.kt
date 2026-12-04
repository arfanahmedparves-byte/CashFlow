package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CustomerEntity::class,
        LedgerEntryEntity::class,
        SupplierEntity::class,
        SupplierTransactionEntity::class,
        ProductEntity::class,
        CatalogTagEntity::class,
        SaleEntity::class,
        OrderEntity::class,
        PurchaseEntity::class,
        StaffEntity::class,
        StaffAttendanceEntity::class,
        StaffAdvanceEntity::class,
        StaffSalaryPaymentEntity::class,
        BusinessNoteEntity::class,
        AppNotificationEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class DragonDatabase : RoomDatabase() {
    abstract fun customerDao(): CustomerDao
    abstract fun ledgerDao(): LedgerDao
    abstract fun supplierDao(): SupplierDao
    abstract fun productDao(): ProductDao
    abstract fun saleDao(): SaleDao
    abstract fun orderDao(): OrderDao
    abstract fun purchaseDao(): PurchaseDao
    abstract fun staffDao(): StaffDao
    abstract fun noteAndNotificationDao(): NoteAndNotificationDao

    companion object {
        @Volatile
        private var INSTANCE: DragonDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customers ADD COLUMN promisedPayDateMillis INTEGER")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN photoPath TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN photoData TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS staff_salary_payments (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        staffId INTEGER NOT NULL,
                        yearMonth TEXT NOT NULL,
                        paidAmount REAL NOT NULL,
                        paidAtTimestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE staff_advances ADD COLUMN sheetYearMonth TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): DragonDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DragonDatabase::class.java,
                    "dragon_enterprise_db"
                )
                    .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
