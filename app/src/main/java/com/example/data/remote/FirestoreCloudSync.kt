package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.local.*
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap

data class CloudUserProfile(
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val photoUrl: String? = null,
    val shopName: String = ThemeDefaults.APP_NAME,
    val shopPhone: String = "",
    val shopAddress: String = "",
    val darkMode: Boolean = false,
    val themePrimaryHex: String = ThemeDefaults.PRIMARY_HEX,
    val themeSecondaryHex: String = ThemeDefaults.SECONDARY_HEX,
    val themeAccentHex: String = ThemeDefaults.ACCENT_HEX,
    val themeBgHex: String = ThemeDefaults.BG_HEX,
    val themePhotoOpacity: Float = ThemeDefaults.PHOTO_OPACITY,
    val themePhotoTarget: String = ThemeDefaults.PHOTO_TARGET,
    val themePhotoData: String = "",
    val appLanguage: String? = null,
    val appLockEnabled: Boolean? = null,
    val appLockPinHash: String? = null,
    val appLockBiometricEnabled: Boolean? = null,
    val reminderNotificationsEnabled: Boolean? = null,
    val pinnedProductIdsCsv: String? = null,
    val customModuleOrderCsv: String? = null
)

data class ProfileSyncOutcome(
    val profileCreatedInCloud: Boolean,
    val profile: CloudUserProfile
)

data class CloudCollectionSnapshot(
    val docs: List<DocumentSnapshot>,
    val isFromCache: Boolean
)

object CloudCollections {
    const val USER_PROFILE = "userProfile"
    const val USERS = "users"
    const val CUSTOMERS = "customers"
    const val LEDGER_ENTRIES = "ledgerEntries"
    const val SUPPLIERS = "suppliers"
    const val SUPPLIER_TRANSACTIONS = "supplierTransactions"
    const val PRODUCTS = "products"
    const val CATALOG_TAGS = "catalogTags"
    const val SALES = "sales"
    const val ORDERS = "orders"
    const val PURCHASES = "purchases"
    const val STAFF = "staff"
    const val STAFF_ATTENDANCE = "staffAttendance"
    const val STAFF_ADVANCES = "staffAdvances"
    const val STAFF_SALARY_PAYMENTS = "staffSalaryPayments"
    const val NOTES = "notes"
    const val NOTIFICATIONS = "notifications"
    const val MARKET_SCHEDULES = "marketSchedules"
    const val CASH_CLOSINGS = "cashClosings"
    const val STOCK_ADJUSTMENTS = "stockAdjustments"
    const val WAREHOUSE_STOCK = "warehouseStock"
    const val STOCK_TRANSFERS = "stockTransfers"
    const val PAYMENT_BREAKDOWNS = "paymentBreakdowns"
    const val CHEQUE_INSTALLMENTS = "chequeInstallments"
    const val TRASH_ITEMS = "trashItems"
    const val PRODUCT_BUNDLES = "productBundles"
    const val MESSAGE_TEMPLATES = "messageTemplates"
    const val PARKED_BILLS = "parkedBills"

    val ALL_SUBCOLLECTIONS = listOf(
        CUSTOMERS,
        LEDGER_ENTRIES,
        SUPPLIERS,
        SUPPLIER_TRANSACTIONS,
        PRODUCTS,
        CATALOG_TAGS,
        SALES,
        ORDERS,
        PURCHASES,
        STAFF,
        STAFF_ATTENDANCE,
        STAFF_ADVANCES,
        STAFF_SALARY_PAYMENTS,
        NOTES,
        NOTIFICATIONS,
        MARKET_SCHEDULES,
        CASH_CLOSINGS,
        STOCK_ADJUSTMENTS,
        WAREHOUSE_STOCK,
        STOCK_TRANSFERS,
        PAYMENT_BREAKDOWNS,
        CHEQUE_INSTALLMENTS,
        TRASH_ITEMS,
        PRODUCT_BUNDLES,
        MESSAGE_TEMPLATES,
        PARKED_BILLS
    )
}

class FirestoreCloudSync(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val knownDocIds = ConcurrentHashMap<String, MutableSet<String>>()

    @Volatile
    private var isNetworkEnabled: Boolean = true

    fun setNetworkEnabled(enabled: Boolean) {
        if (isNetworkEnabled == enabled) return
        isNetworkEnabled = enabled
        runCatching {
            if (enabled) db.enableNetwork() else db.disableNetwork()
        }
    }

    fun clearSessionCache() {
        knownDocIds.clear()
    }

    private fun requireActiveUid(expectedUid: String): String {
        val current = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(current == expectedUid) { "Active user changed; refusing stale write." }
        return current
    }

    private fun markKnown(collection: String, docId: String) {
        knownDocIds.getOrPut(collection) { ConcurrentHashMap.newKeySet() }.add(docId)
    }

    private fun markKnownAll(collection: String, docs: List<DocumentSnapshot>) {
        val set = ConcurrentHashMap.newKeySet<String>()
        for (doc in docs) {
            set.add(doc.id)
        }
        knownDocIds[collection] = set
    }

    fun observeUserProfile(uid: String): Flow<CloudUserProfile?> = flow {
        val activeUid = requireActiveUid(uid)
        val docRef = db.collection(CloudCollections.USERS).document(activeUid)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (!snap.exists()) null else parseUserProfile(snap, activeUid)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == activeUid) {
                        handleFirestoreError(ex, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeSubcollection(uid: String, collection: String): Flow<CloudCollectionSnapshot> = flow {
        val activeUid = requireActiveUid(uid)
        val colRef = db.collection(CloudCollections.USERS).document(activeUid).collection(collection)
        val path = colRef.path
        emitAll(
            colRef.snapshots()
                .map { snapshot ->
                    val fromCache = snapshot.metadata.isFromCache
                    if (!fromCache) {
                        markKnownAll(collection, snapshot.documents)
                    }
                    CloudCollectionSnapshot(
                        docs = snapshot.documents,
                        isFromCache = fromCache
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == activeUid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun fetchSubcollectionFromServer(uid: String, collection: String): Result<List<DocumentSnapshot>> {
        val path = "${CloudCollections.USERS}/$uid/$collection"
        return try {
            val activeUid = requireActiveUid(uid)
            val snap = db.collection(CloudCollections.USERS)
                .document(activeUid)
                .collection(collection)
                .get(Source.SERVER)
                .await()
            markKnownAll(collection, snap.documents)
            Result.success(snap.documents)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun ensureUserProfile(user: FirebaseUser, localSettings: ShopSettings): Result<ProfileSyncOutcome> {
        val uid = user.uid
        val docPath = "${CloudCollections.USERS}/$uid"
        return try {
            requireActiveUid(uid)
            val docRef = db.collection(CloudCollections.USERS).document(uid)
            val snap = try {
                docRef.get(Source.SERVER).await()
            } catch (_: Exception) {
                docRef.get().await()
            }
            val email = user.email.orEmpty().take(200)
            val displayName = user.displayName.orEmpty().take(120)
            val photoUrl = user.photoUrl?.toString()?.take(500)

            if (!snap.exists()) {
                val safeShopName = localSettings.shopName.ifBlank { ThemeDefaults.APP_NAME }.take(120)
                val safePhone = localSettings.shopPhone.take(40)
                val safeAddress = localSettings.shopAddress.take(200)
                val payload = buildMap<String, Any> {
                    put("userId", uid)
                    put("email", email)
                    put("displayName", displayName)
                    if (!photoUrl.isNullOrBlank()) put("photoUrl", photoUrl)
                    put("shopName", safeShopName)
                    put("shopPhone", safePhone)
                    put("shopAddress", safeAddress)
                    put("darkMode", localSettings.isDarkMode)
                    put("themePrimaryHex", localSettings.themePrimaryHex)
                    put("themeSecondaryHex", localSettings.themeSecondaryHex)
                    put("themeAccentHex", localSettings.themeAccentHex)
                    put("themeBgHex", localSettings.themeBgHex)
                    put("themePhotoOpacity", localSettings.themePhotoOpacity.toDouble())
                    put("themePhotoTarget", localSettings.themePhotoTarget)
                    put("appLanguage", if (localSettings.appLanguage == "en") "en" else "bn")
                    put("appLockEnabled", localSettings.appLockEnabled)
                    put("appLockPinHash", localSettings.appLockPinHash.take(128))
                    put("appLockBiometricEnabled", localSettings.appLockBiometricEnabled)
                    put("reminderNotificationsEnabled", localSettings.reminderNotificationsEnabled)
                    put("pinnedProductIds", localSettings.pinnedProductIds.sorted().joinToString(",").take(1000))
                    put("customModuleOrder", localSettings.customModuleOrder.joinToString(",").take(1000))
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()
                Result.success(
                    ProfileSyncOutcome(
                        profileCreatedInCloud = true,
                        profile = CloudUserProfile(
                            userId = uid,
                            email = email,
                            displayName = displayName,
                            photoUrl = photoUrl,
                            shopName = safeShopName,
                            shopPhone = safePhone,
                            shopAddress = safeAddress,
                            darkMode = localSettings.isDarkMode,
                            themePrimaryHex = localSettings.themePrimaryHex,
                            themeSecondaryHex = localSettings.themeSecondaryHex,
                            themeAccentHex = localSettings.themeAccentHex,
                            themeBgHex = localSettings.themeBgHex,
                            themePhotoOpacity = localSettings.themePhotoOpacity,
                            themePhotoTarget = localSettings.themePhotoTarget,
                            appLanguage = if (localSettings.appLanguage == "en") "en" else "bn",
                            appLockEnabled = localSettings.appLockEnabled,
                            appLockPinHash = localSettings.appLockPinHash.take(128),
                            appLockBiometricEnabled = localSettings.appLockBiometricEnabled,
                            reminderNotificationsEnabled = localSettings.reminderNotificationsEnabled,
                            pinnedProductIdsCsv = localSettings.pinnedProductIds.sorted().joinToString(",").take(1000),
                            customModuleOrderCsv = localSettings.customModuleOrder.joinToString(",").take(1000)
                        )
                    )
                )
            } else {
                val existing = parseUserProfile(snap, uid)
                val updatePayload = buildMap<String, Any> {
                    put("email", email)
                    put("displayName", displayName)
                    if (!photoUrl.isNullOrBlank()) {
                        put("photoUrl", photoUrl)
                    } else if (snap.contains("photoUrl")) {
                        put("photoUrl", FieldValue.delete())
                    }
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(updatePayload).await()
                Result.success(
                    ProfileSyncOutcome(
                        profileCreatedInCloud = false,
                        profile = existing.copy(
                            email = email,
                            displayName = displayName,
                            photoUrl = photoUrl ?: existing.photoUrl
                        )
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateShopProfile(uid: String, shopName: String, shopPhone: String, shopAddress: String): Result<Unit> {
        val docPath = "${CloudCollections.USERS}/$uid"
        return try {
            val activeUid = requireActiveUid(uid)
            db.collection(CloudCollections.USERS).document(activeUid)
                .update(
                    mapOf(
                        "shopName" to shopName.ifBlank { ThemeDefaults.APP_NAME }.take(120),
                        "shopPhone" to shopPhone.take(40),
                        "shopAddress" to shopAddress.take(200),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateDarkMode(uid: String, darkMode: Boolean): Result<Unit> {
        val docPath = "${CloudCollections.USERS}/$uid"
        return try {
            val activeUid = requireActiveUid(uid)
            db.collection(CloudCollections.USERS).document(activeUid)
                .update(
                    mapOf(
                        "darkMode" to darkMode,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateThemeSettings(
        uid: String,
        primaryHex: String,
        secondaryHex: String,
        accentHex: String,
        bgHex: String,
        photoOpacity: Float,
        photoTarget: String
    ): Result<Unit> {
        val docPath = "${CloudCollections.USERS}/$uid"
        return try {
            val activeUid = requireActiveUid(uid)
            db.collection(CloudCollections.USERS).document(activeUid)
                .update(
                    mapOf(
                        "themePrimaryHex" to primaryHex,
                        "themeSecondaryHex" to secondaryHex,
                        "themeAccentHex" to accentHex,
                        "themeBgHex" to bgHex,
                        "themePhotoOpacity" to photoOpacity.coerceIn(0.05f, 0.90f).toDouble(),
                        "themePhotoTarget" to validEnum(photoTarget, listOf("BOTH", "BACKGROUND", "HEADER"), ThemeDefaults.PHOTO_TARGET),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateUserProfileAllSettings(
        uid: String,
        settings: ShopSettings
    ): Result<Unit> {
        val docPath = "${CloudCollections.USERS}/$uid"
        return try {
            val activeUid = requireActiveUid(uid)
            val docRef = db.collection(CloudCollections.USERS).document(activeUid)
            val updateMap = buildMap<String, Any> {
                put("shopName", settings.shopName.ifBlank { ThemeDefaults.APP_NAME }.take(120))
                put("shopPhone", settings.shopPhone.take(40))
                put("shopAddress", settings.shopAddress.take(200))
                put("darkMode", settings.isDarkMode)
                put("themePrimaryHex", settings.themePrimaryHex)
                put("themeSecondaryHex", settings.themeSecondaryHex)
                put("themeAccentHex", settings.themeAccentHex)
                put("themeBgHex", settings.themeBgHex)
                put("themePhotoOpacity", settings.themePhotoOpacity.coerceIn(0.05f, 0.90f).toDouble())
                put("themePhotoTarget", validEnum(settings.themePhotoTarget, listOf("BOTH", "BACKGROUND", "HEADER"), ThemeDefaults.PHOTO_TARGET))
                put("appLanguage", if (settings.appLanguage == "en") "en" else "bn")
                put("appLockEnabled", settings.appLockEnabled)
                put("appLockPinHash", settings.appLockPinHash.take(128))
                put("appLockBiometricEnabled", settings.appLockBiometricEnabled)
                put("reminderNotificationsEnabled", settings.reminderNotificationsEnabled)
                put("pinnedProductIds", settings.pinnedProductIds.sorted().joinToString(",").take(1000))
                put("customModuleOrder", settings.customModuleOrder.joinToString(",").take(1000))
                put("updatedAt", FieldValue.serverTimestamp())
            }
            try {
                docRef.update(updateMap).await()
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                    val user = auth.currentUser
                    val createMap = buildMap<String, Any> {
                        put("userId", activeUid)
                        put("email", user?.email.orEmpty().take(200))
                        put("displayName", user?.displayName.orEmpty().take(120))
                        user?.photoUrl?.toString()?.take(500)?.takeIf { it.isNotBlank() }?.let {
                            put("photoUrl", it)
                        }
                        putAll(updateMap)
                        put("createdAt", FieldValue.serverTimestamp())
                    }
                    docRef.set(createMap).await()
                } else {
                    throw e
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createDoc(
        uid: String,
        collection: String,
        docId: Long,
        createMap: Map<String, Any>
    ): Result<Unit> {
        val docKey = docId.toString()
        val path = "${CloudCollections.USERS}/$uid/$collection/$docKey"
        return try {
            val activeUid = requireActiveUid(uid)
            require(docId > 0L) { "Document ID must be positive" }
            db.collection(CloudCollections.USERS)
                .document(activeUid)
                .collection(collection)
                .document(docKey)
                .set(createMap)
                .await()
            markKnown(collection, docKey)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun createDocIfMissing(
        uid: String,
        collection: String,
        docId: Long,
        createMap: Map<String, Any>
    ): Result<Unit> {
        val docKey = docId.toString()
        val path = "${CloudCollections.USERS}/$uid/$collection/$docKey"
        return try {
            val activeUid = requireActiveUid(uid)
            require(docId > 0L) { "Document ID must be positive" }
            val docRef = db.collection(CloudCollections.USERS)
                .document(activeUid)
                .collection(collection)
                .document(docKey)
            if (knownDocIds[collection]?.contains(docKey) == true) {
                return Result.success(Unit)
            }
            val exists = docRef.get(Source.SERVER).await().exists()
            if (!exists) {
                docRef.set(createMap).await()
            }
            markKnown(collection, docKey)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateOrCreateDoc(
        uid: String,
        collection: String,
        docId: Long,
        createMap: Map<String, Any>,
        updateMap: Map<String, Any>
    ): Result<Unit> {
        val docKey = docId.toString()
        val path = "${CloudCollections.USERS}/$uid/$collection/$docKey"
        return try {
            val activeUid = requireActiveUid(uid)
            require(docId > 0L) { "Document ID must be positive" }
            val docRef = db.collection(CloudCollections.USERS)
                .document(activeUid)
                .collection(collection)
                .document(docKey)

            val known = knownDocIds[collection]?.contains(docKey) == true
            if (known) {
                try {
                    docRef.update(updateMap).await()
                } catch (e: FirebaseFirestoreException) {
                    if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                        docRef.set(createMap).await()
                    } else {
                        throw e
                    }
                }
            } else {
                val snap = docRef.get(Source.SERVER).await()
                if (snap.exists()) {
                    docRef.update(updateMap).await()
                } else {
                    docRef.set(createMap).await()
                }
            }
            markKnown(collection, docKey)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteDoc(uid: String, collection: String, docId: Long): Result<Unit> {
        val docKey = docId.toString()
        val path = "${CloudCollections.USERS}/$uid/$collection/$docKey"
        return try {
            val activeUid = requireActiveUid(uid)
            require(docId > 0L) { "Document ID must be positive" }
            db.collection(CloudCollections.USERS)
                .document(activeUid)
                .collection(collection)
                .document(docKey)
                .delete()
                .await()
            knownDocIds[collection]?.remove(docKey)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearAllUserSubcollections(uid: String): Result<Unit> {
        val rootPath = "${CloudCollections.USERS}/$uid"
        return try {
            val activeUid = requireActiveUid(uid)
            val userRef = db.collection(CloudCollections.USERS).document(activeUid)
            for (col in CloudCollections.ALL_SUBCOLLECTIONS) {
                val docs = userRef.collection(col).get().await().documents
                if (docs.isNotEmpty()) {
                    docs.chunked(400).forEach { chunk ->
                        val batch = db.batch()
                        chunk.forEach { batch.delete(it.reference) }
                        batch.commit().await()
                    }
                }
                knownDocIds[col]?.clear()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, rootPath)
            Result.failure(e)
        }
    }

    // ---- Payload Builders (strictly matching firestore.rules; no "id" key, null optionals omitted) ----
    companion object {
        fun customerCreateMap(c: CustomerEntity): Map<String, Any> = buildMap {
            put("name", c.name.trim().ifBlank { "কাস্টমার" }.take(120))
            put("phone", c.phone.trim().take(40))
            put("address", c.address.trim().take(250))
            put("marketArea", c.marketArea.trim().take(120))
            put("locationUrl", c.locationUrl.trim().take(500))
            put("creditLimit", c.creditLimit.coerceAtLeast(0.0))
            put("openingBalance", c.openingBalance)
            put("currentBalance", c.currentBalance)
            c.promisedPayDateMillis?.takeIf { it >= 0L }?.let { put("promisedPayDateMillis", it) }
            put("localCreatedAt", c.createdAt.coerceAtLeast(0L))
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
        }

        fun customerUpdateMap(c: CustomerEntity): Map<String, Any> = mapOf(
            "name" to c.name.trim().ifBlank { "কাস্টমার" }.take(120),
            "phone" to c.phone.trim().take(40),
            "address" to c.address.trim().take(250),
            "marketArea" to c.marketArea.trim().take(120),
            "locationUrl" to c.locationUrl.trim().take(500),
            "creditLimit" to c.creditLimit.coerceAtLeast(0.0),
            "openingBalance" to c.openingBalance,
            "currentBalance" to c.currentBalance,
            "promisedPayDateMillis" to (c.promisedPayDateMillis?.takeIf { it >= 0L } ?: FieldValue.delete()),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun marketScheduleCreateMap(m: MarketScheduleEntity): Map<String, Any> = mapOf(
            "areaName" to m.areaName.trim().ifBlank { "বাজার" }.take(120),
            "subLocation" to m.subLocation.trim().take(200),
            "offDays" to m.offDays.trim().take(60),
            "haatDays" to m.haatDays.trim().take(60),
            "haatTimeOrNote" to m.haatTimeOrNote.trim().take(400),
            "localUpdatedAt" to m.updatedAt.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun marketScheduleUpdateMap(m: MarketScheduleEntity): Map<String, Any> = mapOf(
            "areaName" to m.areaName.trim().ifBlank { "বাজার" }.take(120),
            "subLocation" to m.subLocation.trim().take(200),
            "offDays" to m.offDays.trim().take(60),
            "haatDays" to m.haatDays.trim().take(60),
            "haatTimeOrNote" to m.haatTimeOrNote.trim().take(400),
            "localUpdatedAt" to m.updatedAt.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun cashClosingCreateMap(c: CashClosingEntity): Map<String, Any> = mapOf(
            "dateKey" to c.dateKey.trim().ifBlank { "unknown" }.take(30),
            "openingCash" to c.openingCash,
            "cashSales" to c.cashSales,
            "collections" to c.collections,
            "expensesAndPurchases" to c.expensesAndPurchases,
            "expectedCash" to c.expectedCash,
            "countedCash" to c.countedCash,
            "difference" to c.difference,
            "note" to c.note.trim().take(500),
            "txTimestamp" to c.timestamp.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun cashClosingUpdateMap(c: CashClosingEntity): Map<String, Any> = mapOf(
            "dateKey" to c.dateKey.trim().ifBlank { "unknown" }.take(30),
            "openingCash" to c.openingCash,
            "cashSales" to c.cashSales,
            "collections" to c.collections,
            "expensesAndPurchases" to c.expensesAndPurchases,
            "expectedCash" to c.expectedCash,
            "countedCash" to c.countedCash,
            "difference" to c.difference,
            "note" to c.note.trim().take(500),
            "txTimestamp" to c.timestamp.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun ledgerEntryCreateMap(e: LedgerEntryEntity): Map<String, Any> = buildMap {
            put("customerId", e.customerId.coerceAtLeast(0L))
            put("type", validEnum(e.type, LedgerType.entries.map { it.name }, LedgerType.SALE.name))
            put("saleAmount", e.saleAmount.coerceAtLeast(0.0))
            put("depositAmount", e.depositAmount.coerceAtLeast(0.0))
            put("balanceAfter", e.balanceAfter)
            put("description", e.description.take(500))
            put("paymentMethod", e.paymentMethod.take(60))
            put("txTimestamp", e.timestamp.coerceAtLeast(0L))
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
        }

        fun ledgerEntryUpdateMap(e: LedgerEntryEntity): Map<String, Any> = buildMap {
            put("type", validEnum(e.type, LedgerType.entries.map { it.name }, LedgerType.SALE.name))
            put("saleAmount", e.saleAmount.coerceAtLeast(0.0))
            put("depositAmount", e.depositAmount.coerceAtLeast(0.0))
            put("balanceAfter", e.balanceAfter)
            put("description", e.description.take(500))
            put("paymentMethod", e.paymentMethod.take(60))
            put("txTimestamp", e.timestamp.coerceAtLeast(0L))
            put("updatedAt", FieldValue.serverTimestamp())
        }

        fun supplierCreateMap(s: SupplierEntity): Map<String, Any> = mapOf(
            "name" to s.name.trim().ifBlank { "সাপ্লায়ার" }.take(120),
            "entityType" to validEnum(s.entityType, listOf("PERSON", "COMPANY"), "PERSON"),
            "companyName" to s.companyName.trim().take(120),
            "phone" to s.phone.trim().take(40),
            "address" to s.address.trim().take(250),
            "category" to s.category.trim().take(80),
            "notes" to s.notes.trim().take(500),
            "receivableAmount" to s.receivableAmount.coerceAtLeast(0.0),
            "payableAmount" to s.payableAmount.coerceAtLeast(0.0),
            "localCreatedAt" to s.createdAt.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun supplierUpdateMap(s: SupplierEntity): Map<String, Any> = mapOf(
            "name" to s.name.trim().ifBlank { "সাপ্লায়ার" }.take(120),
            "entityType" to validEnum(s.entityType, listOf("PERSON", "COMPANY"), "PERSON"),
            "companyName" to s.companyName.trim().take(120),
            "phone" to s.phone.trim().take(40),
            "address" to s.address.trim().take(250),
            "category" to s.category.trim().take(80),
            "notes" to s.notes.trim().take(500),
            "receivableAmount" to s.receivableAmount.coerceAtLeast(0.0),
            "payableAmount" to s.payableAmount.coerceAtLeast(0.0),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun supplierTxCreateMap(tx: SupplierTransactionEntity): Map<String, Any> = mapOf(
            "supplierId" to tx.supplierId.coerceAtLeast(0L),
            "direction" to validEnum(tx.direction, listOf("PABO", "DEBO"), "DEBO"),
            "amount" to tx.amount.coerceAtLeast(0.0),
            "description" to tx.description.take(500),
            "txTimestamp" to tx.timestamp.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun supplierTxUpdateMap(tx: SupplierTransactionEntity): Map<String, Any> = mapOf(
            "direction" to validEnum(tx.direction, listOf("PABO", "DEBO"), "DEBO"),
            "amount" to tx.amount.coerceAtLeast(0.0),
            "description" to tx.description.take(500),
            "txTimestamp" to tx.timestamp.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun productCreateMap(p: ProductEntity): Map<String, Any> = mapOf(
            "name" to p.name.trim().ifBlank { "পণ্য" }.take(150),
            "category" to p.category.trim().take(80),
            "brand" to p.brand.trim().take(80),
            "stockUnit" to p.stockUnit.trim().ifBlank { "পিস" }.take(40),
            "purchasePrice" to p.purchasePrice.coerceAtLeast(0.0),
            "sellingPrice" to p.sellingPrice.coerceAtLeast(0.0),
            "wholesalePrice" to p.wholesalePrice.coerceAtLeast(0.0),
            "barcode" to p.barcode.trim().take(120),
            "stock" to p.stock.coerceAtLeast(0.0),
            "details" to p.details.trim().take(10000),
            "localUpdatedAt" to p.updatedAt.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun productUpdateMap(p: ProductEntity): Map<String, Any> = mapOf(
            "name" to p.name.trim().ifBlank { "পণ্য" }.take(150),
            "category" to p.category.trim().take(80),
            "brand" to p.brand.trim().take(80),
            "stockUnit" to p.stockUnit.trim().ifBlank { "পিস" }.take(40),
            "purchasePrice" to p.purchasePrice.coerceAtLeast(0.0),
            "sellingPrice" to p.sellingPrice.coerceAtLeast(0.0),
            "wholesalePrice" to p.wholesalePrice.coerceAtLeast(0.0),
            "barcode" to p.barcode.trim().take(120),
            "stock" to p.stock.coerceAtLeast(0.0),
            "details" to p.details.trim().take(10000),
            "localUpdatedAt" to p.updatedAt.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun catalogTagCreateMap(t: CatalogTagEntity): Map<String, Any> = mapOf(
            "kind" to validEnum(t.kind, listOf("BRAND", "CATEGORY", "UNIT"), "CATEGORY"),
            "name" to t.name.trim().ifBlank { "ট্যাগ" }.take(80),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun saleCreateMap(s: SaleEntity): Map<String, Any> = buildMap {
            put("invoiceNo", s.invoiceNo.ifBlank { "INV-00000" }.take(40))
            s.customerId?.takeIf { it >= 0L }?.let { put("customerId", it) }
            put("customerName", s.customerName.ifBlank { "কাস্টমার" }.take(120))
            put("customerPhone", s.customerPhone.take(40))
            put("walkIn", s.isWalkIn)
            put("subtotal", s.subtotal.coerceAtLeast(0.0))
            put("discount", s.discount.coerceAtLeast(0.0))
            put("grandTotal", s.grandTotal.coerceAtLeast(0.0))
            put("paidAmount", s.paidAmount.coerceAtLeast(0.0))
            put("dueAmount", s.dueAmount.coerceAtLeast(0.0))
            put("itemsSummary", s.itemsSummary.take(1000))
            put("itemsJson", s.itemsJson.take(20000))
            put("txTimestamp", s.timestamp.coerceAtLeast(0L))
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
        }

        fun orderCreateMap(o: OrderEntity): Map<String, Any> = buildMap {
            put("orderNo", o.orderNo.ifBlank { "ORD-00000" }.take(40))
            o.customerId?.takeIf { it >= 0L }?.let { put("customerId", it) }
            put("customerName", o.customerName.ifBlank { "কাস্টমার" }.take(120))
            put("customerPhone", o.customerPhone.take(40))
            put("deliveryAddress", o.deliveryAddress.take(250))
            put("deliveryDateMillis", o.deliveryDateMillis.coerceAtLeast(0L))
            put("status", validEnum(o.status, listOf("PENDING", "DELIVERED"), "PENDING"))
            put("totalAmount", o.totalAmount.coerceAtLeast(0.0))
            put("itemsSummary", o.itemsSummary.take(1000))
            put("itemsJson", o.itemsJson.take(20000))
            put("notes", o.notes.take(500))
            put("localCreatedAt", o.createdAt.coerceAtLeast(0L))
            o.deliveredAt?.takeIf { it >= 0L }?.let { put("deliveredAt", it) }
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
        }

        fun orderDetailsUpdateMap(o: OrderEntity): Map<String, Any> = mapOf(
            "customerId" to (o.customerId?.takeIf { it >= 0L } ?: FieldValue.delete()),
            "customerName" to o.customerName.ifBlank { "কাস্টমার" }.take(120),
            "customerPhone" to o.customerPhone.take(40),
            "deliveryAddress" to o.deliveryAddress.take(250),
            "deliveryDateMillis" to o.deliveryDateMillis.coerceAtLeast(0L),
            "totalAmount" to o.totalAmount.coerceAtLeast(0.0),
            "itemsSummary" to o.itemsSummary.take(1000),
            "itemsJson" to o.itemsJson.take(20000),
            "notes" to o.notes.take(500),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun orderDeliveredUpdateMap(deliveredAt: Long): Map<String, Any> = mapOf(
            "status" to "DELIVERED",
            "deliveredAt" to deliveredAt.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun purchaseCreateMap(p: PurchaseEntity): Map<String, Any> = mapOf(
            "productId" to p.productId.coerceAtLeast(0L),
            "productName" to p.productName.ifBlank { "পণ্য" }.take(150),
            "supplierName" to p.supplierName.take(120),
            "quantity" to p.quantity.coerceAtLeast(0.0),
            "unitCost" to p.unitCost.coerceAtLeast(0.0),
            "totalCost" to p.totalCost.coerceAtLeast(0.0),
            "note" to p.note.take(500),
            "txTimestamp" to p.timestamp.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun staffCreateMap(s: StaffEntity): Map<String, Any> = mapOf(
            "name" to s.name.trim().ifBlank { "স্টাফ" }.take(120),
            "role" to s.role.take(80),
            "phone" to s.phone.take(40),
            "monthlySalary" to s.monthlySalary.coerceAtLeast(0.0),
            "joinedAt" to s.joinedAt.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun staffUpdateMap(s: StaffEntity): Map<String, Any> = mapOf(
            "name" to s.name.trim().ifBlank { "স্টাফ" }.take(120),
            "role" to s.role.take(80),
            "phone" to s.phone.take(40),
            "monthlySalary" to s.monthlySalary.coerceAtLeast(0.0),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun attendanceCreateMap(a: StaffAttendanceEntity): Map<String, Any> = mapOf(
            "staffId" to a.staffId.coerceAtLeast(0L),
            "dateKey" to a.dateKey.ifBlank { "1970-01-01" }.take(20),
            "status" to validEnum(a.status, listOf("PRESENT", "ABSENT", "HALF_DAY"), "PRESENT"),
            "reason" to a.reason.take(300),
            "txTimestamp" to a.timestamp.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun advanceCreateMap(a: StaffAdvanceEntity): Map<String, Any> = mapOf(
            "staffId" to a.staffId.coerceAtLeast(0L),
            "amount" to a.amount.coerceAtLeast(0.0),
            "note" to a.note.take(300),
            "txTimestamp" to a.timestamp.coerceAtLeast(0L),
            "sheetYearMonth" to a.effectiveYearMonth().take(7),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun advanceUpdateMap(a: StaffAdvanceEntity): Map<String, Any> = mapOf(
            "amount" to a.amount.coerceAtLeast(0.0),
            "note" to a.note.take(300),
            "txTimestamp" to a.timestamp.coerceAtLeast(0L),
            "sheetYearMonth" to a.effectiveYearMonth().take(7),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun salaryPaymentCreateMap(p: StaffSalaryPaymentEntity): Map<String, Any> = mapOf(
            "staffId" to p.staffId.coerceAtLeast(0L),
            "yearMonth" to p.yearMonth.take(10),
            "paidAmount" to p.paidAmount.coerceAtLeast(0.0),
            "paidAtTimestamp" to p.paidAtTimestamp.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun salaryPaymentUpdateMap(p: StaffSalaryPaymentEntity): Map<String, Any> = mapOf(
            "paidAmount" to p.paidAmount.coerceAtLeast(0.0),
            "paidAtTimestamp" to p.paidAtTimestamp.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun noteCreateMap(n: BusinessNoteEntity): Map<String, Any> = mapOf(
            "title" to n.title.take(150),
            "content" to n.content.take(5000),
            "tag" to n.tag.take(60),
            "pinned" to n.isPinned,
            "localUpdatedAt" to n.updatedAt.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun noteUpdateMap(n: BusinessNoteEntity): Map<String, Any> = mapOf(
            "title" to n.title.take(150),
            "content" to n.content.take(5000),
            "tag" to n.tag.take(60),
            "pinned" to n.isPinned,
            "localUpdatedAt" to n.updatedAt.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun notificationCreateMap(n: AppNotificationEntity): Map<String, Any> = mapOf(
            "title" to n.title.take(150),
            "message" to n.message.take(500),
            "type" to validEnum(n.type, listOf("DUE", "STOCK", "ORDER", "INFO"), "INFO"),
            "read" to n.isRead,
            "txTimestamp" to n.timestamp.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun notificationReadUpdateMap(isRead: Boolean = true): Map<String, Any> = mapOf(
            "read" to isRead,
            "updatedAt" to FieldValue.serverTimestamp()
        )

        private fun validEnum(value: String, allowed: List<String>, fallback: String): String =
            if (value in allowed) value else fallback

        // ---- Safe DocumentSnapshot Parsers ----
        fun parseUserProfile(doc: DocumentSnapshot, uid: String): CloudUserProfile = CloudUserProfile(
            userId = doc.getString("userId") ?: uid,
            email = doc.getString("email").orEmpty(),
            displayName = doc.getString("displayName").orEmpty(),
            photoUrl = doc.getString("photoUrl"),
            shopName = doc.getString("shopName")?.ifBlank { ThemeDefaults.APP_NAME } ?: ThemeDefaults.APP_NAME,
            shopPhone = doc.getString("shopPhone").orEmpty(),
            shopAddress = doc.getString("shopAddress").orEmpty(),
            darkMode = doc.getBoolean("darkMode") ?: false,
            themePrimaryHex = doc.getString("themePrimaryHex")?.takeIf { it.matches(Regex("^#[0-9A-Fa-f]{6}$")) }
                ?: ThemeDefaults.PRIMARY_HEX,
            themeSecondaryHex = doc.getString("themeSecondaryHex")?.takeIf { it.matches(Regex("^#[0-9A-Fa-f]{6}$")) }
                ?: ThemeDefaults.SECONDARY_HEX,
            themeAccentHex = doc.getString("themeAccentHex")?.takeIf { it.matches(Regex("^#[0-9A-Fa-f]{6}$")) }
                ?: ThemeDefaults.ACCENT_HEX,
            themeBgHex = doc.getString("themeBgHex")?.takeIf { it.matches(Regex("^#[0-9A-Fa-f]{6}$")) }
                ?: ThemeDefaults.BG_HEX,
            themePhotoOpacity = ((doc.get("themePhotoOpacity") as? Number)?.toFloat() ?: ThemeDefaults.PHOTO_OPACITY)
                .coerceIn(0.05f, 0.90f),
            themePhotoTarget = validEnum(
                doc.getString("themePhotoTarget").orEmpty(),
                listOf("BOTH", "BACKGROUND", "HEADER"),
                ThemeDefaults.PHOTO_TARGET
            ),
            themePhotoData = doc.getString("themePhotoData").orEmpty(),
            appLanguage = doc.getString("appLanguage"),
            appLockEnabled = doc.getBoolean("appLockEnabled"),
            appLockPinHash = doc.getString("appLockPinHash"),
            appLockBiometricEnabled = doc.getBoolean("appLockBiometricEnabled"),
            reminderNotificationsEnabled = doc.getBoolean("reminderNotificationsEnabled"),
            pinnedProductIdsCsv = doc.getString("pinnedProductIds"),
            customModuleOrderCsv = doc.getString("customModuleOrder")
        )

        fun parseCustomer(doc: DocumentSnapshot): CustomerEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return CustomerEntity(
                id = id,
                name = doc.getString("name").orEmpty(),
                phone = doc.getString("phone").orEmpty(),
                address = doc.getString("address").orEmpty(),
                openingBalance = (doc.get("openingBalance") as? Number)?.toDouble() ?: 0.0,
                currentBalance = (doc.get("currentBalance") as? Number)?.toDouble() ?: 0.0,
                promisedPayDateMillis = (doc.get("promisedPayDateMillis") as? Number)?.toLong(),
                createdAt = (doc.get("localCreatedAt") as? Number)?.toLong() ?: System.currentTimeMillis(),
                creditLimit = (doc.get("creditLimit") as? Number)?.toDouble() ?: 0.0,
                marketArea = doc.getString("marketArea").orEmpty(),
                locationUrl = doc.getString("locationUrl").orEmpty()
            )
        }

        fun parseMarketSchedule(doc: DocumentSnapshot): MarketScheduleEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return MarketScheduleEntity(
                id = id,
                areaName = doc.getString("areaName").orEmpty(),
                subLocation = doc.getString("subLocation").orEmpty(),
                offDays = doc.getString("offDays").orEmpty(),
                haatDays = doc.getString("haatDays").orEmpty(),
                haatTimeOrNote = doc.getString("haatTimeOrNote").orEmpty(),
                updatedAt = (doc.get("localUpdatedAt") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun parseCashClosing(doc: DocumentSnapshot): CashClosingEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return CashClosingEntity(
                id = id,
                dateKey = doc.getString("dateKey").orEmpty(),
                openingCash = (doc.get("openingCash") as? Number)?.toDouble() ?: 0.0,
                cashSales = (doc.get("cashSales") as? Number)?.toDouble() ?: 0.0,
                collections = (doc.get("collections") as? Number)?.toDouble() ?: 0.0,
                expensesAndPurchases = (doc.get("expensesAndPurchases") as? Number)?.toDouble() ?: 0.0,
                expectedCash = (doc.get("expectedCash") as? Number)?.toDouble() ?: 0.0,
                countedCash = (doc.get("countedCash") as? Number)?.toDouble() ?: 0.0,
                difference = (doc.get("difference") as? Number)?.toDouble() ?: 0.0,
                note = doc.getString("note").orEmpty(),
                timestamp = (doc.get("txTimestamp") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun parseLedgerEntry(doc: DocumentSnapshot, localPhotoPath: String?): LedgerEntryEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            val rawType = doc.getString("type").orEmpty()
            val safeType = LedgerType.entries.firstOrNull { it.name == rawType }?.name ?: LedgerType.SALE.name
            return LedgerEntryEntity(
                id = id,
                customerId = (doc.get("customerId") as? Number)?.toLong() ?: 0L,
                type = safeType,
                saleAmount = (doc.get("saleAmount") as? Number)?.toDouble() ?: 0.0,
                depositAmount = (doc.get("depositAmount") as? Number)?.toDouble() ?: 0.0,
                balanceAfter = (doc.get("balanceAfter") as? Number)?.toDouble() ?: 0.0,
                description = doc.getString("description").orEmpty(),
                paymentMethod = doc.getString("paymentMethod") ?: "নগদ",
                photoPath = localPhotoPath,
                timestamp = (doc.get("txTimestamp") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun parseSupplier(doc: DocumentSnapshot): SupplierEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            val rawEntity = doc.getString("entityType").orEmpty()
            return SupplierEntity(
                id = id,
                name = doc.getString("name").orEmpty(),
                entityType = if (rawEntity in listOf("PERSON", "COMPANY")) rawEntity else "PERSON",
                companyName = doc.getString("companyName").orEmpty(),
                phone = doc.getString("phone").orEmpty(),
                address = doc.getString("address").orEmpty(),
                category = doc.getString("category").orEmpty(),
                notes = doc.getString("notes").orEmpty(),
                receivableAmount = (doc.get("receivableAmount") as? Number)?.toDouble() ?: 0.0,
                payableAmount = (doc.get("payableAmount") as? Number)?.toDouble() ?: 0.0,
                createdAt = (doc.get("localCreatedAt") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun parseSupplierTransaction(doc: DocumentSnapshot): SupplierTransactionEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            val rawDir = doc.getString("direction").orEmpty()
            return SupplierTransactionEntity(
                id = id,
                supplierId = (doc.get("supplierId") as? Number)?.toLong() ?: 0L,
                direction = if (rawDir in listOf("PABO", "DEBO")) rawDir else "DEBO",
                amount = (doc.get("amount") as? Number)?.toDouble() ?: 0.0,
                description = doc.getString("description").orEmpty(),
                timestamp = (doc.get("txTimestamp") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun parseProduct(doc: DocumentSnapshot): ProductEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return ProductEntity(
                id = id,
                name = doc.getString("name").orEmpty(),
                category = doc.getString("category").orEmpty(),
                brand = doc.getString("brand").orEmpty(),
                stockUnit = doc.getString("stockUnit")?.ifBlank { "পিস" } ?: "পিস",
                purchasePrice = (doc.get("purchasePrice") as? Number)?.toDouble() ?: 0.0,
                sellingPrice = (doc.get("sellingPrice") as? Number)?.toDouble() ?: 0.0,
                stock = (doc.get("stock") as? Number)?.toDouble() ?: 0.0,
                details = doc.getString("details").orEmpty(),
                photoData = doc.getString("photoData").orEmpty(),
                updatedAt = (doc.get("localUpdatedAt") as? Number)?.toLong() ?: System.currentTimeMillis(),
                wholesalePrice = (doc.get("wholesalePrice") as? Number)?.toDouble() ?: 0.0,
                barcode = doc.getString("barcode").orEmpty()
            )
        }

        fun parseCatalogTag(doc: DocumentSnapshot): CatalogTagEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            val rawKind = doc.getString("kind").orEmpty()
            return CatalogTagEntity(
                id = id,
                kind = if (rawKind in listOf("BRAND", "CATEGORY", "UNIT")) rawKind else "CATEGORY",
                name = doc.getString("name").orEmpty()
            )
        }

        fun parseSale(doc: DocumentSnapshot): SaleEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return SaleEntity(
                id = id,
                invoiceNo = doc.getString("invoiceNo").orEmpty(),
                customerId = (doc.get("customerId") as? Number)?.toLong(),
                customerName = doc.getString("customerName").orEmpty(),
                customerPhone = doc.getString("customerPhone").orEmpty(),
                isWalkIn = doc.getBoolean("walkIn") ?: false,
                subtotal = (doc.get("subtotal") as? Number)?.toDouble() ?: 0.0,
                discount = (doc.get("discount") as? Number)?.toDouble() ?: 0.0,
                grandTotal = (doc.get("grandTotal") as? Number)?.toDouble() ?: 0.0,
                paidAmount = (doc.get("paidAmount") as? Number)?.toDouble() ?: 0.0,
                dueAmount = (doc.get("dueAmount") as? Number)?.toDouble() ?: 0.0,
                itemsSummary = doc.getString("itemsSummary").orEmpty(),
                itemsJson = doc.getString("itemsJson").orEmpty(),
                timestamp = (doc.get("txTimestamp") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun parseOrder(doc: DocumentSnapshot): OrderEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            val rawStatus = doc.getString("status").orEmpty()
            return OrderEntity(
                id = id,
                orderNo = doc.getString("orderNo").orEmpty(),
                customerId = (doc.get("customerId") as? Number)?.toLong(),
                customerName = doc.getString("customerName").orEmpty(),
                customerPhone = doc.getString("customerPhone").orEmpty(),
                deliveryAddress = doc.getString("deliveryAddress").orEmpty(),
                deliveryDateMillis = (doc.get("deliveryDateMillis") as? Number)?.toLong() ?: System.currentTimeMillis(),
                status = if (rawStatus in listOf("PENDING", "DELIVERED")) rawStatus else "PENDING",
                totalAmount = (doc.get("totalAmount") as? Number)?.toDouble() ?: 0.0,
                itemsSummary = doc.getString("itemsSummary").orEmpty(),
                itemsJson = doc.getString("itemsJson").orEmpty(),
                notes = doc.getString("notes").orEmpty(),
                createdAt = (doc.get("localCreatedAt") as? Number)?.toLong() ?: System.currentTimeMillis(),
                deliveredAt = (doc.get("deliveredAt") as? Number)?.toLong()
            )
        }

        fun parsePurchase(doc: DocumentSnapshot): PurchaseEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return PurchaseEntity(
                id = id,
                productId = (doc.get("productId") as? Number)?.toLong() ?: 0L,
                productName = doc.getString("productName").orEmpty(),
                supplierName = doc.getString("supplierName").orEmpty(),
                quantity = (doc.get("quantity") as? Number)?.toDouble() ?: 0.0,
                unitCost = (doc.get("unitCost") as? Number)?.toDouble() ?: 0.0,
                totalCost = (doc.get("totalCost") as? Number)?.toDouble() ?: 0.0,
                note = doc.getString("note").orEmpty(),
                timestamp = (doc.get("txTimestamp") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun parseStaff(doc: DocumentSnapshot): StaffEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return StaffEntity(
                id = id,
                name = doc.getString("name").orEmpty(),
                role = doc.getString("role") ?: "বিক্রয়কর্মী",
                phone = doc.getString("phone").orEmpty(),
                monthlySalary = (doc.get("monthlySalary") as? Number)?.toDouble() ?: 0.0,
                joinedAt = (doc.get("joinedAt") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun parseStaffAttendance(doc: DocumentSnapshot): StaffAttendanceEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            val rawStatus = doc.getString("status").orEmpty()
            return StaffAttendanceEntity(
                id = id,
                staffId = (doc.get("staffId") as? Number)?.toLong() ?: 0L,
                dateKey = doc.getString("dateKey").orEmpty(),
                status = if (rawStatus in listOf("PRESENT", "ABSENT", "HALF_DAY")) rawStatus else "PRESENT",
                reason = doc.getString("reason").orEmpty(),
                timestamp = (doc.get("txTimestamp") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun parseStaffAdvance(doc: DocumentSnapshot): StaffAdvanceEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return StaffAdvanceEntity(
                id = id,
                staffId = (doc.get("staffId") as? Number)?.toLong() ?: 0L,
                amount = (doc.get("amount") as? Number)?.toDouble() ?: 0.0,
                note = doc.getString("note").orEmpty(),
                timestamp = (doc.get("txTimestamp") as? Number)?.toLong() ?: System.currentTimeMillis(),
                sheetYearMonth = doc.getString("sheetYearMonth").orEmpty()
            )
        }

        fun parseStaffSalaryPayment(doc: DocumentSnapshot): StaffSalaryPaymentEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            val ym = doc.getString("yearMonth").orEmpty()
            if (ym.isBlank()) return null
            return StaffSalaryPaymentEntity(
                id = id,
                staffId = (doc.get("staffId") as? Number)?.toLong() ?: 0L,
                yearMonth = ym,
                paidAmount = (doc.get("paidAmount") as? Number)?.toDouble() ?: 0.0,
                paidAtTimestamp = (doc.get("paidAtTimestamp") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun parseBusinessNote(doc: DocumentSnapshot): BusinessNoteEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return BusinessNoteEntity(
                id = id,
                title = doc.getString("title").orEmpty(),
                content = doc.getString("content").orEmpty(),
                tag = doc.getString("tag") ?: "সাধারণ",
                isPinned = doc.getBoolean("pinned") ?: false,
                updatedAt = (doc.get("localUpdatedAt") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun parseAppNotification(doc: DocumentSnapshot): AppNotificationEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            val rawType = doc.getString("type").orEmpty()
            return AppNotificationEntity(
                id = id,
                title = doc.getString("title").orEmpty(),
                message = doc.getString("message").orEmpty(),
                type = if (rawType in listOf("DUE", "STOCK", "ORDER", "INFO")) rawType else "INFO",
                isRead = doc.getBoolean("read") ?: false,
                timestamp = (doc.get("txTimestamp") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        // ---- Remaining Smart Features Entities (100% Backup) ----
        fun stockAdjustmentCreateMap(a: StockAdjustmentEntity): Map<String, Any> = buildMap {
            put("kind", validEnum(a.kind, listOf(StockAdjustmentKind.SALE_RETURN, StockAdjustmentKind.PURCHASE_RETURN, StockAdjustmentKind.DAMAGE), StockAdjustmentKind.DAMAGE))
            put("productId", a.productId.coerceAtLeast(0L))
            put("productName", a.productName.ifBlank { "পণ্য" }.take(150))
            a.partyId?.takeIf { it >= 0L }?.let { put("partyId", it) }
            put("partyName", a.partyName.take(120))
            put("quantity", a.quantity.coerceAtLeast(0.0))
            put("unitPrice", a.unitPrice.coerceAtLeast(0.0))
            put("totalAmount", a.totalAmount.coerceAtLeast(0.0))
            put("reason", a.reason.take(400))
            put("txTimestamp", a.timestamp.coerceAtLeast(0L))
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
        }

        fun stockAdjustmentUpdateMap(a: StockAdjustmentEntity): Map<String, Any> = buildMap {
            put("kind", validEnum(a.kind, listOf(StockAdjustmentKind.SALE_RETURN, StockAdjustmentKind.PURCHASE_RETURN, StockAdjustmentKind.DAMAGE), StockAdjustmentKind.DAMAGE))
            put("productId", a.productId.coerceAtLeast(0L))
            put("productName", a.productName.ifBlank { "পণ্য" }.take(150))
            a.partyId?.takeIf { it >= 0L }?.let { put("partyId", it) }
            put("partyName", a.partyName.take(120))
            put("quantity", a.quantity.coerceAtLeast(0.0))
            put("unitPrice", a.unitPrice.coerceAtLeast(0.0))
            put("totalAmount", a.totalAmount.coerceAtLeast(0.0))
            put("reason", a.reason.take(400))
            put("txTimestamp", a.timestamp.coerceAtLeast(0L))
            put("updatedAt", FieldValue.serverTimestamp())
        }

        fun parseStockAdjustment(doc: DocumentSnapshot): StockAdjustmentEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            val rawKind = doc.getString("kind").orEmpty()
            return StockAdjustmentEntity(
                id = id,
                kind = validEnum(rawKind, listOf(StockAdjustmentKind.SALE_RETURN, StockAdjustmentKind.PURCHASE_RETURN, StockAdjustmentKind.DAMAGE), StockAdjustmentKind.DAMAGE),
                productId = (doc.get("productId") as? Number)?.toLong() ?: 0L,
                productName = doc.getString("productName").orEmpty(),
                partyId = (doc.get("partyId") as? Number)?.toLong(),
                partyName = doc.getString("partyName").orEmpty(),
                quantity = (doc.get("quantity") as? Number)?.toDouble() ?: 0.0,
                unitPrice = (doc.get("unitPrice") as? Number)?.toDouble() ?: 0.0,
                totalAmount = (doc.get("totalAmount") as? Number)?.toDouble() ?: 0.0,
                reason = doc.getString("reason").orEmpty(),
                timestamp = (doc.get("txTimestamp") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun warehouseStockCreateMap(w: WarehouseStockEntity): Map<String, Any> = mapOf(
            "warehouseName" to w.warehouseName.trim().ifBlank { "গোডাউন" }.take(120),
            "productId" to w.productId.coerceAtLeast(0L),
            "productName" to w.productName.ifBlank { "পণ্য" }.take(150),
            "quantity" to w.quantity.coerceAtLeast(0.0),
            "localUpdatedAt" to w.updatedAt.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun warehouseStockUpdateMap(w: WarehouseStockEntity): Map<String, Any> = mapOf(
            "warehouseName" to w.warehouseName.trim().ifBlank { "গোডাউন" }.take(120),
            "productId" to w.productId.coerceAtLeast(0L),
            "productName" to w.productName.ifBlank { "পণ্য" }.take(150),
            "quantity" to w.quantity.coerceAtLeast(0.0),
            "localUpdatedAt" to w.updatedAt.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun parseWarehouseStock(doc: DocumentSnapshot): WarehouseStockEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return WarehouseStockEntity(
                id = id,
                warehouseName = doc.getString("warehouseName").orEmpty(),
                productId = (doc.get("productId") as? Number)?.toLong() ?: 0L,
                productName = doc.getString("productName").orEmpty(),
                quantity = (doc.get("quantity") as? Number)?.toDouble() ?: 0.0,
                updatedAt = (doc.get("localUpdatedAt") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun stockTransferCreateMap(t: StockTransferEntity): Map<String, Any> = mapOf(
            "productId" to t.productId.coerceAtLeast(0L),
            "productName" to t.productName.ifBlank { "পণ্য" }.take(150),
            "fromWarehouse" to t.fromWarehouse.take(120),
            "toWarehouse" to t.toWarehouse.take(120),
            "quantity" to t.quantity.coerceAtLeast(0.0),
            "note" to t.note.take(400),
            "txTimestamp" to t.timestamp.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun parseStockTransfer(doc: DocumentSnapshot): StockTransferEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return StockTransferEntity(
                id = id,
                productId = (doc.get("productId") as? Number)?.toLong() ?: 0L,
                productName = doc.getString("productName").orEmpty(),
                fromWarehouse = doc.getString("fromWarehouse").orEmpty(),
                toWarehouse = doc.getString("toWarehouse").orEmpty(),
                quantity = (doc.get("quantity") as? Number)?.toDouble() ?: 0.0,
                note = doc.getString("note").orEmpty(),
                timestamp = (doc.get("txTimestamp") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun paymentBreakdownCreateMap(p: PaymentBreakdownEntity): Map<String, Any> = mapOf(
            "partyName" to p.partyName.ifBlank { "সাধারণ" }.take(120),
            "direction" to validEnum(p.direction, listOf("IN", "OUT"), "IN"),
            "cashAmount" to p.cashAmount.coerceAtLeast(0.0),
            "bkashAmount" to p.bkashAmount.coerceAtLeast(0.0),
            "nagadAmount" to p.nagadAmount.coerceAtLeast(0.0),
            "bankAmount" to p.bankAmount.coerceAtLeast(0.0),
            "totalAmount" to p.totalAmount.coerceAtLeast(0.0),
            "referenceNote" to p.referenceNote.take(400),
            "txTimestamp" to p.timestamp.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun paymentBreakdownUpdateMap(p: PaymentBreakdownEntity): Map<String, Any> = mapOf(
            "partyName" to p.partyName.ifBlank { "সাধারণ" }.take(120),
            "direction" to validEnum(p.direction, listOf("IN", "OUT"), "IN"),
            "cashAmount" to p.cashAmount.coerceAtLeast(0.0),
            "bkashAmount" to p.bkashAmount.coerceAtLeast(0.0),
            "nagadAmount" to p.nagadAmount.coerceAtLeast(0.0),
            "bankAmount" to p.bankAmount.coerceAtLeast(0.0),
            "totalAmount" to p.totalAmount.coerceAtLeast(0.0),
            "referenceNote" to p.referenceNote.take(400),
            "txTimestamp" to p.timestamp.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun parsePaymentBreakdown(doc: DocumentSnapshot): PaymentBreakdownEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return PaymentBreakdownEntity(
                id = id,
                partyName = doc.getString("partyName").orEmpty(),
                direction = validEnum(doc.getString("direction").orEmpty(), listOf("IN", "OUT"), "IN"),
                cashAmount = (doc.get("cashAmount") as? Number)?.toDouble() ?: 0.0,
                bkashAmount = (doc.get("bkashAmount") as? Number)?.toDouble() ?: 0.0,
                nagadAmount = (doc.get("nagadAmount") as? Number)?.toDouble() ?: 0.0,
                bankAmount = (doc.get("bankAmount") as? Number)?.toDouble() ?: 0.0,
                totalAmount = (doc.get("totalAmount") as? Number)?.toDouble() ?: 0.0,
                referenceNote = doc.getString("referenceNote").orEmpty(),
                timestamp = (doc.get("txTimestamp") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun chequeInstallmentCreateMap(c: ChequeInstallmentEntity): Map<String, Any> = mapOf(
            "kind" to validEnum(c.kind, listOf(ChequeKind.CHEQUE, ChequeKind.INSTALLMENT), ChequeKind.CHEQUE),
            "partyName" to c.partyName.ifBlank { "পার্টি" }.take(120),
            "phone" to c.phone.take(40),
            "amount" to c.amount.coerceAtLeast(0.0),
            "paidAmount" to c.paidAmount.coerceAtLeast(0.0),
            "bankOrNote" to c.bankOrNote.take(400),
            "dueDateMillis" to c.dueDateMillis.coerceAtLeast(0L),
            "status" to validEnum(c.status, listOf(ChequeStatus.PENDING, ChequeStatus.CLEARED, ChequeStatus.BOUNCED), ChequeStatus.PENDING),
            "txTimestamp" to c.timestamp.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun chequeInstallmentUpdateMap(c: ChequeInstallmentEntity): Map<String, Any> = mapOf(
            "kind" to validEnum(c.kind, listOf(ChequeKind.CHEQUE, ChequeKind.INSTALLMENT), ChequeKind.CHEQUE),
            "partyName" to c.partyName.ifBlank { "পার্টি" }.take(120),
            "phone" to c.phone.take(40),
            "amount" to c.amount.coerceAtLeast(0.0),
            "paidAmount" to c.paidAmount.coerceAtLeast(0.0),
            "bankOrNote" to c.bankOrNote.take(400),
            "dueDateMillis" to c.dueDateMillis.coerceAtLeast(0L),
            "status" to validEnum(c.status, listOf(ChequeStatus.PENDING, ChequeStatus.CLEARED, ChequeStatus.BOUNCED), ChequeStatus.PENDING),
            "txTimestamp" to c.timestamp.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun parseChequeInstallment(doc: DocumentSnapshot): ChequeInstallmentEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return ChequeInstallmentEntity(
                id = id,
                kind = validEnum(doc.getString("kind").orEmpty(), listOf(ChequeKind.CHEQUE, ChequeKind.INSTALLMENT), ChequeKind.CHEQUE),
                partyName = doc.getString("partyName").orEmpty(),
                phone = doc.getString("phone").orEmpty(),
                amount = (doc.get("amount") as? Number)?.toDouble() ?: 0.0,
                paidAmount = (doc.get("paidAmount") as? Number)?.toDouble() ?: 0.0,
                bankOrNote = doc.getString("bankOrNote").orEmpty(),
                dueDateMillis = (doc.get("dueDateMillis") as? Number)?.toLong() ?: System.currentTimeMillis(),
                status = validEnum(doc.getString("status").orEmpty(), listOf(ChequeStatus.PENDING, ChequeStatus.CLEARED, ChequeStatus.BOUNCED), ChequeStatus.PENDING),
                timestamp = (doc.get("txTimestamp") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun trashItemCreateMap(t: TrashItemEntity): Map<String, Any> = mapOf(
            "entityType" to validEnum(
                t.entityType,
                listOf(
                    TrashEntityType.CUSTOMER,
                    TrashEntityType.PRODUCT,
                    TrashEntityType.ORDER,
                    TrashEntityType.NOTE,
                    TrashEntityType.STAFF
                ),
                TrashEntityType.NOTE
            ),
            "displayTitle" to t.displayTitle.ifBlank { "আইটেম" }.take(200),
            "subtitle" to t.subtitle.take(300),
            "payloadJson" to t.payloadJson.take(25000),
            "deletedAtMillis" to t.deletedAtMillis.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun parseTrashItem(doc: DocumentSnapshot): TrashItemEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return TrashItemEntity(
                id = id,
                entityType = validEnum(
                    doc.getString("entityType").orEmpty(),
                    listOf(
                        TrashEntityType.CUSTOMER,
                        TrashEntityType.PRODUCT,
                        TrashEntityType.ORDER,
                        TrashEntityType.NOTE,
                        TrashEntityType.STAFF
                    ),
                    TrashEntityType.NOTE
                ),
                displayTitle = doc.getString("displayTitle").orEmpty(),
                subtitle = doc.getString("subtitle").orEmpty(),
                payloadJson = doc.getString("payloadJson").orEmpty(),
                deletedAtMillis = (doc.get("deletedAtMillis") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun productBundleCreateMap(b: ProductBundleEntity): Map<String, Any> = mapOf(
            "name" to b.name.ifBlank { "বান্ডেল" }.take(150),
            "sellingPrice" to b.sellingPrice.coerceAtLeast(0.0),
            "itemsJson" to b.itemsJson.take(20000),
            "description" to b.description.take(500),
            "localCreatedAt" to b.createdAt.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun productBundleUpdateMap(b: ProductBundleEntity): Map<String, Any> = mapOf(
            "name" to b.name.ifBlank { "বান্ডেল" }.take(150),
            "sellingPrice" to b.sellingPrice.coerceAtLeast(0.0),
            "itemsJson" to b.itemsJson.take(20000),
            "description" to b.description.take(500),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun parseProductBundle(doc: DocumentSnapshot): ProductBundleEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return ProductBundleEntity(
                id = id,
                name = doc.getString("name").orEmpty(),
                sellingPrice = (doc.get("sellingPrice") as? Number)?.toDouble() ?: 0.0,
                itemsJson = doc.getString("itemsJson").orEmpty(),
                description = doc.getString("description").orEmpty(),
                createdAt = (doc.get("localCreatedAt") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun messageTemplateCreateMap(m: MessageTemplateEntity): Map<String, Any> = mapOf(
            "title" to m.title.ifBlank { "টেমপ্লেট" }.take(150),
            "category" to m.category.ifBlank { "সাধারণ" }.take(80),
            "body" to m.body.take(2000),
            "localUpdatedAt" to m.updatedAt.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun messageTemplateUpdateMap(m: MessageTemplateEntity): Map<String, Any> = mapOf(
            "title" to m.title.ifBlank { "টেমপ্লেট" }.take(150),
            "category" to m.category.ifBlank { "সাধারণ" }.take(80),
            "body" to m.body.take(2000),
            "localUpdatedAt" to m.updatedAt.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun parseMessageTemplate(doc: DocumentSnapshot): MessageTemplateEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return MessageTemplateEntity(
                id = id,
                title = doc.getString("title").orEmpty(),
                category = doc.getString("category") ?: "সাধারণ",
                body = doc.getString("body").orEmpty(),
                updatedAt = (doc.get("localUpdatedAt") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        fun parkedBillCreateMap(b: ParkedBillEntity): Map<String, Any> = buildMap {
            put("label", b.label.ifBlank { "হোল্ড বিল" }.take(120))
            if (b.customerId != null) put("customerId", b.customerId.coerceAtLeast(0L))
            put("customerName", b.customerName.take(120))
            put("customerPhone", b.customerPhone.take(40))
            put("itemsJson", b.itemsJson.take(40000))
            put("discount", b.discount.coerceAtLeast(0.0))
            put("paidAmount", b.paidAmount.coerceAtLeast(0.0))
            put("paidEditedManually", b.paidEditedManually)
            put("note", b.note.take(500))
            put("totalAmount", b.totalAmount.coerceAtLeast(0.0))
            put("localCreatedAt", b.createdAt.coerceAtLeast(0L))
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
        }

        fun parkedBillUpdateMap(b: ParkedBillEntity): Map<String, Any> = buildMap {
            put("label", b.label.ifBlank { "হোল্ড বিল" }.take(120))
            put("customerId", b.customerId?.coerceAtLeast(0L))
            put("customerName", b.customerName.take(120))
            put("customerPhone", b.customerPhone.take(40))
            put("itemsJson", b.itemsJson.take(40000))
            put("discount", b.discount.coerceAtLeast(0.0))
            put("paidAmount", b.paidAmount.coerceAtLeast(0.0))
            put("paidEditedManually", b.paidEditedManually)
            put("note", b.note.take(500))
            put("totalAmount", b.totalAmount.coerceAtLeast(0.0))
            put("updatedAt", FieldValue.serverTimestamp())
        }.filterValues { it != null }.mapValues { it.value!! }

        fun parseParkedBill(doc: DocumentSnapshot): ParkedBillEntity? {
            val id = doc.id.toLongOrNull() ?: return null
            return ParkedBillEntity(
                id = id,
                label = doc.getString("label").orEmpty(),
                customerId = (doc.get("customerId") as? Number)?.toLong(),
                customerName = doc.getString("customerName").orEmpty(),
                customerPhone = doc.getString("customerPhone").orEmpty(),
                itemsJson = doc.getString("itemsJson") ?: "[]",
                discount = (doc.get("discount") as? Number)?.toDouble() ?: 0.0,
                paidAmount = (doc.get("paidAmount") as? Number)?.toDouble() ?: 0.0,
                paidEditedManually = doc.getBoolean("paidEditedManually") ?: false,
                note = doc.getString("note").orEmpty(),
                totalAmount = (doc.get("totalAmount") as? Number)?.toDouble() ?: 0.0,
                createdAt = (doc.get("localCreatedAt") as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }
    }
}
