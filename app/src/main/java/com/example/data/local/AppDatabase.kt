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
        AppNotificationEntity::class,
        PendingSyncOpEntity::class,
        StockAdjustmentEntity::class,
        WarehouseStockEntity::class,
        StockTransferEntity::class,
        PaymentBreakdownEntity::class,
        ChequeInstallmentEntity::class,
        TrashItemEntity::class,
        ProductBundleEntity::class,
        MessageTemplateEntity::class,
        CashClosingEntity::class,
        MarketScheduleEntity::class,
        ParkedBillEntity::class
    ],
    version = 13,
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
    abstract fun pendingSyncOpDao(): PendingSyncOpDao
    abstract fun smartFeaturesDao(): SmartFeaturesDao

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

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS pending_sync_ops (
                        collection TEXT NOT NULL,
                        docId INTEGER NOT NULL,
                        operation TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        PRIMARY KEY(collection, docId)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customers ADD COLUMN creditLimit REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE products ADD COLUMN wholesalePrice REAL NOT NULL DEFAULT 0.0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS stock_adjustments (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        kind TEXT NOT NULL,
                        productId INTEGER NOT NULL,
                        productName TEXT NOT NULL,
                        partyId INTEGER,
                        partyName TEXT NOT NULL,
                        quantity REAL NOT NULL,
                        unitPrice REAL NOT NULL,
                        totalAmount REAL NOT NULL,
                        reason TEXT NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS warehouse_stock (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        warehouseName TEXT NOT NULL,
                        productId INTEGER NOT NULL,
                        productName TEXT NOT NULL,
                        quantity REAL NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS stock_transfers (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        productId INTEGER NOT NULL,
                        productName TEXT NOT NULL,
                        fromWarehouse TEXT NOT NULL,
                        toWarehouse TEXT NOT NULL,
                        quantity REAL NOT NULL,
                        note TEXT NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS payment_breakdowns (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        partyName TEXT NOT NULL,
                        direction TEXT NOT NULL,
                        cashAmount REAL NOT NULL,
                        bkashAmount REAL NOT NULL,
                        nagadAmount REAL NOT NULL,
                        bankAmount REAL NOT NULL,
                        totalAmount REAL NOT NULL,
                        referenceNote TEXT NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS cheque_installments (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        kind TEXT NOT NULL,
                        partyName TEXT NOT NULL,
                        phone TEXT NOT NULL,
                        amount REAL NOT NULL,
                        paidAmount REAL NOT NULL,
                        bankOrNote TEXT NOT NULL,
                        dueDateMillis INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS trash_items (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        entityType TEXT NOT NULL,
                        displayTitle TEXT NOT NULL,
                        subtitle TEXT NOT NULL,
                        payloadJson TEXT NOT NULL,
                        deletedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS product_bundles (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        sellingPrice REAL NOT NULL,
                        itemsJson TEXT NOT NULL,
                        description TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS message_templates (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        category TEXT NOT NULL,
                        body TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN barcode TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS cash_closings (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        dateKey TEXT NOT NULL,
                        openingCash REAL NOT NULL,
                        cashSales REAL NOT NULL,
                        collections REAL NOT NULL,
                        expensesAndPurchases REAL NOT NULL,
                        expectedCash REAL NOT NULL,
                        countedCash REAL NOT NULL,
                        difference REAL NOT NULL,
                        note TEXT NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS market_schedules (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        areaName TEXT NOT NULL,
                        subLocation TEXT NOT NULL,
                        offDays TEXT NOT NULL,
                        haatDays TEXT NOT NULL,
                        haatTimeOrNote TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customers ADD COLUMN marketArea TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customers ADD COLUMN locationUrl TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS parked_bills (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        label TEXT NOT NULL,
                        customerId INTEGER,
                        customerName TEXT NOT NULL,
                        customerPhone TEXT NOT NULL,
                        itemsJson TEXT NOT NULL,
                        discount REAL NOT NULL,
                        paidAmount REAL NOT NULL,
                        paidEditedManually INTEGER NOT NULL,
                        note TEXT NOT NULL,
                        totalAmount REAL NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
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
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
