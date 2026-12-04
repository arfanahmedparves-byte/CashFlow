package com.example.ai

import android.util.Log
import com.example.data.local.*
import com.example.data.repository.DragonRepository
import com.example.util.BengaliFormat
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Calendar

private const val TAG = "AiAgentEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
    "try again"
)

data class AiSelectedContact(
    val name: String,
    val phone: String,
    val address: String = ""
)

data class AiBusinessSnapshot(
    val shopName: String,
    val isEnglish: Boolean,
    val customers: List<CustomerEntity>,
    val products: List<ProductEntity>,
    val orders: List<OrderEntity>,
    val suppliers: List<SupplierEntity>,
    val staff: List<StaffEntity>,
    val sales: List<SaleEntity>,
    val ledgerEntries: List<LedgerEntryEntity>,
    val selectedContact: AiSelectedContact? = null
)

data class AiActionOutcome(
    val actionType: String,
    val replyText: String,
    val actionSummary: String? = null
)

private val itemSchema = Schema.obj(
    properties = mapOf(
        "productId" to Schema.integer(description = "Matched product ID from catalog if available, else 0"),
        "productName" to Schema.string(description = "Product name requested by user"),
        "quantity" to Schema.double(description = "Quantity ordered or sold"),
        "unitPrice" to Schema.double(description = "Unit selling price in Taka if specified, else 0")
    ),
    optionalProperties = listOf("productId", "unitPrice")
)

private val aiCommandSchema = Schema.obj(
    properties = mapOf(
        "action" to Schema.enumeration(
            values = listOf(
                "DUE_PAYMENT",
                "PLACE_ORDER",
                "ADD_CUSTOMER_SALE",
                "MARK_ORDER_DELIVERED",
                "ADD_CUSTOMER",
                "ADD_PRODUCT",
                "RECORD_PURCHASE",
                "STAFF_ATTENDANCE",
                "STAFF_ADVANCE",
                "SUPPLIER_PAYMENT",
                "ANSWER_QUERY"
            ),
            description = "The exact business operation to execute, or ANSWER_QUERY for questions/analytics/clarification."
        ),
        "replyBn" to Schema.string(
            description = "Natural, concise response explaining the result or answering the user's question in the requested language."
        ),
        "customerId" to Schema.integer(description = "Matched customer ID if known, else 0"),
        "customerName" to Schema.string(description = "Customer name mentioned by user"),
        "customerPhone" to Schema.string(description = "Customer phone number if given"),
        "address" to Schema.string(description = "Customer or delivery address if given"),
        "productId" to Schema.integer(description = "Matched product ID if known, else 0"),
        "productName" to Schema.string(description = "Product name for ADD_PRODUCT or RECORD_PURCHASE"),
        "category" to Schema.string(description = "Product category"),
        "brand" to Schema.string(description = "Product brand"),
        "unit" to Schema.string(description = "Product stock unit such as পিস, কেজি, লিটার"),
        "purchasePrice" to Schema.double(description = "Purchase price or unit cost in Taka"),
        "sellingPrice" to Schema.double(description = "Selling price in Taka"),
        "stock" to Schema.double(description = "Stock quantity or purchase quantity"),
        "amount" to Schema.double(description = "Primary Taka amount for payment, due, opening balance, advance, etc."),
        "paidAmount" to Schema.double(description = "Paid amount in Taka for ADD_CUSTOMER_SALE; -1 means full total paid"),
        "discount" to Schema.double(description = "Discount amount in Taka"),
        "paymentMethod" to Schema.string(description = "Payment method e.g. নগদ, বিকাশ, নগদ ওয়ালেট, ব্যাংক"),
        "orderNo" to Schema.string(description = "Order number e.g. ORD-12345 if mentioned"),
        "paidInFull" to Schema.boolean(description = "Whether delivered order was paid in full (true) or kept on due (false)"),
        "staffName" to Schema.string(description = "Staff member name"),
        "attendanceStatus" to Schema.enumeration(
            values = listOf("PRESENT", "ABSENT", "HALF_DAY"),
            description = "Attendance status when action is STAFF_ATTENDANCE"
        ),
        "dateKey" to Schema.string(description = "Date in yyyy-MM-dd format for attendance if specified"),
        "supplierName" to Schema.string(description = "Supplier name"),
        "supplierDirection" to Schema.enumeration(
            values = listOf("PABO", "DEBO"),
            description = "PABO if supplier owes us / we paid them; DEBO if we owe supplier"
        ),
        "note" to Schema.string(description = "Optional note, reason, or description"),
        "items" to Schema.array(
            items = itemSchema,
            description = "Line items for PLACE_ORDER or ADD_CUSTOMER_SALE"
        )
    ),
    optionalProperties = listOf(
        "customerId", "customerName", "customerPhone", "address",
        "productId", "productName", "category", "brand", "unit",
        "purchasePrice", "sellingPrice", "stock", "amount", "paidAmount",
        "discount", "paymentMethod", "orderNo", "paidInFull", "staffName",
        "attendanceStatus", "dateKey", "supplierName", "supplierDirection",
        "note", "items"
    )
)

class AiAgentEngine(private val repository: DragonRepository) {

    private val sharedConfig by lazy {
        generationConfig {
            responseMimeType = "application/json"
            responseSchema = aiCommandSchema
            temperature = 0.1f
            maxOutputTokens = 4096
        }
    }

    private val sharedFallbackConfig by lazy {
        generationConfig {
            responseMimeType = "application/json"
            responseSchema = aiCommandSchema
            temperature = 0.1f
            maxOutputTokens = 4096
        }
    }

    private val sharedSystemInstruction by lazy {
        content {
            text(
                """
                You are the CashFlow POS & Ledger assistant. Input can be Bengali, Banglish, or English.
                Map user intent to the best action and entity IDs from the compact business snapshot.
                Actions & rules:
                - DUE_PAYMENT: customer pays due -> customerId/customerName, amount, paymentMethod, note.
                - PLACE_ORDER: order for customer/contact -> customerName, customerPhone, address, items. If SelectedContact exists and user orders for them (or omits a different customer name), copy SelectedContact's exact name, phone, and address.
                - ADD_CUSTOMER_SALE: direct sale -> customerId/customerName, items, discount, paidAmount (-1=full cash, 0=full due).
                - MARK_ORDER_DELIVERED: deliver pending order -> orderNo or customerName, paidInFull.
                - ADD_CUSTOMER: add new customer -> customerName, customerPhone, address, amount(opening due).
                - ADD_PRODUCT: add new product -> productName, category, brand, unit, purchasePrice, sellingPrice, stock.
                - RECORD_PURCHASE: buy/restock product -> productId/productName, stock(qty), purchasePrice, supplierName, note.
                - STAFF_ATTENDANCE: mark attendance -> staffName, attendanceStatus (PRESENT/ABSENT/HALF_DAY), dateKey(default today), note.
                - STAFF_ADVANCE: staff advance -> staffName, amount, note.
                - SUPPLIER_PAYMENT: supplier entry -> supplierName, supplierDirection (PABO/DEBO), amount, note.
                - ANSWER_QUERY: questions/analytics -> answer accurately using Metrics, TopDue, LowStock, and entity lists.
                - If required info is missing (e.g. customer or amount), use ANSWER_QUERY and ask briefly.
                - Reply concisely in Response Language (bn=Bengali, en=English) in replyBn.
                """.trimIndent()
            )
        }
    }

    private fun buildModel(modelName: String, conf: com.google.firebase.ai.type.GenerationConfig): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = conf,
            systemInstruction = sharedSystemInstruction
        )

    // gemini-3.5-flash-lite defaults to MINIMAL thinking latency for fast interactive commands;
    // falls back to gemini-3.8-flash on transient timeouts/overload/quota.
    private val primaryModel by lazy { buildModel("gemini-3.5-flash-lite", sharedConfig) }
    private val fallbackModel by lazy { buildModel("gemini-3.8-flash", sharedFallbackConfig) }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun streamText(model: GenerativeModel, prompt: String): String {
        val buffer = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
        }
        return buffer.toString()
    }

    private suspend fun runWithFallback(contextPrompt: String): String {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) {
                streamText(primaryModel, contextPrompt)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                Log.e(TAG, "Primary model hit non-transient failure", e)
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back to gemini-3.8-flash", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) {
            streamText(fallbackModel, contextPrompt)
        }
    }

    suspend fun processUserCommand(
        userPrompt: String,
        snapshot: AiBusinessSnapshot
    ): AiActionOutcome {
        val contextPrompt = buildPromptWithSnapshot(userPrompt, snapshot)
        val rawJson = runWithFallback(contextPrompt)
            .takeIf { it.isNotBlank() }
            ?: throw IllegalStateException(
                if (snapshot.isEnglish) "AI returned an empty response." else "এআই থেকে কোনো উত্তর পাওয়া যায়নি।"
            )
        val json = JSONObject(rawJson)
        return executeAction(json, snapshot)
    }

    private fun buildPromptWithSnapshot(userPrompt: String, s: AiBusinessSnapshot): String {
        val todayKey = BengaliFormat.todayDateKey()
        val lang = if (s.isEnglish) "en" else "bn"
        val queryTokens = userPrompt.lowercase()
            .split(Regex("[\\s,।?!.;:]+"))
            .filter { it.length >= 2 }

        fun relevanceScore(vararg fields: String): Int {
            if (queryTokens.isEmpty()) return 0
            val joined = fields.joinToString(" ").lowercase()
            var hits = 0
            for (t in queryTokens) {
                if (joined.contains(t)) hits++
            }
            return hits
        }

        val prioritizedCustomers = if (queryTokens.isEmpty()) {
            s.customers
        } else {
            s.customers.sortedByDescending { relevanceScore(it.name, it.phone) }
        }
        val custSummary = prioritizedCustomers.take(25).joinToString("\n") {
            "${it.id}|${it.name}|${it.phone}|${it.currentBalance}"
        }.ifBlank { "none" }

        val prioritizedProducts = if (queryTokens.isEmpty()) {
            s.products
        } else {
            s.products.sortedByDescending { relevanceScore(it.name, it.brand, it.category) }
        }
        val prodSummary = prioritizedProducts.take(30).joinToString("\n") {
            "${it.id}|${it.name}|${it.brand}|${it.stockUnit}|${it.sellingPrice}|${it.purchasePrice}|${it.stock}"
        }.ifBlank { "none" }

        val pendingOrders = s.orders.filter { it.status == "PENDING" }
        val pendingOrdersSummary = pendingOrders
            .sortedByDescending { relevanceScore(it.orderNo, it.customerName, it.itemsSummary) }
            .take(12)
            .joinToString("\n") {
                "${it.orderNo}|${it.customerName}|${it.totalAmount}|${it.itemsSummary}"
            }.ifBlank { "none" }

        val supSummary = s.suppliers
            .sortedByDescending { relevanceScore(it.name, it.companyName) }
            .take(12)
            .joinToString("\n") {
                "${it.id}|${it.name}|pabo=${it.receivableAmount}|debo=${it.payableAmount}"
            }.ifBlank { "none" }

        val staffSummary = s.staff
            .sortedByDescending { relevanceScore(it.name, it.role) }
            .take(12)
            .joinToString("\n") {
                "${it.id}|${it.name}|${it.role}|${it.monthlySalary}"
            }.ifBlank { "none" }

        val startOfToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val totalCustomerDue = s.customers.filter { it.currentBalance > 0.005 }.sumOf { it.currentBalance }
        val totalSalesAmount = s.sales.sumOf { it.grandTotal }
        val todaySalesAmount = s.sales.filter { it.timestamp >= startOfToday }.sumOf { it.grandTotal }
        val totalCollections = s.ledgerEntries.sumOf { it.depositAmount }
        val todayCollections = s.ledgerEntries.filter { it.timestamp >= startOfToday }.sumOf { it.depositAmount }

        val topDue = s.customers
            .filter { it.currentBalance > 0.005 }
            .sortedByDescending { it.currentBalance }
            .take(5)
            .joinToString("; ") { "${it.name}:${it.currentBalance}" }
            .ifBlank { "none" }

        val lowStock = s.products
            .filter { it.stock <= 8.0 }
            .sortedBy { it.stock }
            .take(8)
            .joinToString("; ") { "${it.name}:${it.stock} ${it.stockUnit}" }
            .ifBlank { "none" }

        val selectedContactBlock = s.selectedContact?.let { c ->
            "SelectedContact: name=\"${c.name}\", phone=\"${c.phone}\", address=\"${c.address}\""
        } ?: "SelectedContact: none"

        return """
            Lang=$lang | Shop=${s.shopName} | Today=$todayKey
            Metrics: cust=${s.customers.size}, totalDue=$totalCustomerDue, totalSales=$totalSalesAmount, todaySales=$todaySalesAmount, totalPaid=$totalCollections, todayPaid=$todayCollections, prod=${s.products.size}, pendingOrd=${pendingOrders.size}
            TopDue: $topDue
            LowStock: $lowStock
            $selectedContactBlock
            Customers(id|name|phone|due):
            $custSummary
            Products(id|name|brand|unit|sell|buy|stock):
            $prodSummary
            PendingOrders(no|cust|total|items):
            $pendingOrdersSummary
            Suppliers(id|name|pabo|debo):
            $supSummary
            Staff(id|name|role|salary):
            $staffSummary
            User: $userPrompt
        """.trimIndent()
    }

    private suspend fun executeAction(json: JSONObject, s: AiBusinessSnapshot): AiActionOutcome {
        val action = json.optString("action", "ANSWER_QUERY")
        val modelReply = json.optString("replyBn", "")
        val isEn = s.isEnglish

        when (action) {
            "DUE_PAYMENT" -> {
                val cust = findCustomer(s.customers, json.optLong("customerId", 0L), json.optString("customerName"), json.optString("customerPhone"))
                    ?: return AiActionOutcome(
                        actionType = "ANSWER_QUERY",
                        replyText = if (isEn) "Could not find a matching customer. Please provide the exact customer name."
                        else "উল্লিখিত নামের কোনো কাস্টমার খুঁজে পাওয়া যায়নি। দয়া করে সঠিক নামটি বলুন।"
                    )
                val amt = json.optDouble("amount", 0.0)
                if (amt <= 0.0) {
                    return AiActionOutcome(
                        actionType = "ANSWER_QUERY",
                        replyText = if (isEn) "Please specify the payment amount for ${cust.name}."
                        else "${cust.name}-এর জমার পরিমাণ কত টাকা তা উল্লেখ করুন।"
                    )
                }
                val method = json.optString("paymentMethod").ifBlank { if (isEn) "Cash" else "নগদ" }
                val note = json.optString("note").ifBlank { if (isEn) "AI Agent payment entry" else "এআই এজেন্টের মাধ্যমে বাকি জমা" }
                val previousDue = cust.currentBalance
                val newBalance = repository.recordDueCollection(cust.id, amt, method, note)
                val summary = if (isEn) {
                    "Payment Recorded • ${cust.name}: ${BengaliFormat.formatTaka(amt)}"
                } else {
                    "বাকি আদায় সম্পন্ন • ${cust.name}: ${BengaliFormat.formatTaka(amt)}"
                }
                val reply = if (isEn) {
                    "Recorded ${BengaliFormat.formatTaka(amt)} ($method) from ${cust.name}.\nPrevious Balance: ${BengaliFormat.formatTaka(previousDue)}\nNew Balance: ${BengaliFormat.formatTaka(newBalance)}"
                } else {
                    "${cust.name}-এর খাতায় ${BengaliFormat.formatTaka(amt)} ($method) জমা করা হয়েছে।\nপূর্বের বাকি: ${BengaliFormat.formatTaka(previousDue)}\nবর্তমান বাকি: ${BengaliFormat.formatTaka(newBalance)}"
                }
                return AiActionOutcome(action, reply, summary)
            }

            "PLACE_ORDER" -> {
                val sc = s.selectedContact
                val rawName = json.optString("customerName").trim()
                val rawPhone = BengaliFormat.toEnglishDigits(json.optString("customerPhone").trim())
                val rawAddress = json.optString("address").trim()

                val custNameInput = rawName.ifBlank { sc?.name.orEmpty() }
                val useSelectedFallback = sc != null && (
                    rawName.isBlank() ||
                        custNameInput.equals(sc.name, ignoreCase = true) ||
                        sc.name.contains(custNameInput, ignoreCase = true)
                    )
                val custPhoneInput = rawPhone.ifBlank {
                    if (useSelectedFallback) BengaliFormat.toEnglishDigits(sc?.phone.orEmpty()) else ""
                }
                val resolvedAddressInput = rawAddress.ifBlank {
                    if (useSelectedFallback) sc?.address.orEmpty() else ""
                }

                val existingCust = findCustomer(s.customers, json.optLong("customerId", 0L), custNameInput, custPhoneInput)
                if (existingCust == null && custNameInput.isBlank()) {
                    return AiActionOutcome(
                        actionType = "ANSWER_QUERY",
                        replyText = if (isEn) "Please mention the customer name or attach a contact for the order."
                        else "অর্ডার প্লেস করার জন্য কাস্টমারের নাম বলুন অথবা প্লাস (+) আইকন থেকে কন্টাক্ট যুক্ত করুন।"
                    )
                }
                val lineItems = parseLineItems(json, s.products)
                if (lineItems.isEmpty()) {
                    return AiActionOutcome(
                        actionType = "ANSWER_QUERY",
                        replyText = if (isEn) "Please specify at least one product and quantity for the order."
                        else "অর্ডারের জন্য অন্তত একটি পণ্য ও পরিমাণ উল্লেখ করুন।"
                    )
                }

                // Do NOT auto-create a customer entry in Customers list here;
                // a new contact is added to Customers only when delivered on due ("বাকিতে সফল").
                val finalName = existingCust?.name ?: custNameInput
                val finalPhone = existingCust?.phone?.ifBlank { custPhoneInput } ?: custPhoneInput
                val finalAddress = resolvedAddressInput.ifBlank { existingCust?.address.orEmpty() }

                val deliveryDate = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis
                repository.createOrder(
                    customer = existingCust,
                    customerName = finalName,
                    customerPhone = finalPhone,
                    deliveryAddress = finalAddress,
                    deliveryDateMillis = deliveryDate,
                    items = lineItems,
                    notes = json.optString("note").ifBlank { if (isEn) "Placed via AI Agent" else "এআই এজেন্টের মাধ্যমে অর্ডার" }
                )
                val total = lineItems.sumOf { it.total }
                val itemsText = lineItems.joinToString(", ") { "${it.productName} × ${BengaliFormat.formatNumber(it.quantity)}" }
                val summary = if (isEn) {
                    "Order Placed • $finalName: ${BengaliFormat.formatTaka(total)}"
                } else {
                    "অর্ডার সম্পন্ন • $finalName: ${BengaliFormat.formatTaka(total)}"
                }
                val addressLine = if (finalAddress.isNotBlank()) {
                    if (isEn) "\nAddress: $finalAddress" else "\nঠিকানা: $finalAddress"
                } else {
                    ""
                }
                val custListHint = if (existingCust == null) {
                    if (isEn) "\n(Not added to Customer List — will only be added if delivered on Due)"
                    else "\n(কাস্টমার লিস্টে যুক্ত হয়নি — শুধুমাত্র 'বাকিতে সফল' করলে কাস্টমারে যুক্ত হবে)"
                } else {
                    ""
                }
                val reply = if (isEn) {
                    "Order placed for $finalName.$addressLine\nItems: $itemsText\nTotal: ${BengaliFormat.formatTaka(total)}$custListHint"
                } else {
                    "$finalName-এর নামে অর্ডার প্লেস করা হয়েছে।$addressLine\nপণ্য: $itemsText\nমোট মূল্য: ${BengaliFormat.formatTaka(total)}$custListHint"
                }
                return AiActionOutcome(action, reply, summary)
            }

            "ADD_CUSTOMER_SALE" -> {
                val custNameInput = json.optString("customerName").trim()
                val custPhoneInput = BengaliFormat.toEnglishDigits(json.optString("customerPhone").trim())
                val cust = findCustomer(s.customers, json.optLong("customerId", 0L), custNameInput, custPhoneInput)
                val lineItems = parseLineItems(json, s.products)
                if (lineItems.isEmpty()) {
                    return AiActionOutcome(
                        actionType = "ANSWER_QUERY",
                        replyText = if (isEn) "Please specify the product and quantity to record a sale."
                        else "বিক্রয় এন্ট্রির জন্য পণ্যের নাম ও পরিমাণ বলুন।"
                    )
                }
                val discount = json.optDouble("discount", 0.0).coerceAtLeast(0.0)
                val subtotal = lineItems.sumOf { it.total }
                val grandTotal = (subtotal - discount).coerceAtLeast(0.0)
                val rawPaid = json.optDouble("paidAmount", -1.0)
                val paidAmount = if (rawPaid < 0.0) grandTotal else rawPaid.coerceAtLeast(0.0)
                val due = (grandTotal - paidAmount).coerceAtLeast(0.0)

                repository.completeSale(
                    customer = cust,
                    items = lineItems,
                    discount = discount,
                    paidAmount = paidAmount
                )
                val buyerLabel = cust?.name ?: custNameInput.ifBlank { if (isEn) "Cash Customer" else "সাধারণ কাস্টমার" }
                val summary = if (isEn) {
                    "Sale Recorded • $buyerLabel: ${BengaliFormat.formatTaka(grandTotal)}"
                } else {
                    "বিক্রয় সম্পন্ন • $buyerLabel: ${BengaliFormat.formatTaka(grandTotal)}"
                }
                val reply = if (isEn) {
                    "Sale completed for $buyerLabel.\nTotal: ${BengaliFormat.formatTaka(grandTotal)}, Paid: ${BengaliFormat.formatTaka(paidAmount)}, Due: ${BengaliFormat.formatTaka(due)}"
                } else {
                    "$buyerLabel-এর কাছে বিক্রয় সম্পন্ন হয়েছে।\nমোট: ${BengaliFormat.formatTaka(grandTotal)}, জমা: ${BengaliFormat.formatTaka(paidAmount)}, বাকি: ${BengaliFormat.formatTaka(due)}"
                }
                return AiActionOutcome(action, reply, summary)
            }

            "MARK_ORDER_DELIVERED" -> {
                val orderNo = json.optString("orderNo").trim()
                val custName = json.optString("customerName").trim()
                val pending = s.orders.filter { it.status == "PENDING" }
                val matched = pending.firstOrNull {
                    (orderNo.isNotBlank() && it.orderNo.equals(orderNo, ignoreCase = true)) ||
                        (custName.isNotBlank() && it.customerName.contains(custName, ignoreCase = true))
                } ?: return AiActionOutcome(
                    actionType = "ANSWER_QUERY",
                    replyText = if (isEn) "No matching pending order was found."
                    else "মিলে যাওয়া কোনো পেন্ডিং অর্ডার খুঁজে পাওয়া যায়নি।"
                )
                val paidInFull = if (json.has("paidInFull")) json.optBoolean("paidInFull", true) else true
                repository.markOrderDelivered(matched, paidInFull)
                val summary = if (isEn) {
                    "Delivered • ${matched.orderNo} (${matched.customerName})"
                } else {
                    "ডেলিভারি সম্পন্ন • ${matched.orderNo} (${matched.customerName})"
                }
                val reply = if (isEn) {
                    "Order ${matched.orderNo} for ${matched.customerName} (${BengaliFormat.formatTaka(matched.totalAmount)}) marked delivered and stock updated."
                } else {
                    "${matched.customerName}-এর অর্ডার ${matched.orderNo} (${BengaliFormat.formatTaka(matched.totalAmount)}) ডেলিভারি সম্পন্ন হয়েছে ও স্টক আপডেট হয়েছে।"
                }
                return AiActionOutcome(action, reply, summary)
            }

            "ADD_CUSTOMER" -> {
                val name = json.optString("customerName").trim()
                if (name.isBlank()) {
                    return AiActionOutcome(
                        actionType = "ANSWER_QUERY",
                        replyText = if (isEn) "Please provide the new customer's name."
                        else "নতুন কাস্টমারের নাম উল্লেখ করুন।"
                    )
                }
                val phone = BengaliFormat.toEnglishDigits(json.optString("customerPhone").trim())
                val addr = json.optString("address").trim()
                val opening = json.optDouble("amount", 0.0).coerceAtLeast(0.0)
                repository.addCustomer(name, phone, addr, opening)
                val summary = if (isEn) "Customer Added • $name" else "নতুন কাস্টমার • $name"
                val reply = if (isEn) {
                    "Customer \"$name\" added${if (opening > 0) " with opening due ${BengaliFormat.formatTaka(opening)}" else ""}."
                } else {
                    "নতুন কাস্টমার \"$name\" যুক্ত করা হয়েছে${if (opening > 0) " (পূর্বের বকেয়া ${BengaliFormat.formatTaka(opening)})" else ""}।"
                }
                return AiActionOutcome(action, reply, summary)
            }

            "ADD_PRODUCT" -> {
                val name = json.optString("productName").trim()
                if (name.isBlank()) {
                    return AiActionOutcome(
                        actionType = "ANSWER_QUERY",
                        replyText = if (isEn) "Please specify the product name."
                        else "নতুন পণ্যের নাম বলুন।"
                    )
                }
                val cat = json.optString("category").trim()
                val brand = json.optString("brand").trim()
                val unit = json.optString("unit").trim().ifBlank { "পিস" }
                val buy = json.optDouble("purchasePrice", 0.0).coerceAtLeast(0.0)
                val sell = json.optDouble("sellingPrice", 0.0).coerceAtLeast(0.0)
                val stock = json.optDouble("stock", 0.0).coerceAtLeast(0.0)
                repository.saveProduct(
                    ProductEntity(
                        name = name,
                        category = cat,
                        brand = brand,
                        stockUnit = unit,
                        purchasePrice = buy,
                        sellingPrice = sell,
                        stock = stock
                    )
                )
                val summary = if (isEn) "Product Added • $name" else "নতুন পণ্য যুক্ত • $name"
                val reply = if (isEn) {
                    "Product \"$name\" added (Price: ${BengaliFormat.formatTaka(sell)}, Stock: ${BengaliFormat.formatNumber(stock)} $unit)."
                } else {
                    "নতুন পণ্য \"$name\" যুক্ত হয়েছে (বিক্রয় মূল্য: ${BengaliFormat.formatTaka(sell)}, স্টক: ${BengaliFormat.formatNumber(stock)} $unit)।"
                }
                return AiActionOutcome(action, reply, summary)
            }

            "RECORD_PURCHASE" -> {
                val prod = findProduct(s.products, json.optLong("productId", 0L), json.optString("productName"))
                    ?: return AiActionOutcome(
                        actionType = "ANSWER_QUERY",
                        replyText = if (isEn) "Could not find that product in your inventory."
                        else "পণ্য তালিকায় এই পণ্যটি খুঁজে পাওয়া যায়নি।"
                    )
                val qty = json.optDouble("stock", json.optDouble("amount", 0.0)).coerceAtLeast(0.0)
                if (qty <= 0.0) {
                    return AiActionOutcome(
                        actionType = "ANSWER_QUERY",
                        replyText = if (isEn) "Please specify the purchase quantity for ${prod.name}."
                        else "${prod.name} কতটি ক্রয় করা হয়েছে তা বলুন।"
                    )
                }
                val unitCost = json.optDouble("purchasePrice", prod.purchasePrice).let { if (it <= 0.0) prod.purchasePrice else it }
                val supName = json.optString("supplierName").trim()
                val note = json.optString("note").trim()
                repository.recordPurchase(prod.id, qty, unitCost, supName, note)
                val summary = if (isEn) "Purchase • ${prod.name} (+${BengaliFormat.formatNumber(qty)})"
                else "ক্রয় সম্পন্ন • ${prod.name} (+${BengaliFormat.formatNumber(qty)})"
                val reply = if (isEn) {
                    "Purchase recorded: ${BengaliFormat.formatNumber(qty)} ${prod.stockUnit} of ${prod.name} @ ${BengaliFormat.formatTaka(unitCost)}."
                } else {
                    "${prod.name} (${BengaliFormat.formatNumber(qty)} ${prod.stockUnit}) ক্রয় ও স্টক যোগ সম্পন্ন হয়েছে।"
                }
                return AiActionOutcome(action, reply, summary)
            }

            "STAFF_ATTENDANCE" -> {
                val staffName = json.optString("staffName").trim()
                val st = s.staff.firstOrNull { it.name.contains(staffName, ignoreCase = true) }
                    ?: return AiActionOutcome(
                        actionType = "ANSWER_QUERY",
                        replyText = if (isEn) "Could not find staff member \"$staffName\"."
                        else "\"$staffName\" নামের কোনো স্টাফ পাওয়া যায়নি।"
                    )
                val status = json.optString("attendanceStatus", "PRESENT").uppercase()
                    .takeIf { it in setOf("PRESENT", "ABSENT", "HALF_DAY") } ?: "PRESENT"
                val dKey = json.optString("dateKey").ifBlank { BengaliFormat.todayDateKey() }
                val reason = json.optString("note").trim()
                repository.setAttendance(st.id, dKey, status, reason)
                val statusLabel = when (status) {
                    "ABSENT" -> if (isEn) "Absent" else "অনুপস্থিত"
                    "HALF_DAY" -> if (isEn) "Half Day" else "অর্ধ দিবস"
                    else -> if (isEn) "Present" else "উপস্থিত"
                }
                val summary = "${st.name}: $statusLabel (${BengaliFormat.toBengaliDigits(dKey)})"
                val reply = if (isEn) {
                    "Marked ${st.name} as $statusLabel for $dKey."
                } else {
                    "${st.name}-কে ${BengaliFormat.toBengaliDigits(dKey)} তারিখে \"$statusLabel\" হিসেবে মার্ক করা হয়েছে।"
                }
                return AiActionOutcome(action, reply, summary)
            }

            "STAFF_ADVANCE" -> {
                val staffName = json.optString("staffName").trim()
                val st = s.staff.firstOrNull { it.name.contains(staffName, ignoreCase = true) }
                    ?: return AiActionOutcome(
                        actionType = "ANSWER_QUERY",
                        replyText = if (isEn) "Could not find staff member \"$staffName\"."
                        else "\"$staffName\" নামের কোনো স্টাফ পাওয়া যায়নি।"
                    )
                val amt = json.optDouble("amount", 0.0)
                if (amt <= 0.0) {
                    return AiActionOutcome(
                        actionType = "ANSWER_QUERY",
                        replyText = if (isEn) "Please specify the advance amount for ${st.name}."
                        else "${st.name}-এর অ্যাডভান্সের পরিমাণ উল্লেখ করুন।"
                    )
                }
                val note = json.optString("note").ifBlank { if (isEn) "Salary Advance" else "বেতন অ্যাডভান্স" }
                repository.addStaffAdvance(st.id, amt, note)
                val summary = if (isEn) "Advance • ${st.name}: ${BengaliFormat.formatTaka(amt)}"
                else "অ্যাডভান্স • ${st.name}: ${BengaliFormat.formatTaka(amt)}"
                val reply = if (isEn) {
                    "Recorded salary advance of ${BengaliFormat.formatTaka(amt)} for ${st.name}."
                } else {
                    "${st.name}-এর নামে ${BengaliFormat.formatTaka(amt)} বেতন অ্যাডভান্স সংরক্ষিত হয়েছে।"
                }
                return AiActionOutcome(action, reply, summary)
            }

            "SUPPLIER_PAYMENT" -> {
                val supName = json.optString("supplierName").trim()
                val sup = s.suppliers.firstOrNull {
                    it.name.contains(supName, ignoreCase = true) ||
                        it.companyName.contains(supName, ignoreCase = true)
                } ?: return AiActionOutcome(
                    actionType = "ANSWER_QUERY",
                    replyText = if (isEn) "Could not find supplier \"$supName\"."
                    else "\"$supName\" নামের কোনো সাপ্লায়ার খুঁজে পাওয়া যায়নি।"
                )
                val amt = json.optDouble("amount", 0.0)
                if (amt <= 0.0) {
                    return AiActionOutcome(
                        actionType = "ANSWER_QUERY",
                        replyText = if (isEn) "Please specify the amount for ${sup.name}."
                        else "${sup.name}-এর লেনদেনের পরিমাণ কত টাকা তা বলুন।"
                    )
                }
                val dir = json.optString("supplierDirection", "DEBO").uppercase()
                    .takeIf { it == "PABO" || it == "DEBO" } ?: "DEBO"
                val note = json.optString("note").trim()
                repository.addSupplierTransaction(sup.id, dir, amt, note)
                val dirLabel = if (dir == "PABO") (if (isEn) "Receivable" else "পাবো") else (if (isEn) "Payable" else "দেবো")
                val summary = "${sup.name} ($dirLabel): ${BengaliFormat.formatTaka(amt)}"
                val reply = if (isEn) {
                    "Recorded $dirLabel transaction of ${BengaliFormat.formatTaka(amt)} for ${sup.name}."
                } else {
                    "সাপ্লায়ার ${sup.name}-এর খাতায় ${BengaliFormat.formatTaka(amt)} ($dirLabel) এন্ট্রি করা হয়েছে।"
                }
                return AiActionOutcome(action, reply, summary)
            }

            else -> {
                val reply = modelReply.ifBlank {
                    if (isEn) "Done." else "তথ্য পাওয়া গেছে।"
                }
                return AiActionOutcome("ANSWER_QUERY", reply, null)
            }
        }
    }

    private fun findCustomer(
        customers: List<CustomerEntity>,
        id: Long,
        name: String,
        phone: String
    ): CustomerEntity? {
        if (id > 0L) {
            customers.firstOrNull { it.id == id }?.let { return it }
        }
        val cleanPhone = BengaliFormat.toEnglishDigits(phone.trim())
        if (cleanPhone.isNotBlank()) {
            customers.firstOrNull {
                BengaliFormat.toEnglishDigits(it.phone).contains(cleanPhone)
            }?.let { return it }
        }
        val cleanName = name.trim()
        if (cleanName.isBlank()) return null
        return customers.firstOrNull { it.name.equals(cleanName, ignoreCase = true) }
            ?: customers.firstOrNull { it.name.contains(cleanName, ignoreCase = true) }
            ?: customers.firstOrNull { cleanName.contains(it.name, ignoreCase = true) }
    }

    private fun findProduct(
        products: List<ProductEntity>,
        id: Long,
        name: String
    ): ProductEntity? {
        if (id > 0L) {
            products.firstOrNull { it.id == id }?.let { return it }
        }
        val cleanName = name.trim()
        if (cleanName.isBlank()) return null
        return products.firstOrNull { it.name.equals(cleanName, ignoreCase = true) }
            ?: products.firstOrNull { it.name.contains(cleanName, ignoreCase = true) }
            ?: products.firstOrNull { cleanName.contains(it.name, ignoreCase = true) }
    }

    private fun parseLineItems(json: JSONObject, products: List<ProductEntity>): List<LineItemDto> {
        val arr = json.optJSONArray("items") ?: return emptyList()
        val list = mutableListOf<LineItemDto>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val qty = obj.optDouble("quantity", 1.0).let { if (it <= 0.0) 1.0 else it }
            val matched = findProduct(products, obj.optLong("productId", 0L), obj.optString("productName"))
            val itemName = matched?.name ?: obj.optString("productName").trim()
            if (itemName.isBlank()) continue
            val rawPrice = obj.optDouble("unitPrice", 0.0)
            val unitPrice = when {
                rawPrice > 0.0 -> rawPrice
                matched != null -> matched.sellingPrice
                else -> 0.0
            }
            val unit = matched?.stockUnit ?: "পিস"
            list.add(
                LineItemDto(
                    productId = matched?.id ?: 0L,
                    productName = itemName,
                    unit = unit,
                    rate = unitPrice,
                    quantity = qty,
                    total = qty * unitPrice
                )
            )
        }
        return list
    }
}
