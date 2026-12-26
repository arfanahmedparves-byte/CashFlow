package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers WHERE id = :id")
    suspend fun getById(id: Long): CustomerEntity?

    @Query("SELECT * FROM customers")
    suspend fun getAllOnce(): List<CustomerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(customer: CustomerEntity): Long

    @Update
    suspend fun update(customer: CustomerEntity)

    @Delete
    suspend fun delete(customer: CustomerEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(customers: List<CustomerEntity>)

    @Query("DELETE FROM customers WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM customers")
    suspend fun clearAll()
}

@Dao
interface LedgerDao {
    @Query("SELECT * FROM ledger_entries WHERE customerId = :customerId ORDER BY timestamp ASC, id ASC")
    fun observeForCustomer(customerId: Long): Flow<List<LedgerEntryEntity>>

    @Query("SELECT * FROM ledger_entries ORDER BY timestamp DESC, id DESC")
    fun observeAll(): Flow<List<LedgerEntryEntity>>

    @Query("SELECT * FROM ledger_entries")
    suspend fun getAllOnce(): List<LedgerEntryEntity>

    @Query("SELECT * FROM ledger_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): LedgerEntryEntity?

    @Query("SELECT * FROM ledger_entries WHERE customerId = :customerId ORDER BY timestamp ASC, id ASC")
    suspend fun getForCustomerOnce(customerId: Long): List<LedgerEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: LedgerEntryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<LedgerEntryEntity>)

    @Update
    suspend fun update(entry: LedgerEntryEntity)

    @Query("DELETE FROM ledger_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM ledger_entries WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM ledger_entries")
    suspend fun clearAll()
}

@Dao
interface SupplierDao {
    @Query("SELECT * FROM suppliers ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SupplierEntity>>

    @Query("SELECT * FROM suppliers WHERE id = :id")
    suspend fun getById(id: Long): SupplierEntity?

    @Query("SELECT * FROM suppliers")
    suspend fun getAllOnce(): List<SupplierEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(supplier: SupplierEntity): Long

    @Update
    suspend fun update(supplier: SupplierEntity)

    @Delete
    suspend fun delete(supplier: SupplierEntity)

    @Query("SELECT * FROM supplier_transactions ORDER BY timestamp DESC")
    fun observeAllTransactions(): Flow<List<SupplierTransactionEntity>>

    @Query("SELECT * FROM supplier_transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionById(id: Long): SupplierTransactionEntity?

    @Query("SELECT * FROM supplier_transactions WHERE supplierId = :supplierId ORDER BY timestamp DESC")
    suspend fun getTransactionsForSupplier(supplierId: Long): List<SupplierTransactionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(tx: SupplierTransactionEntity): Long

    @Query("DELETE FROM supplier_transactions WHERE supplierId = :supplierId")
    suspend fun deleteTransactionsForSupplier(supplierId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(suppliers: List<SupplierEntity>)

    @Query("DELETE FROM suppliers WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("SELECT * FROM supplier_transactions")
    suspend fun getAllTransactionsOnce(): List<SupplierTransactionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllTransactions(txs: List<SupplierTransactionEntity>)

    @Query("DELETE FROM supplier_transactions WHERE id IN (:ids)")
    suspend fun deleteTransactionsByIds(ids: List<Long>)

    @Query("DELETE FROM supplier_transactions")
    suspend fun clearAllTransactions()

    @Query("DELETE FROM suppliers")
    suspend fun clearAll()
}

@Dao
interface ProductDao {
    @Query("SELECT * FROM products ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun getById(id: Long): ProductEntity?

    @Query("SELECT * FROM products")
    suspend fun getAllOnce(): List<ProductEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(product: ProductEntity): Long

    @Update
    suspend fun update(product: ProductEntity)

    @Delete
    suspend fun delete(product: ProductEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(products: List<ProductEntity>)

    @Query("DELETE FROM products WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM products")
    suspend fun clearAll()

    @Query("SELECT * FROM catalog_tags ORDER BY kind ASC, name ASC")
    fun observeCatalogTags(): Flow<List<CatalogTagEntity>>

    @Query("SELECT * FROM catalog_tags")
    suspend fun getAllTagsOnce(): List<CatalogTagEntity>

    @Query("SELECT * FROM catalog_tags WHERE id = :id LIMIT 1")
    suspend fun getTagById(id: Long): CatalogTagEntity?

    @Query("SELECT * FROM catalog_tags WHERE kind = :kind AND name = :name LIMIT 1")
    suspend fun findTag(kind: String, name: String): CatalogTagEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTag(tag: CatalogTagEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllTags(tags: List<CatalogTagEntity>)

    @Query("DELETE FROM catalog_tags WHERE id = :id")
    suspend fun deleteTagById(id: Long)

    @Query("DELETE FROM catalog_tags WHERE id IN (:ids)")
    suspend fun deleteTagsByIds(ids: List<Long>)

    @Query("UPDATE products SET category = '' WHERE category = :categoryName")
    suspend fun clearCategoryOnProducts(categoryName: String)

    @Query("UPDATE products SET brand = '' WHERE brand = :brandName")
    suspend fun clearBrandOnProducts(brandName: String)

    @Query("DELETE FROM catalog_tags")
    suspend fun clearAllTags()
}

@Dao
interface SaleDao {
    @Query("SELECT * FROM sales ORDER BY timestamp DESC, id DESC")
    fun observeAll(): Flow<List<SaleEntity>>

    @Query("SELECT * FROM sales")
    suspend fun getAllOnce(): List<SaleEntity>

    @Query("SELECT * FROM sales WHERE id = :id")
    suspend fun getById(id: Long): SaleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(sale: SaleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(sales: List<SaleEntity>)

    @Query("DELETE FROM sales WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM sales")
    suspend fun clearAll()
}

@Dao
interface OrderDao {
    @Query("SELECT * FROM orders ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<OrderEntity>>

    @Query("SELECT * FROM orders")
    suspend fun getAllOnce(): List<OrderEntity>

    @Query("SELECT * FROM orders WHERE id = :id")
    suspend fun getById(id: Long): OrderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(order: OrderEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(orders: List<OrderEntity>)

    @Update
    suspend fun update(order: OrderEntity)

    @Query("DELETE FROM orders WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM orders WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM orders")
    suspend fun clearAll()
}

@Dao
interface PurchaseDao {
    @Query("SELECT * FROM purchases ORDER BY timestamp DESC, id DESC")
    fun observeAll(): Flow<List<PurchaseEntity>>

    @Query("SELECT * FROM purchases WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PurchaseEntity?

    @Query("SELECT * FROM purchases")
    suspend fun getAllOnce(): List<PurchaseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(purchase: PurchaseEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(purchases: List<PurchaseEntity>)

    @Query("DELETE FROM purchases WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM purchases")
    suspend fun clearAll()
}

@Dao
interface StaffDao {
    @Query("SELECT * FROM staff ORDER BY joinedAt ASC")
    fun observeAllStaff(): Flow<List<StaffEntity>>

    @Query("SELECT * FROM staff WHERE id = :id LIMIT 1")
    suspend fun getStaffById(id: Long): StaffEntity?

    @Query("SELECT * FROM staff")
    suspend fun getAllStaffOnce(): List<StaffEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStaff(staff: StaffEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllStaff(staff: List<StaffEntity>)

    @Update
    suspend fun updateStaff(staff: StaffEntity)

    @Delete
    suspend fun deleteStaff(staff: StaffEntity)

    @Query("DELETE FROM staff WHERE id IN (:ids)")
    suspend fun deleteStaffByIds(ids: List<Long>)

    @Query("SELECT * FROM staff_attendance ORDER BY dateKey DESC")
    fun observeAllAttendance(): Flow<List<StaffAttendanceEntity>>

    @Query("SELECT * FROM staff_attendance")
    suspend fun getAllAttendanceOnce(): List<StaffAttendanceEntity>

    @Query("SELECT * FROM staff_attendance WHERE id = :id LIMIT 1")
    suspend fun getAttendanceById(id: Long): StaffAttendanceEntity?

    @Query("SELECT * FROM staff_attendance WHERE staffId = :staffId AND dateKey = :dateKey LIMIT 1")
    suspend fun getAttendance(staffId: Long, dateKey: String): StaffAttendanceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttendance(attendance: StaffAttendanceEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllAttendance(attendance: List<StaffAttendanceEntity>)

    @Query("DELETE FROM staff_attendance WHERE staffId = :staffId AND dateKey = :dateKey")
    suspend fun deleteAttendanceForDay(staffId: Long, dateKey: String)

    @Query("DELETE FROM staff_attendance WHERE id IN (:ids)")
    suspend fun deleteAttendanceByIds(ids: List<Long>)

    @Query("SELECT * FROM staff_advances ORDER BY timestamp DESC")
    fun observeAllAdvances(): Flow<List<StaffAdvanceEntity>>

    @Query("SELECT * FROM staff_advances WHERE id = :id LIMIT 1")
    suspend fun getAdvanceById(id: Long): StaffAdvanceEntity?

    @Query("SELECT * FROM staff_advances")
    suspend fun getAllAdvancesOnce(): List<StaffAdvanceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAdvance(advance: StaffAdvanceEntity): Long

    @Update
    suspend fun updateAdvance(advance: StaffAdvanceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllAdvances(advances: List<StaffAdvanceEntity>)

    @Query("DELETE FROM staff_advances WHERE id = :id")
    suspend fun deleteAdvanceById(id: Long)

    @Query("DELETE FROM staff_advances WHERE id IN (:ids)")
    suspend fun deleteAdvancesByIds(ids: List<Long>)

    @Query("SELECT * FROM staff_salary_payments ORDER BY paidAtTimestamp DESC")
    fun observeAllSalaryPayments(): Flow<List<StaffSalaryPaymentEntity>>

    @Query("SELECT * FROM staff_salary_payments")
    suspend fun getAllSalaryPaymentsOnce(): List<StaffSalaryPaymentEntity>

    @Query("SELECT * FROM staff_salary_payments WHERE id = :id LIMIT 1")
    suspend fun getSalaryPaymentById(id: Long): StaffSalaryPaymentEntity?

    @Query("SELECT * FROM staff_salary_payments WHERE staffId = :staffId AND yearMonth = :yearMonth LIMIT 1")
    suspend fun getSalaryPayment(staffId: Long, yearMonth: String): StaffSalaryPaymentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSalaryPayment(payment: StaffSalaryPaymentEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllSalaryPayments(payments: List<StaffSalaryPaymentEntity>)

    @Query("DELETE FROM staff_salary_payments WHERE id IN (:ids)")
    suspend fun deleteSalaryPaymentsByIds(ids: List<Long>)

    @Query("DELETE FROM staff_salary_payments")
    suspend fun clearSalaryPayments()

    @Query("DELETE FROM staff_attendance")
    suspend fun clearAttendance()

    @Query("DELETE FROM staff_advances")
    suspend fun clearAdvances()

    @Query("DELETE FROM staff")
    suspend fun clearStaff()
}

@Dao
interface NoteAndNotificationDao {
    @Query("SELECT * FROM business_notes ORDER BY isPinned DESC, updatedAt DESC")
    fun observeNotes(): Flow<List<BusinessNoteEntity>>

    @Query("SELECT * FROM business_notes")
    suspend fun getAllNotesOnce(): List<BusinessNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: BusinessNoteEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllNotes(notes: List<BusinessNoteEntity>)

    @Query("DELETE FROM business_notes WHERE id = :id")
    suspend fun deleteNoteById(id: Long)

    @Query("DELETE FROM business_notes WHERE id IN (:ids)")
    suspend fun deleteNotesByIds(ids: List<Long>)

    @Query("DELETE FROM business_notes")
    suspend fun clearNotes()

    @Query("SELECT * FROM app_notifications ORDER BY timestamp DESC")
    fun observeNotifications(): Flow<List<AppNotificationEntity>>

    @Query("SELECT * FROM app_notifications")
    suspend fun getAllNotificationsOnce(): List<AppNotificationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotification(notification: AppNotificationEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllNotifications(notifications: List<AppNotificationEntity>)

    @Query("UPDATE app_notifications SET isRead = 1")
    suspend fun markAllNotificationsRead()

    @Query("DELETE FROM app_notifications WHERE id IN (:ids)")
    suspend fun deleteNotificationsByIds(ids: List<Long>)

    @Query("SELECT * FROM business_notes WHERE id = :id LIMIT 1")
    suspend fun getNoteById(id: Long): BusinessNoteEntity?

    @Query("SELECT * FROM app_notifications WHERE id = :id LIMIT 1")
    suspend fun getNotificationById(id: Long): AppNotificationEntity?

    @Query("DELETE FROM app_notifications")
    suspend fun clearNotifications()
}

@Dao
interface PendingSyncOpDao {
    @Query("SELECT COUNT(*) FROM pending_sync_ops")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM pending_sync_ops")
    suspend fun getCountOnce(): Int

    @Query("SELECT * FROM pending_sync_ops ORDER BY updatedAt ASC")
    suspend fun getAllOnce(): List<PendingSyncOpEntity>

    @Query("SELECT * FROM pending_sync_ops WHERE collection = :collection")
    suspend fun getAllForCollectionOnce(collection: String): List<PendingSyncOpEntity>

    @Query("SELECT * FROM pending_sync_ops WHERE collection = :collection AND docId = :docId LIMIT 1")
    suspend fun getOp(collection: String, docId: Long): PendingSyncOpEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(op: PendingSyncOpEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(ops: List<PendingSyncOpEntity>)

    @Query("DELETE FROM pending_sync_ops WHERE collection = :collection AND docId = :docId AND updatedAt <= :expectedUpdatedAt")
    suspend fun deleteIfUnchanged(collection: String, docId: Long, expectedUpdatedAt: Long)

    @Query("DELETE FROM pending_sync_ops")
    suspend fun clearAll()
}
