package com.example.data.repository

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.example.data.local.*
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
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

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

    @Volatile
    private var activeUid: String? = null
    @Volatile
    private var initialSyncCompletedUid: String? = null
    @Volatile
    private var isForegroundDesired: Boolean = true
    private var writeParentJob: Job? = null
    private var listenersJob: Job? = null
    private var cloudWriteScope: CoroutineScope? = null
    @Volatile
    private var lastSyncPrefUpdateAt: Long = 0L
    private val pendingLocalIds = ConcurrentHashMap<String, ConcurrentHashMap<Long, Long>>()
    private val autoAttendanceMutex = Mutex()
    private val syncLifecycleMutex = Mutex()

    val settings: Flow<ShopSettings> = prefs.settingsFlow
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

    private fun markLocalPending(collection: String, id: Long) {
        pendingLocalIds.getOrPut(collection) { ConcurrentHashMap() }[id] = System.currentTimeMillis()
    }

    private fun shouldKeepMissingLocal(collection: String, id: Long, remoteIds: Set<Long>): Boolean {
        if (id in remoteIds) {
            pendingLocalIds[collection]?.remove(id)
            return true
        }
        val ts = pendingLocalIds[collection]?.get(id) ?: return false
        return if (System.currentTimeMillis() - ts < 15_000L) {
            true
        } else {
            pendingLocalIds[collection]?.remove(id)
            false
        }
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
                attachListenersLocked(uid, scope)
            } else {
                startCloudSyncForUserLocked(user, scope)
            }
        }
    }

    fun pauseCloudSync() {
        isForegroundDesired = false
        listenersJob?.cancel()
        listenersJob = null
    }

    private suspend fun startCloudSyncForUserLocked(user: FirebaseUser, scope: CoroutineScope) {
        val uid = user.uid
        if (activeUid == uid && initialSyncCompletedUid == uid && writeParentJob?.isActive == true) {
            if (isForegroundDesired) {
                attachListenersLocked(uid, scope)
            }
            return
        }

        stopCloudSyncInternal()
        activeUid = uid

        val previousUid = prefs.getLastUserUid()
        if (!previousUid.isNullOrBlank() && previousUid != uid) {
            clearAllTablesInternal()
        }
        prefs.setLastUserUid(uid)

        val currentSettings = prefs.getCurrentSettings()
        val profileOutcome = cloudSync.ensureUserProfile(user, currentSettings).getOrNull()
        if (profileOutcome != null) {
            if (profileOutcome.profileCreatedInCloud && previousUid.isNullOrBlank()) {
                // First time linking a pre-auth local device (if any rows exist)
                pushAllLocalDataToCloud(uid)
            } else if (!profileOutcome.profileCreatedInCloud) {
                val p = profileOutcome.profile
                prefs.updateShopProfile(p.shopName, p.shopPhone, p.shopAddress)
                prefs.setDarkMode(p.darkMode)
                prefs.updateThemeCloudConfig(
                    primaryHex = p.themePrimaryHex,
                    secondaryHex = p.themeSecondaryHex,
                    accentHex = p.themeAccentHex,
                    bgHex = p.themeBgHex,
                    photoOpacity = p.themePhotoOpacity,
                    photoTarget = p.themePhotoTarget
                )
            }
        }
        prefs.setZeroStateApplied(true)
        prefs.updateLastSync(System.currentTimeMillis())

        val wJob = SupervisorJob(scope.coroutineContext[Job])
        writeParentJob = wJob
        cloudWriteScope = CoroutineScope(wJob + Dispatchers.IO)
        initialSyncCompletedUid = uid

        if (isForegroundDesired && activeUid == uid) {
            attachListenersLocked(uid, scope)
        }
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
                    if (profile != null) {
                        prefs.updateShopProfile(profile.shopName, profile.shopPhone, profile.shopAddress)
                        prefs.setDarkMode(profile.darkMode)
                        prefs.updateThemeCloudConfig(
                            primaryHex = profile.themePrimaryHex,
                            secondaryHex = profile.themeSecondaryHex,
                            accentHex = profile.themeAccentHex,
                            bgHex = profile.themeBgHex,
                            photoOpacity = profile.themePhotoOpacity,
                            photoTarget = profile.themePhotoTarget
                        )
                    }
                }
        }

        launchCollectionSync(syncScope, uid, CloudCollections.CUSTOMERS) { docs ->
            reconcileCustomers(docs)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.LEDGER_ENTRIES) { docs ->
            reconcileLedgerEntries(docs)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.SUPPLIERS) { docs ->
            reconcileSuppliers(docs)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.SUPPLIER_TRANSACTIONS) { docs ->
            reconcileSupplierTransactions(docs)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.PRODUCTS) { docs ->
            reconcileProducts(docs)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.CATALOG_TAGS) { docs ->
            reconcileCatalogTags(docs)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.SALES) { docs ->
            reconcileSales(docs)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.ORDERS) { docs ->
            reconcileOrders(docs)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.PURCHASES) { docs ->
            reconcilePurchases(docs)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.STAFF) { docs ->
            reconcileStaff(docs)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.STAFF_ATTENDANCE) { docs ->
            reconcileAttendance(docs)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.STAFF_ADVANCES) { docs ->
            reconcileAdvances(docs)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.STAFF_SALARY_PAYMENTS) { docs ->
            reconcileSalaryPayments(docs)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.NOTES) { docs ->
            reconcileNotes(docs)
        }
        launchCollectionSync(syncScope, uid, CloudCollections.NOTIFICATIONS) { docs ->
            reconcileNotifications(docs)
        }
    }

    private fun launchCollectionSync(
        scope: CoroutineScope,
        uid: String,
        collection: String,
        reconcile: suspend (List<DocumentSnapshot>) -> Unit
    ) {
        scope.launch(Dispatchers.IO) {
            cloudSync.observeSubcollection(uid, collection)
                .catch { error -> logStreamError(collection, error) }
                .collect { docs ->
                    reconcile(docs)
                    val now = System.currentTimeMillis()
                    if (now - lastSyncPrefUpdateAt >= 3_000L) {
                        lastSyncPrefUpdateAt = now
                        prefs.updateLastSync(now)
                    }
                }
        }
    }

    private inline fun enqueueCloudWrite(crossinline block: suspend (String) -> Unit) {
        val uid = activeUid ?: return
        val writeScope = cloudWriteScope ?: return
        writeScope.launch {
            if (activeUid == uid) {
                runCatching { block(uid) }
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
        listenersJob?.cancel()
        listenersJob = null
        writeParentJob?.cancel()
        writeParentJob = null
        cloudWriteScope = null
        initialSyncCompletedUid = null
        cloudSync.clearSessionCache()
        pendingLocalIds.clear()
    }

    fun stopCloudSync() {
        isForegroundDesired = false
        stopCloudSyncInternal()
    }

    suspend fun prepareForSignOut() = withContext(NonCancellable) {
        stopCloudSync()
        activeUid = null
        prefs.setLastUserUid(null)
        clearAllTablesInternal()
    }

    suspend fun setAppLanguage(lang: String) {
        prefs.setAppLanguage(lang)
    }

    suspend fun setDarkMode(enabled: Boolean) {
        prefs.setDarkMode(enabled)
        enqueueCloudWrite { uid -> cloudSync.updateDarkMode(uid, enabled) }
    }

    suspend fun updateShopProfile(name: String, phone: String, address: String) {
        prefs.updateShopProfile(name, phone, address)
        enqueueCloudWrite { uid -> cloudSync.updateShopProfile(uid, name, phone, address) }
    }

    suspend fun updateThemeColors(
        primaryHex: String,
        secondaryHex: String,
        accentHex: String,
        bgHex: String
    ) {
        prefs.updateThemeColors(primaryHex, secondaryHex, accentHex, bgHex)
        val latest = prefs.getCurrentSettings()
        enqueueCloudWrite { uid ->
            cloudSync.updateThemeSettings(
                uid = uid,
                primaryHex = primaryHex,
                secondaryHex = secondaryHex,
                accentHex = accentHex,
                bgHex = bgHex,
                photoOpacity = latest.themePhotoOpacity,
                photoTarget = latest.themePhotoTarget
            )
        }
    }

    suspend fun updateThemePhotoConfig(
        photoPath: String?,
        opacity: Float,
        target: String
    ) {
        prefs.updateThemePhotoConfig(photoPath, opacity, target)
        val latest = prefs.getCurrentSettings()
        enqueueCloudWrite { uid ->
            cloudSync.updateThemeSettings(
                uid = uid,
                primaryHex = latest.themePrimaryHex,
                secondaryHex = latest.themeSecondaryHex,
                accentHex = latest.themeAccentHex,
                bgHex = latest.themeBgHex,
                photoOpacity = latest.themePhotoOpacity,
                photoTarget = latest.themePhotoTarget
            )
        }
    }

    suspend fun resetThemeToDefault() {
        prefs.resetThemeToDefault()
        enqueueCloudWrite { uid ->
            cloudSync.updateDarkMode(uid, false)
            cloudSync.updateThemeSettings(
                uid = uid,
                primaryHex = ThemeDefaults.PRIMARY_HEX,
                secondaryHex = ThemeDefaults.SECONDARY_HEX,
                accentHex = ThemeDefaults.ACCENT_HEX,
                bgHex = ThemeDefaults.BG_HEX,
                photoOpacity = ThemeDefaults.PHOTO_OPACITY,
                photoTarget = ThemeDefaults.PHOTO_TARGET
            )
        }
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
        }
    }

    suspend fun syncAllData(): Boolean {
        val uid = activeUid ?: return false
        var allServerSuccess = true
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.CUSTOMERS)
            .onSuccess { reconcileCustomers(it) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.LEDGER_ENTRIES)
            .onSuccess { reconcileLedgerEntries(it) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.SUPPLIERS)
            .onSuccess { reconcileSuppliers(it) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.SUPPLIER_TRANSACTIONS)
            .onSuccess { reconcileSupplierTransactions(it) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.PRODUCTS)
            .onSuccess { reconcileProducts(it) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.CATALOG_TAGS)
            .onSuccess { reconcileCatalogTags(it) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.SALES)
            .onSuccess { reconcileSales(it) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.ORDERS)
            .onSuccess { reconcileOrders(it) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.PURCHASES)
            .onSuccess { reconcilePurchases(it) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.STAFF)
            .onSuccess { reconcileStaff(it) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.STAFF_ATTENDANCE)
            .onSuccess { reconcileAttendance(it) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.STAFF_ADVANCES)
            .onSuccess { reconcileAdvances(it) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.STAFF_SALARY_PAYMENTS)
            .onSuccess { reconcileSalaryPayments(it) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.NOTES)
            .onSuccess { reconcileNotes(it) }
            .onFailure { allServerSuccess = false }
        cloudSync.fetchSubcollectionFromServer(uid, CloudCollections.NOTIFICATIONS)
            .onSuccess { reconcileNotifications(it) }
            .onFailure { allServerSuccess = false }

        val allCustomers = customerDao.getAllOnce()
        for (c in allCustomers) {
            recalculateCustomerBalance(c.id, syncToCloud = allServerSuccess)
        }
        prefs.updateLastSync(System.currentTimeMillis())
        return allServerSuccess
    }

    private suspend fun pushAllLocalDataToCloud(uid: String) {
        customerDao.getAllOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.CUSTOMERS, it.id, FirestoreCloudSync.customerCreateMap(it))
        }
        ledgerDao.getAllOnce().forEach {
            cloudSync.createDoc(uid, CloudCollections.LEDGER_ENTRIES, it.id, FirestoreCloudSync.ledgerEntryCreateMap(it))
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
    }

    // ---- Room Reconciliation Helpers ----
    private suspend fun reconcileCustomers(docs: List<DocumentSnapshot>) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseCustomer(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val existing = customerDao.getAllOnce()
            val toDelete = existing.map { it.id }.filter { !shouldKeepMissingLocal(CloudCollections.CUSTOMERS, it, remoteIds) }
            if (toDelete.isNotEmpty()) customerDao.deleteByIds(toDelete)
            if (remote.isNotEmpty()) customerDao.insertAll(remote)
        }
    }

    private suspend fun reconcileLedgerEntries(docs: List<DocumentSnapshot>) {
        db.withTransaction {
            val existing = ledgerDao.getAllOnce()
            val photoById = existing.associate { it.id to it.photoPath }
            val remote = docs.mapNotNull { FirestoreCloudSync.parseLedgerEntry(it, photoById[it.id.toLongOrNull()]) }
            val remoteIds = remote.map { it.id }.toSet()
            val toDelete = existing.map { it.id }.filter { !shouldKeepMissingLocal(CloudCollections.LEDGER_ENTRIES, it, remoteIds) }
            if (toDelete.isNotEmpty()) ledgerDao.deleteByIds(toDelete)
            if (remote.isNotEmpty()) ledgerDao.insertAll(remote)
        }
    }

    private suspend fun reconcileSuppliers(docs: List<DocumentSnapshot>) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseSupplier(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val existing = supplierDao.getAllOnce()
            val toDelete = existing.map { it.id }.filter { !shouldKeepMissingLocal(CloudCollections.SUPPLIERS, it, remoteIds) }
            if (toDelete.isNotEmpty()) supplierDao.deleteByIds(toDelete)
            if (remote.isNotEmpty()) supplierDao.insertAll(remote)
        }
    }

    private suspend fun reconcileSupplierTransactions(docs: List<DocumentSnapshot>) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseSupplierTransaction(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val existing = supplierDao.getAllTransactionsOnce()
            val toDelete = existing.map { it.id }.filter { !shouldKeepMissingLocal(CloudCollections.SUPPLIER_TRANSACTIONS, it, remoteIds) }
            if (toDelete.isNotEmpty()) supplierDao.deleteTransactionsByIds(toDelete)
            if (remote.isNotEmpty()) supplierDao.insertAllTransactions(remote)
        }
    }

    private suspend fun reconcileProducts(docs: List<DocumentSnapshot>) {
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

        db.withTransaction {
            val toDelete = existing.map { it.id }.filter { !shouldKeepMissingLocal(CloudCollections.PRODUCTS, it, remoteIds) }
            if (toDelete.isNotEmpty()) productDao.deleteByIds(toDelete)
            if (mergedRemote.isNotEmpty()) productDao.insertAll(mergedRemote)
        }

        // Backfill missing cloud photoData for local-only photos created before cloud photo backup
        mergedRemote.forEach { prod ->
            val local = existingById[prod.id]
            if (local != null && local.photoPath.isNotBlank() && prod.photoData.isNotBlank() &&
                remote.firstOrNull { it.id == prod.id }?.photoData.isNullOrBlank()
            ) {
                enqueueCloudWrite { uid ->
                    cloudSync.updateOrCreateDoc(
                        uid,
                        CloudCollections.PRODUCTS,
                        prod.id,
                        FirestoreCloudSync.productCreateMap(prod),
                        FirestoreCloudSync.productUpdateMap(prod)
                    )
                }
            }
        }
    }

    private suspend fun reconcileCatalogTags(docs: List<DocumentSnapshot>) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseCatalogTag(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val existing = productDao.getAllTagsOnce()
            val toDelete = existing.map { it.id }.filter { !shouldKeepMissingLocal(CloudCollections.CATALOG_TAGS, it, remoteIds) }
            if (toDelete.isNotEmpty()) productDao.deleteTagsByIds(toDelete)
            if (remote.isNotEmpty()) productDao.insertAllTags(remote)
        }
    }

    private suspend fun reconcileSales(docs: List<DocumentSnapshot>) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseSale(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val existing = saleDao.getAllOnce()
            val toDelete = existing.map { it.id }.filter { !shouldKeepMissingLocal(CloudCollections.SALES, it, remoteIds) }
            if (toDelete.isNotEmpty()) saleDao.deleteByIds(toDelete)
            if (remote.isNotEmpty()) saleDao.insertAll(remote)
        }
    }

    private suspend fun reconcileOrders(docs: List<DocumentSnapshot>) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseOrder(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val existing = orderDao.getAllOnce()
            val toDelete = existing.map { it.id }.filter { !shouldKeepMissingLocal(CloudCollections.ORDERS, it, remoteIds) }
            if (toDelete.isNotEmpty()) orderDao.deleteByIds(toDelete)
            if (remote.isNotEmpty()) orderDao.insertAll(remote)
        }
    }

    private suspend fun reconcilePurchases(docs: List<DocumentSnapshot>) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parsePurchase(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val existing = purchaseDao.getAllOnce()
            val toDelete = existing.map { it.id }.filter { !shouldKeepMissingLocal(CloudCollections.PURCHASES, it, remoteIds) }
            if (toDelete.isNotEmpty()) purchaseDao.deleteByIds(toDelete)
            if (remote.isNotEmpty()) purchaseDao.insertAll(remote)
        }
    }

    private suspend fun reconcileStaff(docs: List<DocumentSnapshot>) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseStaff(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val existing = staffDao.getAllStaffOnce()
            val toDelete = existing.map { it.id }.filter { !shouldKeepMissingLocal(CloudCollections.STAFF, it, remoteIds) }
            if (toDelete.isNotEmpty()) staffDao.deleteStaffByIds(toDelete)
            if (remote.isNotEmpty()) staffDao.insertAllStaff(remote)
        }
        ensureAutoAttendanceAfterNoon()
    }

    private suspend fun reconcileAttendance(docs: List<DocumentSnapshot>) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseStaffAttendance(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val existing = staffDao.getAllAttendanceOnce()
            val toDelete = existing.map { it.id }.filter { !shouldKeepMissingLocal(CloudCollections.STAFF_ATTENDANCE, it, remoteIds) }
            if (toDelete.isNotEmpty()) staffDao.deleteAttendanceByIds(toDelete)
            if (remote.isNotEmpty()) staffDao.insertAllAttendance(remote)
        }
        ensureAutoAttendanceAfterNoon()
    }

    private suspend fun reconcileAdvances(docs: List<DocumentSnapshot>) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseStaffAdvance(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val existing = staffDao.getAllAdvancesOnce()
            val toDelete = existing.map { it.id }.filter { !shouldKeepMissingLocal(CloudCollections.STAFF_ADVANCES, it, remoteIds) }
            if (toDelete.isNotEmpty()) staffDao.deleteAdvancesByIds(toDelete)
            if (remote.isNotEmpty()) staffDao.insertAllAdvances(remote)
        }
    }

    private suspend fun reconcileSalaryPayments(docs: List<DocumentSnapshot>) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseStaffSalaryPayment(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val existing = staffDao.getAllSalaryPaymentsOnce()
            val toDelete = existing.map { it.id }.filter { !shouldKeepMissingLocal(CloudCollections.STAFF_SALARY_PAYMENTS, it, remoteIds) }
            if (toDelete.isNotEmpty()) staffDao.deleteSalaryPaymentsByIds(toDelete)
            if (remote.isNotEmpty()) staffDao.insertAllSalaryPayments(remote)
        }
    }

    private suspend fun reconcileNotes(docs: List<DocumentSnapshot>) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseBusinessNote(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val existing = noteDao.getAllNotesOnce()
            val toDelete = existing.map { it.id }.filter { !shouldKeepMissingLocal(CloudCollections.NOTES, it, remoteIds) }
            if (toDelete.isNotEmpty()) noteDao.deleteNotesByIds(toDelete)
            if (remote.isNotEmpty()) noteDao.insertAllNotes(remote)
        }
    }

    private suspend fun reconcileNotifications(docs: List<DocumentSnapshot>) {
        val remote = docs.mapNotNull { FirestoreCloudSync.parseAppNotification(it) }
        val remoteIds = remote.map { it.id }.toSet()
        db.withTransaction {
            val existing = noteDao.getAllNotificationsOnce()
            val toDelete = existing.map { it.id }.filter { !shouldKeepMissingLocal(CloudCollections.NOTIFICATIONS, it, remoteIds) }
            if (toDelete.isNotEmpty()) noteDao.deleteNotificationsByIds(toDelete)
            if (remote.isNotEmpty()) noteDao.insertAllNotifications(remote)
        }
    }

    // ---- Business Operations (Optimistic Room Write + Async Firestore Sync) ----
    suspend fun addCustomer(
        name: String,
        phone: String,
        address: String,
        openingBalance: Double = 0.0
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
            createdAt = now
        )
        markLocalPending(CloudCollections.CUSTOMERS, id)
        var createdEntry: LedgerEntryEntity? = null
        db.withTransaction {
            customerDao.insert(customer)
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
                markLocalPending(CloudCollections.LEDGER_ENTRIES, entryId)
                ledgerDao.insert(entry)
                createdEntry = entry
            }
        }
        enqueueCloudWrite { uid ->
            cloudSync.createDoc(uid, CloudCollections.CUSTOMERS, id, FirestoreCloudSync.customerCreateMap(customer))
            createdEntry?.let { entry ->
                cloudSync.createDoc(uid, CloudCollections.LEDGER_ENTRIES, entry.id, FirestoreCloudSync.ledgerEntryCreateMap(entry))
            }
        }
        id
    }

    suspend fun updateCustomer(customer: CustomerEntity) = withContext(Dispatchers.IO) {
        customerDao.update(customer)
        enqueueCloudWrite { uid ->
            cloudSync.updateOrCreateDoc(
                uid,
                CloudCollections.CUSTOMERS,
                customer.id,
                FirestoreCloudSync.customerCreateMap(customer),
                FirestoreCloudSync.customerUpdateMap(customer)
            )
        }
    }

    suspend fun updateCustomerPromisedDate(customerId: Long, promisedDateMillis: Long?) = withContext(Dispatchers.IO) {
        val current = customerDao.getById(customerId) ?: return@withContext
        val updated = current.copy(promisedPayDateMillis = promisedDateMillis)
        customerDao.update(updated)
        enqueueCloudWrite { uid ->
            cloudSync.updateOrCreateDoc(
                uid,
                CloudCollections.CUSTOMERS,
                updated.id,
                FirestoreCloudSync.customerCreateMap(updated),
                FirestoreCloudSync.customerUpdateMap(updated)
            )
        }
    }

    suspend fun deleteCustomer(customer: CustomerEntity) = withContext(Dispatchers.IO) {
        val entries = db.withTransaction {
            val list = ledgerDao.getForCustomerOnce(customer.id)
            list.forEach { ledgerDao.deleteById(it.id) }
            customerDao.delete(customer)
            list
        }
        enqueueCloudWrite { uid ->
            entries.forEach { cloudSync.deleteDoc(uid, CloudCollections.LEDGER_ENTRIES, it.id) }
            cloudSync.deleteDoc(uid, CloudCollections.CUSTOMERS, customer.id)
        }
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
        markLocalPending(CloudCollections.LEDGER_ENTRIES, entryId)
        ledgerDao.insert(entry)
        enqueueCloudWrite { uid ->
            cloudSync.createDoc(uid, CloudCollections.LEDGER_ENTRIES, entryId, FirestoreCloudSync.ledgerEntryCreateMap(entry))
        }
        val updatedBal = recalculateCustomerBalance(customerId, syncToCloud = true)
        LedgerInsertResult(entryId = entryId, newBalance = updatedBal)
    }

    suspend fun updateLedgerEntry(entry: LedgerEntryEntity): Double = withContext(Dispatchers.IO) {
        ledgerDao.update(entry)
        enqueueCloudWrite { uid ->
            cloudSync.updateOrCreateDoc(
                uid,
                CloudCollections.LEDGER_ENTRIES,
                entry.id,
                FirestoreCloudSync.ledgerEntryCreateMap(entry),
                FirestoreCloudSync.ledgerEntryUpdateMap(entry)
            )
        }
        recalculateCustomerBalance(entry.customerId, syncToCloud = true)
    }

    suspend fun deleteLedgerEntry(entryId: Long, customerId: Long) = withContext(Dispatchers.IO) {
        ledgerDao.deleteById(entryId)
        enqueueCloudWrite { uid -> cloudSync.deleteDoc(uid, CloudCollections.LEDGER_ENTRIES, entryId) }
        recalculateCustomerBalance(customerId, syncToCloud = true)
    }

    suspend fun recalculateCustomerBalance(customerId: Long, syncToCloud: Boolean = true): Double = withContext(Dispatchers.IO) {
        val updatedEntries = mutableListOf<LedgerEntryEntity>()
        var updatedCustomer: CustomerEntity? = null
        val running = db.withTransaction {
            val customer = customerDao.getById(customerId) ?: return@withTransaction 0.0
            val entries = ledgerDao.getForCustomerOnce(customerId)
            var sum = 0.0
            for (entry in entries) {
                sum += (entry.saleAmount - entry.depositAmount)
                if (entry.balanceAfter != sum) {
                    val updatedEntry = entry.copy(balanceAfter = sum)
                    ledgerDao.update(updatedEntry)
                    updatedEntries.add(updatedEntry)
                }
            }
            if (customer.currentBalance != sum) {
                val uc = customer.copy(currentBalance = sum)
                customerDao.update(uc)
                updatedCustomer = uc
            }
            sum
        }
        if (syncToCloud && (updatedEntries.isNotEmpty() || updatedCustomer != null)) {
            enqueueCloudWrite { uid ->
                updatedEntries.forEach { updatedEntry ->
                    cloudSync.updateOrCreateDoc(
                        uid,
                        CloudCollections.LEDGER_ENTRIES,
                        updatedEntry.id,
                        FirestoreCloudSync.ledgerEntryCreateMap(updatedEntry),
                        FirestoreCloudSync.ledgerEntryUpdateMap(updatedEntry)
                    )
                }
                updatedCustomer?.let { uc ->
                    cloudSync.updateOrCreateDoc(
                        uid,
                        CloudCollections.CUSTOMERS,
                        uc.id,
                        FirestoreCloudSync.customerCreateMap(uc),
                        FirestoreCloudSync.customerUpdateMap(uc)
                    )
                }
            }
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
                markLocalPending(CloudCollections.SUPPLIERS, newId)
                supplierDao.insert(sup)
                createdSup = sup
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
                    updatedSup = updated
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
                markLocalPending(CloudCollections.SUPPLIER_TRANSACTIONS, txId)
                supplierDao.insertTransaction(tx)
                createdTx = tx
            }
            resolvedId
        }

        enqueueCloudWrite { uid ->
            createdSup?.let { sup ->
                cloudSync.createDoc(uid, CloudCollections.SUPPLIERS, sup.id, FirestoreCloudSync.supplierCreateMap(sup))
            }
            updatedSup?.let { sup ->
                cloudSync.updateOrCreateDoc(
                    uid,
                    CloudCollections.SUPPLIERS,
                    sup.id,
                    FirestoreCloudSync.supplierCreateMap(sup),
                    FirestoreCloudSync.supplierUpdateMap(sup)
                )
            }
            createdTx?.let { tx ->
                cloudSync.createDoc(uid, CloudCollections.SUPPLIER_TRANSACTIONS, tx.id, FirestoreCloudSync.supplierTxCreateMap(tx))
            }
        }
        id
    }

    suspend fun addSupplierTransaction(
        supplierId: Long,
        direction: String,
        amount: Double,
        description: String,
        timestamp: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        var updatedSupplier: SupplierEntity? = null
        var createdTx: SupplierTransactionEntity? = null
        db.withTransaction {
            val supplier = supplierDao.getById(supplierId) ?: return@withTransaction
            val newPabo = supplier.receivableAmount + if (direction == "PABO") amount else 0.0
            val newDebo = supplier.payableAmount + if (direction == "DEBO") amount else 0.0
            val updated = supplier.copy(receivableAmount = newPabo, payableAmount = newDebo)
            supplierDao.update(updated)
            updatedSupplier = updated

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
            markLocalPending(CloudCollections.SUPPLIER_TRANSACTIONS, txId)
            supplierDao.insertTransaction(tx)
            createdTx = tx
        }
        enqueueCloudWrite { uid ->
            updatedSupplier?.let { sup ->
                cloudSync.updateOrCreateDoc(
                    uid,
                    CloudCollections.SUPPLIERS,
                    sup.id,
                    FirestoreCloudSync.supplierCreateMap(sup),
                    FirestoreCloudSync.supplierUpdateMap(sup)
                )
            }
            createdTx?.let { tx ->
                cloudSync.createDoc(uid, CloudCollections.SUPPLIER_TRANSACTIONS, tx.id, FirestoreCloudSync.supplierTxCreateMap(tx))
            }
        }
    }

    suspend fun deleteSupplier(supplier: SupplierEntity) = withContext(Dispatchers.IO) {
        val txs = db.withTransaction {
            val list = supplierDao.getTransactionsForSupplier(supplier.id)
            supplierDao.deleteTransactionsForSupplier(supplier.id)
            supplierDao.delete(supplier)
            list
        }
        enqueueCloudWrite { uid ->
            txs.forEach { tx ->
                cloudSync.deleteDoc(uid, CloudCollections.SUPPLIER_TRANSACTIONS, tx.id)
            }
            cloudSync.deleteDoc(uid, CloudCollections.SUPPLIERS, supplier.id)
        }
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
                    markLocalPending(CloudCollections.CATALOG_TAGS, tagId)
                    productDao.insertTag(tag)
                    createdTags.add(tag)
                }
            }
            if (isNew) {
                markLocalPending(CloudCollections.PRODUCTS, assignedId)
                productDao.insert(toSave)
            } else {
                productDao.update(toSave)
            }
        }
        enqueueCloudWrite { uid ->
            createdTags.forEach { tag ->
                cloudSync.createDoc(uid, CloudCollections.CATALOG_TAGS, tag.id, FirestoreCloudSync.catalogTagCreateMap(tag))
            }
            if (isNew) {
                cloudSync.createDoc(uid, CloudCollections.PRODUCTS, assignedId, FirestoreCloudSync.productCreateMap(toSave))
            } else {
                cloudSync.updateOrCreateDoc(
                    uid,
                    CloudCollections.PRODUCTS,
                    assignedId,
                    FirestoreCloudSync.productCreateMap(toSave),
                    FirestoreCloudSync.productUpdateMap(toSave)
                )
            }
        }
        assignedId
    }

    suspend fun deleteProduct(product: ProductEntity) = withContext(Dispatchers.IO) {
        productDao.delete(product)
        if (product.photoPath.isNotBlank()) {
            runCatching { java.io.File(product.photoPath).delete() }
        }
        enqueueCloudWrite { uid -> cloudSync.deleteDoc(uid, CloudCollections.PRODUCTS, product.id) }
    }

    suspend fun addCatalogTag(kind: String, name: String) = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return@withContext
        val tag = db.withTransaction {
            if (productDao.findTag(kind, trimmed) == null) {
                val tagId = UniqueIdGenerator.nextId()
                val newTag = CatalogTagEntity(id = tagId, kind = kind, name = trimmed)
                markLocalPending(CloudCollections.CATALOG_TAGS, tagId)
                productDao.insertTag(newTag)
                newTag
            } else {
                null
            }
        }
        if (tag != null) {
            enqueueCloudWrite { uid ->
                cloudSync.createDoc(uid, CloudCollections.CATALOG_TAGS, tag.id, FirestoreCloudSync.catalogTagCreateMap(tag))
            }
        }
    }

    suspend fun deleteCatalogTag(id: Long) = withContext(Dispatchers.IO) {
        val (deletedTag, affectedProducts) = db.withTransaction {
            val tag = productDao.getTagById(id) ?: return@withTransaction null to emptyList()
            productDao.deleteTagById(id)
            val updated = when (tag.kind) {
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
            tag to updated
        }
        if (deletedTag != null) {
            enqueueCloudWrite { uid ->
                cloudSync.deleteDoc(uid, CloudCollections.CATALOG_TAGS, id)
                affectedProducts.forEach { prod ->
                    cloudSync.updateOrCreateDoc(
                        uid,
                        CloudCollections.PRODUCTS,
                        prod.id,
                        FirestoreCloudSync.productCreateMap(prod),
                        FirestoreCloudSync.productUpdateMap(prod)
                    )
                }
            }
        }
    }

    suspend fun recordPurchase(
        productId: Long,
        quantity: Double,
        unitCost: Double,
        supplierName: String,
        note: String,
        timestamp: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        var updatedProduct: ProductEntity? = null
        var createdPurchase: PurchaseEntity? = null
        db.withTransaction {
            val product = productDao.getById(productId) ?: return@withTransaction
            val newStock = product.stock + quantity
            val upd = product.copy(
                stock = newStock,
                purchasePrice = unitCost,
                updatedAt = timestamp
            )
            productDao.update(upd)
            updatedProduct = upd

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
            markLocalPending(CloudCollections.PURCHASES, purchaseId)
            purchaseDao.insert(purchase)
            createdPurchase = purchase
        }
        enqueueCloudWrite { uid ->
            updatedProduct?.let { upd ->
                cloudSync.updateOrCreateDoc(
                    uid,
                    CloudCollections.PRODUCTS,
                    upd.id,
                    FirestoreCloudSync.productCreateMap(upd),
                    FirestoreCloudSync.productUpdateMap(upd)
                )
            }
            createdPurchase?.let { purchase ->
                cloudSync.createDoc(uid, CloudCollections.PURCHASES, purchase.id, FirestoreCloudSync.purchaseCreateMap(purchase))
            }
        }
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

        val updatedProducts = mutableListOf<ProductEntity>()
        db.withTransaction {
            for (item in items) {
                val product = productDao.getById(item.productId)
                if (product != null) {
                    val updatedStock = (product.stock - item.quantity).coerceAtLeast(0.0)
                    val updatedProduct = product.copy(stock = updatedStock, updatedAt = timestamp)
                    productDao.update(updatedProduct)
                    updatedProducts.add(updatedProduct)
                }
            }
            markLocalPending(CloudCollections.SALES, saleId)
            saleDao.insert(sale)
        }

        enqueueCloudWrite { uid ->
            updatedProducts.forEach { upd ->
                cloudSync.updateOrCreateDoc(
                    uid,
                    CloudCollections.PRODUCTS,
                    upd.id,
                    FirestoreCloudSync.productCreateMap(upd),
                    FirestoreCloudSync.productUpdateMap(upd)
                )
            }
            cloudSync.createDoc(uid, CloudCollections.SALES, saleId, FirestoreCloudSync.saleCreateMap(sale))
        }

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
        markLocalPending(CloudCollections.ORDERS, orderId)
        orderDao.insert(order)
        enqueueCloudWrite { uid ->
            cloudSync.createDoc(uid, CloudCollections.ORDERS, orderId, FirestoreCloudSync.orderCreateMap(order))
        }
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
        orderDao.update(updated)
        enqueueCloudWrite { uid ->
            cloudSync.updateOrCreateDoc(
                uid,
                CloudCollections.ORDERS,
                updated.id,
                FirestoreCloudSync.orderCreateMap(updated),
                FirestoreCloudSync.orderDetailsUpdateMap(updated)
            )
        }
    }

    suspend fun deleteOrder(orderId: Long) = withContext(Dispatchers.IO) {
        orderDao.deleteById(orderId)
        enqueueCloudWrite { uid -> cloudSync.deleteDoc(uid, CloudCollections.ORDERS, orderId) }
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

        val updatedProducts = mutableListOf<ProductEntity>()
        db.withTransaction {
            for (item in items) {
                val product = productDao.getById(item.productId)
                if (product != null) {
                    val updatedStock = (product.stock - item.quantity).coerceAtLeast(0.0)
                    val updatedProduct = product.copy(stock = updatedStock, updatedAt = now)
                    productDao.update(updatedProduct)
                    updatedProducts.add(updatedProduct)
                }
            }
            orderDao.update(deliveredOrder)
            markLocalPending(CloudCollections.SALES, saleId)
            saleDao.insert(sale)
            markLocalPending(CloudCollections.NOTIFICATIONS, notifId)
            noteDao.insertNotification(notif)
        }

        enqueueCloudWrite { uid ->
            updatedProducts.forEach { upd ->
                cloudSync.updateOrCreateDoc(
                    uid,
                    CloudCollections.PRODUCTS,
                    upd.id,
                    FirestoreCloudSync.productCreateMap(upd),
                    FirestoreCloudSync.productUpdateMap(upd)
                )
            }
            if (effectiveCustomerId != order.customerId) {
                cloudSync.updateOrCreateDoc(
                    uid,
                    CloudCollections.ORDERS,
                    deliveredOrder.id,
                    FirestoreCloudSync.orderCreateMap(deliveredOrder),
                    FirestoreCloudSync.orderDetailsUpdateMap(deliveredOrder)
                )
            }
            cloudSync.updateOrCreateDoc(
                uid,
                CloudCollections.ORDERS,
                deliveredOrder.id,
                FirestoreCloudSync.orderCreateMap(deliveredOrder),
                FirestoreCloudSync.orderDeliveredUpdateMap(now)
            )
            cloudSync.createDoc(uid, CloudCollections.SALES, saleId, FirestoreCloudSync.saleCreateMap(sale))
            cloudSync.createDoc(uid, CloudCollections.NOTIFICATIONS, notifId, FirestoreCloudSync.notificationCreateMap(notif))
        }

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
        markLocalPending(CloudCollections.STAFF, staffId)
        staffDao.insertStaff(staff)
        enqueueCloudWrite { uid ->
            cloudSync.createDoc(uid, CloudCollections.STAFF, staffId, FirestoreCloudSync.staffCreateMap(staff))
        }
        staffId
    }

    suspend fun updateStaff(staff: StaffEntity) = withContext(Dispatchers.IO) {
        val clean = staff.copy(
            name = staff.name.trim(),
            role = staff.role.trim().ifBlank { "বিক্রয়কর্মী" },
            phone = staff.phone.trim(),
            monthlySalary = staff.monthlySalary.coerceAtLeast(0.0)
        )
        staffDao.updateStaff(clean)
        enqueueCloudWrite { uid ->
            cloudSync.updateOrCreateDoc(
                uid,
                CloudCollections.STAFF,
                clean.id,
                FirestoreCloudSync.staffCreateMap(clean),
                FirestoreCloudSync.staffUpdateMap(clean)
            )
        }
    }

    suspend fun deleteStaff(staff: StaffEntity) = withContext(Dispatchers.IO) {
        val attIds = staffDao.getAllAttendanceOnce().filter { it.staffId == staff.id }.map { it.id }
        val advIds = staffDao.getAllAdvancesOnce().filter { it.staffId == staff.id }.map { it.id }
        val payIds = staffDao.getAllSalaryPaymentsOnce().filter { it.staffId == staff.id }.map { it.id }
        db.withTransaction {
            if (attIds.isNotEmpty()) staffDao.deleteAttendanceByIds(attIds)
            if (advIds.isNotEmpty()) staffDao.deleteAdvancesByIds(advIds)
            if (payIds.isNotEmpty()) staffDao.deleteSalaryPaymentsByIds(payIds)
            staffDao.deleteStaff(staff)
        }
        enqueueCloudWrite { uid ->
            attIds.forEach { cloudSync.deleteDoc(uid, CloudCollections.STAFF_ATTENDANCE, it) }
            advIds.forEach { cloudSync.deleteDoc(uid, CloudCollections.STAFF_ADVANCES, it) }
            payIds.forEach { cloudSync.deleteDoc(uid, CloudCollections.STAFF_SALARY_PAYMENTS, it) }
            cloudSync.deleteDoc(uid, CloudCollections.STAFF, staff.id)
        }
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
            val processed = prefs.getAutoAttendanceProcessedKeys()
            val createdList = mutableListOf<StaffAttendanceEntity>()
            val processedToAdd = mutableListOf<String>()

            db.withTransaction {
                for (st in allStaff) {
                    val token = "${st.id}|$todayKey"
                    val existing = staffDao.getAttendance(st.id, todayKey)
                    if (existing == null && token !in processed) {
                        val attId = UniqueIdGenerator.nextId()
                        val att = StaffAttendanceEntity(
                            id = attId,
                            staffId = st.id,
                            dateKey = todayKey,
                            status = "PRESENT",
                            reason = "অটো উপস্থিত (১২টার পর)",
                            timestamp = System.currentTimeMillis()
                        )
                        markLocalPending(CloudCollections.STAFF_ATTENDANCE, attId)
                        staffDao.insertAttendance(att)
                        createdList.add(att)
                        processedToAdd.add(token)
                    } else if (existing != null && token !in processed) {
                        processedToAdd.add(token)
                    }
                }
            }

            if (processedToAdd.isNotEmpty()) {
                prefs.markAutoAttendanceProcessed(processedToAdd)
            }
            if (createdList.isNotEmpty()) {
                enqueueCloudWrite { uid ->
                    createdList.forEach { att ->
                        cloudSync.createDoc(
                            uid,
                            CloudCollections.STAFF_ATTENDANCE,
                            att.id,
                            FirestoreCloudSync.attendanceCreateMap(att)
                        )
                    }
                }
            }
        }
    }

    suspend fun setAttendance(
        staffId: Long,
        dateKey: String,
        status: String?,
        reason: String = ""
    ) = withContext(Dispatchers.IO) {
        var deletedId: Long? = null
        var createdAtt: StaffAttendanceEntity? = null
        db.withTransaction {
            val existing = staffDao.getAttendance(staffId, dateKey)
            if (existing != null) {
                staffDao.deleteAttendanceForDay(staffId, dateKey)
                deletedId = existing.id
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
                markLocalPending(CloudCollections.STAFF_ATTENDANCE, attId)
                staffDao.insertAttendance(attendance)
                createdAtt = attendance
            }
        }
        prefs.markAutoAttendanceProcessed(listOf("$staffId|$dateKey"))
        enqueueCloudWrite { uid ->
            deletedId?.let { cloudSync.deleteDoc(uid, CloudCollections.STAFF_ATTENDANCE, it) }
            createdAtt?.let { att ->
                cloudSync.createDoc(uid, CloudCollections.STAFF_ATTENDANCE, att.id, FirestoreCloudSync.attendanceCreateMap(att))
            }
        }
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
        markLocalPending(CloudCollections.STAFF_ADVANCES, advId)
        staffDao.insertAdvance(adv)
        enqueueCloudWrite { uid ->
            cloudSync.createDoc(uid, CloudCollections.STAFF_ADVANCES, advId, FirestoreCloudSync.advanceCreateMap(adv))
        }
    }

    suspend fun updateStaffAdvance(advance: StaffAdvanceEntity) = withContext(Dispatchers.IO) {
        val clean = advance.copy(
            amount = advance.amount.coerceAtLeast(0.0),
            note = advance.note.trim().ifBlank { "বেতন অ্যাডভান্স" },
            sheetYearMonth = advance.effectiveYearMonth()
        )
        staffDao.updateAdvance(clean)
        enqueueCloudWrite { uid ->
            cloudSync.updateOrCreateDoc(
                uid,
                CloudCollections.STAFF_ADVANCES,
                clean.id,
                FirestoreCloudSync.advanceCreateMap(clean),
                FirestoreCloudSync.advanceUpdateMap(clean)
            )
        }
    }

    suspend fun deleteStaffAdvance(advanceId: Long) = withContext(Dispatchers.IO) {
        staffDao.deleteAdvanceById(advanceId)
        enqueueCloudWrite { uid ->
            cloudSync.deleteDoc(uid, CloudCollections.STAFF_ADVANCES, advanceId)
        }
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
                markLocalPending(CloudCollections.STAFF_SALARY_PAYMENTS, payId)
                staffDao.insertSalaryPayment(entity)
                entity
            }
        }
        enqueueCloudWrite { uid ->
            cloudSync.updateOrCreateDoc(
                uid,
                CloudCollections.STAFF_SALARY_PAYMENTS,
                saved.id,
                FirestoreCloudSync.salaryPaymentCreateMap(saved),
                FirestoreCloudSync.salaryPaymentUpdateMap(saved)
            )
        }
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
        markLocalPending(CloudCollections.NOTES, noteId)
        noteDao.insertNote(note)
        enqueueCloudWrite { uid ->
            cloudSync.createDoc(uid, CloudCollections.NOTES, noteId, FirestoreCloudSync.noteCreateMap(note))
        }
    }

    suspend fun updateNote(note: BusinessNoteEntity, customUpdatedAt: Long? = null) = withContext(Dispatchers.IO) {
        val updated = note.copy(
            title = note.title.trim(),
            content = note.content.trim(),
            tag = note.tag.ifBlank { "সাধারণ" },
            updatedAt = (customUpdatedAt ?: System.currentTimeMillis()).coerceAtLeast(0L)
        )
        markLocalPending(CloudCollections.NOTES, updated.id)
        noteDao.insertNote(updated)
        enqueueCloudWrite { uid ->
            cloudSync.updateOrCreateDoc(
                uid,
                CloudCollections.NOTES,
                updated.id,
                FirestoreCloudSync.noteCreateMap(updated),
                FirestoreCloudSync.noteUpdateMap(updated)
            )
        }
    }

    suspend fun deleteNote(id: Long) = withContext(Dispatchers.IO) {
        noteDao.deleteNoteById(id)
        enqueueCloudWrite { uid -> cloudSync.deleteDoc(uid, CloudCollections.NOTES, id) }
    }

    suspend fun markNotificationsRead() = withContext(Dispatchers.IO) {
        val unread = db.withTransaction {
            val list = noteDao.getAllNotificationsOnce().filter { !it.isRead }
            if (list.isNotEmpty()) {
                noteDao.markAllNotificationsRead()
            }
            list
        }
        if (unread.isNotEmpty()) {
            enqueueCloudWrite { uid ->
                unread.forEach { n ->
                    val updated = n.copy(isRead = true)
                    cloudSync.updateOrCreateDoc(
                        uid,
                        CloudCollections.NOTIFICATIONS,
                        n.id,
                        FirestoreCloudSync.notificationCreateMap(updated),
                        FirestoreCloudSync.notificationReadUpdateMap()
                    )
                }
            }
        }
    }
}
