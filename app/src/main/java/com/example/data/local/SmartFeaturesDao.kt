package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SmartFeaturesDao {
    // 1. Stock Adjustments (Returns & Damages)
    @Query("SELECT * FROM stock_adjustments ORDER BY timestamp DESC, id DESC")
    fun observeStockAdjustments(): Flow<List<StockAdjustmentEntity>>

    @Query("SELECT * FROM stock_adjustments")
    suspend fun getAllStockAdjustmentsOnce(): List<StockAdjustmentEntity>

    @Query("SELECT * FROM stock_adjustments WHERE id = :id LIMIT 1")
    suspend fun getStockAdjustmentById(id: Long): StockAdjustmentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStockAdjustment(item: StockAdjustmentEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllStockAdjustments(list: List<StockAdjustmentEntity>)

    @Query("DELETE FROM stock_adjustments WHERE id = :id")
    suspend fun deleteStockAdjustment(id: Long)

    @Query("DELETE FROM stock_adjustments WHERE id IN (:ids)")
    suspend fun deleteStockAdjustmentsByIds(ids: List<Long>)

    @Query("DELETE FROM stock_adjustments")
    suspend fun clearAllStockAdjustments()

    // 2. Multi-Warehouse Stock & Transfers
    @Query("SELECT * FROM warehouse_stock ORDER BY warehouseName ASC, productName ASC")
    fun observeWarehouseStocks(): Flow<List<WarehouseStockEntity>>

    @Query("SELECT * FROM warehouse_stock WHERE warehouseName = :warehouse AND productId = :productId LIMIT 1")
    suspend fun getWarehouseStock(warehouse: String, productId: Long): WarehouseStockEntity?

    @Query("SELECT * FROM warehouse_stock")
    suspend fun getAllWarehouseStocksOnce(): List<WarehouseStockEntity>

    @Query("SELECT * FROM warehouse_stock WHERE id = :id LIMIT 1")
    suspend fun getWarehouseStockById(id: Long): WarehouseStockEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWarehouseStock(stock: WarehouseStockEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllWarehouseStocks(list: List<WarehouseStockEntity>)

    @Query("DELETE FROM warehouse_stock WHERE id = :id")
    suspend fun deleteWarehouseStock(id: Long)

    @Query("DELETE FROM warehouse_stock WHERE id IN (:ids)")
    suspend fun deleteWarehouseStocksByIds(ids: List<Long>)

    @Query("DELETE FROM warehouse_stock")
    suspend fun clearAllWarehouseStocks()

    @Query("SELECT * FROM stock_transfers ORDER BY timestamp DESC, id DESC")
    fun observeStockTransfers(): Flow<List<StockTransferEntity>>

    @Query("SELECT * FROM stock_transfers")
    suspend fun getAllStockTransfersOnce(): List<StockTransferEntity>

    @Query("SELECT * FROM stock_transfers WHERE id = :id LIMIT 1")
    suspend fun getStockTransferById(id: Long): StockTransferEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStockTransfer(transfer: StockTransferEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllStockTransfers(list: List<StockTransferEntity>)

    @Query("DELETE FROM stock_transfers WHERE id IN (:ids)")
    suspend fun deleteStockTransfersByIds(ids: List<Long>)

    @Query("DELETE FROM stock_transfers")
    suspend fun clearAllStockTransfers()

    // 3. Split Payment / MFS Breakdown
    @Query("SELECT * FROM payment_breakdowns ORDER BY timestamp DESC, id DESC")
    fun observePaymentBreakdowns(): Flow<List<PaymentBreakdownEntity>>

    @Query("SELECT * FROM payment_breakdowns")
    suspend fun getAllPaymentBreakdownsOnce(): List<PaymentBreakdownEntity>

    @Query("SELECT * FROM payment_breakdowns WHERE id = :id LIMIT 1")
    suspend fun getPaymentBreakdownById(id: Long): PaymentBreakdownEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPaymentBreakdown(entry: PaymentBreakdownEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllPaymentBreakdowns(list: List<PaymentBreakdownEntity>)

    @Query("DELETE FROM payment_breakdowns WHERE id = :id")
    suspend fun deletePaymentBreakdown(id: Long)

    @Query("DELETE FROM payment_breakdowns WHERE id IN (:ids)")
    suspend fun deletePaymentBreakdownsByIds(ids: List<Long>)

    @Query("DELETE FROM payment_breakdowns")
    suspend fun clearAllPaymentBreakdowns()

    // 4. Cheque & Installment Tracker
    @Query("SELECT * FROM cheque_installments ORDER BY status DESC, dueDateMillis ASC")
    fun observeChequeInstallments(): Flow<List<ChequeInstallmentEntity>>

    @Query("SELECT * FROM cheque_installments")
    suspend fun getAllChequeInstallmentsOnce(): List<ChequeInstallmentEntity>

    @Query("SELECT * FROM cheque_installments WHERE id = :id LIMIT 1")
    suspend fun getChequeInstallmentById(id: Long): ChequeInstallmentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChequeInstallment(item: ChequeInstallmentEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllChequeInstallments(list: List<ChequeInstallmentEntity>)

    @Update
    suspend fun updateChequeInstallment(item: ChequeInstallmentEntity)

    @Query("DELETE FROM cheque_installments WHERE id = :id")
    suspend fun deleteChequeInstallment(id: Long)

    @Query("DELETE FROM cheque_installments WHERE id IN (:ids)")
    suspend fun deleteChequeInstallmentsByIds(ids: List<Long>)

    @Query("DELETE FROM cheque_installments")
    suspend fun clearAllChequeInstallments()

    // 5. 30-Day Recycle Bin (Trash)
    @Query("SELECT * FROM trash_items ORDER BY deletedAtMillis DESC")
    fun observeTrashItems(): Flow<List<TrashItemEntity>>

    @Query("SELECT * FROM trash_items")
    suspend fun getAllTrashItemsOnce(): List<TrashItemEntity>

    @Query("SELECT * FROM trash_items WHERE id = :id LIMIT 1")
    suspend fun getTrashItemById(id: Long): TrashItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrashItem(item: TrashItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllTrashItems(list: List<TrashItemEntity>)

    @Query("DELETE FROM trash_items WHERE id = :id")
    suspend fun deleteTrashItem(id: Long)

    @Query("DELETE FROM trash_items WHERE id IN (:ids)")
    suspend fun deleteTrashItemsByIds(ids: List<Long>)

    @Query("DELETE FROM trash_items WHERE deletedAtMillis < :cutoffMillis")
    suspend fun purgeExpiredTrash(cutoffMillis: Long)

    @Query("SELECT id FROM trash_items WHERE deletedAtMillis < :cutoffMillis")
    suspend fun getExpiredTrashIds(cutoffMillis: Long): List<Long>

    @Query("DELETE FROM trash_items")
    suspend fun clearAllTrash()

    // 6. Product Bundles / Sets
    @Query("SELECT * FROM product_bundles ORDER BY createdAt DESC")
    fun observeBundles(): Flow<List<ProductBundleEntity>>

    @Query("SELECT * FROM product_bundles")
    suspend fun getAllBundlesOnce(): List<ProductBundleEntity>

    @Query("SELECT * FROM product_bundles WHERE id = :id LIMIT 1")
    suspend fun getBundleById(id: Long): ProductBundleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBundle(bundle: ProductBundleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllBundles(list: List<ProductBundleEntity>)

    @Query("DELETE FROM product_bundles WHERE id = :id")
    suspend fun deleteBundle(id: Long)

    @Query("DELETE FROM product_bundles WHERE id IN (:ids)")
    suspend fun deleteBundlesByIds(ids: List<Long>)

    @Query("DELETE FROM product_bundles")
    suspend fun clearAllBundles()

    // 7. Custom SMS Templates
    @Query("SELECT * FROM message_templates ORDER BY updatedAt DESC")
    fun observeTemplates(): Flow<List<MessageTemplateEntity>>

    @Query("SELECT * FROM message_templates")
    suspend fun getAllTemplatesOnce(): List<MessageTemplateEntity>

    @Query("SELECT * FROM message_templates WHERE id = :id LIMIT 1")
    suspend fun getTemplateById(id: Long): MessageTemplateEntity?

    @Query("SELECT COUNT(*) FROM message_templates")
    suspend fun getTemplateCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTemplate(template: MessageTemplateEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllTemplates(templates: List<MessageTemplateEntity>)

    @Query("DELETE FROM message_templates WHERE id = :id")
    suspend fun deleteTemplate(id: Long)

    @Query("DELETE FROM message_templates WHERE id IN (:ids)")
    suspend fun deleteTemplatesByIds(ids: List<Long>)

    @Query("DELETE FROM message_templates")
    suspend fun clearAllTemplates()

    // 8. Day-End Cash Closing
    @Query("SELECT * FROM cash_closings ORDER BY timestamp DESC, id DESC")
    fun observeCashClosings(): Flow<List<CashClosingEntity>>

    @Query("SELECT * FROM cash_closings")
    suspend fun getAllCashClosingsOnce(): List<CashClosingEntity>

    @Query("SELECT * FROM cash_closings WHERE id = :id LIMIT 1")
    suspend fun getCashClosingById(id: Long): CashClosingEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCashClosing(closing: CashClosingEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllCashClosings(list: List<CashClosingEntity>)

    @Query("DELETE FROM cash_closings WHERE id = :id")
    suspend fun deleteCashClosing(id: Long)

    @Query("DELETE FROM cash_closings WHERE id IN (:ids)")
    suspend fun deleteCashClosingsByIds(ids: List<Long>)

    @Query("DELETE FROM cash_closings")
    suspend fun clearAllCashClosings()

    // 9. Area-wise Market Off-day & Haat Schedule
    @Query("SELECT * FROM market_schedules ORDER BY areaName COLLATE NOCASE ASC, id DESC")
    fun observeMarketSchedules(): Flow<List<MarketScheduleEntity>>

    @Query("SELECT * FROM market_schedules")
    suspend fun getAllMarketSchedulesOnce(): List<MarketScheduleEntity>

    @Query("SELECT * FROM market_schedules WHERE id = :id LIMIT 1")
    suspend fun getMarketScheduleById(id: Long): MarketScheduleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMarketSchedule(schedule: MarketScheduleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllMarketSchedules(list: List<MarketScheduleEntity>)

    @Query("DELETE FROM market_schedules WHERE id = :id")
    suspend fun deleteMarketSchedule(id: Long)

    @Query("DELETE FROM market_schedules WHERE id IN (:ids)")
    suspend fun deleteMarketSchedulesByIds(ids: List<Long>)

    @Query("DELETE FROM market_schedules")
    suspend fun clearAllMarketSchedules()

    // 10. Parked / Held POS Bills (#186)
    @Query("SELECT * FROM parked_bills ORDER BY createdAt DESC, id DESC")
    fun observeParkedBills(): Flow<List<ParkedBillEntity>>

    @Query("SELECT * FROM parked_bills")
    suspend fun getAllParkedBillsOnce(): List<ParkedBillEntity>

    @Query("SELECT * FROM parked_bills WHERE id = :id LIMIT 1")
    suspend fun getParkedBillById(id: Long): ParkedBillEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertParkedBill(bill: ParkedBillEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllParkedBills(list: List<ParkedBillEntity>)

    @Query("DELETE FROM parked_bills WHERE id = :id")
    suspend fun deleteParkedBill(id: Long)

    @Query("DELETE FROM parked_bills WHERE id IN (:ids)")
    suspend fun deleteParkedBillsByIds(ids: List<Long>)

    @Query("DELETE FROM parked_bills")
    suspend fun clearAllParkedBills()
}

