package com.example.ui.navigation

object Routes {
    const val HOME = "home"
    const val HISAB_PAY = "hisab_pay"
    const val NOTES = "notes"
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
    const val TAGADA = "tagada"
    const val CATALOG = "catalog"
    const val DELIVERED_ORDERS = "delivered_orders"
    const val MONTHLY_ORDERS = "monthly_orders"
    const val STAFF = "staff"
    const val PRINTER = "printer?saleId={saleId}"
    const val THEME_SETTINGS = "theme_settings"
    const val CALCULATOR = "calculator"

    fun customerQuickEntry(customerId: Long) = "customer_quick/$customerId"
    fun customerLedger(customerId: Long) = "customer_ledger/$customerId"
    fun ledgerInvoice(customerId: Long, entryId: Long) = "ledger_invoice/$customerId/$entryId"
    fun productDetail(productId: Long) = "product_detail/$productId"
    fun printer(saleId: Long = -1L) = "printer?saleId=$saleId"
}
