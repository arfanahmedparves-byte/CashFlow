package com.example.ui.viewmodel

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiAgentEngine
import com.example.ai.AiBusinessSnapshot
import com.example.ai.AiSelectedContact
import com.example.data.local.*
import com.example.data.repository.DragonRepository
import com.example.util.BengaliFormat
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar

data class AiChatMessage(
    val id: Long,
    val isUser: Boolean,
    val text: String,
    val actionSummary: String? = null,
    val isError: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Success(val reply: String) : AiUiState
    data class Error(val message: String) : AiUiState
}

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
    val lowStockCount: Int = 0,
    val todaySalesTotal: Double = 0.0,
    val todaySalesCount: Int = 0,
    val todayCollectionTotal: Double = 0.0,
    val topDueCustomerId: Long? = null,
    val topDueCustomerName: String = "",
    val topDueCustomerAmount: Double = 0.0
)

enum class BackupBadgeState {
    HIDDEN,
    OFFLINE,
    SYNCING,
    SUCCESS
}

class DragonViewModel(
    val repository: DragonRepository,
    private val user: FirebaseUser,
    private val imageCompressor: suspend (Uri) -> String?,
    private val themeImageCompressor: suspend (Uri) -> String? = imageCompressor
) : ViewModel() {

    val settings: StateFlow<ShopSettings> = repository.settings
        .distinctUntilChanged()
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

    val staffSalaryPayments: StateFlow<List<StaffSalaryPaymentEntity>> = repository.staffSalaryPayments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notes: StateFlow<List<BusinessNoteEntity>> = repository.notes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notifications: StateFlow<List<AppNotificationEntity>> = repository.notifications
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    val pendingSyncCount: StateFlow<Int> = repository.pendingSyncCount
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val isNetworkOnline: StateFlow<Boolean> = repository.isNetworkOnline

    private val _backupBadgeState = MutableStateFlow(BackupBadgeState.HIDDEN)
    val backupBadgeState: StateFlow<BackupBadgeState> = _backupBadgeState.asStateFlow()

    private var wasOfflineOrPendingBackup = false
    private var hideBackupSuccessJob: Job? = null
    private var noonWatcherJob: Job? = null

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val _undoSnackbarEvents = MutableSharedFlow<Pair<String, String?>>(extraBufferCapacity = 4)
    val undoSnackbarEvents: SharedFlow<Pair<String, String?>> = _undoSnackbarEvents.asSharedFlow()

    private var pendingCallCustomerId: Long? = null
    private var pendingCallStartedAtMillis: Long = 0L
    private var leftAppAfterCustomerCall: Boolean = false
    private val _pendingPostCallCustomerId = MutableStateFlow<Long?>(null)
    val pendingPostCallCustomerId: StateFlow<Long?> = _pendingPostCallCustomerId.asStateFlow()

    private val aiEngine by lazy { AiAgentEngine(repository) }
    private val _aiUiState = MutableStateFlow<AiUiState>(AiUiState.Idle)
    val aiUiState: StateFlow<AiUiState> = _aiUiState.asStateFlow()

    private val _aiMessages = MutableStateFlow<List<AiChatMessage>>(emptyList())
    val aiMessages: StateFlow<List<AiChatMessage>> = _aiMessages.asStateFlow()

    private val _selectedAiContact = MutableStateFlow<AiSelectedContact?>(null)
    val selectedAiContact: StateFlow<AiSelectedContact?> = _selectedAiContact.asStateFlow()

    val summary: StateFlow<DashboardSummary> = combine(
        customers,
        sales,
        allLedgerEntries,
        suppliers,
        orders,
        notifications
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

        val startOfToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        var creditSales = 0.0
        var cashSales = 0.0
        var todaySalesTotal = 0.0
        var todaySalesCount = 0
        for (sale in saleList) {
            if (sale.dueAmount > 0.005) creditSales += sale.grandTotal else cashSales += sale.grandTotal
            if (sale.timestamp >= startOfToday) {
                todaySalesTotal += sale.grandTotal
                todaySalesCount++
            }
        }

        var collections = 0.0
        var todayCollectionTotal = 0.0
        for (entry in ledgerList) {
            val dep = entry.depositAmount
            collections += dep
            if (entry.timestamp >= startOfToday && dep > 0.005) {
                todayCollectionTotal += dep
            }
        }

        var customerReceivable = 0.0
        var customerAdvancePayable = 0.0
        var topDueCustomer: CustomerEntity? = null
        for (c in custList) {
            val bal = c.currentBalance
            if (bal > 0.005) {
                customerReceivable += bal
                if (topDueCustomer == null || bal > topDueCustomer.currentBalance) {
                    topDueCustomer = c
                }
            } else if (bal < -0.005) {
                customerAdvancePayable += -bal
            }
        }

        var supplierReceivable = 0.0
        var supplierPayable = 0.0
        for (sup in supList) {
            supplierReceivable += sup.receivableAmount
            supplierPayable += sup.payableAmount
        }

        var pendingOrdersCount = 0
        var deliveredOrdersCount = 0
        for (o in orderList) {
            when (o.status) {
                "PENDING" -> pendingOrdersCount++
                "DELIVERED" -> deliveredOrdersCount++
            }
        }

        var unreadNotificationsCount = 0
        for (n in notifList) {
            if (!n.isRead) unreadNotificationsCount++
        }

        DashboardSummary(
            customerCount = custList.size,
            totalCreditSales = creditSales,
            totalCashSales = cashSales,
            totalCollections = collections,
            totalPayable = supplierPayable + customerAdvancePayable,
            totalReceivable = customerReceivable + supplierReceivable,
            pendingOrdersCount = pendingOrdersCount,
            deliveredOrdersCount = deliveredOrdersCount,
            unreadNotificationsCount = unreadNotificationsCount,
            lowStockCount = 0,
            todaySalesTotal = todaySalesTotal,
            todaySalesCount = todaySalesCount,
            todayCollectionTotal = todayCollectionTotal,
            topDueCustomerId = topDueCustomer?.id,
            topDueCustomerName = topDueCustomer?.name.orEmpty(),
            topDueCustomerAmount = topDueCustomer?.currentBalance ?: 0.0
        )
    }.distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DashboardSummary())

    init {
        viewModelScope.launch {
            _isSyncing.value = true
            try {
                repository.startCloudSyncForUser(user, viewModelScope)
                repository.ensureAutoAttendanceAfterNoon()
            } finally {
                _isSyncing.value = false
            }
        }
        startBackupBadgeObserver()
    }

    private fun startBackupBadgeObserver() {
        viewModelScope.launch {
            combine(
                repository.isNetworkOnline,
                repository.pendingSyncCount,
                _isSyncing
            ) { online, pending, syncing ->
                Triple(online, pending, syncing)
            }.collect { (online, pending, syncing) ->
                when {
                    !online -> {
                        hideBackupSuccessJob?.cancel()
                        hideBackupSuccessJob = null
                        wasOfflineOrPendingBackup = true
                        _backupBadgeState.value = BackupBadgeState.OFFLINE
                    }
                    pending > 0 -> {
                        hideBackupSuccessJob?.cancel()
                        hideBackupSuccessJob = null
                        wasOfflineOrPendingBackup = true
                        _backupBadgeState.value = BackupBadgeState.SYNCING
                    }
                    wasOfflineOrPendingBackup && !syncing -> {
                        wasOfflineOrPendingBackup = false
                        flashBackupSuccess()
                    }
                }
            }
        }
    }

    private fun flashBackupSuccess() {
        if (!repository.isNetworkOnline.value) return
        hideBackupSuccessJob?.cancel()
        _backupBadgeState.value = BackupBadgeState.SUCCESS
        hideBackupSuccessJob = viewModelScope.launch {
            delay(3_500L)
            if (_backupBadgeState.value == BackupBadgeState.SUCCESS) {
                _backupBadgeState.value = BackupBadgeState.HIDDEN
            }
        }
    }

    private fun startNoonAutoAttendanceWatcher() {
        noonWatcherJob?.cancel()
        noonWatcherJob = viewModelScope.launch {
            while (isActive) {
                val now = Calendar.getInstance()
                val target = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 12)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 2)
                    set(Calendar.MILLISECOND, 0)
                    if (now.get(Calendar.HOUR_OF_DAY) >= 12) {
                        add(Calendar.DAY_OF_YEAR, 1)
                    }
                }
                val waitMs = (target.timeInMillis - now.timeInMillis).coerceAtLeast(1_000L)
                delay(waitMs)
                repository.ensureAutoAttendanceAfterNoon()
            }
        }
    }

    fun onAppForeground() {
        startNoonAutoAttendanceWatcher()
        viewModelScope.launch {
            repository.resumeCloudSync(user, viewModelScope)
            repository.ensureAutoAttendanceAfterNoon()
        }
    }

    fun onAppBackground() {
        noonWatcherJob?.cancel()
        noonWatcherJob = null
        hideBackupSuccessJob?.cancel()
        hideBackupSuccessJob = null
        repository.pauseCloudSync()
        if (pendingCallCustomerId != null) {
            leftAppAfterCustomerCall = true
        }
    }

    fun onCustomerCallStarted(customerId: Long) {
        pendingCallCustomerId = customerId
        pendingCallStartedAtMillis = System.currentTimeMillis()
        leftAppAfterCustomerCall = false
    }

    fun onAppResumeCheckPostCall() {
        val cid = pendingCallCustomerId ?: return
        val elapsed = System.currentTimeMillis() - pendingCallStartedAtMillis
        if (leftAppAfterCustomerCall) {
            pendingCallCustomerId = null
            pendingCallStartedAtMillis = 0L
            leftAppAfterCustomerCall = false
            if (elapsed >= 1_500L) {
                _pendingPostCallCustomerId.value = cid
            }
        }
    }

    fun dismissPostCallPrompt() {
        _pendingPostCallCustomerId.value = null
    }

    override fun onCleared() {
        noonWatcherJob?.cancel()
        hideBackupSuccessJob?.cancel()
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

    fun setAppLanguage(lang: String) {
        viewModelScope.launch {
            repository.setAppLanguage(lang)
            _snackbarEvents.tryEmit(
                if (lang == "en") "Language switched to English" else "ভাষা বাংলায় পরিবর্তন করা হয়েছে"
            )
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
            _snackbarEvents.tryEmit("দোকানের তথ্য সংরক্ষিত হয়েছে (নেট পেলে অটো ব্যাকআপ হবে)")
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            _isSyncing.value = true
            val backedUp = repository.syncAllData()
            _isSyncing.value = false
            if (backedUp) {
                wasOfflineOrPendingBackup = false
                flashBackupSuccess()
            }
            _snackbarEvents.tryEmit(
                if (backedUp) "ক্লাউডে সকল তথ্য সফলভাবে ব্যাকআপ হয়েছে"
                else "অফলাইনে সকল তথ্য সুরক্ষিত আছে (নেট পেলে অটো ব্যাকআপ হবে)"
            )
        }
    }

    fun restoreFromCloudManually() {
        viewModelScope.launch {
            _isSyncing.value = true
            val restored = repository.restoreFromCloudManually(user)
            _isSyncing.value = false
            if (restored) {
                wasOfflineOrPendingBackup = false
                flashBackupSuccess()
            }
            _snackbarEvents.tryEmit(
                if (restored) "ক্লাউড থেকে ডাটা সফলভাবে রিস্টোর হয়েছে"
                else "ইন্টারনেট সংযোগ ছাড়া রিস্টোর করা সম্ভব নয়"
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
        marketArea: String = "",
        locationUrl: String = "",
        onDone: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            val id = repository.addCustomer(name, phone, address, openingBalance, marketArea, locationUrl)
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
            _undoSnackbarEvents.tryEmit("কাস্টমার \"${customer.name}\" ডিলিট করা হয়েছে" to customer.name)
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
            _undoSnackbarEvents.tryEmit("পণ্য \"${product.name}\" মুছে ফেলা হয়েছে" to product.name)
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
            _undoSnackbarEvents.tryEmit("${order.orderNo} ডিলিট করা হয়েছে" to order.orderNo)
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

    fun updateStaff(staff: StaffEntity) {
        viewModelScope.launch {
            repository.updateStaff(staff)
            _snackbarEvents.tryEmit(
                if (BengaliFormat.isEnglish) "Staff \"${staff.name}\" updated"
                else "স্টাফ \"${staff.name}\"-এর তথ্য আপডেট হয়েছে"
            )
        }
    }

    fun deleteStaff(staff: StaffEntity) {
        viewModelScope.launch {
            repository.deleteStaff(staff)
            val msg = if (BengaliFormat.isEnglish) "Staff \"${staff.name}\" deleted"
            else "স্টাফ \"${staff.name}\" ডিলিট করা হয়েছে"
            _undoSnackbarEvents.tryEmit(msg to staff.name)
        }
    }

    fun ensureTodayAutoAttendance() {
        viewModelScope.launch {
            repository.ensureAutoAttendanceAfterNoon()
        }
    }

    fun setAttendance(staffId: Long, dateKey: String, status: String?, reason: String = "") {
        viewModelScope.launch {
            repository.setAttendance(staffId, dateKey, status, reason)
            when (status) {
                "ABSENT" -> _snackbarEvents.tryEmit("অনুপস্থিতি সংরক্ষিত হয়েছে")
                "HALF_DAY" -> _snackbarEvents.tryEmit("অর্ধ দিবস উপস্থিতি সংরক্ষিত হয়েছে")
                "PRESENT" -> _snackbarEvents.tryEmit("উপস্থিতি মার্ক করা হয়েছে")
            }
        }
    }

    fun addStaffAdvance(
        staffId: Long,
        amount: Double,
        note: String,
        timestamp: Long = System.currentTimeMillis(),
        sheetYearMonth: String = ""
    ) {
        viewModelScope.launch {
            repository.addStaffAdvance(staffId, amount, note, timestamp, sheetYearMonth)
            _snackbarEvents.tryEmit(
                if (BengaliFormat.isEnglish) "Advance saved" else "বেতন অ্যাডভান্স সংরক্ষিত হয়েছে"
            )
        }
    }

    fun updateStaffAdvance(advance: StaffAdvanceEntity) {
        viewModelScope.launch {
            repository.updateStaffAdvance(advance)
            _snackbarEvents.tryEmit(
                if (BengaliFormat.isEnglish) "Advance updated" else "অ্যাডভান্স তথ্য আপডেট হয়েছে"
            )
        }
    }

    fun deleteStaffAdvance(advanceId: Long) {
        viewModelScope.launch {
            repository.deleteStaffAdvance(advanceId)
            _snackbarEvents.tryEmit(
                if (BengaliFormat.isEnglish) "Advance record deleted" else "অ্যাডভান্স রেকর্ড মুছে ফেলা হয়েছে"
            )
        }
    }

    fun markStaffSalaryPaid(staffId: Long, yearMonth: String, paidAmount: Double) {
        viewModelScope.launch {
            repository.markStaffSalaryPaid(staffId, yearMonth, paidAmount)
            _snackbarEvents.tryEmit(
                if (BengaliFormat.isEnglish) "Salary marked as paid" else "বেতন পরিশোধ হয়েছে"
            )
        }
    }

    fun addNote(
        title: String,
        content: String,
        tag: String,
        isPinned: Boolean = false,
        timestamp: Long = System.currentTimeMillis()
    ) {
        viewModelScope.launch {
            repository.addNote(title, content, tag, isPinned, timestamp)
            _snackbarEvents.tryEmit(
                if (BengaliFormat.isEnglish) "Saved" else "তথ্য সংরক্ষিত হয়েছে"
            )
        }
    }

    fun updateNote(
        note: BusinessNoteEntity,
        silent: Boolean = false,
        customUpdatedAt: Long? = null
    ) {
        viewModelScope.launch {
            repository.updateNote(note, customUpdatedAt)
            if (!silent) {
                _snackbarEvents.tryEmit(
                    if (BengaliFormat.isEnglish) "Updated" else "তথ্য আপডেট হয়েছে"
                )
            }
        }
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch {
            repository.deleteNote(id)
            val msg = if (BengaliFormat.isEnglish) "Deleted" else "নোট মুছে ফেলা হয়েছে"
            _undoSnackbarEvents.tryEmit(msg to null)
        }
    }

    fun setAppLock(enabled: Boolean, pinHash: String, biometricEnabled: Boolean) {
        viewModelScope.launch {
            repository.setAppLock(enabled, pinHash, biometricEnabled)
        }
    }

    fun setReminderNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setReminderNotificationsEnabled(enabled)
            _snackbarEvents.tryEmit(if (enabled) "রিমাইন্ডার চালু হয়েছে" else "রিমাইন্ডার বন্ধ হয়েছে")
        }
    }

    fun togglePinnedProduct(productId: Long) {
        viewModelScope.launch {
            repository.togglePinnedProduct(productId)
        }
    }

    fun setCustomModuleOrder(routes: List<String>) {
        viewModelScope.launch {
            repository.setCustomModuleOrder(routes)
            _snackbarEvents.tryEmit("হোম শর্টকাট ক্রম আপডেট হয়েছে")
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

    fun selectAiContact(contact: AiSelectedContact?) {
        _selectedAiContact.value = contact
    }

    fun submitAiCommand(userPrompt: String) {
        val trimmed = userPrompt.trim()
        if (trimmed.isBlank() || _aiUiState.value is AiUiState.Loading) return

        val userMsg = AiChatMessage(
            id = System.nanoTime(),
            isUser = true,
            text = trimmed
        )
        _aiMessages.value = _aiMessages.value + userMsg
        _aiUiState.value = AiUiState.Loading

        viewModelScope.launch {
            val isEn = settings.value.appLanguage == "en"
            try {
                val outcome = kotlinx.coroutines.withContext(Dispatchers.Default) {
                    val snapshot = AiBusinessSnapshot(
                        shopName = settings.value.shopName,
                        isEnglish = isEn,
                        customers = customers.value,
                        products = products.value,
                        orders = orders.value,
                        suppliers = suppliers.value,
                        staff = staffList.value,
                        sales = sales.value,
                        ledgerEntries = allLedgerEntries.value,
                        selectedContact = _selectedAiContact.value
                    )
                    aiEngine.processUserCommand(trimmed, snapshot)
                }
                val replyMsg = AiChatMessage(
                    id = System.nanoTime(),
                    isUser = false,
                    text = outcome.replyText,
                    actionSummary = outcome.actionSummary
                )
                _aiMessages.value = _aiMessages.value + replyMsg
                _aiUiState.value = AiUiState.Success(outcome.replyText)
                if (!outcome.actionSummary.isNullOrBlank()) {
                    _snackbarEvents.tryEmit(outcome.actionSummary)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e("DragonAiAgent", "AI Agent timed out", e)
                val errText = if (isEn) {
                    "Request timed out after 60 seconds. Please check internet connection and try again."
                } else {
                    "৬০ সেকেন্ডে উত্তর পাওয়া যায়নি। ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন।"
                }
                _aiMessages.value = _aiMessages.value + AiChatMessage(
                    id = System.nanoTime(),
                    isUser = false,
                    text = errText,
                    isError = true
                )
                _aiUiState.value = AiUiState.Error(errText)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("DragonAiAgent", "AI Agent request failed", e)
                val rawMsg = e.localizedMessage.orEmpty()
                val lower = rawMsg.lowercase()
                val errText = when {
                    lower.contains("high demand") || lower.contains("503") || lower.contains("unavailable") || lower.contains("overloaded") ->
                        if (isEn) {
                            "AI server is temporarily busy due to high demand. Please try again in a few seconds."
                        } else {
                            "সার্ভারে এখন অতিরিক্ত চাপ থাকায় এআই সাময়িকভাবে ব্যস্ত আছে। কয়েক সেকেন্ড পর আবার চেষ্টা করুন।"
                        }
                    lower.contains("quota") || lower.contains("429") || lower.contains("resource_exhausted") ->
                        if (isEn) {
                            "Too many requests right now. Please wait a moment and try again."
                        } else {
                            "একসাথে অনেক অনুরোধ যাওয়ায় একটু অপেক্ষা করে আবার চেষ্টা করুন।"
                        }
                    lower.contains("network") || lower.contains("connect") || lower.contains("host") ->
                        if (isEn) {
                            "Internet connection issue. Please check your connection and try again."
                        } else {
                            "ইন্টারনেট সংযোগে সমস্যা হচ্ছে। সংযোগ পরীক্ষা করে আবার চেষ্টা করুন।"
                        }
                    else -> rawMsg.takeIf { it.isNotBlank() }
                        ?: if (isEn) "AI request failed. Please try again." else "এআই অনুরোধ সম্পন্ন করা যায়নি। আবার চেষ্টা করুন।"
                }
                _aiMessages.value = _aiMessages.value + AiChatMessage(
                    id = System.nanoTime(),
                    isUser = false,
                    text = errText,
                    isError = true
                )
                _aiUiState.value = AiUiState.Error(errText)
            }
        }
    }

    fun clearAiChat() {
        _aiMessages.value = emptyList()
        _selectedAiContact.value = null
        _aiUiState.value = AiUiState.Idle
    }
}
