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
    val themePhotoTarget: String = ThemeDefaults.PHOTO_TARGET
)

data class ProfileSyncOutcome(
    val profileCreatedInCloud: Boolean,
    val profile: CloudUserProfile
)

object CloudCollections {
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
        NOTIFICATIONS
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

    fun observeSubcollection(uid: String, collection: String): Flow<List<DocumentSnapshot>> = flow {
        val activeUid = requireActiveUid(uid)
        val colRef = db.collection(CloudCollections.USERS).document(activeUid).collection(collection)
        val path = colRef.path
        emitAll(
            colRef.snapshots()
                .map { snapshot ->
                    markKnownAll(collection, snapshot.documents)
                    snapshot.documents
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
                            themePhotoTarget = localSettings.themePhotoTarget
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
                val snap = docRef.get().await()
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
            "openingBalance" to c.openingBalance,
            "currentBalance" to c.currentBalance,
            "promisedPayDateMillis" to (c.promisedPayDateMillis?.takeIf { it >= 0L } ?: FieldValue.delete()),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun ledgerEntryCreateMap(e: LedgerEntryEntity): Map<String, Any> = mapOf(
            "customerId" to e.customerId.coerceAtLeast(0L),
            "type" to validEnum(e.type, LedgerType.entries.map { it.name }, LedgerType.SALE.name),
            "saleAmount" to e.saleAmount.coerceAtLeast(0.0),
            "depositAmount" to e.depositAmount.coerceAtLeast(0.0),
            "balanceAfter" to e.balanceAfter,
            "description" to e.description.take(500),
            "paymentMethod" to e.paymentMethod.take(60),
            "txTimestamp" to e.timestamp.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun ledgerEntryUpdateMap(e: LedgerEntryEntity): Map<String, Any> = mapOf(
            "type" to validEnum(e.type, LedgerType.entries.map { it.name }, LedgerType.SALE.name),
            "saleAmount" to e.saleAmount.coerceAtLeast(0.0),
            "depositAmount" to e.depositAmount.coerceAtLeast(0.0),
            "balanceAfter" to e.balanceAfter,
            "description" to e.description.take(500),
            "paymentMethod" to e.paymentMethod.take(60),
            "txTimestamp" to e.timestamp.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )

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

        fun productCreateMap(p: ProductEntity): Map<String, Any> = mapOf(
            "name" to p.name.trim().ifBlank { "পণ্য" }.take(150),
            "category" to p.category.trim().take(80),
            "brand" to p.brand.trim().take(80),
            "stockUnit" to p.stockUnit.trim().ifBlank { "পিস" }.take(40),
            "purchasePrice" to p.purchasePrice.coerceAtLeast(0.0),
            "sellingPrice" to p.sellingPrice.coerceAtLeast(0.0),
            "stock" to p.stock.coerceAtLeast(0.0),
            "details" to p.details.trim().take(1000),
            "photoData" to p.photoData.take(150000),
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
            "stock" to p.stock.coerceAtLeast(0.0),
            "details" to p.details.trim().take(1000),
            "photoData" to p.photoData.take(150000),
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

        fun notificationReadUpdateMap(): Map<String, Any> = mapOf(
            "read" to true,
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
            )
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
                createdAt = (doc.get("localCreatedAt") as? Number)?.toLong() ?: System.currentTimeMillis()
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
                updatedAt = (doc.get("localUpdatedAt") as? Number)?.toLong() ?: System.currentTimeMillis()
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
    }
}
