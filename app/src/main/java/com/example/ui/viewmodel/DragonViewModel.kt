package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.*
import com.example.data.repository.DragonRepository
import com.example.util.BengaliFormat
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class DashboardSummary(
    val customerCount: Int = 0,
    val totalCreditSales: Double = 0.0,
    val totalCashSales: Double = 0.0,
    val totalCollections: Double = 0.0,
    val totalPayable: Double = 0.0,
    val totalReceivable: Double = 0.0,
    val pendingOrdersCount: Int = 0,
    val deliveredOrdersCount: Int = 0,
    val unreadNotificationsCount: Int = 0,
    val lowStockCount: Int = 0
)

class DragonViewModel(
    val repository: DragonRepository,
    private val user: FirebaseUser,
    private val imageCompressor: suspend (Uri) -> String?,
    private val themeImageCompressor: suspend (Uri) -> String? = imageCompressor
) : ViewModel() {

    val settings: StateFlow<ShopSettings> = repository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ShopSettings())

    val customers: StateFlow<List<CustomerEntity>> = repository.customers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allLedgerEntries: StateFlow<List<LedgerEntryEntity>> = repository.allLedgerEntries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val suppliers: StateFlow<List<SupplierEntity>> = repository.suppliers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val supplierTransactions: StateFlow<List<SupplierTransactionEntity>> = repository.supplierTransactions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val products: StateFlow<List<ProductEntity>> = repository.products
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val catalogTags: StateFlow<List<CatalogTagEntity>> = repository.catalogTags
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sales: StateFlow<List<SaleEntity>> = repository.sales
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val orders: StateFlow<List<OrderEntity>> = repository.orders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val purchases: StateFlow<List<PurchaseEntity>> = repository.purchases
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val staffList: StateFlow<List<StaffEntity>> = repository.staffList
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val staffAttendance: StateFlow<List<StaffAttendanceEntity>> = repository.staffAttendance
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val staffAdvances: StateFlow<List<StaffAdvanceEntity>> = repository.staffAdvances
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notes: StateFlow<List<BusinessNoteEntity>> = repository.notes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notifications: StateFlow<List<AppNotificationEntity>> = repository.notifications
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    val summary: StateFlow<DashboardSummary> = combine(
        customers,
        sales,
        allLedgerEntries,
        suppliers,
        orders,
        notifications,
        products
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val custList = values[0] as List<CustomerEntity>
        @Suppress("UNCHECKED_CAST")
        val saleList = values[1] as List<SaleEntity>
        @Suppress("UNCHECKED_CAST")
        val ledgerList = values[2] as List<LedgerEntryEntity>
        @Suppress("UNCHECKED_CAST")
        val supList = values[3] as List<SupplierEntity>
        @Suppress("UNCHECKED_CAST")
        val orderList = values[4] as List<OrderEntity>
        @Suppress("UNCHECKED_CAST")
        val notifList = values[5] as List<AppNotificationEntity>
        @Suppress("UNCHECKED_CAST")
        val prodList = values[6] as List<ProductEntity>

        val creditSales = saleList.filter { it.dueAmount > 0.005 }.sumOf { it.grandTotal }
        val cashSales = saleList.filter { it.dueAmount <= 0.005 }.sumOf { it.grandTotal }
        val collections = ledgerList.sumOf { it.depositAmount }

        val customerReceivable = custList.filter { it.currentBalance > 0.005 }.sumOf { it.currentBalance }
        val customerAdvancePayable = custList.filter { it.currentBalance < -0.005 }.sumOf { -it.currentBalance }
        val supplierReceivable = supList.sumOf { it.receivableAmount }
        val supplierPayable = supList.sumOf { it.payableAmount }

        DashboardSummary(
            customerCount = custList.size,
            totalCreditSales = creditSales,
            totalCashSales = cashSales,
            totalCollections = collections,
            totalPayable = supplierPayable + customerAdvancePayable,
            totalReceivable = customerReceivable + supplierReceivable,
            pendingOrdersCount = orderList.count { it.status == "PENDING" },
            deliveredOrdersCount = orderList.count { it.status == "DELIVERED" },
            unreadNotificationsCount = notifList.count { !it.isRead },
            lowStockCount = prodList.count { it.stock <= 8.0 }
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DashboardSummary())

    init {
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                repository.startCloudSyncForUser(user, viewModelScope)
            } finally {
                _isSyncing.value = false
            }
        }
    }

    override fun onCleared() {
        repository.stopCloudSync()
        super.onCleared()
    }

    suspend fun prepareForSignOut() {
        repository.prepareForSignOut()
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun toggleDarkMode() {
        viewModelScope.launch {
            repository.setDarkMode(!settings.value.isDarkMode)
        }
    }

    fun updateThemeColors(
        primaryHex: String,
        secondaryHex: String,
        accentHex: String,
        bgHex: String,
        showToast: Boolean = false
    ) {
        viewModelScope.launch {
            repository.updateThemeColors(primaryHex, secondaryHex, accentHex, bgHex)
            if (showToast) {
                _snackbarEvents.tryEmit("থিমের রঙ সংরক্ষিত হয়েছে")
            }
        }
    }

    fun updateThemePhotoConfig(
        photoPath: String?,
        opacity: Float,
        target: String,
        showToast: Boolean = false
    ) {
        viewModelScope.launch {
            repository.updateThemePhotoConfig(photoPath, opacity, target)
            if (showToast) {
                _snackbarEvents.tryEmit("থিমের ছবি আপডেট হয়েছে")
            }
        }
    }

    fun resetThemeToDefault() {
        viewModelScope.launch {
            repository.resetThemeToDefault()
            _snackbarEvents.tryEmit("ডিফল্ট থিম ফিরিয়ে আনা হয়েছে")
        }
    }

    suspend fun compressThemeImage(uri: Uri): String? = themeImageCompressor(uri)

    fun updateShopProfile(name: String, phone: String, address: String) {
        viewModelScope.launch {
            repository.updateShopProfile(name, phone, address)
            _snackbarEvents.tryEmit("দোকানের তথ্য সংরক্ষণ ও সিঙ্ক করা হয়েছে")
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            _isSyncing.value = true
            val syncedFromServer = repository.syncAllData()
            _isSyncing.value = false
            _snackbarEvents.tryEmit(
                if (syncedFromServer) "ক্লাউডের সাথে সকল ডাটা সফলভাবে সিঙ্ক হয়েছে"
                else "লোকাল ডাটা আপডেট হয়েছে (ইন্টারনেট সংযোগ পেলে ক্লাউডে সিঙ্ক হবে)"
            )
        }
    }

    fun resetDemoData() {
        viewModelScope.launch {
            _isSyncing.value = true
            repository.resetDemoData()
            _isSyncing.value = false
            _snackbarEvents.tryEmit("সকল ডেটা মুছে শূন্য (০) করা হয়েছে")
        }
    }

    fun observeCustomerLedger(customerId: Long): Flow<List<LedgerEntryEntity>> =
        repository.observeLedgerForCustomer(customerId)

    fun addCustomer(
        name: String,
        phone: String,
        address: String,
        openingBalance: Double,
        onDone: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            val id = repository.addCustomer(name, phone, address, openingBalance)
            _snackbarEvents.tryEmit("নতুন কাস্টমার \"$name\" যুক্ত হয়েছে")
            onDone(id)
        }
    }

    fun updateCustomer(customer: CustomerEntity) {
        viewModelScope.launch {
            repository.updateCustomer(customer)
            _snackbarEvents.tryEmit("কাস্টমারের তথ্য আপডেট হয়েছে")
        }
    }

    fun deleteCustomer(customer: CustomerEntity) {
        viewModelScope.launch {
            repository.deleteCustomer(customer)
            _snackbarEvents.tryEmit("কাস্টমার \"${customer.name}\" ডিলিট করা হয়েছে")
        }
    }

    fun updateCustomerPromisedDate(customerId: Long, promisedDateMillis: Long?) {
        viewModelScope.launch {
            repository.updateCustomerPromisedDate(customerId, promisedDateMillis)
            _snackbarEvents.tryEmit(
                if (promisedDateMillis != null) "পরিশোধের তারিখ সংরক্ষিত হয়েছে"
                else "পরিশোধের তারিখ মুছে ফেলা হয়েছে"
            )
        }
    }

    fun addLedgerEntry(
        customerId: Long,
        type: LedgerType,
        saleAmount: Double,
        depositAmount: Double,
        description: String,
        paymentMethod: String,
        photoPath: String?,
        timestamp: Long,
        onEntryCreated: (entryId: Long, newBalance: Double) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val res = repository.addLedgerEntry(
                customerId = customerId,
                type = type,
                saleAmount = saleAmount,
                depositAmount = depositAmount,
                description = description,
                paymentMethod = paymentMethod,
                photoPath = photoPath,
                timestamp = timestamp
            )
            _snackbarEvents.tryEmit("লেনদেন সফলভাবে সম্পন্ন হয়েছে!")
            onEntryCreated(res.entryId, res.newBalance)
        }
    }

    fun updateLedgerEntry(entry: LedgerEntryEntity) {
        viewModelScope.launch {
            repository.updateLedgerEntry(entry)
            _snackbarEvents.tryEmit("লেনদেন আপডেট করা হয়েছে")
        }
    }

    fun deleteLedgerEntry(entryId: Long, customerId: Long) {
        viewModelScope.launch {
            repository.deleteLedgerEntry(entryId, customerId)
            _snackbarEvents.tryEmit("লেনদেন মুছে ফেলা হয়েছে")
        }
    }

    suspend fun compressReceiptImage(uri: Uri): String? = imageCompressor(uri)

    fun recordDueCollection(
        customerId: Long,
        amount: Double,
        paymentMethod: String,
        note: String,
        timestamp: Long = System.currentTimeMillis()
    ) {
        viewModelScope.launch {
            repository.recordDueCollection(customerId, amount, paymentMethod, note, timestamp)
            _snackbarEvents.tryEmit("বাকি আদায় সফলভাবে সংরক্ষিত হয়েছে")
        }
    }

    fun saveSupplier(
        existingId: Long? = null,
        name: String,
        entityType: String,
        companyName: String,
        phone: String,
        address: String,
        category: String,
        notes: String,
        direction: String,
        amount: Double,
        txDescription: String,
        txTimestamp: Long
    ) {
        viewModelScope.launch {
            repository.addOrUpdateSupplier(
                existingId = existingId,
                name = name,
                entityType = entityType,
                companyName = companyName,
                phone = phone,
                address = address,
                category = category,
                notes = notes,
                direction = direction,
                amount = amount,
                txDescription = txDescription,
                txTimestamp = txTimestamp
            )
            _snackbarEvents.tryEmit("সাপ্লায়ার তথ্য সংরক্ষিত হয়েছে")
        }
    }

    fun addSupplierTransaction(
        supplierId: Long,
        direction: String,
        amount: Double,
        description: String,
        timestamp: Long
    ) {
        viewModelScope.launch {
            repository.addSupplierTransaction(supplierId, direction, amount, description, timestamp)
            _snackbarEvents.tryEmit("সাপ্লায়ার লেনদেন যুক্ত হয়েছে")
        }
    }

    fun deleteSupplier(supplier: SupplierEntity) {
        viewModelScope.launch {
            repository.deleteSupplier(supplier)
            _snackbarEvents.tryEmit("সাপ্লায়ার \"${supplier.name}\" ডিলিট করা হয়েছে")
        }
    }

    fun saveProduct(product: ProductEntity, onDone: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val id = repository.saveProduct(product)
            _snackbarEvents.tryEmit("পণ্য সংরক্ষিত হয়েছে")
            onDone(id)
        }
    }

    fun deleteProduct(product: ProductEntity) {
        viewModelScope.launch {
            repository.deleteProduct(product)
            _snackbarEvents.tryEmit("পণ্য মুছে ফেলা হয়েছে")
        }
    }

    fun addCatalogTag(kind: String, name: String) {
        viewModelScope.launch {
            repository.addCatalogTag(kind, name)
            _snackbarEvents.tryEmit("\"$name\" যুক্ত হয়েছে")
        }
    }

    fun deleteCatalogTag(id: Long) {
        viewModelScope.launch {
            repository.deleteCatalogTag(id)
            _snackbarEvents.tryEmit("মুছে ফেলা হয়েছে")
        }
    }

    fun recordPurchase(
        productId: Long,
        quantity: Double,
        unitCost: Double,
        supplierName: String,
        note: String,
        timestamp: Long = System.currentTimeMillis()
    ) {
        viewModelScope.launch {
            repository.recordPurchase(productId, quantity, unitCost, supplierName, note, timestamp)
            _snackbarEvents.tryEmit("ক্রয় সম্পন্ন ও স্টক বৃদ্ধি পেয়েছে")
        }
    }

    fun completeSale(
        customer: CustomerEntity?,
        items: List<LineItemDto>,
        discount: Double,
        paidAmount: Double,
        timestamp: Long = System.currentTimeMillis(),
        onSaleCompleted: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            val saleId = repository.completeSale(customer, items, discount, paidAmount, timestamp)
            _snackbarEvents.tryEmit("বিক্রয় সম্পন্ন হয়েছে! স্টক ও হিসাব আপডেট হয়েছে")
            onSaleCompleted(saleId)
        }
    }

    fun createOrder(
        customer: CustomerEntity?,
        customerName: String,
        customerPhone: String,
        deliveryAddress: String,
        deliveryDateMillis: Long,
        items: List<LineItemDto>,
        notes: String,
        saveAsCustomer: Boolean = false
    ) {
        viewModelScope.launch {
            var resolvedCustomer = customer
            if (resolvedCustomer == null && saveAsCustomer && customerName.isNotBlank()) {
                val cleanPhone = BengaliFormat.toEnglishDigits(customerPhone.trim())
                val existingMatch = customers.value.firstOrNull {
                    (cleanPhone.isNotBlank() && BengaliFormat.toEnglishDigits(it.phone) == cleanPhone) ||
                        it.name.equals(customerName.trim(), ignoreCase = true)
                }
                if (existingMatch != null) {
                    resolvedCustomer = existingMatch
                } else {
                    val newCustomerId = repository.addCustomer(
                        name = customerName.trim(),
                        phone = cleanPhone,
                        address = deliveryAddress.trim(),
                        openingBalance = 0.0
                    )
                    resolvedCustomer = CustomerEntity(
                        id = newCustomerId,
                        name = customerName.trim(),
                        phone = cleanPhone,
                        address = deliveryAddress.trim()
                    )
                }
            }
            repository.createOrder(
                resolvedCustomer,
                customerName,
                customerPhone,
                deliveryAddress,
                deliveryDateMillis,
                items,
                notes
            )
            _snackbarEvents.tryEmit("নতুন অর্ডার সংরক্ষিত হয়েছে")
        }
    }

    fun markOrderDelivered(order: OrderEntity, paidInFull: Boolean = true) {
        viewModelScope.launch {
            repository.markOrderDelivered(order, paidInFull)
            _snackbarEvents.tryEmit("${order.orderNo} ডেলিভারি সফল হয়েছে ও স্টক কমেছে")
        }
    }

    fun updateOrder(
        existing: OrderEntity,
        customer: CustomerEntity?,
        customerName: String,
        customerPhone: String,
        deliveryAddress: String,
        deliveryDateMillis: Long,
        items: List<LineItemDto>,
        notes: String
    ) {
        viewModelScope.launch {
            repository.updateOrder(
                existing,
                customer,
                customerName,
                customerPhone,
                deliveryAddress,
                deliveryDateMillis,
                items,
                notes
            )
            _snackbarEvents.tryEmit("${existing.orderNo} আপডেট হয়েছে")
        }
    }

    fun deleteOrder(order: OrderEntity) {
        viewModelScope.launch {
            repository.deleteOrder(order.id)
            _snackbarEvents.tryEmit("${order.orderNo} ডিলিট করা হয়েছে")
        }
    }

    fun deleteOrders(orders: List<OrderEntity>) {
        if (orders.isEmpty()) return
        viewModelScope.launch {
            orders.forEach { repository.deleteOrder(it.id) }
            _snackbarEvents.tryEmit("${BengaliFormat.toBengaliDigits(orders.size)}টি অর্ডার ডিলিট করা হয়েছে")
        }
    }

    fun addStaff(name: String, role: String, phone: String, monthlySalary: Double) {
        viewModelScope.launch {
            repository.addStaff(name, role, phone, monthlySalary)
            _snackbarEvents.tryEmit("স্টাফ \"$name\" যুক্ত হয়েছে")
        }
    }

    fun setAttendance(staffId: Long, dateKey: String, status: String?, reason: String = "") {
        viewModelScope.launch {
            repository.setAttendance(staffId, dateKey, status, reason)
            if (status == "ABSENT") {
                _snackbarEvents.tryEmit("অনুপস্থিতি সংরক্ষিত হয়েছে")
            } else if (status == "PRESENT") {
                _snackbarEvents.tryEmit("উপস্থিতি মার্ক করা হয়েছে")
            }
        }
    }

    fun addStaffAdvance(staffId: Long, amount: Double, note: String, timestamp: Long = System.currentTimeMillis()) {
        viewModelScope.launch {
            repository.addStaffAdvance(staffId, amount, note, timestamp)
            _snackbarEvents.tryEmit("বেতন অ্যাডভান্স সংরক্ষিত হয়েছে")
        }
    }

    fun addNote(title: String, content: String, tag: String, isPinned: Boolean = false) {
        viewModelScope.launch {
            repository.addNote(title, content, tag, isPinned)
            _snackbarEvents.tryEmit("নোট সংরক্ষিত হয়েছে")
        }
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch {
            repository.deleteNote(id)
            _snackbarEvents.tryEmit("নোট মুছে ফেলা হয়েছে")
        }
    }

    fun markNotificationsRead() {
        viewModelScope.launch {
            repository.markNotificationsRead()
        }
    }

    fun showToastMessage(msg: String) {
        _snackbarEvents.tryEmit(msg)
    }
}
