package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONObject

class SmartFeaturesRepository(
    private val db: DragonDatabase,
    private val dragonRepo: DragonRepository
) {
    private val dao = db.smartFeaturesDao()
    private val productDao = db.productDao()
    private val customerDao = db.customerDao()
    private val orderDao = db.orderDao()
    private val noteDao = db.noteAndNotificationDao()
    private val staffDao = db.staffDao()
    private val saleDao = db.saleDao()

    val stockAdjustments: Flow<List<StockAdjustmentEntity>> = dao.observeStockAdjustments()
    val warehouseStocks: Flow<List<WarehouseStockEntity>> = dao.observeWarehouseStocks()
    val stockTransfers: Flow<List<StockTransferEntity>> = dao.observeStockTransfers()
    val paymentBreakdowns: Flow<List<PaymentBreakdownEntity>> = dao.observePaymentBreakdowns()
    val chequeInstallments: Flow<List<ChequeInstallmentEntity>> = dao.observeChequeInstallments()
    val trashItems: Flow<List<TrashItemEntity>> = dao.observeTrashItems()
    val bundles: Flow<List<ProductBundleEntity>> = dao.observeBundles()
    val messageTemplates: Flow<List<MessageTemplateEntity>> = dao.observeTemplates()
    val cashClosings: Flow<List<CashClosingEntity>> = dao.observeCashClosings()
    val marketSchedules: Flow<List<MarketScheduleEntity>> = dao.observeMarketSchedules()
    val parkedBills: Flow<List<ParkedBillEntity>> = dao.observeParkedBills()

    // ---- 1. Returns & Damage ----
    suspend fun recordStockAdjustment(
        kind: String,
        product: ProductEntity,
        quantity: Double,
        unitPrice: Double,
        party: CustomerEntity?,
        partyName: String,
        reason: String
    ) = withContext(Dispatchers.IO) {
        val qty = quantity.coerceAtLeast(0.0)
        if (qty <= 0.0) return@withContext
        val total = qty * unitPrice.coerceAtLeast(0.0)
        val now = System.currentTimeMillis()
        val delta = if (kind == StockAdjustmentKind.SALE_RETURN) qty else -qty
        val updatedStock = (product.stock + delta).coerceAtLeast(0.0)

        val adjId = UniqueIdGenerator.nextId()
        db.withTransaction {
            dao.insertStockAdjustment(
                StockAdjustmentEntity(
                    id = adjId,
                    kind = kind,
                    productId = product.id,
                    productName = product.name,
                    partyId = party?.id,
                    partyName = party?.name ?: partyName.trim(),
                    quantity = qty,
                    unitPrice = unitPrice.coerceAtLeast(0.0),
                    totalAmount = total,
                    reason = reason.trim(),
                    timestamp = now
                )
            )
            dragonRepo.saveProduct(product.copy(stock = updatedStock, updatedAt = now))
        }
        dragonRepo.queueStockAdjustmentUpsertAndFlush(adjId)
        if (kind == StockAdjustmentKind.SALE_RETURN && party != null && total > 0.005) {
            dragonRepo.addLedgerEntry(
                customerId = party.id,
                type = LedgerType.PAYMENT,
                saleAmount = 0.0,
                depositAmount = total,
                description = "পণ্য ফেরত (${product.name} × ${qty.toInt()}): ${reason.ifBlank { "সেলস রিটার্ন" }}",
                paymentMethod = "রিটার্ন",
                timestamp = now
            )
        }
    }

    suspend fun deleteStockAdjustment(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteStockAdjustment(id)
        dragonRepo.queueStockAdjustmentDeleteAndFlush(id)
    }

    // ---- 2. Wholesale Price & Credit Limit ----
    suspend fun updateProductWholesalePrice(product: ProductEntity, wholesalePrice: Double) =
        withContext(Dispatchers.IO) {
            dragonRepo.saveProduct(
                product.copy(
                    wholesalePrice = wholesalePrice.coerceAtLeast(0.0),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

    suspend fun updateCustomerCreditLimit(customer: CustomerEntity, creditLimit: Double) =
        withContext(Dispatchers.IO) {
            dragonRepo.updateCustomer(customer.copy(creditLimit = creditLimit.coerceAtLeast(0.0)))
        }

    // ---- 3. Multi-Warehouse Stock & Transfer ----
    suspend fun setWarehouseStock(
        warehouseName: String,
        product: ProductEntity,
        quantity: Double
    ) = withContext(Dispatchers.IO) {
        val cleanName = warehouseName.trim()
        if (cleanName.isEmpty()) return@withContext
        val existing = dao.getWarehouseStock(cleanName, product.id)
        val stockId = existing?.id ?: UniqueIdGenerator.nextId()
        dao.upsertWarehouseStock(
            WarehouseStockEntity(
                id = stockId,
                warehouseName = cleanName,
                productId = product.id,
                productName = product.name,
                quantity = quantity.coerceAtLeast(0.0),
                updatedAt = System.currentTimeMillis()
            )
        )
        dragonRepo.queueWarehouseStockUpsertAndFlush(stockId)
    }

    suspend fun transferWarehouseStock(
        product: ProductEntity,
        fromWarehouse: String,
        toWarehouse: String,
        quantity: Double,
        note: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val from = fromWarehouse.trim()
        val to = toWarehouse.trim()
        if (from.isEmpty() || to.isEmpty() || from.equals(to, ignoreCase = true) || quantity <= 0.0) {
            return@withContext Result.failure(IllegalArgumentException("সঠিক গোডাউন ও পরিমাণ দিন"))
        }
        val sourceRow = dao.getWarehouseStock(from, product.id)
        val available = sourceRow?.quantity ?: 0.0
        if (available < quantity) {
            return@withContext Result.failure(IllegalStateException("\"$from\" এ পর্যাপ্ত স্টক নেই (আছে: $available)"))
        }
        val now = System.currentTimeMillis()
        var destId = 0L
        val transferId = UniqueIdGenerator.nextId()
        db.withTransaction {
            val destRow = dao.getWarehouseStock(to, product.id)
            destId = destRow?.id ?: UniqueIdGenerator.nextId()
            dao.upsertWarehouseStock(
                sourceRow!!.copy(quantity = (available - quantity).coerceAtLeast(0.0), updatedAt = now)
            )
            dao.upsertWarehouseStock(
                WarehouseStockEntity(
                    id = destId,
                    warehouseName = to,
                    productId = product.id,
                    productName = product.name,
                    quantity = (destRow?.quantity ?: 0.0) + quantity,
                    updatedAt = now
                )
            )
            dao.insertStockTransfer(
                StockTransferEntity(
                    id = transferId,
                    productId = product.id,
                    productName = product.name,
                    fromWarehouse = from,
                    toWarehouse = to,
                    quantity = quantity,
                    note = note.trim(),
                    timestamp = now
                )
            )
        }
        dragonRepo.queueWarehouseTransferOpsAndFlush(listOf(sourceRow!!.id, destId), transferId)
        Result.success(Unit)
    }

    // ---- 4. Split Payment & MFS Breakdown ----
    suspend fun addPaymentBreakdown(
        partyName: String,
        direction: String,
        cash: Double,
        bkash: Double,
        nagad: Double,
        bank: Double,
        referenceNote: String
    ) = withContext(Dispatchers.IO) {
        val c = cash.coerceAtLeast(0.0)
        val b = bkash.coerceAtLeast(0.0)
        val n = nagad.coerceAtLeast(0.0)
        val bk = bank.coerceAtLeast(0.0)
        val total = c + b + n + bk
        if (total <= 0.0) return@withContext
        val id = UniqueIdGenerator.nextId()
        dao.insertPaymentBreakdown(
            PaymentBreakdownEntity(
                id = id,
                partyName = partyName.trim().ifBlank { "সাধারণ" },
                direction = direction,
                cashAmount = c,
                bkashAmount = b,
                nagadAmount = n,
                bankAmount = bk,
                totalAmount = total,
                referenceNote = referenceNote.trim(),
                timestamp = System.currentTimeMillis()
            )
        )
        dragonRepo.queuePaymentBreakdownUpsertAndFlush(id)
    }

    suspend fun deletePaymentBreakdown(id: Long) = withContext(Dispatchers.IO) {
        dao.deletePaymentBreakdown(id)
        dragonRepo.queuePaymentBreakdownDeleteAndFlush(id)
    }

    // ---- 5. Cheque & Installment Tracker ----
    suspend fun addChequeOrInstallment(
        kind: String,
        partyName: String,
        phone: String,
        amount: Double,
        bankOrNote: String,
        dueDateMillis: Long
    ) = withContext(Dispatchers.IO) {
        if (partyName.isBlank() || amount <= 0.0) return@withContext
        val id = UniqueIdGenerator.nextId()
        dao.insertChequeInstallment(
            ChequeInstallmentEntity(
                id = id,
                kind = kind,
                partyName = partyName.trim(),
                phone = phone.trim(),
                amount = amount.coerceAtLeast(0.0),
                paidAmount = 0.0,
                bankOrNote = bankOrNote.trim(),
                dueDateMillis = dueDateMillis,
                status = ChequeStatus.PENDING,
                timestamp = System.currentTimeMillis()
            )
        )
        dragonRepo.queueChequeInstallmentUpsertAndFlush(id)
    }

    suspend fun recordChequePayment(id: Long, payNow: Double) = withContext(Dispatchers.IO) {
        val item = dao.getChequeInstallmentById(id) ?: return@withContext
        val newPaid = (item.paidAmount + payNow.coerceAtLeast(0.0)).coerceAtMost(item.amount)
        val newStatus = if (newPaid + 0.005 >= item.amount) ChequeStatus.CLEARED else ChequeStatus.PENDING
        dao.updateChequeInstallment(item.copy(paidAmount = newPaid, status = newStatus))
        dragonRepo.queueChequeInstallmentUpsertAndFlush(id)
    }

    suspend fun updateChequeStatus(id: Long, status: String) = withContext(Dispatchers.IO) {
        val item = dao.getChequeInstallmentById(id) ?: return@withContext
        val paid = if (status == ChequeStatus.CLEARED) item.amount else item.paidAmount
        dao.updateChequeInstallment(item.copy(status = status, paidAmount = paid))
        dragonRepo.queueChequeInstallmentUpsertAndFlush(id)
    }

    suspend fun deleteChequeInstallment(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteChequeInstallment(id)
        dragonRepo.queueChequeInstallmentDeleteAndFlush(id)
    }

    // ---- 6. 30-Day Recycle Bin (Trash) ----
    suspend fun purgeExpiredTrash() = withContext(Dispatchers.IO) {
        val thirtyDaysMs = 30L * 24L * 60L * 60L * 1000L
        val cutoff = System.currentTimeMillis() - thirtyDaysMs
        val expiredIds = dao.getExpiredTrashIds(cutoff)
        dao.purgeExpiredTrash(cutoff)
        dragonRepo.queueTrashItemsDeleteAndFlush(expiredIds)
    }

    suspend fun restoreTrashItem(item: TrashItemEntity): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val obj = JSONObject(item.payloadJson)
            when (item.entityType) {
                TrashEntityType.CUSTOMER -> {
                    val custId = dragonRepo.addCustomer(
                        name = obj.optString("name", item.displayTitle),
                        phone = obj.optString("phone", ""),
                        address = obj.optString("address", ""),
                        openingBalance = obj.optDouble("currentBalance", 0.0),
                        marketArea = obj.optString("marketArea", ""),
                        locationUrl = obj.optString("locationUrl", "")
                    )
                    val creditLimit = obj.optDouble("creditLimit", 0.0)
                    val promised = if (obj.has("promisedPayDateMillis")) obj.optLong("promisedPayDateMillis") else null
                    if (creditLimit > 0.0 || promised != null) {
                        val created = customerDao.getById(custId)
                        if (created != null) {
                            dragonRepo.updateCustomer(
                                created.copy(
                                    creditLimit = creditLimit.coerceAtLeast(0.0),
                                    promisedPayDateMillis = promised
                                )
                            )
                        }
                    }
                }
                TrashEntityType.PRODUCT -> {
                    dragonRepo.saveProduct(
                        ProductEntity(
                            name = obj.optString("name", item.displayTitle),
                            category = obj.optString("category", ""),
                            brand = obj.optString("brand", ""),
                            stockUnit = obj.optString("stockUnit", "পিস"),
                            purchasePrice = obj.optDouble("purchasePrice", 0.0),
                            sellingPrice = obj.optDouble("sellingPrice", 0.0),
                            wholesalePrice = obj.optDouble("wholesalePrice", 0.0),
                            stock = obj.optDouble("stock", 0.0),
                            details = obj.optString("details", ""),
                            barcode = obj.optString("barcode", ""),
                            photoPath = obj.optString("photoPath", "")
                        )
                    )
                }
                TrashEntityType.ORDER -> {
                    val items = LineItemDto.fromJson(obj.optString("itemsJson", "[]"))
                    dragonRepo.createOrder(
                        customer = null,
                        customerName = obj.optString("customerName", item.displayTitle),
                        customerPhone = obj.optString("customerPhone", ""),
                        deliveryAddress = obj.optString("deliveryAddress", ""),
                        deliveryDateMillis = obj.optLong("deliveryDateMillis", System.currentTimeMillis()),
                        items = items,
                        notes = obj.optString("notes", "")
                    )
                }
                TrashEntityType.NOTE -> {
                    dragonRepo.addNote(
                        title = obj.optString("title", item.displayTitle),
                        content = obj.optString("content", ""),
                        tag = obj.optString("tag", "সাধারণ"),
                        isPinned = obj.optBoolean("isPinned", false),
                        timestamp = obj.optLong("updatedAt", System.currentTimeMillis())
                    )
                }
                TrashEntityType.STAFF -> {
                    dragonRepo.addStaff(
                        name = obj.optString("name", item.displayTitle),
                        role = obj.optString("role", "বিক্রয়কর্মী"),
                        phone = obj.optString("phone", ""),
                        monthlySalary = obj.optDouble("monthlySalary", 12000.0)
                    )
                }
            }
            dao.deleteTrashItem(item.id)
            dragonRepo.queueTrashItemDeleteAndFlush(item.id)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteTrashItemPermanently(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteTrashItem(id)
        dragonRepo.queueTrashItemDeleteAndFlush(id)
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        val allIds = dao.getAllTrashItemsOnce().map { it.id }
        dao.clearAllTrash()
        dragonRepo.queueTrashItemsDeleteAndFlush(allIds)
    }

    // ---- 7. Product Bundles / Set Sale ----
    suspend fun saveBundle(
        name: String,
        sellingPrice: Double,
        components: List<BundleComponentDto>,
        description: String
    ) = withContext(Dispatchers.IO) {
        if (name.isBlank() || components.isEmpty()) return@withContext
        val id = UniqueIdGenerator.nextId()
        dao.insertBundle(
            ProductBundleEntity(
                id = id,
                name = name.trim(),
                sellingPrice = sellingPrice.coerceAtLeast(0.0),
                itemsJson = BundleComponentDto.toJson(components),
                description = description.trim(),
                createdAt = System.currentTimeMillis()
            )
        )
        dragonRepo.queueProductBundleUpsertAndFlush(id)
    }

    suspend fun deleteBundle(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteBundle(id)
        dragonRepo.queueProductBundleDeleteAndFlush(id)
    }

    suspend fun sellBundle(
        bundle: ProductBundleEntity,
        setCount: Int,
        customer: CustomerEntity?,
        paidAmount: Double
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val count = setCount.coerceAtLeast(1)
        val components = BundleComponentDto.fromJson(bundle.itemsJson)
        if (components.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("বান্ডেলে কোনো পণ্য নেই"))
        }
        val lineItems = mutableListOf<LineItemDto>()
        val total = bundle.sellingPrice * count
        for (comp in components) {
            val qty = comp.quantity * count
            val unitRate = if (total > 0 && components.size == 1) total / qty else 0.0
            lineItems.add(
                LineItemDto(
                    productId = comp.productId,
                    productName = "${comp.productName} (${bundle.name})",
                    unit = comp.unit,
                    rate = unitRate,
                    quantity = qty,
                    total = if (components.size == 1) total else 0.0
                )
            )
        }
        dragonRepo.completeSale(
            customer = customer,
            items = lineItems,
            discount = 0.0,
            paidAmount = paidAmount.coerceIn(0.0, total),
            timestamp = System.currentTimeMillis()
        )
        Result.success(Unit)
    }

    // ---- 8. SMS / Message Templates ----
    suspend fun seedDefaultTemplatesIfEmpty() = withContext(Dispatchers.IO) {
        if (dao.getTemplateCount() > 0) return@withContext
        val now = System.currentTimeMillis()
        val seeded = listOf(
            MessageTemplateEntity(
                id = UniqueIdGenerator.nextId(),
                title = "বকেয়া তাগাদা",
                category = "বকেয়া",
                body = "আসসালামু আলাইকুম {name}, {shop}-এ আপনার বর্তমান বকেয়া {balance} টাকা। অনুগ্রহ করে সুবিধামতো পরিশোধ করবেন। ধন্যবাদ।",
                updatedAt = now
            ),
            MessageTemplateEntity(
                id = UniqueIdGenerator.nextId(),
                title = "বিল নিশ্চিতকরণ",
                category = "বিক্রি",
                body = "প্রিয় {name}, {shop} থেকে ক্রয়ের জন্য আন্তরিক ধন্যবাদ। বর্তমান ব্যালেন্স: {balance} টাকা। যেকোনো প্রয়োজনে যোগাযোগ করুন।",
                updatedAt = now
            ),
            MessageTemplateEntity(
                id = UniqueIdGenerator.nextId(),
                title = "অর্ডার ডেলিভারি",
                category = "অর্ডার",
                body = "আসসালামু আলাইকুম {name}, আপনার অর্ডার ডেলিভারির জন্য প্রস্তুত হয়েছে। শীঘ্রই পৌঁছে দেওয়া হবে — {shop}।",
                updatedAt = now
            ),
            MessageTemplateEntity(
                id = UniqueIdGenerator.nextId(),
                title = "ঈদ ও উৎসব শুভেচ্ছা",
                category = "শুভেচ্ছা",
                body = "আসসালামু আলাইকুম {name}, আপনাকে ও আপনার পরিবারকে জানাই আন্তরিক শুভেচ্ছা ও ভালোবাসা! সবসময় পাশে থাকার জন্য ধন্যবাদ — {shop}।",
                updatedAt = now
            )
        )
        dao.insertAllTemplates(seeded)
        dragonRepo.queueMessageTemplatesUpsertAndFlush(seeded.map { it.id })
    }

    suspend fun saveTemplate(id: Long = 0L, title: String, category: String, body: String) =
        withContext(Dispatchers.IO) {
            if (title.isBlank() || body.isBlank()) return@withContext
            val resolvedId = if (id == 0L) UniqueIdGenerator.nextId() else id
            dao.insertTemplate(
                MessageTemplateEntity(
                    id = resolvedId,
                    title = title.trim(),
                    category = category.trim().ifBlank { "সাধারণ" },
                    body = body.trim(),
                    updatedAt = System.currentTimeMillis()
                )
            )
            dragonRepo.queueMessageTemplateUpsertAndFlush(resolvedId)
        }

    suspend fun deleteTemplate(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteTemplate(id)
        dragonRepo.queueMessageTemplateDeleteAndFlush(id)
    }

    // ---- 9. Receipt Scanner Import ----
    suspend fun importScannedReceiptAsPurchase(
        result: com.example.ai.ScannedReceiptResult
    ): Int = withContext(Dispatchers.IO) {
        val allProducts = productDao.getAllOnce()
        var importedCount = 0
        for (item in result.items) {
            val existing = allProducts.firstOrNull {
                it.name.equals(item.name, ignoreCase = true) ||
                    it.name.contains(item.name, ignoreCase = true)
            }
            val productId = existing?.id ?: dragonRepo.saveProduct(
                ProductEntity(
                    name = item.name,
                    category = "স্ক্যানড পণ্য",
                    brand = "",
                    stockUnit = "পিস",
                    purchasePrice = item.unitPrice,
                    sellingPrice = item.unitPrice,
                    stock = 0.0
                )
            )
            dragonRepo.recordPurchase(
                productId = productId,
                quantity = item.quantity,
                unitCost = item.unitPrice,
                supplierName = result.partyName,
                note = "রসিদ স্ক্যান (${result.dateText.ifBlank { "আজ" }})"
            )
            importedCount++
        }
        importedCount
    }

    // ---- 10. Day-End Cash Closing ----
    suspend fun saveCashClosing(closing: CashClosingEntity) = withContext(Dispatchers.IO) {
        val id = if (closing.id == 0L) UniqueIdGenerator.nextId() else closing.id
        dao.insertCashClosing(closing.copy(id = id))
        dragonRepo.queueCashClosingUpsertAndFlush(id)
    }

    suspend fun deleteCashClosing(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteCashClosing(id)
        dragonRepo.queueCashClosingDeleteAndFlush(id)
    }

    // ---- 11. Product Barcode ----
    suspend fun updateProductBarcode(product: ProductEntity, barcode: String) = withContext(Dispatchers.IO) {
        dragonRepo.saveProduct(
            product.copy(
                barcode = barcode.trim(),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    // ---- 12. Area-wise Market Off-day & Haat Schedule ----
    suspend fun saveMarketSchedule(schedule: MarketScheduleEntity) = withContext(Dispatchers.IO) {
        if (schedule.areaName.isBlank()) return@withContext
        val id = if (schedule.id == 0L) UniqueIdGenerator.nextId() else schedule.id
        dao.upsertMarketSchedule(
            schedule.copy(
                id = id,
                areaName = schedule.areaName.trim(),
                subLocation = schedule.subLocation.trim(),
                offDays = MarketWeekdays.serializeCodes(MarketWeekdays.parseCodes(schedule.offDays)),
                haatDays = MarketWeekdays.serializeCodes(MarketWeekdays.parseCodes(schedule.haatDays)),
                haatTimeOrNote = schedule.haatTimeOrNote.trim(),
                updatedAt = System.currentTimeMillis()
            )
        )
        dragonRepo.queueMarketScheduleUpsertAndFlush(id)
    }

    suspend fun deleteMarketSchedule(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteMarketSchedule(id)
        dragonRepo.queueMarketScheduleDeleteAndFlush(id)
    }

    // ---- 13. Parked / Held POS Bills (#186) ----
    suspend fun saveParkedBill(bill: ParkedBillEntity): Long = withContext(Dispatchers.IO) {
        val id = if (bill.id == 0L) UniqueIdGenerator.nextId() else bill.id
        dao.upsertParkedBill(
            bill.copy(
                id = id,
                label = bill.label.ifBlank { "হোল্ড বিল" }.trim(),
                customerName = bill.customerName.trim(),
                customerPhone = bill.customerPhone.trim(),
                note = bill.note.trim(),
                discount = bill.discount.coerceAtLeast(0.0),
                paidAmount = bill.paidAmount.coerceAtLeast(0.0),
                totalAmount = bill.totalAmount.coerceAtLeast(0.0),
                createdAt = if (bill.createdAt > 0L) bill.createdAt else System.currentTimeMillis()
            )
        )
        dragonRepo.queueParkedBillUpsertAndFlush(id)
        id
    }

    suspend fun deleteParkedBill(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteParkedBill(id)
        dragonRepo.queueParkedBillDeleteAndFlush(id)
    }
}

