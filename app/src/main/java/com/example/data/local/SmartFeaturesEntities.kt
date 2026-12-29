package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import org.json.JSONArray
import org.json.JSONObject

object StockAdjustmentKind {
    const val SALE_RETURN = "SALE_RETURN"
    const val PURCHASE_RETURN = "PURCHASE_RETURN"
    const val DAMAGE = "DAMAGE"
}

@Entity(tableName = "stock_adjustments")
data class StockAdjustmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String, // StockAdjustmentKind
    val productId: Long,
    val productName: String,
    val partyId: Long? = null,
    val partyName: String = "",
    val quantity: Double,
    val unitPrice: Double,
    val totalAmount: Double,
    val reason: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "warehouse_stock")
data class WarehouseStockEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val warehouseName: String,
    val productId: Long,
    val productName: String,
    val quantity: Double,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "stock_transfers")
data class StockTransferEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val productName: String,
    val fromWarehouse: String,
    val toWarehouse: String,
    val quantity: Double,
    val note: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "payment_breakdowns")
data class PaymentBreakdownEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val partyName: String,
    val direction: String = "IN", // IN (আদায়) or OUT (পরিশোধ)
    val cashAmount: Double = 0.0,
    val bkashAmount: Double = 0.0,
    val nagadAmount: Double = 0.0,
    val bankAmount: Double = 0.0,
    val totalAmount: Double = 0.0,
    val referenceNote: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

object ChequeKind {
    const val CHEQUE = "CHEQUE"
    const val INSTALLMENT = "INSTALLMENT"
}

object ChequeStatus {
    const val PENDING = "PENDING"
    const val CLEARED = "CLEARED"
    const val BOUNCED = "BOUNCED"
}

@Entity(tableName = "cheque_installments")
data class ChequeInstallmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String = ChequeKind.CHEQUE,
    val partyName: String,
    val phone: String = "",
    val amount: Double,
    val paidAmount: Double = 0.0,
    val bankOrNote: String = "",
    val dueDateMillis: Long,
    val status: String = ChequeStatus.PENDING,
    val timestamp: Long = System.currentTimeMillis()
)

object TrashEntityType {
    const val CUSTOMER = "CUSTOMER"
    const val PRODUCT = "PRODUCT"
    const val ORDER = "ORDER"
    const val NOTE = "NOTE"
    const val STAFF = "STAFF"
}

@Entity(tableName = "trash_items")
data class TrashItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entityType: String, // TrashEntityType
    val displayTitle: String,
    val subtitle: String = "",
    val payloadJson: String,
    val deletedAtMillis: Long = System.currentTimeMillis()
)

data class BundleComponentDto(
    val productId: Long,
    val productName: String,
    val quantity: Double,
    val unit: String = "পিস"
) {
    companion object {
        fun toJson(list: List<BundleComponentDto>): String {
            val arr = JSONArray()
            for (item in list) {
                arr.put(
                    JSONObject().apply {
                        put("productId", item.productId)
                        put("productName", item.productName)
                        put("quantity", item.quantity)
                        put("unit", item.unit)
                    }
                )
            }
            return arr.toString()
        }

        fun fromJson(json: String): List<BundleComponentDto> {
            if (json.isBlank()) return emptyList()
            return try {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        add(
                            BundleComponentDto(
                                productId = obj.optLong("productId", 0L),
                                productName = obj.optString("productName", ""),
                                quantity = obj.optDouble("quantity", 1.0),
                                unit = obj.optString("unit", "পিস")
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

@Entity(tableName = "product_bundles")
data class ProductBundleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sellingPrice: Double,
    val itemsJson: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "message_templates")
data class MessageTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val category: String = "সাধারণ",
    val body: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "cash_closings")
data class CashClosingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateKey: String,
    val openingCash: Double = 0.0,
    val cashSales: Double = 0.0,
    val collections: Double = 0.0,
    val expensesAndPurchases: Double = 0.0,
    val expectedCash: Double = 0.0,
    val countedCash: Double = 0.0,
    val difference: Double = 0.0,
    val note: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

data class MarketWeekday(
    val code: String,
    val shortBn: String,
    val fullBn: String,
    val calendarDay: Int
)

object MarketWeekdays {
    val ALL: List<MarketWeekday> = listOf(
        MarketWeekday("SAT", "শনি", "শনিবার", java.util.Calendar.SATURDAY),
        MarketWeekday("SUN", "রবি", "রবিবার", java.util.Calendar.SUNDAY),
        MarketWeekday("MON", "সোম", "সোমবার", java.util.Calendar.MONDAY),
        MarketWeekday("TUE", "মঙ্গল", "মঙ্গলবার", java.util.Calendar.TUESDAY),
        MarketWeekday("WED", "বুধ", "বুধবার", java.util.Calendar.WEDNESDAY),
        MarketWeekday("THU", "বৃহঃ", "বৃহস্পতিবার", java.util.Calendar.THURSDAY),
        MarketWeekday("FRI", "শুক্র", "শুক্রবার", java.util.Calendar.FRIDAY)
    )

    private val byCode = ALL.associateBy { it.code }
    private val byCalendarDay = ALL.associateBy { it.calendarDay }

    fun todayCode(): String {
        val calDay = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK)
        return byCalendarDay[calDay]?.code ?: "SAT"
    }

    fun tomorrowCode(): String {
        val cal = java.util.Calendar.getInstance()
        cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
        val calDay = cal.get(java.util.Calendar.DAY_OF_WEEK)
        return byCalendarDay[calDay]?.code ?: "SUN"
    }

    fun shortLabel(code: String): String = byCode[code]?.shortBn ?: code
    fun fullLabel(code: String): String = byCode[code]?.fullBn ?: code

    fun parseCodes(raw: String): Set<String> {
        if (raw.isBlank()) return emptySet()
        return raw.split(",")
            .map { it.trim().uppercase() }
            .filter { it in byCode }
            .toSet()
    }

    fun orderedList(raw: String): List<MarketWeekday> {
        val set = parseCodes(raw)
        return ALL.filter { it.code in set }
    }

    fun serializeCodes(codes: Collection<String>): String {
        val set = codes.map { it.trim().uppercase() }.toSet()
        return ALL.filter { it.code in set }.joinToString(",") { it.code }
    }
}

@Entity(tableName = "market_schedules")
data class MarketScheduleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val areaName: String,
    val subLocation: String = "",
    val offDays: String = "",
    val haatDays: String = "",
    val haatTimeOrNote: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "parked_bills")
data class ParkedBillEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String = "",
    val customerId: Long? = null,
    val customerName: String = "",
    val customerPhone: String = "",
    val itemsJson: String = "[]",
    val discount: Double = 0.0,
    val paidAmount: Double = 0.0,
    val paidEditedManually: Boolean = false,
    val note: String = "",
    val totalAmount: Double = 0.0,
    val createdAt: Long = System.currentTimeMillis()
)
