package com.example.ui.navigation

object Routes {
    const val HOME = "home"
    const val HISAB_PAY = "hisab_pay"
    const val AI_AGENT = "ai_agent"
    const val CASHBOX = "cashbox"

    const val CUSTOMERS = "customers"
    const val CUSTOMER_QUICK_ENTRY = "customer_quick/{customerId}"
    const val CUSTOMER_LEDGER = "customer_ledger/{customerId}"
    const val LEDGER_INVOICE = "ledger_invoice/{customerId}/{entryId}"
    const val SUPPLIERS = "suppliers"
    const val PRODUCTS = "products"
    const val PRODUCT_DETAIL = "product_detail/{productId}"
    const val POS_SALE = "pos_sale"
    const val ORDERS = "orders"
    const val PURCHASE = "purchase"
    const val STAFF_ADVANCE = "staff_advance"
    const val STAFF_ADVANCE_DETAIL = "staff_advance/{staffId}?year={year}&month={month}"
    const val CATALOG = "catalog"
    const val DELIVERED_ORDERS = "delivered_orders"
    const val MONTHLY_ORDERS = "monthly_orders"
    const val STAFF = "staff"
    const val PRINTER = "printer?saleId={saleId}"
    const val THEME_SETTINGS = "theme_settings"
    const val CALCULATOR = "calculator"
    const val BUSINESS_NOTES = "business_notes"
    const val LOAN_STATEMENT = "loan_statement/{partyEncoded}"

    const val SMART_HUB = "smart_hub"
    const val RECEIPT_SCANNER = "receipt_scanner"
    const val BUSINESS_REPORT = "business_report"
    const val RECYCLE_BIN = "recycle_bin"
    const val VOICE_ENTRY = "voice_entry"
    const val BARCODE_SCANNER = "barcode_scanner"
    const val APP_LOCK_SETTINGS = "app_lock_settings"
    const val CASH_CLOSING = "cash_closing"
    const val GLOBAL_SEARCH = "global_search"
    const val EXPORT_CENTER = "export_center"
    const val REMINDERS = "reminders"
    const val SHORTCUTS_PINS = "shortcuts_pins"
    const val MARKET_SCHEDULE = "market_schedule"

    fun customerQuickEntry(customerId: Long) = "customer_quick/$customerId"
    fun customerLedger(customerId: Long) = "customer_ledger/$customerId"
    fun ledgerInvoice(customerId: Long, entryId: Long) = "ledger_invoice/$customerId/$entryId"
    fun productDetail(productId: Long) = "product_detail/$productId"
    fun staffAdvanceDetail(staffId: Long, year: Int = -1, month: Int = -1) = "staff_advance/$staffId?year=$year&month=$month"
    fun printer(saleId: Long = -1L) = "printer?saleId=$saleId"
    fun loanStatement(partyName: String): String {
        val encoded = android.util.Base64.encodeToString(
            partyName.trim().toByteArray(Charsets.UTF_8),
            android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
        )
        return "loan_statement/$encoded"
    }

    fun decodeLoanParty(encoded: String): String {
        return try {
            String(
                android.util.Base64.decode(
                    encoded,
                    android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
                ),
                Charsets.UTF_8
            )
        } catch (_: Exception) {
            encoded
        }
    }
}
