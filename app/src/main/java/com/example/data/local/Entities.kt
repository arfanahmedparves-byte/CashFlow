package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import org.json.JSONArray
import org.json.JSONObject

data class LineItemDto(
    val productId: Long,
    val productName: String,
    val unit: String,
    val rate: Double,
    val quantity: Double,
    val total: Double
) {
    companion object {
        fun toJson(items: List<LineItemDto>): String {
            val arr = JSONArray()
            for (item in items) {
                arr.put(
                    JSONObject().apply {
                        put("productId", item.productId)
                        put("productName", item.productName)
                        put("unit", item.unit)
                        put("rate", item.rate)
                        put("quantity", item.quantity)
                        put("total", item.total)
                    }
                )
            }
            return arr.toString()
        }

        fun fromJson(json: String): List<LineItemDto> {
            if (json.isBlank()) return emptyList()
            return try {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        add(
                            LineItemDto(
                                productId = obj.optLong("productId", 0L),
                                productName = obj.optString("productName", ""),
                                unit = obj.optString("unit", "পিস"),
                                rate = obj.optDouble("rate", 0.0),
                                quantity = obj.optDouble("quantity", 1.0),
                                total = obj.optDouble("total", 0.0)
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

enum class LedgerType(val labelBn: String) {
    SALE("বিক্রয়"),
    PAYMENT("পেমেন্ট"),
    RECEIVE("গ্রহণ"),
    GIVE("প্রদান"),
    ADVANCE_PAY("অগ্রিম পরিশোধ"),
    OPENING_DUE("জের")
}

@Entity(tableName = "customers")
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String,
    val address: String = "",
    val openingBalance: Double = 0.0,
    val currentBalance: Double = 0.0,
    val promisedPayDateMillis: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val creditLimit: Double = 0.0,
    val marketArea: String = "",
    val locationUrl: String = ""
)

@Entity(tableName = "ledger_entries")
data class LedgerEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    val type: String, // LedgerType.name
    val saleAmount: Double = 0.0,
    val depositAmount: Double = 0.0,
    val balanceAfter: Double = 0.0,
    val description: String = "",
    val paymentMethod: String = "নগদ",
    val photoPath: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "suppliers")
data class SupplierEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val entityType: String = "PERSON", // PERSON or COMPANY
    val companyName: String = "",
    val phone: String = "",
    val address: String = "",
    val category: String = "",
    val notes: String = "",
    val receivableAmount: Double = 0.0, // পাবো
    val payableAmount: Double = 0.0,    // দেবো
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "supplier_transactions")
data class SupplierTransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val supplierId: Long,
    val direction: String, // PABO or DEBO
    val amount: Double,
    val description: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "products")
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String,
    val brand: String,
    val stockUnit: String,
    val purchasePrice: Double,
    val sellingPrice: Double,
    val stock: Double,
    val details: String = "",
    val photoPath: String = "",
    val photoData: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val wholesalePrice: Double = 0.0,
    val barcode: String = ""
)

@Entity(tableName = "catalog_tags")
data class CatalogTagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String, // BRAND, CATEGORY, UNIT
    val name: String
)

@Entity(tableName = "sales")
data class SaleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceNo: String,
    val customerId: Long?,
    val customerName: String,
    val customerPhone: String = "",
    val isWalkIn: Boolean = false,
    val subtotal: Double,
    val discount: Double = 0.0,
    val grandTotal: Double,
    val paidAmount: Double,
    val dueAmount: Double,
    val itemsSummary: String,
    val itemsJson: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "orders")
data class OrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orderNo: String,
    val customerId: Long?,
    val customerName: String,
    val customerPhone: String = "",
    val deliveryAddress: String = "",
    val deliveryDateMillis: Long,
    val status: String = "PENDING", // PENDING or DELIVERED
    val totalAmount: Double,
    val itemsSummary: String,
    val itemsJson: String,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val deliveredAt: Long? = null
)

@Entity(tableName = "purchases")
data class PurchaseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val productName: String,
    val supplierName: String = "",
    val quantity: Double,
    val unitCost: Double,
    val totalCost: Double,
    val note: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "staff")
data class StaffEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val role: String = "বিক্রয়কর্মী",
    val phone: String = "",
    val monthlySalary: Double = 12000.0,
    val joinedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "staff_attendance")
data class StaffAttendanceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val staffId: Long,
    val dateKey: String, // yyyy-MM-dd
    val status: String,  // PRESENT or ABSENT
    val reason: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "staff_advances")
data class StaffAdvanceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val staffId: Long,
    val amount: Double,
    val note: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val sheetYearMonth: String = ""
) {
    fun effectiveYearMonth(): String {
        if (sheetYearMonth.length == 7 && sheetYearMonth[4] == '-' &&
            sheetYearMonth.substring(0, 4).all { it.isDigit() } &&
            sheetYearMonth.substring(5, 7).all { it.isDigit() }
        ) {
            return sheetYearMonth
        }
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = timestamp }
        return "${cal.get(java.util.Calendar.YEAR)}-${(cal.get(java.util.Calendar.MONTH) + 1).toString().padStart(2, '0')}"
    }

    fun effectiveYearMonthPair(): Pair<Int, Int> {
        val ym = effectiveYearMonth()
        val year = ym.substring(0, 4).toIntOrNull() ?: 2026
        val monthOneBased = ym.substring(5, 7).toIntOrNull() ?: 1
        return year to (monthOneBased - 1).coerceIn(0, 11)
    }
}

@Entity(tableName = "staff_salary_payments")
data class StaffSalaryPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val staffId: Long,
    val yearMonth: String, // yyyy-MM
    val paidAmount: Double = 0.0,
    val paidAtTimestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "business_notes")
data class BusinessNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val tag: String = "সাধারণ",
    val isPinned: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "app_notifications")
data class AppNotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val message: String,
    val type: String = "INFO", // DUE, STOCK, ORDER, INFO
    val isRead: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

object SyncOpType {
    const val UPSERT = "UPSERT"
    const val DELETE = "DELETE"
}

@Entity(
    tableName = "pending_sync_ops",
    primaryKeys = ["collection", "docId"]
)
data class PendingSyncOpEntity(
    val collection: String,
    val docId: Long,
    val operation: String, // SyncOpType.UPSERT or SyncOpType.DELETE
    val updatedAt: Long = System.currentTimeMillis()
)
