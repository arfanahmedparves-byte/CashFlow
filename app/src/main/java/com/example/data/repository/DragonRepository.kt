package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import androidx.room.withTransaction
import com.example.data.local.*
import com.example.data.remote.CloudCollectionSnapshot
import com.example.data.remote.CloudCollections
import com.example.data.remote.FirestoreCloudSync
import com.example.util.BengaliFormat
import com.example.util.ImageUtils
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar
import org.json.JSONObject

object UniqueIdGenerator {
    private var lastId = 0L

    @Synchronized
    fun nextId(): Long {
        val candidate = System.currentTimeMillis() * 100L
        lastId = if (candidate > lastId) candidate else lastId + 1L
        return lastId
    }
}

class DragonRepository(
    context: Context,
    private val db: DragonDatabase,
    private val prefs: PreferencesManager,
    private val cloudSync: FirestoreCloudSync
) {
    private val appContext = context.applicationContext
    private val customerDao = db.customerDao()
    private val ledgerDao = db.ledgerDao()
    private val supplierDao = db.supplierDao()
    private val productDao = db.productDao()
    private val saleDao = db.saleDao()
    private val orderDao = db.orderDao()
    private val purchaseDao = db.purchaseDao()
    private val staffDao = db.staffDao()
    private val noteDao = db.noteAndNotificationDao()
    private val smartDao = db.smartFeaturesDao()
    private val pendingSyncDao = db.pendingSyncOpDao()
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    @Volatile
    private var activeUid: String? = null
    @Volatile
    private var initialSyncCompletedUid: String? = null
    @Volatile
    private var isForegroundDesired: Boolean = true
    private var writeParentJob: Job? = null
    private var listenersJob: Job? = null
    private var cloudWriteScope: CoroutineScope? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile
    private var lastSyncPrefUpdateAt: Long = 0L
    @Volatile
    private var lastOpTimestamp: Long = 0L
    private val autoAttendanceMutex = Mutex()
    private val syncLifecycleMutex = Mutex()
    private val flushMutex = Mutex()

    val settings: Flow<ShopSettings> = prefs.settingsFlow
    val pendingSyncCount: Flow<Int> = pendingSyncDao.observeCount()
    private val _isNetworkOnline = MutableStateFlow(isOnline())
    val isNetworkOnline: StateFlow<Boolean> = _isNetworkOnline.asStateFlow()
    val customers: Flow<List<CustomerEntity>> = customerDao.observeAll()
    val allLedgerEntries: Flow<List<LedgerEntryEntity>> = ledgerDao.observeAll()
    val suppliers: Flow<List<SupplierEntity>> = supplierDao.observeAll()
    val supplierTransactions: Flow<List<SupplierTransactionEntity>> = supplierDao.observeAllTransactions()
    val products: Flow<List<ProductEntity>> = productDao.observeAll()
    val catalogTags: Flow<List<CatalogTagEntity>> = productDao.observeCatalogTags()
    val sales: Flow<List<SaleEntity>> = saleDao.observeAll()
    val orders: Flow<List<OrderEntity>> = orderDao.observeAll()
    val purchases: Flow<List<PurchaseEntity>> = purchaseDao.observeAll()
    val staffList: Flow<List<StaffEntity>> = staffDao.observeAllStaff()
    val staffAttendance: Flow<List<StaffAttendanceEntity>> = staffDao.observeAllAttendance()
    val staffAdvances: Flow<List<StaffAdvanceEntity>> = staffDao.observeAllAdvances()
    val staffSalaryPayments: Flow<List<StaffSalaryPaymentEntity>> = staffDao.observeAllSalaryPayments()
    val notes: Flow<List<BusinessNoteEntity>> = noteDao.observeNotes()
    val notifications: Flow<List<AppNotificationEntity>> = noteDao.observeNotifications()

    fun observeLedgerForCustomer(customerId: Long): Flow<List<LedgerEntryEntity>> =
        ledgerDao.observeForCustomer(customerId)

    suspend fun getPendingSyncCount(): Int = withContext(Dispatchers.IO) {
        pendingSyncDao.getCountOnce()
    }

    @Synchronized
    private fun nextOpTimestamp(): Long {
        val now = System.currentTimeMillis()
        lastOpTimestamp = if (now > lastOpTimestamp) now else lastOpTimestamp + 1L
        return lastOpTimestamp
    }

    private suspend fun queuePendingUpsert(collection: String, docId: Long) {
        pendingSyncDao.upsert(
            PendingSyncOpEntity(
                collection = collection,
                docId = docId,
                operation = SyncOpType.UPSERT,
                updatedAt = nextOpTimestamp()
            )
        )
    }

    private suspend fun queuePendingDelete(collection: String, docId: Long) {
        pendingSyncDao.upsert(
            PendingSyncOpEntity(
                collection = collection,
                docId = docId,
                operation = SyncOpType.DELETE,
                updatedAt = nextOpTimestamp()
            )
        )
    }

    private fun isOnlineExcluding(excluded: Network? = null): Boolean {
        val cm = connectivityManager ?: return true
        val active = cm.activeNetwork
        if (active != null && active != excluded) {
            val caps = cm.getNetworkCapabilities(active)
            if (caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            ) {
                return true
            }
        }
        return false
    }

    private fun refreshOnlineState(excluded: Network? = null): Boolean {
        val online = isOnlineExcluding(excluded)
        _isNetworkOnline.value = online
        return online
    }

    private fun isOnline(): Boolean {
        val cm = connectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun isNetworkError(error: Throwable?): Boolean {
        if (error == null) return false
        val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        return fsErr?.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
            fsErr?.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
    }

    private fun triggerSyncFlush() {
        if (!isForegroundDesired) return
        val uid = activeUid ?: return
        val writeScope = cloudWriteScope ?: return
        writeScope.launch {
            if (isForegroundDesired && activeUid == uid && refreshOnlineState()) {
                flushPendingSyncOps()
            }
        }
    }

    private fun registerNetworkCallbackLocked() {
        if (networkCallback != null) {
            refreshOnlineState()
            return
        }
        val cm = connectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val caps = cm.getNetworkCapabilities(network)
                val validated = caps != null &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                if (validated) {
                    val wasOnline = _isNetworkOnline.value
                    _isNetworkOnline.value = true
                    if (!wasOnline) {
                        onNetworkBecameAvailable()
                    }
                } else {
                    refreshOnlineState()
                }
            }

            override fun onLost(network: Network) {
                refreshOnlineState(excluded = network)
            }

            override fun onUnavailable() {
                _isNetworkOnline.value = false
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                if (validated) {
                    val wasOnline = _isNetworkOnline.value
                    _isNetworkOnline.value = true
                    if (!wasOnline) {
                        onNetworkBecameAvailable()
                    }
                } else {
                    refreshOnlineState()
                }
            }
        }
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching {
            cm.registerNetworkCallback(req, cb)
            networkCallback = cb
        }
        refreshOnlineState()
    }

    private fun unregisterNetworkCallbackLocked() {
        val cb = networkCallback ?: return
        networkCallback = null
        runCatching { connectivityManager?.unregisterNetworkCallback(cb) }
    }

    @Volatile
    private var lastNetworkTriggeredFlushAt: Long = 0L

    private fun onNetworkBecameAvailable() {
        if (!isForegroundDesired) return
        val now = System.currentTimeMillis()
        if (now - lastNetworkTriggeredFlushAt < 15_000L) return
        lastNetworkTriggeredFlushAt = now
        val uid = activeUid ?: return
        val writeScope = cloudWriteScope ?: return
        writeScope.launch {
            if (isForegroundDesired && activeUid == uid) {
                flushPendingSyncOps()
                ensureAutoAttendanceAfterNoon()
            }
        }
    }

    private fun collectionPriority(collection: String): Int = when (collection) {
        CloudCollections.USER_PROFILE -> 0
        CloudCollections.CATALOG_TAGS -> 1
        CloudCollections.PRODUCTS -> 2
        CloudCollections.CUSTOMERS -> 3
        CloudCollections.SUPPLIERS -> 4
        CloudCollections.STAFF -> 5
        CloudCollections.LEDGER_ENTRIES -> 6
        CloudCollections.SUPPLIER_TRANSACTIONS -> 7
        CloudCollections.SALES -> 8
        CloudCollections.ORDERS -> 9
        CloudCollections.PURCHASES -> 10
        CloudCollections.STAFF_ATTENDANCE -> 11
        CloudCollections.STAFF_ADVANCES -> 12
        CloudCollections.STAFF_SALARY_PAYMENTS -> 13
        CloudCollections.NOTES -> 14
        CloudCollections.NOTIFICATIONS -> 15
        CloudCollections.MARKET_SCHEDULES -> 16
        CloudCollections.CASH_CLOSINGS -> 17
        CloudCollections.STOCK_ADJUSTMENTS -> 18
        CloudCollections.WAREHOUSE_STOCK -> 19
        CloudCollections.STOCK_TRANSFERS -> 20
        CloudCollections.PAYMENT_BREAKDOWNS -> 21
        CloudCollections.CHEQUE_INSTALLMENTS -> 22
        CloudCollections.TRASH_ITEMS -> 23
        CloudCollections.PRODUCT_BUNDLES -> 24
        CloudCollections.MESSAGE_TEMPLATES -> 25
        CloudCollections.PARKED_BILLS -> 26
        else -> 99
    }

    suspend fun flushPendingSyncOps(): Boolean = withContext(Dispatchers.IO) {
        val uid = activeUid ?: return@withContext false
        if (!isOnline()) return@withContext false
        flushMutex.withLock {
            val pending = pendingSyncDao.getAllOnce()
            if (pending.isEmpty()) return@withLock true
            val ordered = pending.sortedWith(
                compareBy<PendingSyncOpEntity> { collectionPriority(it.collection) }
                    .thenBy { it.updatedAt }
            )
            var allSucceeded = true
            var uploadedCount = 0
            for (op in ordered) {
                if (activeUid != uid || !isOnline()) {
                    allSucceeded = false
                    break
                }
                val outcome: Result<Unit>? = when {
                    op.collection == CloudCollections.USER_PROFILE -> {
                        val currentSettings = prefs.getCurrentSettings()
                        val themePhotoData: String? = if (currentSettings.themePhotoPath.isNullOrBlank()) {
                            ""
                        } else {
                            ImageUtils.encodeThemePhotoToBase64(currentSettings.themePhotoPath).takeIf { it.isNotBlank() }
                        }
                        withTimeoutOrNull(15_000L) {
                            cloudSync.updateUserProfileAllSettings(uid, currentSettings, themePhotoData)
                        }
                    }
                    op.operation == SyncOpType.DELETE -> {
                        withTimeoutOrNull(15_000L) {
                            cloudSync.deleteDoc(uid, op.collection, op.docId)
                        }
                    }
                    else -> {
                        uploadPendingUpsert(uid, op.collection, op.docId)
                    }
                }
                when {
                    outcome == null -> {
                        // Timed out — stop flushing for now and retry when connection stabilizes
                        allSucceeded = false
                        break
                    }
                    outcome.isSuccess -> {
                        pendingSyncDao.deleteIfUnchanged(op.collection, op.docId, op.updatedAt)
                        uploadedCount++
                    }
                    isNetworkError(outcome.exceptionOrNull()) -> {
                        allSucceeded = false
                        break
                    }
                    else -> {
                        Log.w("DragonRepo", "Pending sync failed for ${op.collection}/${op.docId}: ${outcome.exceptionOrNull()?.message}")
                        allSucceeded = false
                    }
                }
            }
            if (uploadedCount > 0) {
                prefs.updateLastSync(System.currentTimeMillis())
            }
            allSucceeded
        }
    }

    private suspend fun uploadPendingUpsert(uid: String, collection: String, docId: Long): Result<Unit>? {
        return when (collection) {
            CloudCollections.CUSTOMERS -> {
                val c = customerDao.getById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(uid, collection, docId, FirestoreCloudSync.customerCreateMap(c), FirestoreCloudSync.customerUpdateMap(c))
                }
            }
            CloudCollections.LEDGER_ENTRIES -> {
                val e = ledgerDao.getById(docId) ?: return Result.success(Unit)
                val photoData = e.photoPath?.takeIf { it.isNotBlank() }
                    ?.let { ImageUtils.encodeReceiptPhotoToBase64(it) }.orEmpty()
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        collection,
                        docId,
                        FirestoreCloudSync.ledgerEntryCreateMap(e, photoData),
                        FirestoreCloudSync.ledgerEntryUpdateMap(e, photoData)
                    )
                }
            }
            CloudCollections.SUPPLIERS -> {
                val s = supplierDao.getById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(uid, collection, docId, FirestoreCloudSync.supplierCreateMap(s), FirestoreCloudSync.supplierUpdateMap(s))
                }
            }
            CloudCollections.SUPPLIER_TRANSACTIONS -> {
                val tx = supplierDao.getTransactionById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(uid, collection, docId, FirestoreCloudSync.supplierTxCreateMap(tx), FirestoreCloudSync.supplierTxCreateMap(tx))
                }
            }
            CloudCollections.PRODUCTS -> {
                val raw = productDao.getById(docId) ?: return Result.success(Unit)
                val prod = if (raw.photoPath.isNotBlank() && raw.photoData.isBlank()) {
                    val encoded = ImageUtils.encodeProductPhotoToBase64(raw.photoPath)
                    if (encoded.isNotBlank()) raw.copy(photoData = encoded).also { productDao.update(it) } else raw
                } else raw
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(uid, collection, docId, FirestoreCloudSync.productCreateMap(prod), FirestoreCloudSync.productUpdateMap(prod))
                }
            }
            CloudCollections.CATALOG_TAGS -> {
                val tag = productDao.getTagById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.createDoc(uid, collection, docId, FirestoreCloudSync.catalogTagCreateMap(tag))
                }
            }
            CloudCollections.SALES -> {
                val sale = saleDao.getById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.createDoc(uid, collection, docId, FirestoreCloudSync.saleCreateMap(sale))
                }
            }
            CloudCollections.ORDERS -> {
                val ord = orderDao.getById(docId) ?: return Result.success(Unit)
                val map = if (ord.status == "DELIVERED" && ord.deliveredAt != null) {
                    FirestoreCloudSync.orderDeliveredUpdateMap(ord.deliveredAt)
                } else {
                    FirestoreCloudSync.orderDetailsUpdateMap(ord)
                }
                withTimeoutOrNull(15_000L) {
                    val res = cloudSync.updateOrCreateDoc(uid, collection, docId, FirestoreCloudSync.orderCreateMap(ord), map)
                    if (res.isSuccess && ord.status == "DELIVERED" && ord.deliveredAt != null) {
                        cloudSync.updateOrCreateDoc(
                            uid,
                            collection,
                            docId,
                            FirestoreCloudSync.orderCreateMap(ord),
                            FirestoreCloudSync.orderDetailsUpdateMap(ord)
                        )
                    } else res
                }
            }
            CloudCollections.PURCHASES -> {
                val p = purchaseDao.getById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.createDoc(uid, collection, docId, FirestoreCloudSync.purchaseCreateMap(p))
                }
            }
            CloudCollections.STAFF -> {
                val st = staffDao.getStaffById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(uid, collection, docId, FirestoreCloudSync.staffCreateMap(st), FirestoreCloudSync.staffUpdateMap(st))
                }
            }
            CloudCollections.STAFF_ATTENDANCE -> {
                val att = staffDao.getAttendanceById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.createDoc(uid, collection, docId, FirestoreCloudSync.attendanceCreateMap(att))
                }
            }
            CloudCollections.STAFF_ADVANCES -> {
                val adv = staffDao.getAdvanceById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(uid, collection, docId, FirestoreCloudSync.advanceCreateMap(adv), FirestoreCloudSync.advanceUpdateMap(adv))
                }
            }
            CloudCollections.STAFF_SALARY_PAYMENTS -> {
                val pay = staffDao.getSalaryPaymentById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(uid, collection, docId, FirestoreCloudSync.salaryPaymentCreateMap(pay), FirestoreCloudSync.salaryPaymentUpdateMap(pay))
                }
            }
            CloudCollections.NOTES -> {
                val n = noteDao.getNoteById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(uid, collection, docId, FirestoreCloudSync.noteCreateMap(n), FirestoreCloudSync.noteUpdateMap(n))
                }
            }
            CloudCollections.NOTIFICATIONS -> {
                val n = noteDao.getNotificationById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        collection,
                        docId,
                        FirestoreCloudSync.notificationCreateMap(n),
                        if (n.isRead) FirestoreCloudSync.notificationReadUpdateMap() else FirestoreCloudSync.notificationCreateMap(n)
                    )
                }
            }
            CloudCollections.MARKET_SCHEDULES -> {
                val m = smartDao.getMarketScheduleById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        collection,
                        docId,
                        FirestoreCloudSync.marketScheduleCreateMap(m),
                        FirestoreCloudSync.marketScheduleUpdateMap(m)
                    )
                }
            }
            CloudCollections.CASH_CLOSINGS -> {
                val c = smartDao.getCashClosingById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        collection,
                        docId,
                        FirestoreCloudSync.cashClosingCreateMap(c),
                        FirestoreCloudSync.cashClosingUpdateMap(c)
                    )
                }
            }
            CloudCollections.STOCK_ADJUSTMENTS -> {
                val a = smartDao.getStockAdjustmentById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        collection,
                        docId,
                        FirestoreCloudSync.stockAdjustmentCreateMap(a),
                        FirestoreCloudSync.stockAdjustmentUpdateMap(a)
                    )
                }
            }
            CloudCollections.WAREHOUSE_STOCK -> {
                val w = smartDao.getWarehouseStockById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        collection,
                        docId,
                        FirestoreCloudSync.warehouseStockCreateMap(w),
                        FirestoreCloudSync.warehouseStockUpdateMap(w)
                    )
                }
            }
            CloudCollections.STOCK_TRANSFERS -> {
                val t = smartDao.getStockTransferById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.createDoc(uid, collection, docId, FirestoreCloudSync.stockTransferCreateMap(t))
                }
            }
            CloudCollections.PAYMENT_BREAKDOWNS -> {
                val p = smartDao.getPaymentBreakdownById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        collection,
                        docId,
                        FirestoreCloudSync.paymentBreakdownCreateMap(p),
                        FirestoreCloudSync.paymentBreakdownUpdateMap(p)
                    )
                }
            }
            CloudCollections.CHEQUE_INSTALLMENTS -> {
                val c = smartDao.getChequeInstallmentById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        collection,
                        docId,
                        FirestoreCloudSync.chequeInstallmentCreateMap(c),
                        FirestoreCloudSync.chequeInstallmentUpdateMap(c)
                    )
                }
            }
            CloudCollections.TRASH_ITEMS -> {
                val t = smartDao.getTrashItemById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.createDoc(uid, collection, docId, FirestoreCloudSync.trashItemCreateMap(t))
                }
            }
            CloudCollections.PRODUCT_BUNDLES -> {
                val b = smartDao.getBundleById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        collection,
                        docId,
                        FirestoreCloudSync.productBundleCreateMap(b),
                        FirestoreCloudSync.productBundleUpdateMap(b)
                    )
                }
            }
            CloudCollections.MESSAGE_TEMPLATES -> {
                val m = smartDao.getTemplateById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        collection,
                        docId,
                        FirestoreCloudSync.messageTemplateCreateMap(m),
                        FirestoreCloudSync.messageTemplateUpdateMap(m)
                    )
                }
            }
            CloudCollections.PARKED_BILLS -> {
                val b = smartDao.getParkedBillById(docId) ?: return Result.success(Unit)
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        collection,
                        docId,
                        FirestoreCloudSync.parkedBillCreateMap(b),
                        FirestoreCloudSync.parkedBillUpdateMap(b)
                    )
                }
            }
            else -> Result.success(Unit)
        }
    }

    private suspend fun isLocalDatabaseEmpty(): Boolean = withContext(Dispatchers.IO) {
        customerDao.getAllOnce().isEmpty() &&
            ledgerDao.getAllOnce().isEmpty() &&
            supplierDao.getAllOnce().isEmpty() &&
            supplierDao.getAllTransactionsOnce().isEmpty() &&
            productDao.getAllOnce().isEmpty() &&
            productDao.getAllTagsOnce().isEmpty() &&
            saleDao.getAllOnce().isEmpty() &&
            orderDao.getAllOnce().isEmpty() &&
            purchaseDao.getAllOnce().isEmpty() &&
            staffDao.getAllStaffOnce().isEmpty() &&
            staffDao.getAllAttendanceOnce().isEmpty() &&
            staffDao.getAllAdvancesOnce().isEmpty() &&
            staffDao.getAllSalaryPaymentsOnce().isEmpty() &&
            noteDao.getAllNotesOnce().isEmpty() &&
            smartDao.getAllMarketSchedulesOnce().isEmpty() &&
            smartDao.getAllCashClosingsOnce().isEmpty() &&
            smartDao.getAllStockAdjustmentsOnce().isEmpty() &&
            smartDao.getAllWarehouseStocksOnce().isEmpty() &&
            smartDao.getAllStockTransfersOnce().isEmpty() &&
            smartDao.getAllPaymentBreakdownsOnce().isEmpty() &&
            smartDao.getAllChequeInstallmentsOnce().isEmpty() &&
            smartDao.getAllTrashItemsOnce().isEmpty() &&
            smartDao.getAllBundlesOnce().isEmpty() &&
            smartDao.getAllTemplatesOnce().isEmpty()
    }

    suspend fun startCloudSyncForUser(user: FirebaseUser, scope: CoroutineScope) {
        syncLifecycleMutex.withLock {
            isForegroundDesired = true
            startCloudSyncForUserLocked(user, scope)
        }
    }

    suspend fun resumeCloudSync(user: FirebaseUser, scope: CoroutineScope) {
        syncLifecycleMutex.withLock {
            isForegroundDesired = true
            val uid = user.uid
            if (activeUid == uid && initialSyncCompletedUid == uid && writeParentJob?.isActive == true) {
                registerNetworkCallbackLocked()
                if (refreshOnlineState()) {
                    val needsRestore = prefs.getInitialRestoreDoneUid() != uid && isLocalDatabaseEmpty()
                    if (needsRestore) {
                        restoreAllFromCloudOnce(uid, user, onlyWhenLocalEmpty = true)
                    } else {
                        if (prefs.getInitialRestoreDoneUid() != uid) {
                            prefs.setInitialRestoreDoneUid(uid)
                        }
                        triggerSyncFlush()
                    }
                }
            } else {
                startCloudSyncForUserLocked(user, scope)
            }
        }
    }

    fun pauseCloudSync() {
        isForegroundDesired = false
        unregisterNetworkCallbackLocked()
        listenersJob?.cancel()
        listenersJob = null
    }

    private suspend fun startCloudSyncForUserLocked(user: FirebaseUser, scope: CoroutineScope) {
        val uid = user.uid
        if (activeUid == uid && initialSyncCompletedUid == uid && writeParentJob?.isActive == true) {
            registerNetworkCallbackLocked()
            if (refreshOnlineState()) {
                val needsRestore = prefs.getInitialRestoreDoneUid() != uid && isLocalDatabaseEmpty()
                if (needsRestore) {
                    restoreAllFromCloudOnce(uid, user, onlyWhenLocalEmpty = true)
                } else {
                    if (prefs.getInitialRestoreDoneUid() != uid) {
                        prefs.setInitialRestoreDoneUid(uid)
                    }
                    triggerSyncFlush()
                }
            }
            return
        }

        stopCloudSyncInternal()
        activeUid = uid

        val previousUid = prefs.getLastUserUid()
        if (!previousUid.isNullOrBlank() && previousUid != uid) {
            clearAllTablesInternal()
            prefs.setInitialRestoreDoneUid(null)
        }
        prefs.setLastUserUid(uid)

        val wJob = SupervisorJob(scope.coroutineContext[Job])
        writeParentJob = wJob
        cloudWriteScope = CoroutineScope(wJob + Dispatchers.IO)
        initialSyncCompletedUid = uid
        registerNetworkCallbackLocked()

        val onlineNow = refreshOnlineState()
        val localEmpty = isLocalDatabaseEmpty()
        val restoredAlready = prefs.getInitialRestoreDoneUid() == uid

        if (onlineNow) {
            // 1. Always push any offline edits queued on this device FIRST.
            flushPendingSyncOps()

            if (!restoredAlready && localEmpty) {
                // Fresh install (empty local DB & first sign-in): restore old backup ONCE.
                restoreAllFromCloudOnce(uid, user, onlyWhenLocalEmpty = true)
            } else {
                // Existing local data: strict Backup-Only mode! NEVER overwrite/delete local data.
                val firstSwitchToBackupOnly = !restoredAlready
                prefs.setInitialRestoreDoneUid(uid)

                val currentSettings = prefs.getCurrentSettings()
                val profileOutcome = withTimeoutOrNull(8_000L) {
                    cloudSync.ensureUserProfile(user, currentSettings).getOrNull()
                }
                if (profileOutcome != null && profileOutcome.profileCreatedInCloud) {
                    pushAllLocalDataToCloud(uid)
                } else if (firstSwitchToBackupOnly && !localEmpty) {
                    // Protect any offline records created on an older app version by backing them up.
                    backupAllLocalToCloudSafe(uid)
                }
            }
        } else if (!localEmpty && !restoredAlready) {
            // User already has local data offline -> lock into Backup-Only immediately so coming online never overwrites it.
            prefs.setInitialRestoreDoneUid(uid)
        }

        prefs.setZeroStateApplied(true)
        // Intentionally do NOT attach destructive Firestore snapshot listeners!
        // Cloud sync runs strictly in Backup-Only (upload) mode after fresh-install restore.
    }

    private fun attachListenersLocked(uid: String, scope: CoroutineScope) {
        if (listenersJob?.isActive == true && activeUid == uid) return
        listenersJob?.cancel()

        val lJob = Job(scope.coroutineContext[Job])
        listenersJob = lJob
        val syncScope = CoroutineScope(scope.coroutineContext + lJob)

        syncScope.launch {
            cloudSync.observeUserProfile(uid)
                .catch { error -> logStreamError("profile", error) }
                .collect { profile ->
                    if (profile != null && pendingSyncDao.getOp(CloudCollections.USER_PROFILE, 0L) == null) {
                        val restoredThemePath = if (profile.themePhotoData.isNotBlank()) {
                            ImageUtils.restoreThemePhotoFromBase64(appContext, profile.themePhotoData)
                                .takeIf { it.isNotBlank() }
                        } else null
                        prefs.applyAllCloudSettings(
                            shopName = profile.shopName,
                            shopPhone = profile.shopPhone,
                            shopAddress = profile.shopAddress,
                            darkMode = profile.darkMode,
                            primaryHex = profile.themePrimaryHex,
                            secondaryHex = profile.themeSecondaryHex,
                            accentHex = profile.themeAccentHex,
                            bgHex = profile.themeBgHex,
                            photoOpacity = profile.themePhotoOpacity,
                            photoTarget = profile.themePhotoTarget,
                            appLanguage = profile.appLanguage,
                            appLockEnabled = profile.appLockEnabled,
                            appLockPinHash = profile.appLockPinHash,
                            appLockBiometricEnabled = profile.appLockBiometricEnabled,
                            reminderNotificationsEnabled = profile.reminderNotificationsEnabled,
                            pinnedProductIdsCsv = profile.pinnedProductIdsCsv,
                            customModuleOrderCsv = profile.customModuleOrderCsv,
                            restoredThemePhotoPath = restoredThemePath
                        )
                    }
                }
        }

        launchCollectionSync(syncScope, uid, CloudCollections.CUSTOMERS) { snap ->
            reconcileCustomers(snap.docs, snap.isFromCache)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.LEDGER_ENTRIES) { snap ->
            reconcileLedgerEntries(snap.docs, snap.isFromCache)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.SUPPLIERS) { snap ->
            reconcileSuppliers(snap.docs, snap.isFromCache)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.SUPPLIER_TRANSACTIONS) { snap ->
            reconcileSupplierTransactions(snap.docs, snap.isFromCache)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.PRODUCTS) { snap ->
            reconcileProducts(snap.docs, snap.isFromCache)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.CATALOG_TAGS) { snap ->
            reconcileCatalogTags(snap.docs, snap.isFromCache)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.SALES) { snap ->
            reconcileSales(snap.docs, snap.isFromCache)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.ORDERS) { snap ->
            reconcileOrders(snap.docs, snap.isFromCache)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.PURCHASES) { snap ->
            reconcilePurchases(snap.docs, snap.isFromCache)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.STAFF) { snap ->
            reconcileStaff(snap.docs, snap.isFromCache)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.STAFF_ATTENDANCE) { snap ->
            reconcileAttendance(snap.docs, snap.isFromCache)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.STAFF_ADVANCES) { snap ->
            reconcileAdvances(snap.docs, snap.isFromCache)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.STAFF_SALARY_PAYMENTS) { snap ->
            reconcileSalaryPayments(snap.docs, snap.isFromCache)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.NOTES) { snap ->
            reconcileNotes(snap.docs, snap.isFromCache)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.NOTIFICATIONS) { snap ->
            reconcileNotifications(snap.docs, snap.isFromCache)
        }
    }

    private fun launchCollectionSync(
        scope: CoroutineScope,
        uid: String,
        collection: String,
        reconcile: suspend (CloudCollectionSnapshot) -> Unit
    ) {
        scope.launch(Dispatchers.IO) {
            cloudSync.observeSubcollection(uid, collection)
                .catch { error -> logStreamError(collection, error) }
                .collect { snap ->
                    reconcile(snap)
                    if (!snap.isFromCache) {
                        val now = System.currentTimeMillis()
                        if (now - lastSyncPrefUpdateAt >= 3_000L) {
                            lastSyncPrefUpdateAt = now
                            prefs.updateLastSync(now)
                        }
                    }
                }
        }
    }

    private fun logStreamError(collection: String, error: Throwable) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        Log.w("DragonRepo", "Sync listener error on $collection: ${firestoreError?.message ?: error.message}")
    }

    private fun stopCloudSyncInternal() {
        unregisterNetworkCallbackLocked()
        listenersJob?.cancel()
        listenersJob = null
        writeParentJob?.cancel()
        writeParentJob = null
        cloudWriteScope = null
        initialSyncCompletedUid = null
        cloudSync.clearSessionCache()
    }

    fun stopCloudSync() {
        isForegroundDesired = false
        stopCloudSyncInternal()
    }

    suspend fun prepareForSignOut() = withContext(NonCancellable) {
        stopCloudSync()
        activeUid = null
        prefs.setLastUserUid(null)
        prefs.setInitialRestoreDoneUid(null)
        prefs.clearAutoAttendanceClearedKeys()
        clearAllTablesInternal()
    }

    suspend fun setAppLanguage(lang: String) {
        prefs.setAppLanguage(lang)
        queuePendingUpsert(CloudCollections.USER_PROFILE, 0L)
        triggerSyncFlush()
    }

    suspend fun setDarkMode(enabled: Boolean) {
        prefs.setDarkMode(enabled)
        queuePendingUpsert(CloudCollections.USER_PROFILE, 0L)
        triggerSyncFlush()
    }

    suspend fun updateShopProfile(name: String, phone: String, address: String) {
        prefs.updateShopProfile(name, phone, address)
        queuePendingUpsert(CloudCollections.USER_PROFILE, 0L)
        triggerSyncFlush()
    }

    suspend fun updateThemeColors(
        primaryHex: String,
        secondaryHex: String,
        accentHex: String,
        bgHex: String
    ) {
        prefs.updateThemeColors(primaryHex, secondaryHex, accentHex, bgHex)
        queuePendingUpsert(CloudCollections.USER_PROFILE, 0L)
        triggerSyncFlush()
    }

    suspend fun updateThemePhotoConfig(
        photoPath: String?,
        opacity: Float,
        target: String
    ) {
        prefs.updateThemePhotoConfig(photoPath, opacity, target)
        queuePendingUpsert(CloudCollections.USER_PROFILE, 0L)
        triggerSyncFlush()
    }

    suspend fun resetThemeToDefault() {
        prefs.resetThemeToDefault()
        queuePendingUpsert(CloudCollections.USER_PROFILE, 0L)
        triggerSyncFlush()
    }

    suspend fun resetDemoData() {
        clearAllTablesInternal()
        activeUid?.let { uid -> cloudSync.clearAllUserSubcollections(uid) }
        prefs.setZeroStateApplied(true)
        prefs.updateLastSync(System.currentTimeMillis())
    }

    private suspend fun clearAllTablesInternal() {
        db.withTransaction {
            ledgerDao.clearAll()
            customerDao.clearAll()
            supplierDao.clearAllTransactions()
            supplierDao.clearAll()
            productDao.clearAll()
            productDao.clearAllTags()
            saleDao.clearAll()
            orderDao.clearAll()
            purchaseDao.clearAll()
            staffDao.clearAttendance()
            staffDao.clearAdvances()
            staffDao.clearSalaryPayments()
            staffDao.clearStaff()
            noteDao.clearNotes()
            noteDao.clearNotifications()
            smartDao.clearAllMarketSchedules()
            smartDao.clearAllCashClosings()
            smartDao.clearAllStockAdjustments()
            smartDao.clearAllWarehouseStocks()
            smartDao.clearAllStockTransfers()
            smartDao.clearAllPaymentBreakdowns()
            smartDao.clearAllChequeInstallments()
            smartDao.clearAllTrash()
            smartDao.clearAllBundles()
            smartDao.clearAllTemplates()
            smartDao.clearAllParkedBills()
            pendingSyncDao.clearAll()
        }
    }

    /**
     * Strict Backup-Only sync:
     * Uploads all pending offline changes and ensures every local record is safely backed up
     * to the cloud WITHOUT ever pulling, replacing, or deleting local data.
     */
    suspend fun syncAllData(): Boolean = withContext(Dispatchers.IO) {
        val uid = activeUid ?: return@withContext false
        if (!refreshOnlineState()) return@withContext false

        val flushedAll = flushPendingSyncOps()
        val backedUpAll = backupAllLocalToCloudSafe(uid)
        val remaining = pendingSyncDao.getCountOnce()
        val allSuccess = flushedAll && backedUpAll && remaining == 0
        if (allSuccess) {
            prefs.updateLastSync(System.currentTimeMillis())
        }
        allSuccess
    }

    /**
     * Explicit cloud restore: called automatically ONLY on a fresh install (empty local DB),
     * or manually when the user explicitly confirms restoring old cloud backup data.
     */
    suspend fun restoreFromCloudManually(user: FirebaseUser): Boolean = withContext(Dispatchers.IO) {
        val uid = activeUid ?: user.uid
        if (!refreshOnlineState()) return@withContext false
        restoreAllFromCloudOnce(uid, user, onlyWhenLocalEmpty = false)
    }

    private suspend fun restoreAllFromCloudOnce(
        uid: String,
        user: FirebaseUser,
        onlyWhenLocalEmpty: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        if (onlyWhenLocalEmpty && !isLocalDatabaseEmpty()) {
            prefs.setInitialRestoreDoneUid(uid)
            return@withContext true
        }
        if (!refreshOnlineState()) return@withContext false

        val currentSettings = prefs.getCurrentSettings()
        val profileOutcome = withTimeoutOrNull(10_000L) {
            cloudSync.ensureUserProfile(user, currentSettings).getOrNull()
        }
        if (profileOutcome != null &&
            !profileOutcome.profileCreatedInCloud &&
            pendingSyncDao.getOp(CloudCollections.USER_PROFILE, 0L) == null
        ) {
            val p = profileOutcome.profile
            val restoredThemePath = if (p.themePhotoData.isNotBlank()) {
                ImageUtils.restoreThemePhotoFromBase64(appContext, p.themePhotoData)
                    .takeIf { it.isNotBlank() }
            } else null
            prefs.applyAllCloudSettings(
                shopName = p.shopName,
                shopPhone = p.shopPhone,
                shopAddress = p.shopAddress,
                darkMode = p.darkMode,
                primaryHex = p.themePrimaryHex,
                secondaryHex = p.themeSecondaryHex,
                accentHex = p.themeAccentHex,
                bgHex = p.themeBgHex,
                photoOpacity = p.themePhotoOpacity,
                photoTarget = p.themePhotoTarget,
                appLanguage = p.appLanguage,
                appLockEnabled = p.appLockEnabled,
                appLockPinHash = p.appLockPinHash,
                appLockBiometricEnabled = p.appLockBiometricEnabled,
                reminderNotificationsEnabled = p.reminderNotificationsEnabled,
                pinnedProductIdsCsv = p.pinnedProductIdsCsv,
                customModuleOrderCsv = p.customModuleOrderCsv,
                restoredThemePhotoPath = restoredThemePath
            )
        }

        if (profileOutcome?.profileCreatedInCloud == true) {
            prefs.setInitialRestoreDoneUid(uid)
            prefs.updateLastSync(System.currentTimeMillis())
            return@withContext true
        }

        var allServerSuccess = true
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.CUSTOMERS)
            .onSuccess { reconcileCustomers(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.LEDGER_ENTRIES)
            .onSuccess { reconcileLedgerEntries(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.SUPPLIERS)
            .onSuccess { reconcileSuppliers(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.SUPPLIER_TRANSACTIONS)
            .onSuccess { reconcileSupplierTransactions(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.PRODUCTS)
            .onSuccess { reconcileProducts(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.CATALOG_TAGS)
            .onSuccess { reconcileCatalogTags(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.SALES)
            .onSuccess { reconcileSales(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.ORDERS)
            .onSuccess { reconcileOrders(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.PURCHASES)
            .onSuccess { reconcilePurchases(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.STAFF)
            .onSuccess { reconcileStaff(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.STAFF_ATTENDANCE)
            .onSuccess { reconcileAttendance(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.STAFF_ADVANCES)
            .onSuccess { reconcileAdvances(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.STAFF_SALARY_PAYMENTS)
            .onSuccess { reconcileSalaryPayments(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.NOTES)
            .onSuccess { reconcileNotes(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.NOTIFICATIONS)
            .onSuccess { reconcileNotifications(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.MARKET_SCHEDULES)
            .onSuccess { reconcileMarketSchedules(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.CASH_CLOSINGS)
            .onSuccess { reconcileCashClosings(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.STOCK_ADJUSTMENTS)
            .onSuccess { reconcileStockAdjustments(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.WAREHOUSE_STOCK)
            .onSuccess { reconcileWarehouseStock(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.STOCK_TRANSFERS)
            .onSuccess { reconcileStockTransfers(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.PAYMENT_BREAKDOWNS)
            .onSuccess { reconcilePaymentBreakdowns(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.CHEQUE_INSTALLMENTS)
            .onSuccess { reconcileChequeInstallments(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.TRASH_ITEMS)
            .onSuccess { reconcileTrashItems(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.PRODUCT_BUNDLES)
            .onSuccess { reconcileProductBundles(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.MESSAGE_TEMPLATES)
            .onSuccess { reconcileMessageTemplates(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.PARKED_BILLS)
            .onSuccess { reconcileParkedBills(it, isFromCache = onlyWhenLocalEmpty) }
            .onFailure { allServerSuccess = false }

        if (allServerSuccess) {
            prefs.setInitialRestoreDoneUid(uid)
            prefs.updateLastSync(System.currentTimeMillis())
        }
        allServerSuccess
    }

    /**
     * Push-only full backup of every current local entity to Firestore using updateOrCreateDoc.
     * Skips docs that have a pending local DELETE so deleted records are never resurrected.
     */
    private suspend fun backupAllLocalToCloudSafe(uid: String): Boolean {
        if (!refreshOnlineState()) return false
        var allOk = true

        suspend fun uploadOne(collection: String, docId: Long, result: Result<Unit>?) {
            when {
                result == null -> allOk = false
                result.isFailure -> allOk = false
            }
        }

        val currentSettings = prefs.getCurrentSettings()
        val themePhotoData: String? = if (currentSettings.themePhotoPath.isNullOrBlank()) {
            ""
        } else {
            ImageUtils.encodeThemePhotoToBase64(currentSettings.themePhotoPath).takeIf { it.isNotBlank() }
        }
        uploadOne(
            CloudCollections.USER_PROFILE,
            0L,
            withTimeoutOrNull(15_000L) { cloudSync.updateUserProfileAllSettings(uid, currentSettings, themePhotoData) }
        )

        val pendingDeletesByCollection = pendingSyncDao.getAllOnce()
            .filter { it.operation == SyncOpType.DELETE }
            .groupBy({ it.collection }, { it.docId })
            .mapValues { (_, ids) -> ids.toSet() }

        fun isPendingDelete(col: String, id: Long): Boolean =
            pendingDeletesByCollection[col]?.contains(id) == true

        for (c in customerDao.getAllOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.CUSTOMERS, c.id)) continue
            uploadOne(
                CloudCollections.CUSTOMERS,
                c.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(uid, CloudCollections.CUSTOMERS, c.id, FirestoreCloudSync.customerCreateMap(c), FirestoreCloudSync.customerUpdateMap(c))
                }
            )
        }
        for (l in ledgerDao.getAllOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.LEDGER_ENTRIES, l.id)) continue
            val photoData = l.photoPath?.takeIf { it.isNotBlank() }
                ?.let { ImageUtils.encodeReceiptPhotoToBase64(it) }.orEmpty()
            uploadOne(
                CloudCollections.LEDGER_ENTRIES,
                l.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        CloudCollections.LEDGER_ENTRIES,
                        l.id,
                        FirestoreCloudSync.ledgerEntryCreateMap(l, photoData),
                        FirestoreCloudSync.ledgerEntryUpdateMap(l, photoData)
                    )
                }
            )
        }
        for (sup in supplierDao.getAllOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.SUPPLIERS, sup.id)) continue
            uploadOne(
                CloudCollections.SUPPLIERS,
                sup.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(uid, CloudCollections.SUPPLIERS, sup.id, FirestoreCloudSync.supplierCreateMap(sup), FirestoreCloudSync.supplierUpdateMap(sup))
                }
            )
        }
        for (tx in supplierDao.getAllTransactionsOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.SUPPLIER_TRANSACTIONS, tx.id)) continue
            uploadOne(
                CloudCollections.SUPPLIER_TRANSACTIONS,
                tx.id,
                uploadPendingUpsert(uid, CloudCollections.SUPPLIER_TRANSACTIONS, tx.id)
            )
        }
        for (prod in productDao.getAllOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.PRODUCTS, prod.id)) continue
            val withPhotoData = if (prod.photoPath.isNotBlank() && prod.photoData.isBlank()) {
                val encoded = ImageUtils.encodeProductPhotoToBase64(prod.photoPath)
                if (encoded.isNotBlank()) prod.copy(photoData = encoded).also { productDao.update(it) } else prod
            } else {
                prod
            }
            uploadOne(
                CloudCollections.PRODUCTS,
                withPhotoData.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(uid, CloudCollections.PRODUCTS, withPhotoData.id, FirestoreCloudSync.productCreateMap(withPhotoData), FirestoreCloudSync.productUpdateMap(withPhotoData))
                }
            )
        }
        for (tag in productDao.getAllTagsOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.CATALOG_TAGS, tag.id)) continue
            uploadOne(
                CloudCollections.CATALOG_TAGS,
                tag.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.createDocIfMissing(uid, CloudCollections.CATALOG_TAGS, tag.id, FirestoreCloudSync.catalogTagCreateMap(tag))
                }
            )
        }
        for (sale in saleDao.getAllOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.SALES, sale.id)) continue
            uploadOne(
                CloudCollections.SALES,
                sale.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.createDocIfMissing(uid, CloudCollections.SALES, sale.id, FirestoreCloudSync.saleCreateMap(sale))
                }
            )
        }
        for (order in orderDao.getAllOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.ORDERS, order.id)) continue
            uploadOne(
                CloudCollections.ORDERS,
                order.id,
                uploadPendingUpsert(uid, CloudCollections.ORDERS, order.id)
            )
        }
        for (p in purchaseDao.getAllOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.PURCHASES, p.id)) continue
            uploadOne(
                CloudCollections.PURCHASES,
                p.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.createDocIfMissing(uid, CloudCollections.PURCHASES, p.id, FirestoreCloudSync.purchaseCreateMap(p))
                }
            )
        }
        for (st in staffDao.getAllStaffOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.STAFF, st.id)) continue
            uploadOne(
                CloudCollections.STAFF,
                st.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(uid, CloudCollections.STAFF, st.id, FirestoreCloudSync.staffCreateMap(st), FirestoreCloudSync.staffUpdateMap(st))
                }
            )
        }
        for (att in staffDao.getAllAttendanceOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.STAFF_ATTENDANCE, att.id)) continue
            uploadOne(
                CloudCollections.STAFF_ATTENDANCE,
                att.id,
                uploadPendingUpsert(uid, CloudCollections.STAFF_ATTENDANCE, att.id)
            )
        }
        for (adv in staffDao.getAllAdvancesOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.STAFF_ADVANCES, adv.id)) continue
            uploadOne(
                CloudCollections.STAFF_ADVANCES,
                adv.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(uid, CloudCollections.STAFF_ADVANCES, adv.id, FirestoreCloudSync.advanceCreateMap(adv), FirestoreCloudSync.advanceUpdateMap(adv))
                }
            )
        }
        for (pay in staffDao.getAllSalaryPaymentsOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.STAFF_SALARY_PAYMENTS, pay.id)) continue
            uploadOne(
                CloudCollections.STAFF_SALARY_PAYMENTS,
                pay.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(uid, CloudCollections.STAFF_SALARY_PAYMENTS, pay.id, FirestoreCloudSync.salaryPaymentCreateMap(pay), FirestoreCloudSync.salaryPaymentUpdateMap(pay))
                }
            )
        }
        for (n in noteDao.getAllNotesOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.NOTES, n.id)) continue
            uploadOne(
                CloudCollections.NOTES,
                n.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(uid, CloudCollections.NOTES, n.id, FirestoreCloudSync.noteCreateMap(n), FirestoreCloudSync.noteUpdateMap(n))
                }
            )
        }
        for (n in noteDao.getAllNotificationsOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.NOTIFICATIONS, n.id)) continue
            uploadOne(
                CloudCollections.NOTIFICATIONS,
                n.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        CloudCollections.NOTIFICATIONS,
                        n.id,
                        FirestoreCloudSync.notificationCreateMap(n),
                        if (n.isRead) FirestoreCloudSync.notificationReadUpdateMap() else FirestoreCloudSync.notificationCreateMap(n)
                    )
                }
            )
        }
        for (m in smartDao.getAllMarketSchedulesOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.MARKET_SCHEDULES, m.id)) continue
            uploadOne(
                CloudCollections.MARKET_SCHEDULES,
                m.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        CloudCollections.MARKET_SCHEDULES,
                        m.id,
                        FirestoreCloudSync.marketScheduleCreateMap(m),
                        FirestoreCloudSync.marketScheduleUpdateMap(m)
                    )
                }
            )
        }
        for (c in smartDao.getAllCashClosingsOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.CASH_CLOSINGS, c.id)) continue
            uploadOne(
                CloudCollections.CASH_CLOSINGS,
                c.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        CloudCollections.CASH_CLOSINGS,
                        c.id,
                        FirestoreCloudSync.cashClosingCreateMap(c),
                        FirestoreCloudSync.cashClosingUpdateMap(c)
                    )
                }
            )
        }
        for (a in smartDao.getAllStockAdjustmentsOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.STOCK_ADJUSTMENTS, a.id)) continue
            uploadOne(
                CloudCollections.STOCK_ADJUSTMENTS,
                a.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        CloudCollections.STOCK_ADJUSTMENTS,
                        a.id,
                        FirestoreCloudSync.stockAdjustmentCreateMap(a),
                        FirestoreCloudSync.stockAdjustmentUpdateMap(a)
                    )
                }
            )
        }
        for (w in smartDao.getAllWarehouseStocksOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.WAREHOUSE_STOCK, w.id)) continue
            uploadOne(
                CloudCollections.WAREHOUSE_STOCK,
                w.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        CloudCollections.WAREHOUSE_STOCK,
                        w.id,
                        FirestoreCloudSync.warehouseStockCreateMap(w),
                        FirestoreCloudSync.warehouseStockUpdateMap(w)
                    )
                }
            )
        }
        for (t in smartDao.getAllStockTransfersOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.STOCK_TRANSFERS, t.id)) continue
            uploadOne(
                CloudCollections.STOCK_TRANSFERS,
                t.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.createDocIfMissing(
                        uid,
                        CloudCollections.STOCK_TRANSFERS,
                        t.id,
                        FirestoreCloudSync.stockTransferCreateMap(t)
                    )
                }
            )
        }
        for (p in smartDao.getAllPaymentBreakdownsOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.PAYMENT_BREAKDOWNS, p.id)) continue
            uploadOne(
                CloudCollections.PAYMENT_BREAKDOWNS,
                p.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        CloudCollections.PAYMENT_BREAKDOWNS,
                        p.id,
                        FirestoreCloudSync.paymentBreakdownCreateMap(p),
                        FirestoreCloudSync.paymentBreakdownUpdateMap(p)
                    )
                }
            )
        }
        for (c in smartDao.getAllChequeInstallmentsOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.CHEQUE_INSTALLMENTS, c.id)) continue
            uploadOne(
                CloudCollections.CHEQUE_INSTALLMENTS,
                c.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        CloudCollections.CHEQUE_INSTALLMENTS,
                        c.id,
                        FirestoreCloudSync.chequeInstallmentCreateMap(c),
                        FirestoreCloudSync.chequeInstallmentUpdateMap(c)
                    )
                }
            )
        }
        for (t in smartDao.getAllTrashItemsOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.TRASH_ITEMS, t.id)) continue
            uploadOne(
                CloudCollections.TRASH_ITEMS,
                t.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.createDocIfMissing(
                        uid,
                        CloudCollections.TRASH_ITEMS,
                        t.id,
                        FirestoreCloudSync.trashItemCreateMap(t)
                    )
                }
            )
        }
        for (b in smartDao.getAllBundlesOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.PRODUCT_BUNDLES, b.id)) continue
            uploadOne(
                CloudCollections.PRODUCT_BUNDLES,
                b.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        CloudCollections.PRODUCT_BUNDLES,
                        b.id,
                        FirestoreCloudSync.productBundleCreateMap(b),
                        FirestoreCloudSync.productBundleUpdateMap(b)
                    )
                }
            )
        }
        for (m in smartDao.getAllTemplatesOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.MESSAGE_TEMPLATES, m.id)) continue
            uploadOne(
                CloudCollections.MESSAGE_TEMPLATES,
                m.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        CloudCollections.MESSAGE_TEMPLATES,
                        m.id,
                        FirestoreCloudSync.messageTemplateCreateMap(m),
                        FirestoreCloudSync.messageTemplateUpdateMap(m)
                    )
                }
            )
        }
        for (b in smartDao.getAllParkedBillsOnce()) {
            if (!refreshOnlineState()) return false
            if (isPendingDelete(CloudCollections.PARKED_BILLS, b.id)) continue
            uploadOne(
                CloudCollections.PARKED_BILLS,
                b.id,
                withTimeoutOrNull(15_000L) {
                    cloudSync.updateOrCreateDoc(
                        uid,
                        CloudCollections.PARKED_BILLS,
                        b.id,
                        FirestoreCloudSync.parkedBillCreateMap(b),
                        FirestoreCloudSync.parkedBillUpdateMap(b)
                    )
                }
            )
        }
        return allOk
    }

    private suspend fun pushAllLocalDataToCloud(uid: String) {
        customerDao.getAllOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.CUSTOMERS, it.id, FirestoreCloudSync.customerCreateMap(it))
        }
        ledgerDao.getAllOnce().forEach {
            val photoData = it.photoPath?.takeIf { p -> p.isNotBlank() }
                ?.let { p -> ImageUtils.encodeReceiptPhotoToBase64(p) }.orEmpty()
            cloudSync.createDoc(uid, CloudCollections.LEDGER_ENTRIES, it.id, FirestoreCloudSync.ledgerEntryCreateMap(it, photoData))
        }
        supplierDao.getAllOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.SUPPLIERS, it.id, FirestoreCloudSync.supplierCreateMap(it))
        }
        supplierDao.getAllTransactionsOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.SUPPLIER_TRANSACTIONS, it.id, FirestoreCloudSync.supplierTxCreateMap(it))
        }
        productDao.getAllOnce().forEach { prod ->
            val withPhotoData = if (prod.photoPath.isNotBlank() && prod.photoData.isBlank()) {
                val encoded = ImageUtils.encodeProductPhotoToBase64(prod.photoPath)
                if (encoded.isNotBlank()) prod.copy(photoData = encoded).also { productDao.update(it) } else prod
            } else {
                prod
            }
            cloudSync.createDoc(uid, CloudCollections.PRODUCTS, withPhotoData.id, FirestoreCloudSync.productCreateMap(withPhotoData))
        }
        productDao.getAllTagsOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.CATALOG_TAGS, it.id, FirestoreCloudSync.catalogTagCreateMap(it))
        }
        saleDao.getAllOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.SALES, it.id, FirestoreCloudSync.saleCreateMap(it))
        }
        orderDao.getAllOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.ORDERS, it.id, FirestoreCloudSync.orderCreateMap(it))
        }
        purchaseDao.getAllOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.PURCHASES, it.id, FirestoreCloudSync.purchaseCreateMap(it))
        }
        staffDao.getAllStaffOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.STAFF, it.id, FirestoreCloudSync.staffCreateMap(it))
        }
        staffDao.getAllAttendanceOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.STAFF_ATTENDANCE, it.id, FirestoreCloudSync.attendanceCreateMap(it))
        }
        staffDao.getAllAdvancesOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.STAFF_ADVANCES, it.id, FirestoreCloudSync.advanceCreateMap(it))
        }
        staffDao.getAllSalaryPaymentsOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.STAFF_SALARY_PAYMENTS, it.id, FirestoreCloudSync.salaryPaymentCreateMap(it))
        }
        noteDao.getAllNotesOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.NOTES, it.id, FirestoreCloudSync.noteCreateMap(it))
        }
        noteDao.getAllNotificationsOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.NOTIFICATIONS, it.id, FirestoreCloudSync.notificationCreateMap(it))
        }
        smartDao.getAllMarketSchedulesOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.MARKET_SCHEDULES, it.id, FirestoreCloudSync.marketScheduleCreateMap(it))
        }
        smartDao.getAllCashClosingsOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.CASH_CLOSINGS, it.id, FirestoreCloudSync.cashClosingCreateMap(it))
        }
        smartDao.getAllStockAdjustmentsOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.STOCK_ADJUSTMENTS, it.id, FirestoreCloudSync.stockAdjustmentCreateMap(it))
        }
        smartDao.getAllWarehouseStocksOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.WAREHOUSE_STOCK, it.id, FirestoreCloudSync.warehouseStockCreateMap(it))
        }
        smartDao.getAllStockTransfersOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.STOCK_TRANSFERS, it.id, FirestoreCloudSync.stockTransferCreateMap(it))
        }
        smartDao.getAllPaymentBreakdownsOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.PAYMENT_BREAKDOWNS, it.id, FirestoreCloudSync.paymentBreakdownCreateMap(it))
        }
        smartDao.getAllChequeInstallmentsOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.CHEQUE_INSTALLMENTS, it.id, FirestoreCloudSync.chequeInstallmentCreateMap(it))
        }
        smartDao.getAllTrashItemsOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.TRASH_ITEMS, it.id, FirestoreCloudSync.trashItemCreateMap(it))
        }
        smartDao.getAllBundlesOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.PRODUCT_BUNDLES, it.id, FirestoreCloudSync.productBundleCreateMap(it))
        }
        smartDao.getAllTemplatesOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.MESSAGE_TEMPLATES, it.id, FirestoreCloudSync.messageTemplateCreateMap(it))
        }
        smartDao.getAllParkedBillsOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.PARKED_BILLS, it.id, FirestoreCloudSync.parkedBillCreateMap(it))
        }
    }

    // ---- Room Reconciliation Helpers (100% offline-loss-proof) ----
    private suspend fun getProtectedIds(collection: String): Set<Long> {
        return pendingSyncDao.getAllForCollectionOnce(collection).map { it.docId }.toSet()
    }

    private suspend fun reconcileCustomers(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseCustomer(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.CUSTOMERS)
            val existing = customerDao.getAllOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) customerDao.deleteByIds(toDelete)
            if (toUpsert.isNotEmpty()) customerDao.insertAll(toUpsert)
        }
    }

    private suspend fun reconcileLedgerEntries(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val existing = ledgerDao.getAllOnce()
        val existingById = existing.associateBy { it.id }
        val docPhotoDataById = docs.mapNotNull { doc ->
            val id = doc.id.toLongOrNull() ?: return@mapNotNull null
            id to doc.getString("photoData").orEmpty()
        }.toMap()

        val remote = docs.mapNotNull { doc ->
            val id = doc.id.toLongOrNull() ?: return@mapNotNull null
            val localPath = existingById[id]?.photoPath
            val localFileExists = !localPath.isNullOrBlank() && java.io.File(localPath).exists()
            val cloudPhotoData = docPhotoDataById[id].orEmpty()
            val resolvedPhotoPath = when {
                cloudPhotoData.isNotBlank() && localFileExists -> localPath
                cloudPhotoData.isNotBlank() -> ImageUtils.restoreReceiptPhotoFromBase64(appContext, id, cloudPhotoData)
                    .takeIf { it.isNotBlank() } ?: localPath
                else -> localPath
            }
            FirestoreCloudSync.parseLedgerEntry(doc, resolvedPhotoPath)
        }
        val remoteIds = remote.map { it.id }.toSet()

        val protectedIds = db.withTransaction {
            val protected = getProtectedIds(CloudCollections.LEDGER_ENTRIES)
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protected }
            val toUpsert = remote.filter { it.id !in protected }
            if (toDelete.isNotEmpty()) ledgerDao.deleteByIds(toDelete)
            if (toUpsert.isNotEmpty()) ledgerDao.insertAll(toUpsert)
            protected
        }

        // Backfill missing cloud receipt photoData for local-only receipt photos
        var queuedPhotoBackfill = false
        remote.forEach { entry ->
            val local = existingById[entry.id]
            if (entry.id !in protectedIds && local != null && !local.photoPath.isNullOrBlank() &&
                java.io.File(local.photoPath).exists() && docPhotoDataById[entry.id].isNullOrBlank()
            ) {
                queuePendingUpsert(CloudCollections.LEDGER_ENTRIES, entry.id)
                queuedPhotoBackfill = true
            }
        }
        if (queuedPhotoBackfill) triggerSyncFlush()
    }

    private suspend fun reconcileSuppliers(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseSupplier(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.SUPPLIERS)
            val existing = supplierDao.getAllOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) supplierDao.deleteByIds(toDelete)
            if (toUpsert.isNotEmpty()) supplierDao.insertAll(toUpsert)
        }
    }

    private suspend fun reconcileSupplierTransactions(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseSupplierTransaction(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.SUPPLIER_TRANSACTIONS)
            val existing = supplierDao.getAllTransactionsOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) supplierDao.deleteTransactionsByIds(toDelete)
            if (toUpsert.isNotEmpty()) supplierDao.insertAllTransactions(toUpsert)
        }
    }

    private suspend fun reconcileProducts(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseProduct(it) }
        val remoteIds = remote.map { it.id }.toSet()
        val existing = productDao.getAllOnce()
        val existingById = existing.associateBy { it.id }

        val mergedRemote = remote.map { rp ->
            val local = existingById[rp.id]
            val localFileExists = local != null &&
                local.photoPath.isNotBlank() &&
                java.io.File(local.photoPath).exists()

            when {
                rp.photoData.isNotBlank() -> {
                    val path = if (localFileExists && local!!.photoData == rp.photoData) {
                        local.photoPath
                    } else {
                        ImageUtils.restoreProductPhotoFromBase64(appContext, rp.id, rp.photoData)
                            .ifBlank { if (localFileExists) local!!.photoPath else "" }
                    }
                    rp.copy(photoPath = path)
                }
                localFileExists -> {
                    val localPath = local!!.photoPath
                    val encoded = local.photoData.ifBlank { ImageUtils.encodeProductPhotoToBase64(localPath) }
                    rp.copy(photoPath = localPath, photoData = encoded)
                }
                else -> rp
            }
        }

        val protectedIds = db.withTransaction {
            val protected = getProtectedIds(CloudCollections.PRODUCTS)
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protected }
            val toUpsert = mergedRemote.filter { it.id !in protected }
            if (toDelete.isNotEmpty()) productDao.deleteByIds(toDelete)
            if (toUpsert.isNotEmpty()) productDao.insertAll(toUpsert)
            protected
        }

        // Backfill missing cloud photoData for local-only photos created before cloud photo backup
        var queuedPhotoBackfill = false
        mergedRemote.forEach { prod ->
            val local = existingById[prod.id]
            if (prod.id !in protectedIds && local != null && local.photoPath.isNotBlank() && prod.photoData.isNotBlank() &&
                remote.firstOrNull { it.id == prod.id }?.photoData.isNullOrBlank()
            ) {
                queuePendingUpsert(CloudCollections.PRODUCTS, prod.id)
                queuedPhotoBackfill = true
            }
        }
        if (queuedPhotoBackfill) triggerSyncFlush()
    }

    private suspend fun reconcileCatalogTags(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseCatalogTag(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.CATALOG_TAGS)
            val existing = productDao.getAllTagsOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) productDao.deleteTagsByIds(toDelete)
            if (toUpsert.isNotEmpty()) productDao.insertAllTags(toUpsert)
        }
    }

    private suspend fun reconcileSales(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseSale(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.SALES)
            val existing = saleDao.getAllOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) saleDao.deleteByIds(toDelete)
            if (toUpsert.isNotEmpty()) saleDao.insertAll(toUpsert)
        }
    }

    private suspend fun reconcileOrders(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseOrder(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.ORDERS)
            val existing = orderDao.getAllOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) orderDao.deleteByIds(toDelete)
            if (toUpsert.isNotEmpty()) orderDao.insertAll(toUpsert)
        }
    }

    private suspend fun reconcilePurchases(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parsePurchase(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.PURCHASES)
            val existing = purchaseDao.getAllOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) purchaseDao.deleteByIds(toDelete)
            if (toUpsert.isNotEmpty()) purchaseDao.insertAll(toUpsert)
        }
    }

    private suspend fun reconcileStaff(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseStaff(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.STAFF)
            val existing = staffDao.getAllStaffOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) staffDao.deleteStaffByIds(toDelete)
            if (toUpsert.isNotEmpty()) staffDao.insertAllStaff(toUpsert)
        }
        ensureAutoAttendanceAfterNoon()
    }

    private suspend fun reconcileAttendance(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseStaffAttendance(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.STAFF_ATTENDANCE)
            val existing = staffDao.getAllAttendanceOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) staffDao.deleteAttendanceByIds(toDelete)
            if (toUpsert.isNotEmpty()) staffDao.insertAllAttendance(toUpsert)
        }
        ensureAutoAttendanceAfterNoon()
    }

    private suspend fun reconcileAdvances(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseStaffAdvance(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.STAFF_ADVANCES)
            val existing = staffDao.getAllAdvancesOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) staffDao.deleteAdvancesByIds(toDelete)
            if (toUpsert.isNotEmpty()) staffDao.insertAllAdvances(toUpsert)
        }
    }

    private suspend fun reconcileSalaryPayments(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseStaffSalaryPayment(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.STAFF_SALARY_PAYMENTS)
            val existing = staffDao.getAllSalaryPaymentsOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) staffDao.deleteSalaryPaymentsByIds(toDelete)
            if (toUpsert.isNotEmpty()) staffDao.insertAllSalaryPayments(toUpsert)
        }
    }

    private suspend fun reconcileNotes(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseBusinessNote(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.NOTES)
            val existing = noteDao.getAllNotesOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) noteDao.deleteNotesByIds(toDelete)
            if (toUpsert.isNotEmpty()) noteDao.insertAllNotes(toUpsert)
        }
    }

    private suspend fun reconcileNotifications(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseAppNotification(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.NOTIFICATIONS)
            val existing = noteDao.getAllNotificationsOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) noteDao.deleteNotificationsByIds(toDelete)
            if (toUpsert.isNotEmpty()) noteDao.insertAllNotifications(toUpsert)
        }
    }

    private suspend fun reconcileMarketSchedules(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseMarketSchedule(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.MARKET_SCHEDULES)
            val existing = smartDao.getAllMarketSchedulesOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) smartDao.deleteMarketSchedulesByIds(toDelete)
            if (toUpsert.isNotEmpty()) smartDao.insertAllMarketSchedules(toUpsert)
        }
    }

    private suspend fun reconcileCashClosings(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseCashClosing(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.CASH_CLOSINGS)
            val existing = smartDao.getAllCashClosingsOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) smartDao.deleteCashClosingsByIds(toDelete)
            if (toUpsert.isNotEmpty()) smartDao.insertAllCashClosings(toUpsert)
        }
    }

    suspend fun queueMarketScheduleUpsertAndFlush(id: Long) {
        queuePendingUpsert(CloudCollections.MARKET_SCHEDULES, id)
        triggerSyncFlush()
    }

    suspend fun queueMarketScheduleDeleteAndFlush(id: Long) {
        queuePendingDelete(CloudCollections.MARKET_SCHEDULES, id)
        triggerSyncFlush()
    }

    suspend fun queueCashClosingUpsertAndFlush(id: Long) {
        queuePendingUpsert(CloudCollections.CASH_CLOSINGS, id)
        triggerSyncFlush()
    }

    suspend fun queueCashClosingDeleteAndFlush(id: Long) {
        queuePendingDelete(CloudCollections.CASH_CLOSINGS, id)
        triggerSyncFlush()
    }

    private suspend fun reconcileStockAdjustments(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseStockAdjustment(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.STOCK_ADJUSTMENTS)
            val existing = smartDao.getAllStockAdjustmentsOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) smartDao.deleteStockAdjustmentsByIds(toDelete)
            if (toUpsert.isNotEmpty()) smartDao.insertAllStockAdjustments(toUpsert)
        }
    }

    private suspend fun reconcileWarehouseStock(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseWarehouseStock(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.WAREHOUSE_STOCK)
            val existing = smartDao.getAllWarehouseStocksOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) smartDao.deleteWarehouseStocksByIds(toDelete)
            if (toUpsert.isNotEmpty()) smartDao.insertAllWarehouseStocks(toUpsert)
        }
    }

    private suspend fun reconcileStockTransfers(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseStockTransfer(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.STOCK_TRANSFERS)
            val existing = smartDao.getAllStockTransfersOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) smartDao.deleteStockTransfersByIds(toDelete)
            if (toUpsert.isNotEmpty()) smartDao.insertAllStockTransfers(toUpsert)
        }
    }

    private suspend fun reconcilePaymentBreakdowns(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parsePaymentBreakdown(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.PAYMENT_BREAKDOWNS)
            val existing = smartDao.getAllPaymentBreakdownsOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) smartDao.deletePaymentBreakdownsByIds(toDelete)
            if (toUpsert.isNotEmpty()) smartDao.insertAllPaymentBreakdowns(toUpsert)
        }
    }

    private suspend fun reconcileChequeInstallments(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseChequeInstallment(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.CHEQUE_INSTALLMENTS)
            val existing = smartDao.getAllChequeInstallmentsOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) smartDao.deleteChequeInstallmentsByIds(toDelete)
            if (toUpsert.isNotEmpty()) smartDao.insertAllChequeInstallments(toUpsert)
        }
    }

    private suspend fun reconcileTrashItems(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseTrashItem(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.TRASH_ITEMS)
            val existing = smartDao.getAllTrashItemsOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) smartDao.deleteTrashItemsByIds(toDelete)
            if (toUpsert.isNotEmpty()) smartDao.insertAllTrashItems(toUpsert)
        }
    }

    private suspend fun reconcileProductBundles(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseProductBundle(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.PRODUCT_BUNDLES)
            val existing = smartDao.getAllBundlesOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) smartDao.deleteBundlesByIds(toDelete)
            if (toUpsert.isNotEmpty()) smartDao.insertAllBundles(toUpsert)
        }
    }

    private suspend fun reconcileMessageTemplates(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseMessageTemplate(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.MESSAGE_TEMPLATES)
            val existing = smartDao.getAllTemplatesOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) smartDao.deleteTemplatesByIds(toDelete)
            if (toUpsert.isNotEmpty()) smartDao.insertAllTemplates(toUpsert)
        }
    }

    private suspend fun reconcileParkedBills(docs: List<DocumentSnapshot>, isFromCache: Boolean) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseParkedBill(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val protectedIds = getProtectedIds(CloudCollections.PARKED_BILLS)
            val existing = smartDao.getAllParkedBillsOnce()
            val toDelete = if (isFromCache) emptyList() else existing.map { it.id }.filter { it !in remoteIds && it !in protectedIds }
            val toUpsert = remote.filter { it.id !in protectedIds }
            if (toDelete.isNotEmpty()) smartDao.deleteParkedBillsByIds(toDelete)
            if (toUpsert.isNotEmpty()) smartDao.insertAllParkedBills(toUpsert)
        }
    }

    suspend fun queueStockAdjustmentUpsertAndFlush(id: Long) {
        queuePendingUpsert(CloudCollections.STOCK_ADJUSTMENTS, id)
        triggerSyncFlush()
    }

    suspend fun queueStockAdjustmentDeleteAndFlush(id: Long) {
        queuePendingDelete(CloudCollections.STOCK_ADJUSTMENTS, id)
        triggerSyncFlush()
    }

    suspend fun queueWarehouseStockUpsertAndFlush(id: Long) {
        queuePendingUpsert(CloudCollections.WAREHOUSE_STOCK, id)
        triggerSyncFlush()
    }

    suspend fun queueWarehouseStockDeleteAndFlush(id: Long) {
        queuePendingDelete(CloudCollections.WAREHOUSE_STOCK, id)
        triggerSyncFlush()
    }

    suspend fun queueWarehouseTransferOpsAndFlush(warehouseIds: List<Long>, transferId: Long) {
        warehouseIds.forEach { queuePendingUpsert(CloudCollections.WAREHOUSE_STOCK, it) }
        queuePendingUpsert(CloudCollections.STOCK_TRANSFERS, transferId)
        triggerSyncFlush()
    }

    suspend fun queuePaymentBreakdownUpsertAndFlush(id: Long) {
        queuePendingUpsert(CloudCollections.PAYMENT_BREAKDOWNS, id)
        triggerSyncFlush()
    }

    suspend fun queuePaymentBreakdownDeleteAndFlush(id: Long) {
        queuePendingDelete(CloudCollections.PAYMENT_BREAKDOWNS, id)
        triggerSyncFlush()
    }

    suspend fun queueChequeInstallmentUpsertAndFlush(id: Long) {
        queuePendingUpsert(CloudCollections.CHEQUE_INSTALLMENTS, id)
        triggerSyncFlush()
    }

    suspend fun queueChequeInstallmentDeleteAndFlush(id: Long) {
        queuePendingDelete(CloudCollections.CHEQUE_INSTALLMENTS, id)
        triggerSyncFlush()
    }

    suspend fun queueTrashItemDeleteAndFlush(id: Long) {
        queuePendingDelete(CloudCollections.TRASH_ITEMS, id)
        triggerSyncFlush()
    }

    suspend fun queueTrashItemsDeleteAndFlush(ids: List<Long>) {
        if (ids.isEmpty()) return
        ids.forEach { queuePendingDelete(CloudCollections.TRASH_ITEMS, it) }
        triggerSyncFlush()
    }

    suspend fun queueProductBundleUpsertAndFlush(id: Long) {
        queuePendingUpsert(CloudCollections.PRODUCT_BUNDLES, id)
        triggerSyncFlush()
    }

    suspend fun queueProductBundleDeleteAndFlush(id: Long) {
        queuePendingDelete(CloudCollections.PRODUCT_BUNDLES, id)
        triggerSyncFlush()
    }

    suspend fun queueMessageTemplateUpsertAndFlush(id: Long) {
        queuePendingUpsert(CloudCollections.MESSAGE_TEMPLATES, id)
        triggerSyncFlush()
    }

    suspend fun queueMessageTemplatesUpsertAndFlush(ids: List<Long>) {
        if (ids.isEmpty()) return
        ids.forEach { queuePendingUpsert(CloudCollections.MESSAGE_TEMPLATES, it) }
        triggerSyncFlush()
    }

    suspend fun queueMessageTemplateDeleteAndFlush(id: Long) {
        queuePendingDelete(CloudCollections.MESSAGE_TEMPLATES, id)
        triggerSyncFlush()
    }

    suspend fun queueParkedBillUpsertAndFlush(id: Long) {
        queuePendingUpsert(CloudCollections.PARKED_BILLS, id)
        triggerSyncFlush()
    }

    suspend fun queueParkedBillDeleteAndFlush(id: Long) {
        queuePendingDelete(CloudCollections.PARKED_BILLS, id)
        triggerSyncFlush()
    }

    // ---- Business Operations (Optimistic Room Write + Async Firestore Sync) ----
    suspend fun addCustomer(
        name: String,
        phone: String,
        address: String,
        openingBalance: Double = 0.0,
        marketArea: String = "",
        locationUrl: String = ""
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val id = UniqueIdGenerator.nextId()
        val customer = CustomerEntity(
            id = id,
            name = name.trim(),
            phone = phone.trim(),
            address = address.trim(),
            openingBalance = openingBalance,
            currentBalance = openingBalance,
            createdAt = now,
            marketArea = marketArea.trim(),
            locationUrl = locationUrl.trim()
        )
        db.withTransaction {
            customerDao.insert(customer)
            queuePendingUpsert(CloudCollections.CUSTOMERS, id)
            if (openingBalance > 0.0) {
                val entryId = UniqueIdGenerator.nextId()
                val entry = LedgerEntryEntity(
                    id = entryId,
                    customerId = id,
                    type = LedgerType.OPENING_DUE.name,
                    saleAmount = openingBalance,
                    depositAmount = 0.0,
                    balanceAfter = openingBalance,
                    description = "পূর্বের জের",
                    paymentMethod = "জের",
                    timestamp = now
                )
                ledgerDao.insert(entry)
                queuePendingUpsert(CloudCollections.LEDGER_ENTRIES, entryId)
            }
        }
        triggerSyncFlush()
        id
    }

    suspend fun updateCustomer(customer: CustomerEntity) = withContext(Dispatchers.IO) {
        db.withTransaction {
            customerDao.update(customer)
            queuePendingUpsert(CloudCollections.CUSTOMERS, customer.id)
        }
        triggerSyncFlush()
    }

    suspend fun updateCustomerPromisedDate(customerId: Long, promisedDateMillis: Long?) = withContext(Dispatchers.IO) {
        val updated = db.withTransaction {
            val current = customerDao.getById(customerId) ?: return@withTransaction null
            val upd = current.copy(promisedPayDateMillis = promisedDateMillis)
            customerDao.update(upd)
            queuePendingUpsert(CloudCollections.CUSTOMERS, upd.id)
            upd
        }
        if (updated != null) triggerSyncFlush()
    }

    suspend fun deleteCustomer(customer: CustomerEntity) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val payload = JSONObject().apply {
                put("name", customer.name)
                put("phone", customer.phone)
                put("address", customer.address)
                put("currentBalance", customer.currentBalance)
            }.toString()
            val trashId = UniqueIdGenerator.nextId()
            db.smartFeaturesDao().insertTrashItem(
                TrashItemEntity(
                    id = trashId,
                    entityType = TrashEntityType.CUSTOMER,
                    displayTitle = customer.name,
                    subtitle = customer.phone.ifBlank { "বাকি: ${BengaliFormat.formatTaka(customer.currentBalance)}" },
                    payloadJson = payload
                )
            )
            queuePendingUpsert(CloudCollections.TRASH_ITEMS, trashId)
            val list = ledgerDao.getForCustomerOnce(customer.id)
            list.forEach {
                ledgerDao.deleteById(it.id)
                queuePendingDelete(CloudCollections.LEDGER_ENTRIES, it.id)
            }
            customerDao.delete(customer)
            queuePendingDelete(CloudCollections.CUSTOMERS, customer.id)
        }
        triggerSyncFlush()
    }

    data class LedgerInsertResult(
        val entryId: Long,
        val newBalance: Double
    )

    suspend fun addLedgerEntry(
        customerId: Long,
        type: LedgerType,
        saleAmount: Double,
        depositAmount: Double,
        description: String,
        paymentMethod: String = "নগদ",
        photoPath: String? = null,
        timestamp: Long = System.currentTimeMillis()
    ): LedgerInsertResult = withContext(Dispatchers.IO) {
        val entryId = UniqueIdGenerator.nextId()
        val entry = LedgerEntryEntity(
            id = entryId,
            customerId = customerId,
            type = type.name,
            saleAmount = saleAmount,
            depositAmount = depositAmount,
            balanceAfter = 0.0,
            description = description.ifBlank { type.labelBn },
            paymentMethod = paymentMethod,
            photoPath = photoPath,
            timestamp = timestamp
        )
        db.withTransaction {
            ledgerDao.insert(entry)
            queuePendingUpsert(CloudCollections.LEDGER_ENTRIES, entryId)
        }
        val updatedBal = recalculateCustomerBalance(customerId, syncToCloud = true)
        val customer = db.withTransaction { customerDao.getById(customerId) }
        if (customer != null && customer.creditLimit > 0.005 && updatedBal > customer.creditLimit && saleAmount > 0.005) {
            val notifId = UniqueIdGenerator.nextId()
            val notif = AppNotificationEntity(
                id = notifId,
                title = "ক্রেডিট লিমিট অতিক্রম",
                message = "${customer.name} এর বাকি (${BengaliFormat.formatTaka(updatedBal)}) ক্রেডিট লিমিট (${BengaliFormat.formatTaka(customer.creditLimit)}) অতিক্রম করেছে।",
                type = "DUE",
                isRead = false,
                timestamp = timestamp
            )
            db.withTransaction {
                noteDao.insertNotification(notif)
                queuePendingUpsert(CloudCollections.NOTIFICATIONS, notifId)
            }
        }
        triggerSyncFlush()
        LedgerInsertResult(entryId = entryId, newBalance = updatedBal)
    }

    suspend fun updateLedgerEntry(entry: LedgerEntryEntity): Double = withContext(Dispatchers.IO) {
        db.withTransaction {
            ledgerDao.update(entry)
            queuePendingUpsert(CloudCollections.LEDGER_ENTRIES, entry.id)
        }
        val bal = recalculateCustomerBalance(entry.customerId, syncToCloud = true)
        triggerSyncFlush()
        bal
    }

    suspend fun deleteLedgerEntry(entryId: Long, customerId: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            ledgerDao.deleteById(entryId)
            queuePendingDelete(CloudCollections.LEDGER_ENTRIES, entryId)
        }
        recalculateCustomerBalance(customerId, syncToCloud = true)
        triggerSyncFlush()
    }

    suspend fun recalculateCustomerBalance(customerId: Long, syncToCloud: Boolean = true): Double = withContext(Dispatchers.IO) {
        var changedAny = false
        val running = db.withTransaction {
            val customer = customerDao.getById(customerId) ?: return@withTransaction 0.0
            val entries = ledgerDao.getForCustomerOnce(customerId)
            var sum = 0.0
            for (entry in entries) {
                sum += (entry.saleAmount - entry.depositAmount)
                if (entry.balanceAfter != sum) {
                    val updatedEntry = entry.copy(balanceAfter = sum)
                    ledgerDao.update(updatedEntry)
                    if (syncToCloud) queuePendingUpsert(CloudCollections.LEDGER_ENTRIES, updatedEntry.id)
                    changedAny = true
                }
            }
            if (customer.currentBalance != sum) {
                val uc = customer.copy(currentBalance = sum)
                customerDao.update(uc)
                if (syncToCloud) queuePendingUpsert(CloudCollections.CUSTOMERS, uc.id)
                changedAny = true
            }
            sum
        }
        if (syncToCloud && changedAny) {
            triggerSyncFlush()
        }
        running
    }

    suspend fun recordDueCollection(
        customerId: Long,
        amount: Double,
        paymentMethod: String,
        note: String,
        timestamp: Long = System.currentTimeMillis()
    ): Double {
        val desc = if (note.isBlank()) "বাকি আদায় ($paymentMethod)" else "$note ($paymentMethod)"
        return addLedgerEntry(
            customerId = customerId,
            type = LedgerType.PAYMENT,
            saleAmount = 0.0,
            depositAmount = amount,
            description = desc,
            paymentMethod = paymentMethod,
            timestamp = timestamp
        ).newBalance
    }

    suspend fun addOrUpdateSupplier(
        existingId: Long? = null,
        name: String,
        entityType: String,
        companyName: String,
        phone: String,
        address: String,
        category: String,
        notes: String,
        direction: String, // PABO or DEBO
        amount: Double,
        txDescription: String,
        txTimestamp: Long = System.currentTimeMillis()
    ): Long = withContext(Dispatchers.IO) {
        var createdSup: SupplierEntity? = null
        var updatedSup: SupplierEntity? = null
        var createdTx: SupplierTransactionEntity? = null
        val id = db.withTransaction {
            val resolvedId = if (existingId == null || existingId == 0L) {
                val newId = UniqueIdGenerator.nextId()
                val sup = SupplierEntity(
                    id = newId,
                    name = name.trim(),
                    entityType = entityType,
                    companyName = companyName.trim(),
                    phone = phone.trim(),
                    address = address.trim(),
                    category = category.trim(),
                    notes = notes.trim(),
                    receivableAmount = if (direction == "PABO") amount else 0.0,
                    payableAmount = if (direction == "DEBO") amount else 0.0,
                    createdAt = txTimestamp
                )
                supplierDao.insert(sup)
                queuePendingUpsert(CloudCollections.SUPPLIERS, newId)
                newId
            } else {
                val current = supplierDao.getById(existingId)
                if (current != null) {
                    val newPabo = current.receivableAmount + if (direction == "PABO") amount else 0.0
                    val newDebo = current.payableAmount + if (direction == "DEBO") amount else 0.0
                    val updated = current.copy(
                        name = name.trim(),
                        entityType = entityType,
                        companyName = companyName.trim(),
                        phone = phone.trim(),
                        address = address.trim(),
                        category = category.trim(),
                        notes = notes.trim(),
                        receivableAmount = newPabo,
                        payableAmount = newDebo
                    )
                    supplierDao.update(updated)
                    queuePendingUpsert(CloudCollections.SUPPLIERS, updated.id)
                }
                existingId
            }

            if (amount > 0.0) {
                val txId = UniqueIdGenerator.nextId()
                val tx = SupplierTransactionEntity(
                    id = txId,
                    supplierId = resolvedId,
                    direction = direction,
                    amount = amount,
                    description = txDescription.ifBlank {
                        if (direction == "DEBO") "সাপ্লায়ার দেবো হিসাব" else "সাপ্লায়ার পাবো হিসাব"
                    },
                    timestamp = txTimestamp
                )
                supplierDao.insertTransaction(tx)
                queuePendingUpsert(CloudCollections.SUPPLIER_TRANSACTIONS, txId)
            }
            resolvedId
        }
        triggerSyncFlush()
        id
    }

    suspend fun addSupplierTransaction(
        supplierId: Long,
        direction: String,
        amount: Double,
        description: String,
        timestamp: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        val changed = db.withTransaction {
            val supplier = supplierDao.getById(supplierId) ?: return@withTransaction false
            val newPabo = supplier.receivableAmount + if (direction == "PABO") amount else 0.0
            val newDebo = supplier.payableAmount + if (direction == "DEBO") amount else 0.0
            val updated = supplier.copy(receivableAmount = newPabo, payableAmount = newDebo)
            supplierDao.update(updated)
            queuePendingUpsert(CloudCollections.SUPPLIERS, updated.id)

            val txId = UniqueIdGenerator.nextId()
            val tx = SupplierTransactionEntity(
                id = txId,
                supplierId = supplierId,
                direction = direction,
                amount = amount,
                description = description.ifBlank {
                    if (direction == "DEBO") "দেবো এন্ট্রি" else "পাবো এন্ট্রি"
                },
                timestamp = timestamp
            )
            supplierDao.insertTransaction(tx)
            queuePendingUpsert(CloudCollections.SUPPLIER_TRANSACTIONS, txId)
            true
        }
        if (changed) triggerSyncFlush()
    }

    suspend fun deleteSupplier(supplier: SupplierEntity) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val list = supplierDao.getTransactionsForSupplier(supplier.id)
            list.forEach { queuePendingDelete(CloudCollections.SUPPLIER_TRANSACTIONS, it.id) }
            supplierDao.deleteTransactionsForSupplier(supplier.id)
            supplierDao.delete(supplier)
            queuePendingDelete(CloudCollections.SUPPLIERS, supplier.id)
        }
        triggerSyncFlush()
    }

    suspend fun saveProduct(product: ProductEntity): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val isNew = product.id == 0L
        val assignedId = if (isNew) UniqueIdGenerator.nextId() else product.id
        val encodedPhoto = when {
            product.photoPath.isBlank() -> ""
            product.photoData.isNotBlank() -> product.photoData
            else -> ImageUtils.encodeProductPhotoToBase64(product.photoPath)
        }
        val toSave = product.copy(
            id = assignedId,
            name = product.name.trim(),
            category = product.category.trim(),
            brand = product.brand.trim(),
            stockUnit = product.stockUnit.trim().ifBlank { "পিস" },
            details = product.details.trim(),
            photoData = encodedPhoto,
            updatedAt = now
        )
        val createdTags = mutableListOf<CatalogTagEntity>()
        db.withTransaction {
            listOf(
                "CATEGORY" to toSave.category,
                "BRAND" to toSave.brand,
                "UNIT" to toSave.stockUnit
            ).forEach { (kind, rawName) ->
                val trimmed = rawName.trim()
                if (trimmed.isNotBlank() && productDao.findTag(kind, trimmed) == null) {
                    val tagId = UniqueIdGenerator.nextId()
                    val tag = CatalogTagEntity(id = tagId, kind = kind, name = trimmed)
                    productDao.insertTag(tag)
                    queuePendingUpsert(CloudCollections.CATALOG_TAGS, tagId)
                    createdTags.add(tag)
                }
            }
            if (isNew) {
                productDao.insert(toSave)
            } else {
                productDao.update(toSave)
            }
            queuePendingUpsert(CloudCollections.PRODUCTS, assignedId)
        }
        triggerSyncFlush()
        assignedId
    }

    suspend fun deleteProduct(product: ProductEntity) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val payload = JSONObject().apply {
                put("name", product.name)
                put("category", product.category)
                put("brand", product.brand)
                put("stockUnit", product.stockUnit)
                put("purchasePrice", product.purchasePrice)
                put("sellingPrice", product.sellingPrice)
                put("wholesalePrice", product.wholesalePrice)
                put("stock", product.stock)
                put("details", product.details)
                put("photoPath", product.photoPath)
            }.toString()
            val trashId = UniqueIdGenerator.nextId()
            db.smartFeaturesDao().insertTrashItem(
                TrashItemEntity(
                    id = trashId,
                    entityType = TrashEntityType.PRODUCT,
                    displayTitle = product.name,
                    subtitle = "${product.category.ifBlank { "পণ্য" }} • স্টক: ${BengaliFormat.formatNumber(product.stock)} ${product.stockUnit}",
                    payloadJson = payload
                )
            )
            queuePendingUpsert(CloudCollections.TRASH_ITEMS, trashId)
            productDao.delete(product)
            queuePendingDelete(CloudCollections.PRODUCTS, product.id)
        }
        triggerSyncFlush()
    }

    suspend fun addCatalogTag(kind: String, name: String) = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return@withContext
        val added = db.withTransaction {
            if (productDao.findTag(kind, trimmed) == null) {
                val tagId = UniqueIdGenerator.nextId()
                val newTag = CatalogTagEntity(id = tagId, kind = kind, name = trimmed)
                productDao.insertTag(newTag)
                queuePendingUpsert(CloudCollections.CATALOG_TAGS, tagId)
                true
            } else {
                false
            }
        }
        if (added) triggerSyncFlush()
    }

    suspend fun deleteCatalogTag(id: Long) = withContext(Dispatchers.IO) {
        val deleted = db.withTransaction {
            val tag = productDao.getTagById(id) ?: return@withTransaction false
            productDao.deleteTagById(id)
            queuePendingDelete(CloudCollections.CATALOG_TAGS, id)
            val affected = when (tag.kind) {
                "CATEGORY" -> {
                    productDao.clearCategoryOnProducts(tag.name)
                    productDao.getAllOnce().filter { it.category.isBlank() }
                }
                "BRAND" -> {
                    productDao.clearBrandOnProducts(tag.name)
                    productDao.getAllOnce().filter { it.brand.isBlank() }
                }
                else -> emptyList()
            }
            affected.forEach { queuePendingUpsert(CloudCollections.PRODUCTS, it.id) }
            true
        }
        if (deleted) triggerSyncFlush()
    }

    suspend fun recordPurchase(
        productId: Long,
        quantity: Double,
        unitCost: Double,
        supplierName: String,
        note: String,
        timestamp: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        val recorded = db.withTransaction {
            val product = productDao.getById(productId) ?: return@withTransaction false
            val newStock = product.stock + quantity
            val upd = product.copy(
                stock = newStock,
                purchasePrice = unitCost,
                updatedAt = timestamp
            )
            productDao.update(upd)
            queuePendingUpsert(CloudCollections.PRODUCTS, upd.id)

            val purchaseId = UniqueIdGenerator.nextId()
            val purchase = PurchaseEntity(
                id = purchaseId,
                productId = product.id,
                productName = product.name,
                supplierName = supplierName.trim(),
                quantity = quantity,
                unitCost = unitCost,
                totalCost = quantity * unitCost,
                note = note.trim(),
                timestamp = timestamp
            )
            purchaseDao.insert(purchase)
            queuePendingUpsert(CloudCollections.PURCHASES, purchaseId)
            true
        }
        if (recorded) triggerSyncFlush()
    }

    suspend fun completeSale(
        customer: CustomerEntity?,
        items: List<LineItemDto>,
        discount: Double,
        paidAmount: Double,
        timestamp: Long = System.currentTimeMillis()
    ): Long = withContext(Dispatchers.IO) {
        val subtotal = items.sumOf { it.total }
        val grandTotal = (subtotal - discount).coerceAtLeast(0.0)
        val paid = paidAmount.coerceAtLeast(0.0)
        val due = (grandTotal - paid).coerceAtLeast(0.0)

        val invoiceNo = "INV-${(timestamp % 100000).toString().padStart(5, '0')}"
        val summary = items.joinToString(", ") { "${it.productName} (${BengaliFormat.formatNumber(it.quantity)} ${it.unit})" }
        val saleId = UniqueIdGenerator.nextId()
        val sale = SaleEntity(
            id = saleId,
            invoiceNo = invoiceNo,
            customerId = customer?.id,
            customerName = customer?.name ?: "সাধারণ / নগদ কাস্টমার",
            customerPhone = customer?.phone ?: "",
            isWalkIn = customer == null,
            subtotal = subtotal,
            discount = discount,
            grandTotal = grandTotal,
            paidAmount = paid,
            dueAmount = due,
            itemsSummary = summary,
            itemsJson = LineItemDto.toJson(items),
            timestamp = timestamp
        )

        db.withTransaction {
            for (item in items) {
                val product = productDao.getById(item.productId)
                if (product != null) {
                    val updatedStock = (product.stock - item.quantity).coerceAtLeast(0.0)
                    val updatedProduct = product.copy(stock = updatedStock, updatedAt = timestamp)
                    productDao.update(updatedProduct)
                    queuePendingUpsert(CloudCollections.PRODUCTS, updatedProduct.id)
                }
            }
            saleDao.insert(sale)
            queuePendingUpsert(CloudCollections.SALES, saleId)
        }
        triggerSyncFlush()

        if (customer != null) {
            addLedgerEntry(
                customerId = customer.id,
                type = LedgerType.SALE,
                saleAmount = grandTotal,
                depositAmount = paid,
                description = "POS বিক্রয় ($invoiceNo): $summary",
                paymentMethod = if (due <= 0.0) "নগদ" else "বাকি/আংশিক",
                timestamp = timestamp
            )
        }
        saleId
    }

    suspend fun createOrder(
        customer: CustomerEntity?,
        customerName: String,
        customerPhone: String,
        deliveryAddress: String,
        deliveryDateMillis: Long,
        items: List<LineItemDto>,
        notes: String
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val total = items.sumOf { it.total }
        val orderNo = "ORD-${(now % 100000).toString().padStart(5, '0')}"
        val summary = items.joinToString(", ") { "${it.productName} (${BengaliFormat.formatNumber(it.quantity)} ${it.unit})" }
        val orderId = UniqueIdGenerator.nextId()
        val order = OrderEntity(
            id = orderId,
            orderNo = orderNo,
            customerId = customer?.id,
            customerName = customer?.name ?: customerName.ifBlank { "কাস্টমার" },
            customerPhone = customer?.phone ?: customerPhone,
            deliveryAddress = deliveryAddress,
            deliveryDateMillis = deliveryDateMillis,
            status = "PENDING",
            totalAmount = total,
            itemsSummary = summary,
            itemsJson = LineItemDto.toJson(items),
            notes = notes,
            createdAt = now
        )
        db.withTransaction {
            orderDao.insert(order)
            queuePendingUpsert(CloudCollections.ORDERS, orderId)
        }
        triggerSyncFlush()
        orderId
    }

    suspend fun updateOrder(
        existing: OrderEntity,
        customer: CustomerEntity?,
        customerName: String,
        customerPhone: String,
        deliveryAddress: String,
        deliveryDateMillis: Long,
        items: List<LineItemDto>,
        notes: String
    ) = withContext(Dispatchers.IO) {
        val total = items.sumOf { it.total }
        val summary = items.joinToString(", ") { "${it.productName} (${BengaliFormat.formatNumber(it.quantity)} ${it.unit})" }
        val updated = existing.copy(
            customerId = customer?.id,
            customerName = customer?.name ?: customerName.ifBlank { "কাস্টমার" },
            customerPhone = customer?.phone ?: customerPhone,
            deliveryAddress = deliveryAddress,
            deliveryDateMillis = deliveryDateMillis,
            totalAmount = total,
            itemsSummary = summary,
            itemsJson = LineItemDto.toJson(items),
            notes = notes
        )
        db.withTransaction {
            orderDao.update(updated)
            queuePendingUpsert(CloudCollections.ORDERS, updated.id)
        }
        triggerSyncFlush()
    }

    suspend fun deleteOrder(orderId: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val existing = orderDao.getById(orderId)
            if (existing != null) {
                val payload = JSONObject().apply {
                    put("customerName", existing.customerName)
                    put("customerPhone", existing.customerPhone)
                    put("deliveryAddress", existing.deliveryAddress)
                    put("deliveryDateMillis", existing.deliveryDateMillis)
                    put("itemsJson", existing.itemsJson)
                    put("notes", existing.notes)
                }.toString()
                val trashId = UniqueIdGenerator.nextId()
                db.smartFeaturesDao().insertTrashItem(
                    TrashItemEntity(
                        id = trashId,
                        entityType = TrashEntityType.ORDER,
                        displayTitle = "${existing.orderNo} — ${existing.customerName}",
                        subtitle = BengaliFormat.formatTaka(existing.totalAmount),
                        payloadJson = payload
                    )
                )
                queuePendingUpsert(CloudCollections.TRASH_ITEMS, trashId)
            }
            orderDao.deleteById(orderId)
            queuePendingDelete(CloudCollections.ORDERS, orderId)
        }
        triggerSyncFlush()
    }

    suspend fun markOrderDelivered(order: OrderEntity, paidInFull: Boolean = true) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val items = LineItemDto.fromJson(order.itemsJson)

        var effectiveCustomerId = order.customerId
        if (!paidInFull && effectiveCustomerId == null) {
            val cleanName = order.customerName.trim().ifBlank { "কাস্টমার" }
            val cleanPhone = BengaliFormat.toEnglishDigits(order.customerPhone.trim())
            val existingCustomers = customerDao.getAllOnce()
            val matched = existingCustomers.firstOrNull { c ->
                (cleanPhone.isNotBlank() && BengaliFormat.toEnglishDigits(c.phone) == cleanPhone) ||
                    c.name.equals(cleanName, ignoreCase = true)
            }
            effectiveCustomerId = matched?.id ?: addCustomer(
                name = cleanName,
                phone = cleanPhone,
                address = order.deliveryAddress.trim(),
                openingBalance = 0.0
            )
        }

        val deliveredOrder = order.copy(
            customerId = effectiveCustomerId,
            status = "DELIVERED",
            deliveredAt = now
        )

        val paid = if (paidInFull) order.totalAmount else 0.0
        val due = order.totalAmount - paid
        val saleId = UniqueIdGenerator.nextId()
        val sale = SaleEntity(
            id = saleId,
            invoiceNo = order.orderNo,
            customerId = effectiveCustomerId,
            customerName = order.customerName,
            customerPhone = order.customerPhone,
            isWalkIn = effectiveCustomerId == null,
            subtotal = order.totalAmount,
            discount = 0.0,
            grandTotal = order.totalAmount,
            paidAmount = paid,
            dueAmount = due,
            itemsSummary = order.itemsSummary,
            itemsJson = order.itemsJson,
            timestamp = now
        )

        val notifId = UniqueIdGenerator.nextId()
        val notif = AppNotificationEntity(
            id = notifId,
            title = "ডেলিভারি সফল",
            message = "${order.orderNo} (${order.customerName}) ডেলিভারি সম্পন্ন হয়েছে ও স্টক আপডেট হয়েছে।",
            type = "ORDER",
            isRead = false,
            timestamp = now
        )

        db.withTransaction {
            for (item in items) {
                val product = productDao.getById(item.productId)
                if (product != null) {
                    val updatedStock = (product.stock - item.quantity).coerceAtLeast(0.0)
                    val updatedProduct = product.copy(stock = updatedStock, updatedAt = now)
                    productDao.update(updatedProduct)
                    queuePendingUpsert(CloudCollections.PRODUCTS, updatedProduct.id)
                }
            }
            orderDao.update(deliveredOrder)
            queuePendingUpsert(CloudCollections.ORDERS, deliveredOrder.id)
            saleDao.insert(sale)
            queuePendingUpsert(CloudCollections.SALES, saleId)
            noteDao.insertNotification(notif)
            queuePendingUpsert(CloudCollections.NOTIFICATIONS, notifId)
        }
        triggerSyncFlush()

        if (effectiveCustomerId != null) {
            addLedgerEntry(
                customerId = effectiveCustomerId,
                type = LedgerType.SALE,
                saleAmount = order.totalAmount,
                depositAmount = paid,
                description = "অর্ডার ডেলিভারি (${order.orderNo}): ${order.itemsSummary}",
                paymentMethod = if (paidInFull) "নগদ" else "বাকি",
                timestamp = now
            )
        }
    }

    suspend fun addStaff(name: String, role: String, phone: String, monthlySalary: Double): Long = withContext(Dispatchers.IO) {
        val staffId = UniqueIdGenerator.nextId()
        val staff = StaffEntity(
            id = staffId,
            name = name.trim(),
            role = role.ifBlank { "বিক্রয়কর্মী" },
            phone = phone.trim(),
            monthlySalary = monthlySalary
        )
        db.withTransaction {
            staffDao.insertStaff(staff)
            queuePendingUpsert(CloudCollections.STAFF, staffId)
        }
        triggerSyncFlush()
        ensureAutoAttendanceAfterNoon()
        staffId
    }

    suspend fun updateStaff(staff: StaffEntity) = withContext(Dispatchers.IO) {
        val clean = staff.copy(
            name = staff.name.trim(),
            role = staff.role.trim().ifBlank { "বিক্রয়কর্মী" },
            phone = staff.phone.trim(),
            monthlySalary = staff.monthlySalary.coerceAtLeast(0.0)
        )
        db.withTransaction {
            staffDao.updateStaff(clean)
            queuePendingUpsert(CloudCollections.STAFF, clean.id)
        }
        triggerSyncFlush()
    }

    suspend fun deleteStaff(staff: StaffEntity) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val payload = JSONObject().apply {
                put("name", staff.name)
                put("role", staff.role)
                put("phone", staff.phone)
                put("monthlySalary", staff.monthlySalary)
            }.toString()
            val trashId = UniqueIdGenerator.nextId()
            db.smartFeaturesDao().insertTrashItem(
                TrashItemEntity(
                    id = trashId,
                    entityType = TrashEntityType.STAFF,
                    displayTitle = staff.name,
                    subtitle = "${staff.role} • বেতন: ${BengaliFormat.formatTaka(staff.monthlySalary)}",
                    payloadJson = payload
                )
            )
            queuePendingUpsert(CloudCollections.TRASH_ITEMS, trashId)
            val attIds = staffDao.getAllAttendanceOnce().filter { it.staffId == staff.id }.map { it.id }
            val advIds = staffDao.getAllAdvancesOnce().filter { it.staffId == staff.id }.map { it.id }
            val payIds = staffDao.getAllSalaryPaymentsOnce().filter { it.staffId == staff.id }.map { it.id }
            if (attIds.isNotEmpty()) {
                staffDao.deleteAttendanceByIds(attIds)
                attIds.forEach { queuePendingDelete(CloudCollections.STAFF_ATTENDANCE, it) }
            }
            if (advIds.isNotEmpty()) {
                staffDao.deleteAdvancesByIds(advIds)
                advIds.forEach { queuePendingDelete(CloudCollections.STAFF_ADVANCES, it) }
            }
            if (payIds.isNotEmpty()) {
                staffDao.deleteSalaryPaymentsByIds(payIds)
                payIds.forEach { queuePendingDelete(CloudCollections.STAFF_SALARY_PAYMENTS, it) }
            }
            staffDao.deleteStaff(staff)
            queuePendingDelete(CloudCollections.STAFF, staff.id)
        }
        triggerSyncFlush()
    }

    suspend fun ensureAutoAttendanceAfterNoon() = withContext(Dispatchers.IO) {
        val nowCal = Calendar.getInstance()
        if (nowCal.get(Calendar.HOUR_OF_DAY) < 12) return@withContext
        val todayKey = BengaliFormat.dateKey(
            nowCal.get(Calendar.YEAR),
            nowCal.get(Calendar.MONTH),
            nowCal.get(Calendar.DAY_OF_MONTH)
        )
        autoAttendanceMutex.withLock {
            val allStaff = staffDao.getAllStaffOnce()
            if (allStaff.isEmpty()) return@withLock
            val clearedKeys = prefs.getAutoAttendanceClearedKeys()
            var createdAny = false

            db.withTransaction {
                for (st in allStaff) {
                    val token = "${st.id}|$todayKey"
                    val existing = staffDao.getAttendance(st.id, todayKey)
                    if (existing == null && token !in clearedKeys) {
                        val attId = UniqueIdGenerator.nextId()
                        val att = StaffAttendanceEntity(
                            id = attId,
                            staffId = st.id,
                            dateKey = todayKey,
                            status = "PRESENT",
                            reason = "অটো উপস্থিত (১২টার পর)",
                            timestamp = System.currentTimeMillis()
                        )
                        staffDao.insertAttendance(att)
                        queuePendingUpsert(CloudCollections.STAFF_ATTENDANCE, attId)
                        createdAny = true
                    }
                }
            }

            if (createdAny) {
                triggerSyncFlush()
            }
        }
    }

    suspend fun setAttendance(
        staffId: Long,
        dateKey: String,
        status: String?,
        reason: String = ""
    ) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val matching = staffDao.getAllAttendanceOnce()
                .filter { it.staffId == staffId && it.dateKey == dateKey }
            if (matching.isNotEmpty()) {
                matching.forEach { queuePendingDelete(CloudCollections.STAFF_ATTENDANCE, it.id) }
                staffDao.deleteAttendanceForDay(staffId, dateKey)
            }
            if (status != null) {
                val attId = UniqueIdGenerator.nextId()
                val attendance = StaffAttendanceEntity(
                    id = attId,
                    staffId = staffId,
                    dateKey = dateKey,
                    status = status,
                    reason = reason.trim(),
                    timestamp = System.currentTimeMillis()
                )
                staffDao.insertAttendance(attendance)
                queuePendingUpsert(CloudCollections.STAFF_ATTENDANCE, attId)
            }
        }
        val token = "$staffId|$dateKey"
        if (status == null) {
            prefs.markAutoAttendanceCleared(listOf(token))
        } else {
            prefs.unmarkAutoAttendanceCleared(listOf(token))
        }
        triggerSyncFlush()
    }

    suspend fun addStaffAdvance(
        staffId: Long,
        amount: Double,
        note: String,
        timestamp: Long = System.currentTimeMillis(),
        sheetYearMonth: String = ""
    ) = withContext(Dispatchers.IO) {
        val advId = UniqueIdGenerator.nextId()
        val resolvedSheetYm = if (sheetYearMonth.length == 7 && sheetYearMonth[4] == '-') {
            sheetYearMonth
        } else {
            val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
            "${cal.get(Calendar.YEAR)}-${(cal.get(Calendar.MONTH) + 1).toString().padStart(2, '0')}"
        }
        val adv = StaffAdvanceEntity(
            id = advId,
            staffId = staffId,
            amount = amount,
            note = note.ifBlank { "বেতন অ্যাডভান্স" },
            timestamp = timestamp,
            sheetYearMonth = resolvedSheetYm
        )
        db.withTransaction {
            staffDao.insertAdvance(adv)
            queuePendingUpsert(CloudCollections.STAFF_ADVANCES, advId)
        }
        triggerSyncFlush()
    }

    suspend fun updateStaffAdvance(advance: StaffAdvanceEntity) = withContext(Dispatchers.IO) {
        val clean = advance.copy(
            amount = advance.amount.coerceAtLeast(0.0),
            note = advance.note.trim().ifBlank { "বেতন অ্যাডভান্স" },
            sheetYearMonth = advance.effectiveYearMonth()
        )
        db.withTransaction {
            staffDao.updateAdvance(clean)
            queuePendingUpsert(CloudCollections.STAFF_ADVANCES, clean.id)
        }
        triggerSyncFlush()
    }

    suspend fun deleteStaffAdvance(advanceId: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            staffDao.deleteAdvanceById(advanceId)
            queuePendingDelete(CloudCollections.STAFF_ADVANCES, advanceId)
        }
        triggerSyncFlush()
    }

    suspend fun markStaffSalaryPaid(
        staffId: Long,
        yearMonth: String,
        paidAmount: Double,
        paidAtTimestamp: Long = System.currentTimeMillis()
    ): StaffSalaryPaymentEntity = withContext(Dispatchers.IO) {
        val saved = db.withTransaction {
            val existing = staffDao.getSalaryPayment(staffId, yearMonth)
            if (existing != null) {
                existing
            } else {
                val payId = UniqueIdGenerator.nextId()
                val entity = StaffSalaryPaymentEntity(
                    id = payId,
                    staffId = staffId,
                    yearMonth = yearMonth,
                    paidAmount = paidAmount.coerceAtLeast(0.0),
                    paidAtTimestamp = paidAtTimestamp
                )
                staffDao.insertSalaryPayment(entity)
                queuePendingUpsert(CloudCollections.STAFF_SALARY_PAYMENTS, payId)
                entity
            }
        }
        triggerSyncFlush()
        saved
    }

    suspend fun addNote(
        title: String,
        content: String,
        tag: String,
        isPinned: Boolean = false,
        timestamp: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        val noteId = UniqueIdGenerator.nextId()
        val note = BusinessNoteEntity(
            id = noteId,
            title = title.trim(),
            content = content.trim(),
            tag = tag.ifBlank { "সাধারণ" },
            isPinned = isPinned,
            updatedAt = timestamp.coerceAtLeast(0L)
        )
        db.withTransaction {
            noteDao.insertNote(note)
            queuePendingUpsert(CloudCollections.NOTES, noteId)
        }
        triggerSyncFlush()
    }

    suspend fun updateNote(note: BusinessNoteEntity, customUpdatedAt: Long? = null) = withContext(Dispatchers.IO) {
        val updated = note.copy(
            title = note.title.trim(),
            content = note.content.trim(),
            tag = note.tag.ifBlank { "সাধারণ" },
            updatedAt = (customUpdatedAt ?: System.currentTimeMillis()).coerceAtLeast(0L)
        )
        db.withTransaction {
            noteDao.insertNote(updated)
            queuePendingUpsert(CloudCollections.NOTES, updated.id)
        }
        triggerSyncFlush()
    }

    suspend fun deleteNote(id: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val existing = noteDao.getNoteById(id)
            if (existing != null) {
                val payload = JSONObject().apply {
                    put("title", existing.title)
                    put("content", existing.content)
                    put("tag", existing.tag)
                    put("isPinned", existing.isPinned)
                    put("updatedAt", existing.updatedAt)
                }.toString()
                val trashId = UniqueIdGenerator.nextId()
                db.smartFeaturesDao().insertTrashItem(
                    TrashItemEntity(
                        id = trashId,
                        entityType = TrashEntityType.NOTE,
                        displayTitle = existing.title.ifBlank { "নোট" },
                        subtitle = existing.tag,
                        payloadJson = payload
                    )
                )
                queuePendingUpsert(CloudCollections.TRASH_ITEMS, trashId)
            }
            noteDao.deleteNoteById(id)
            queuePendingDelete(CloudCollections.NOTES, id)
        }
        triggerSyncFlush()
    }

    suspend fun markNotificationsRead() = withContext(Dispatchers.IO) {
        val changed = db.withTransaction {
            val list = noteDao.getAllNotificationsOnce().filter { !it.isRead }
            if (list.isNotEmpty()) {
                noteDao.markAllNotificationsRead()
                list.forEach { queuePendingUpsert(CloudCollections.NOTIFICATIONS, it.id) }
                true
            } else {
                false
            }
        }
        if (changed) {
            triggerSyncFlush()
        }
    }

    suspend fun setAppLock(enabled: Boolean, pinHash: String, biometricEnabled: Boolean) {
        prefs.setAppLock(enabled, pinHash, biometricEnabled)
        queuePendingUpsert(CloudCollections.USER_PROFILE, 0L)
        triggerSyncFlush()
    }

    suspend fun setReminderNotificationsEnabled(enabled: Boolean) {
        prefs.setReminderNotificationsEnabled(enabled)
        queuePendingUpsert(CloudCollections.USER_PROFILE, 0L)
        triggerSyncFlush()
    }

    suspend fun togglePinnedProduct(productId: Long) {
        prefs.togglePinnedProduct(productId)
        queuePendingUpsert(CloudCollections.USER_PROFILE, 0L)
        triggerSyncFlush()
    }

    suspend fun setCustomModuleOrder(routes: List<String>) {
        prefs.setCustomModuleOrder(routes)
        queuePendingUpsert(CloudCollections.USER_PROFILE, 0L)
        triggerSyncFlush()
    }
}
