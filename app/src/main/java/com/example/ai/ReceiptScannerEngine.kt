package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

data class ScannedReceiptItem(
    val name: String,
    val quantity: Double,
    val unitPrice: Double,
    val lineTotal: Double
)

data class ScannedReceiptResult(
    val partyName: String,
    val dateText: String,
    val items: List<ScannedReceiptItem>,
    val grandTotal: Double,
    val paidAmount: Double,
    val dueAmount: Double,
    val notes: String
)

private const val SCAN_TAG = "ReceiptScannerEngine"
private const val SCAN_PRIMARY_TIMEOUT_MS = 25_000L
private const val SCAN_FALLBACK_TIMEOUT_MS = 35_000L
private val SCAN_TRANSIENT_REGEX = Regex("\\b(?:429|503|504)\\b")
private val SCAN_NON_TRANSIENT_REGEX = Regex("\\b(?:400|401|403)\\b")
private val SCAN_TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

private val scannedItemSchema = Schema.obj(
    properties = mapOf(
        "name" to Schema.string(description = "Product or item name as written on the memo"),
        "quantity" to Schema.double(description = "Quantity of the item"),
        "unitPrice" to Schema.double(description = "Price per unit in Taka"),
        "lineTotal" to Schema.double(description = "Total price for this line item in Taka")
    )
)

private val receiptSchema = Schema.obj(
    properties = mapOf(
        "partyName" to Schema.string(description = "Shop, supplier, or customer name on the memo"),
        "dateText" to Schema.string(description = "Date string visible on the memo if any"),
        "items" to Schema.array(items = scannedItemSchema, description = "Line items extracted from the memo"),
        "grandTotal" to Schema.double(description = "Grand total amount in Taka"),
        "paidAmount" to Schema.double(description = "Paid/cash amount in Taka if visible, else 0"),
        "dueAmount" to Schema.double(description = "Due/remaining balance in Taka if visible, else 0"),
        "notes" to Schema.string(description = "Short summary note in Bengali")
    ),
    optionalProperties = listOf("dateText", "paidAmount", "dueAmount", "notes")
)

class ReceiptScannerEngine {

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = receiptSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || SCAN_NON_TRANSIENT_REGEX.containsMatchIn(msg)) return false
            return SCAN_TRANSIENT_REGEX.containsMatchIn(msg) ||
                SCAN_TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(SCAN_PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(SCAN_TAG, "Primary receipt scanner model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(SCAN_TAG, "Primary receipt scanner model hit transient error; falling back", e)
        }
        return withTimeout(SCAN_FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun scanReceipt(bitmap: Bitmap): ScannedReceiptResult {
        val prompt = content {
            image(bitmap)
            text(
                """
                Read this handwritten or printed business memo / cash receipt / supplier invoice (Bengali or English).
                Extract the party name, date, every line item (name, quantity, unitPrice, lineTotal), grandTotal, paidAmount, and dueAmount.
                Convert Bengali numerals (০১২৩৪৫৬৭৮৯) to standard numbers accurately.
                If unitPrice is missing, compute lineTotal / quantity. If lineTotal is missing, compute quantity * unitPrice.
                """.trimIndent()
            )
        }
        val jsonText = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        if (jsonText.isBlank()) {
            throw IllegalStateException("রসিদ থেকে কোনো তথ্য পড়া যায়নি। স্পষ্ট ছবি তুলে আবার চেষ্টা করুন।")
        }
        val obj = JSONObject(jsonText)
        val arr = obj.optJSONArray("items")
        val items = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val qty = o.optDouble("quantity", 1.0).let { if (it > 0) it else 1.0 }
                    val unit = o.optDouble("unitPrice", 0.0).coerceAtLeast(0.0)
                    val line = o.optDouble("lineTotal", qty * unit).coerceAtLeast(0.0)
                    val name = o.optString("name", "").trim()
                    if (name.isNotEmpty()) {
                        add(
                            ScannedReceiptItem(
                                name = name,
                                quantity = qty,
                                unitPrice = if (unit > 0) unit else if (qty > 0) line / qty else 0.0,
                                lineTotal = if (line > 0) line else qty * unit
                            )
                        )
                    }
                }
            }
        }
        val computedTotal = items.sumOf { it.lineTotal }
        val grandTotal = obj.optDouble("grandTotal", computedTotal).let { if (it > 0) it else computedTotal }
        val paid = obj.optDouble("paidAmount", 0.0).coerceAtLeast(0.0)
        val due = obj.optDouble("dueAmount", (grandTotal - paid).coerceAtLeast(0.0)).coerceAtLeast(0.0)
        return ScannedReceiptResult(
            partyName = obj.optString("partyName", "").trim(),
            dateText = obj.optString("dateText", "").trim(),
            items = items,
            grandTotal = grandTotal,
            paidAmount = paid,
            dueAmount = due,
            notes = obj.optString("notes", "").trim()
        )
    }
}
