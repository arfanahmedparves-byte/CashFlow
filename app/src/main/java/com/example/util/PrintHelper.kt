package com.example.util

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.local.CustomerEntity
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerType
import com.example.data.local.LineItemDto
import com.example.data.local.OrderEntity
import com.example.data.local.SaleEntity

object PrintHelper {

    fun buildTagadaMessage(
        shopName: String,
        customerName: String,
        dueAmount: Double,
        lastPaymentDateMillis: Long? = null,
        lastPaymentAmount: Double = 0.0
    ): String {
        val formattedDue = BengaliFormat.formatTaka(dueAmount)
        val sb = StringBuilder()
        sb.appendLine("আসসালামু আলাইকুম $customerName,")
        if (lastPaymentDateMillis != null && lastPaymentAmount > 0.005) {
            val lastDateStr = BengaliFormat.formatDate(lastPaymentDateMillis)
            val lastAmtStr = BengaliFormat.formatTaka(lastPaymentAmount)
            sb.appendLine("সর্বশেষ $lastDateStr তারিখে আপনি $lastAmtStr পরিশোধ করেছেন।")
            if (dueAmount > 0.005) {
                sb.appendLine("এরপর $shopName-এ আপনার মোট বকেয়া রয়েছে $formattedDue।")
                sb.append("অনুগ্রহ করে সুবিধামতো সময়ে বকেয়া পরিশোধ করার জন্য অনুরোধ করা হলো। ধন্যবাদ।")
            } else {
                sb.append("এরপর $shopName-এ আপনার কোনো বকেয়া নেই। ধন্যবাদ।")
            }
        } else {
            if (dueAmount > 0.005) {
                sb.appendLine("$shopName-এ আপনার মোট বকেয়া রয়েছে $formattedDue।")
                sb.append("অনুগ্রহ করে সুবিধামতো সময়ে বকেয়া পরিশোধ করার জন্য অনুরোধ করা হলো। ধন্যবাদ।")
            } else {
                sb.append("$shopName-এ আপনার কোনো বকেয়া নেই। ধন্যবাদ।")
            }
        }
        return sb.toString().trim()
    }

    fun buildLedgerEntryMessage(
        shopName: String,
        customerName: String,
        saleAmount: Double,
        depositAmount: Double,
        newBalance: Double,
        description: String,
        timestamp: Long
    ): String {
        val parts = mutableListOf<String>()
        parts.add("[$shopName] হিসাব আপডেট")
        parts.add("কাস্টমার: $customerName")
        parts.add("তারিখ: ${BengaliFormat.formatDateTime(timestamp)}")
        if (saleAmount > 0.0) parts.add("বিক্রি/দিলাম: ${BengaliFormat.formatTaka(saleAmount)}")
        if (depositAmount > 0.0) parts.add("জমা/পেলাম: ${BengaliFormat.formatTaka(depositAmount)}")
        if (description.isNotBlank()) parts.add("বিবরণ: $description")
        val balLabel = when {
            newBalance > 0.005 -> "মোট বাকি: ${BengaliFormat.formatTaka(newBalance)}"
            newBalance < -0.005 -> "অগ্রিম জমা: ${BengaliFormat.formatTaka(-newBalance)}"
            else -> "হিসাব পরিশোধিত (৳ ০)"
        }
        parts.add(balLabel)
        return parts.joinToString("\n")
    }

    fun buildSaleShareText(
        shopName: String,
        shopPhone: String,
        sale: SaleEntity,
        items: List<LineItemDto>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("════ $shopName ════")
        if (shopPhone.isNotBlank()) sb.appendLine("ফোন: ${BengaliFormat.toEnglishDigits(shopPhone)}")
        sb.appendLine("ইনভয়েস: ${BengaliFormat.toBengaliDigits(sale.invoiceNo)}")
        sb.appendLine("তারিখ: ${BengaliFormat.formatDateTime(sale.timestamp)}")
        sb.appendLine("কাস্টমার: ${sale.customerName}")
        sb.appendLine("────────────────────────")
        items.forEachIndexed { idx, item ->
            sb.appendLine(
                "${BengaliFormat.toBengaliDigits(idx + 1)}. ${item.productName} " +
                    "(${BengaliFormat.formatNumber(item.quantity)} ${item.unit} × ${BengaliFormat.formatTaka(item.rate)}) = ${BengaliFormat.formatTaka(item.total)}"
            )
        }
        sb.appendLine("────────────────────────")
        sb.appendLine("মোট: ${BengaliFormat.formatTaka(sale.subtotal)}")
        if (sale.discount > 0) sb.appendLine("ডিসকাউন্ট: -${BengaliFormat.formatTaka(sale.discount)}")
        sb.appendLine("সর্বমোট: ${BengaliFormat.formatTaka(sale.grandTotal)}")
        sb.appendLine("জমা: ${BengaliFormat.formatTaka(sale.paidAmount)}")
        sb.appendLine("বাকি: ${BengaliFormat.formatTaka(sale.dueAmount)}")
        sb.appendLine("════════════════════════")
        sb.append("ধন্যবাদ, আবার আসবেন!")
        return sb.toString()
    }

    fun printSaleInvoice(
        context: Context,
        shopName: String,
        shopPhone: String,
        shopAddress: String,
        sale: SaleEntity,
        items: List<LineItemDto>
    ) {
        val rowsHtml = items.mapIndexed { idx, item ->
            """
            <tr>
              <td>${BengaliFormat.toBengaliDigits(idx + 1)}</td>
              <td>${escapeHtml(item.productName)}</td>
              <td style="text-align:right">${BengaliFormat.formatNumber(item.quantity)} ${escapeHtml(item.unit)}</td>
              <td style="text-align:right">${BengaliFormat.formatTaka(item.rate)}</td>
              <td style="text-align:right"><b>${BengaliFormat.formatTaka(item.total)}</b></td>
            </tr>
            """.trimIndent()
        }.joinToString("\n")

        val html = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <style>
                body { font-family: sans-serif; color: #2d141c; padding: 16px; }
                .header { text-align: center; border-bottom: 2px solid #c44d66; padding-bottom: 10px; margin-bottom: 14px; }
                .brand { font-size: 22px; font-weight: bold; color: #a93750; }
                .sub { font-size: 12px; color: #70505a; margin-top: 3px; }
                .meta { display: flex; justify-content: space-between; font-size: 13px; margin-bottom: 12px; background: #fff6f8; padding: 10px; border-radius: 8px; border: 1px solid #efd4db; }
                table { width: 100%; border-collapse: collapse; font-size: 13px; }
                th { background: #c44d66; color: #fff; padding: 8px 6px; text-align: left; }
                td { padding: 7px 6px; border-bottom: 1px solid #efd4db; }
                .totals { margin-top: 14px; width: 100%; max-width: 280px; margin-left: auto; font-size: 13px; }
                .totals td { border: none; padding: 4px 0; }
                .grand { font-size: 16px; font-weight: bold; color: #a93750; border-top: 1.5px solid #c44d66 !important; padding-top: 6px !important; }
                .footer { text-align: center; margin-top: 24px; font-size: 12px; color: #70505a; border-top: 1px dashed #c44d66; padding-top: 10px; }
              </style>
            </head>
            <body>
              <div class="header">
                <div class="brand">${escapeHtml(shopName)}</div>
                <div class="sub">${escapeHtml(shopAddress)} | ফোন: ${BengaliFormat.toEnglishDigits(escapeHtml(shopPhone))}</div>
              </div>
              <div class="meta">
                <div>
                  <div><b>কাস্টমার:</b> ${escapeHtml(sale.customerName)}</div>
                  <div><b>ফোন:</b> ${BengaliFormat.toEnglishDigits(escapeHtml(sale.customerPhone.ifBlank { "নগদ" }))}</div>
                </div>
                <div style="text-align:right">
                  <div><b>ইনভয়েস:</b> ${BengaliFormat.toBengaliDigits(escapeHtml(sale.invoiceNo))}</div>
                  <div><b>তারিখ:</b> ${BengaliFormat.formatDateTime(sale.timestamp)}</div>
                </div>
              </div>
              <table>
                <thead>
                  <tr>
                    <th>#</th>
                    <th>পণ্যের নাম</th>
                    <th style="text-align:right">পরিমাণ</th>
                    <th style="text-align:right">দর</th>
                    <th style="text-align:right">মোট</th>
                  </tr>
                </thead>
                <tbody>
                  $rowsHtml
                </tbody>
              </table>
              <table class="totals">
                <tr><td>মোট বিল:</td><td style="text-align:right">${BengaliFormat.formatTaka(sale.subtotal)}</td></tr>
                <tr><td>ডিসকাউন্ট:</td><td style="text-align:right">-${BengaliFormat.formatTaka(sale.discount)}</td></tr>
                <tr><td class="grand">সর্বমোট:</td><td class="grand" style="text-align:right">${BengaliFormat.formatTaka(sale.grandTotal)}</td></tr>
                <tr><td>জমা:</td><td style="text-align:right">${BengaliFormat.formatTaka(sale.paidAmount)}</td></tr>
                <tr><td><b>বাকি:</b></td><td style="text-align:right"><b>${BengaliFormat.formatTaka(sale.dueAmount)}</b></td></tr>
              </table>
              <div class="footer">ধন্যবাদ! ${escapeHtml(shopName)}-এর সাথে থাকার জন্য কৃতজ্ঞতা।</div>
            </body>
            </html>
        """.trimIndent()

        printHtml(context, "${shopName}_${sale.invoiceNo}", html)
    }

    fun printOrderMemo(
        context: Context,
        shopName: String,
        shopPhone: String,
        shopAddress: String,
        order: OrderEntity,
        items: List<LineItemDto>
    ) {
        val syntheticSale = SaleEntity(
            id = order.id,
            invoiceNo = order.orderNo,
            customerId = order.customerId,
            customerName = order.customerName,
            customerPhone = order.customerPhone,
            isWalkIn = order.customerId == null,
            subtotal = order.totalAmount,
            discount = 0.0,
            grandTotal = order.totalAmount,
            paidAmount = if (order.status == "DELIVERED") order.totalAmount else 0.0,
            dueAmount = if (order.status == "DELIVERED") 0.0 else order.totalAmount,
            itemsSummary = order.itemsSummary,
            itemsJson = order.itemsJson,
            timestamp = order.createdAt
        )
        printSaleInvoice(context, shopName, shopPhone, shopAddress, syntheticSale, items)
    }

    fun writeCustomerLedgerPdf(
        context: Context,
        outputUri: Uri,
        shopName: String,
        shopPhone: String,
        shopAddress: String,
        customer: CustomerEntity,
        entries: List<LedgerEntryEntity>
    ): Boolean {
        return try {
            val baseTypeface = ResourcesCompat.getFont(context, R.font.hind_siliguri) ?: Typeface.DEFAULT
            val pdf = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            val margin = 32f

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 18f
                color = Color.parseColor("#A93750")
            }
            val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 11.5f
                color = Color.parseColor("#2D141C")
            }
            val normalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = baseTypeface
                textSize = 10.5f
                color = Color.parseColor("#2D141C")
            }
            val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = baseTypeface
                textSize = 9.5f
                color = Color.parseColor("#70505A")
            }
            val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 10.5f
                color = Color.parseColor("#C44D66")
                textAlign = Paint.Align.RIGHT
            }
            val greenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 10.5f
                color = Color.parseColor("#1E8E5A")
                textAlign = Paint.Align.RIGHT
            }
            val rightBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 10.5f
                color = Color.parseColor("#2D141C")
                textAlign = Paint.Align.RIGHT
            }
            val linePaint = Paint().apply {
                color = Color.parseColor("#EFD4DB")
                strokeWidth = 1f
            }
            val roseBgPaint = Paint().apply { color = Color.parseColor("#FFF6F8") }
            val debitBgPaint = Paint().apply { color = Color.parseColor("#FDECEF") }
            val creditBgPaint = Paint().apply { color = Color.parseColor("#EBF8F0") }

            var pageNumber = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            var canvas = page.canvas
            var y = 40f

            fun drawHeader() {
                canvas.drawText(shopName, margin, y, titlePaint)
                y += 16f
                canvas.drawText(
                    "$shopAddress | ফোন: ${BengaliFormat.toEnglishDigits(shopPhone)}",
                    margin,
                    y,
                    mutedPaint
                )
                y += 14f
                canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
                y += 18f

                canvas.drawRect(margin, y - 12f, pageWidth - margin, y + 36f, roseBgPaint)
                canvas.drawText("কাস্টমার: ${customer.name}", margin + 8f, y + 4f, boldPaint)
                canvas.drawText(
                    "ফোন: ${BengaliFormat.toEnglishDigits(customer.phone)}",
                    margin + 8f,
                    y + 22f,
                    mutedPaint
                )
                val balLabel = when {
                    customer.currentBalance > 0.005 -> "বাকি: ${BengaliFormat.formatTaka(customer.currentBalance)}"
                    customer.currentBalance < -0.005 -> "অগ্রিম: ${BengaliFormat.formatTaka(-customer.currentBalance)}"
                    else -> "পরিশোধিত: ৳ ০"
                }
                canvas.drawText(balLabel, pageWidth - margin - 8f, y + 12f, redPaint)
                y += 50f

                // Table Column Headers
                val col1End = margin + 235f
                val col2End = col1End + 95f
                val col3End = col2End + 95f
                val col4End = pageWidth - margin

                canvas.drawLine(margin, y, col4End, y, linePaint)
                y += 16f
                canvas.drawText("তারিখ ও বিবরণ", margin + 4f, y, boldPaint)
                canvas.drawText("দিলাম/বেচা", col2End - 6f, y, redPaint)
                canvas.drawText("পেলাম/আদায়", col3End - 6f, y, greenPaint)
                canvas.drawText("ব্যালেন্স", col4End - 6f, y, rightBoldPaint)
                y += 8f
                canvas.drawLine(margin, y, col4End, y, linePaint)
            }

            drawHeader()

            val col1End = margin + 235f
            val col2End = col1End + 95f
            val col3End = col2End + 95f
            val col4End = pageWidth - margin

            val ordered = entries.sortedWith(compareByDescending<LedgerEntryEntity> { it.timestamp }.thenByDescending { it.id })
            for (entry in ordered) {
                if (y > pageHeight - 72f) {
                    pdf.finishPage(page)
                    pageNumber++
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                    canvas = page.canvas
                    y = 40f
                    drawHeader()
                }
                val rowTop = y
                val rowHeight = 42f
                canvas.drawRect(col1End, rowTop, col2End, rowTop + rowHeight, debitBgPaint)
                canvas.drawRect(col2End, rowTop, col3End, rowTop + rowHeight, creditBgPaint)

                val typeLabel = LedgerType.entries.firstOrNull { it.name == entry.type }?.labelBn ?: entry.type
                canvas.drawText(BengaliFormat.formatCompactDateTime(entry.timestamp), margin + 4f, rowTop + 13f, mutedPaint)
                canvas.drawText(typeLabel, margin + 4f, rowTop + 26f, boldPaint)
                val shortDesc = if (entry.description.length > 34) entry.description.take(33) + "…" else entry.description
                canvas.drawText(shortDesc, margin + 4f, rowTop + 37f, mutedPaint)

                if (entry.saleAmount > 0.0) {
                    canvas.drawText(BengaliFormat.formatNumber(entry.saleAmount), col2End - 6f, rowTop + 25f, redPaint)
                }
                if (entry.depositAmount > 0.0) {
                    canvas.drawText(BengaliFormat.formatNumber(entry.depositAmount), col3End - 6f, rowTop + 25f, greenPaint)
                }
                canvas.drawText(BengaliFormat.formatTaka(entry.balanceAfter), col4End - 6f, rowTop + 25f, redPaint)

                y += rowHeight
                canvas.drawLine(margin, y, col4End, y, linePaint)
            }

            // Totals Footer
            y += 18f
            val totalSale = entries.sumOf { it.saleAmount }
            val totalDep = entries.sumOf { it.depositAmount }
            canvas.drawText("মোট", margin + 4f, y, boldPaint)
            canvas.drawText(BengaliFormat.formatNumber(totalSale), col2End - 6f, y, redPaint)
            canvas.drawText(BengaliFormat.formatNumber(totalDep), col3End - 6f, y, greenPaint)
            canvas.drawText(BengaliFormat.formatTaka(customer.currentBalance), col4End - 6f, y, rightBoldPaint)

            pdf.finishPage(page)
            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                pdf.writeTo(out)
            }
            pdf.close()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun writeCustomerListPdf(
        context: Context,
        outputUri: Uri,
        shopName: String,
        shopPhone: String,
        shopAddress: String,
        customers: List<CustomerEntity>
    ): Boolean {
        return try {
            val baseTypeface = ResourcesCompat.getFont(context, R.font.hind_siliguri) ?: Typeface.DEFAULT
            val pdf = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            val margin = 32f

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 18f
                color = Color.parseColor("#A93750")
            }
            val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 11.5f
                color = Color.parseColor("#2D141C")
            }
            val normalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = baseTypeface
                textSize = 10.5f
                color = Color.parseColor("#2D141C")
            }
            val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = baseTypeface
                textSize = 9.5f
                color = Color.parseColor("#70505A")
            }
            val rightRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 11f
                color = Color.parseColor("#C44D66")
                textAlign = Paint.Align.RIGHT
            }
            val linePaint = Paint().apply {
                color = Color.parseColor("#EFD4DB")
                strokeWidth = 1f
            }

            var pageNumber = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            var canvas = page.canvas
            var y = 40f

            fun drawHeader() {
                canvas.drawText("$shopName — কাস্টমার তালিকা ও বকেয়া রিপোর্ট", margin, y, titlePaint)
                y += 16f
                canvas.drawText(
                    "$shopAddress | তারিখ: ${BengaliFormat.formatDateTime(System.currentTimeMillis())}",
                    margin,
                    y,
                    mutedPaint
                )
                y += 14f
                canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
                y += 18f
                canvas.drawText("কাস্টমার ও ফোন", margin + 4f, y, boldPaint)
                canvas.drawText("ব্যালেন্স (বাকি/অগ্রিম)", pageWidth - margin - 4f, y, rightRedPaint)
                y += 8f
                canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            }

            drawHeader()

            for (c in customers) {
                if (y > pageHeight - 64f) {
                    pdf.finishPage(page)
                    pageNumber++
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                    canvas = page.canvas
                    y = 40f
                    drawHeader()
                }
                y += 16f
                canvas.drawText(c.name, margin + 4f, y, boldPaint)
                val balStr = when {
                    c.currentBalance > 0.005 -> "বাকি ${BengaliFormat.formatTaka(c.currentBalance)}"
                    c.currentBalance < -0.005 -> "অগ্রিম ${BengaliFormat.formatTaka(-c.currentBalance)}"
                    else -> "পরিশোধিত"
                }
                canvas.drawText(balStr, pageWidth - margin - 4f, y, rightRedPaint)
                y += 13f
                canvas.drawText(BengaliFormat.toEnglishDigits(c.phone), margin + 4f, y, mutedPaint)
                y += 8f
                canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            }

            val totalDue = customers.filter { it.currentBalance > 0.005 }.sumOf { it.currentBalance }
            y += 20f
            canvas.drawText("সর্বমোট বকেয়া (${BengaliFormat.toBengaliDigits(customers.size)} জন):", margin + 4f, y, boldPaint)
            canvas.drawText(BengaliFormat.formatTaka(totalDue), pageWidth - margin - 4f, y, rightRedPaint)

            pdf.finishPage(page)
            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                pdf.writeTo(out)
            }
            pdf.close()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun buildMonthlyCustomerReportText(
        shopName: String,
        shopPhone: String,
        monthLabel: String,
        customerName: String,
        customerPhone: String,
        totalOrders: Int,
        totalQuantityLabel: String,
        totalAmount: Double,
        orders: List<OrderEntity>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("════ $shopName ════")
        if (shopPhone.isNotBlank()) sb.appendLine("ফোন: ${BengaliFormat.toEnglishDigits(shopPhone)}")
        sb.appendLine("মাসিক অর্ডার রিপোর্ট ($monthLabel)")
        sb.appendLine("কাস্টমার: $customerName")
        if (customerPhone.isNotBlank()) sb.appendLine("ফোন: ${BengaliFormat.toEnglishDigits(customerPhone)}")
        sb.appendLine("মোট অর্ডার: ${BengaliFormat.toBengaliDigits(totalOrders)}টি")
        sb.appendLine("মোট পণ্য রিসিভ: $totalQuantityLabel")
        sb.appendLine("মোট বিল: ${BengaliFormat.formatTaka(totalAmount)}")
        sb.appendLine("────────────────────────")
        orders.forEachIndexed { idx, ord ->
            val items = LineItemDto.fromJson(ord.itemsJson)
            sb.appendLine("${BengaliFormat.toBengaliDigits(idx + 1)}. অর্ডার নং: ${BengaliFormat.toBengaliDigits(ord.orderNo)}")
            sb.appendLine("   অর্ডার তারিখ: ${BengaliFormat.formatDateTime(ord.createdAt)}")
            sb.appendLine("   ডেলিভারি: ${BengaliFormat.formatDateTime(ord.deliveredAt ?: ord.createdAt)}")
            if (items.isNotEmpty()) {
                items.forEach { item ->
                    sb.appendLine("   • ${item.productName}: ${BengaliFormat.formatNumber(item.quantity)} ${item.unit} = ${BengaliFormat.formatTaka(item.total)}")
                }
            } else if (ord.itemsSummary.isNotBlank()) {
                sb.appendLine("   • ${ord.itemsSummary}")
            }
            sb.appendLine("   মোট: ${BengaliFormat.formatTaka(ord.totalAmount)}")
        }
        sb.appendLine("════════════════════════")
        return sb.toString()
    }

    fun printMonthlyCustomerOrderReport(
        context: Context,
        shopName: String,
        shopPhone: String,
        shopAddress: String,
        monthLabel: String,
        customerName: String,
        customerPhone: String,
        totalOrders: Int,
        totalQuantityLabel: String,
        totalAmount: Double,
        productTotals: List<Triple<String, String, Double>>,
        orders: List<OrderEntity>
    ) {
        val productRowsHtml = productTotals.mapIndexed { idx, (name, qtyLabel, amount) ->
            """
            <tr>
              <td>${BengaliFormat.toBengaliDigits(idx + 1)}</td>
              <td>${escapeHtml(name)}</td>
              <td style="text-align:right">${escapeHtml(qtyLabel)}</td>
              <td style="text-align:right"><b>${BengaliFormat.formatTaka(amount)}</b></td>
            </tr>
            """.trimIndent()
        }.joinToString("\n")

        val orderRowsHtml = orders.mapIndexed { idx, ord ->
            val items = LineItemDto.fromJson(ord.itemsJson)
            val itemsDetail = if (items.isNotEmpty()) {
                items.joinToString("<br/>") { item ->
                    "${escapeHtml(item.productName)} — ${BengaliFormat.formatNumber(item.quantity)} ${escapeHtml(item.unit)} × ${BengaliFormat.formatTaka(item.rate)} = ${BengaliFormat.formatTaka(item.total)}"
                }
            } else {
                escapeHtml(ord.itemsSummary)
            }
            """
            <tr>
              <td>${BengaliFormat.toBengaliDigits(idx + 1)}</td>
              <td><b>${BengaliFormat.toBengaliDigits(escapeHtml(ord.orderNo))}</b></td>
              <td>
                <div><b>অর্ডার:</b> ${BengaliFormat.formatCompactDateTime(ord.createdAt)}</div>
                <div><b>ডেলিভারি:</b> ${BengaliFormat.formatCompactDateTime(ord.deliveredAt ?: ord.createdAt)}</div>
              </td>
              <td>$itemsDetail</td>
              <td style="text-align:right"><b>${BengaliFormat.formatTaka(ord.totalAmount)}</b></td>
            </tr>
            """.trimIndent()
        }.joinToString("\n")

        val html = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <style>
                body { font-family: sans-serif; color: #2d141c; padding: 16px; }
                .header { text-align: center; border-bottom: 2px solid #c44d66; padding-bottom: 10px; margin-bottom: 14px; }
                .brand { font-size: 20px; font-weight: bold; color: #a93750; }
                .sub { font-size: 12px; color: #70505a; margin-top: 3px; }
                .meta { display: flex; justify-content: space-between; font-size: 13px; margin-bottom: 14px; background: #fff6f8; padding: 10px; border-radius: 8px; border: 1px solid #efd4db; }
                h3 { font-size: 14px; color: #a93750; margin: 14px 0 6px 0; }
                table { width: 100%; border-collapse: collapse; font-size: 12px; margin-bottom: 10px; }
                th { background: #c44d66; color: #fff; padding: 7px 6px; text-align: left; }
                td { padding: 7px 6px; border-bottom: 1px solid #efd4db; vertical-align: top; }
                .footer { text-align: center; margin-top: 20px; font-size: 12px; color: #70505a; border-top: 1px dashed #c44d66; padding-top: 10px; }
              </style>
            </head>
            <body>
              <div class="header">
                <div class="brand">${escapeHtml(shopName)}</div>
                <div class="sub">${escapeHtml(shopAddress)} | ফোন: ${BengaliFormat.toEnglishDigits(escapeHtml(shopPhone))}</div>
              </div>
              <div class="meta">
                <div>
                  <div><b>কাস্টমার:</b> ${escapeHtml(customerName)}</div>
                  <div><b>ফোন:</b> ${BengaliFormat.toEnglishDigits(escapeHtml(customerPhone.ifBlank { "-" }))}</div>
                  <div><b>মাস:</b> ${escapeHtml(monthLabel)}</div>
                </div>
                <div style="text-align:right">
                  <div><b>মোট অর্ডার:</b> ${BengaliFormat.toBengaliDigits(totalOrders)}টি</div>
                  <div><b>পণ্য রিসিভ:</b> ${escapeHtml(totalQuantityLabel)}</div>
                  <div><b>মোট বিল:</b> ${BengaliFormat.formatTaka(totalAmount)}</div>
                </div>
              </div>
              <h3>মোট রিসিভকৃত পণ্যের হিসাব</h3>
              <table>
                <thead>
                  <tr>
                    <th>#</th>
                    <th>পণ্যের নাম</th>
                    <th style="text-align:right">মোট পরিমাণ</th>
                    <th style="text-align:right">মোট মূল্য</th>
                  </tr>
                </thead>
                <tbody>$productRowsHtml</tbody>
              </table>
              <h3>তারিখ অনুযায়ী অর্ডার ও ডেলিভারি বিবরণ</h3>
              <table>
                <thead>
                  <tr>
                    <th>#</th>
                    <th>অর্ডার নং</th>
                    <th>অর্ডার ও ডেলিভারি তারিখ</th>
                    <th>পণ্য ও পরিমাণ</th>
                    <th style="text-align:right">মোট টাকা</th>
                  </tr>
                </thead>
                <tbody>$orderRowsHtml</tbody>
              </table>
              <div class="footer">${escapeHtml(shopName)} — মাসিক ডেলিভারি রিপোর্ট</div>
            </body>
            </html>
        """.trimIndent()

        printHtml(context, "${shopName}_${customerName}_${monthLabel}", html)
    }

    fun writeMonthlyCustomerOrderPdf(
        context: Context,
        outputUri: Uri,
        shopName: String,
        shopPhone: String,
        shopAddress: String,
        monthLabel: String,
        customerName: String,
        customerPhone: String,
        totalOrders: Int,
        totalQuantityLabel: String,
        totalAmount: Double,
        productTotals: List<Triple<String, String, Double>>,
        orders: List<OrderEntity>
    ): Boolean {
        return try {
            val baseTypeface = ResourcesCompat.getFont(context, R.font.hind_siliguri) ?: Typeface.DEFAULT
            val pdf = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            val margin = 32f

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 17f
                color = Color.parseColor("#A93750")
            }
            val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 12.5f
                color = Color.parseColor("#A93750")
            }
            val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 11f
                color = Color.parseColor("#2D141C")
            }
            val normalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = baseTypeface
                textSize = 10.5f
                color = Color.parseColor("#2D141C")
            }
            val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = baseTypeface
                textSize = 9.5f
                color = Color.parseColor("#70505A")
            }
            val greenRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 10.5f
                color = Color.parseColor("#1E8E5A")
                textAlign = Paint.Align.RIGHT
            }
            val rightBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 10.5f
                color = Color.parseColor("#2D141C")
                textAlign = Paint.Align.RIGHT
            }
            val linePaint = Paint().apply {
                color = Color.parseColor("#EFD4DB")
                strokeWidth = 1f
            }
            val roseBgPaint = Paint().apply { color = Color.parseColor("#FFF6F8") }

            var pageNumber = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            var canvas = page.canvas
            var y = 38f

            fun newPage(continued: Boolean = true) {
                pdf.finishPage(page)
                pageNumber++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page.canvas
                y = 38f
                if (continued) {
                    canvas.drawText("$customerName — $monthLabel (পৃষ্ঠা ${BengaliFormat.toBengaliDigits(pageNumber)})", margin, y, mutedPaint)
                    y += 12f
                    canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
                    y += 16f
                }
            }

            fun ensureSpace(needed: Float) {
                if (y + needed > pageHeight - 40f) {
                    newPage(true)
                }
            }

            // Header
            canvas.drawText(shopName, margin, y, titlePaint)
            y += 15f
            canvas.drawText(
                "$shopAddress | ফোন: ${BengaliFormat.toEnglishDigits(shopPhone)}",
                margin,
                y,
                mutedPaint
            )
            y += 12f
            canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            y += 18f

            // Customer & Summary Box
            canvas.drawRect(margin, y - 12f, pageWidth - margin, y + 48f, roseBgPaint)
            canvas.drawText("কাস্টমার: $customerName", margin + 8f, y + 4f, boldPaint)
            canvas.drawText(
                "ফোন: ${BengaliFormat.toEnglishDigits(customerPhone.ifBlank { "-" })} | মাস: $monthLabel",
                margin + 8f,
                y + 20f,
                mutedPaint
            )
            canvas.drawText(
                "মোট অর্ডার: ${BengaliFormat.toBengaliDigits(totalOrders)}টি  |  পণ্য রিসিভ: $totalQuantityLabel",
                margin + 8f,
                y + 36f,
                normalPaint
            )
            canvas.drawText(
                "মোট বিল: ${BengaliFormat.formatTaka(totalAmount)}",
                pageWidth - margin - 8f,
                y + 20f,
                greenRightPaint
            )
            y += 66f

            // Product Summary Section
            if (productTotals.isNotEmpty()) {
                ensureSpace(44f)
                canvas.drawText("এই মাসে মোট রিসিভকৃত পণ্যের হিসাব", margin, y, sectionPaint)
                y += 10f
                canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
                y += 15f
                canvas.drawText("পণ্যের নাম", margin + 4f, y, boldPaint)
                canvas.drawText("মোট পরিমাণ", pageWidth - margin - 105f, y, rightBoldPaint)
                canvas.drawText("মোট মূল্য", pageWidth - margin - 4f, y, rightBoldPaint)
                y += 7f
                canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)

                productTotals.forEachIndexed { idx, (name, qty, amt) ->
                    ensureSpace(22f)
                    y += 15f
                    val shortName = if (name.length > 36) name.take(35) + "…" else name
                    canvas.drawText("${BengaliFormat.toBengaliDigits(idx + 1)}. $shortName", margin + 4f, y, normalPaint)
                    canvas.drawText(qty, pageWidth - margin - 105f, y, rightBoldPaint)
                    canvas.drawText(BengaliFormat.formatTaka(amt), pageWidth - margin - 4f, y, greenRightPaint)
                    y += 6f
                    canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
                }
                y += 18f
            }

            // Order History Section
            ensureSpace(40f)
            canvas.drawText(
                "কবে কবে অর্ডার ও ডেলিভারি হয়েছে (${BengaliFormat.toBengaliDigits(orders.size)}টি)",
                margin,
                y,
                sectionPaint
            )
            y += 10f
            canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)

            orders.forEachIndexed { idx, ord ->
                val items = LineItemDto.fromJson(ord.itemsJson)
                val neededHeight = 52f + (items.size.coerceAtLeast(1) * 15f)
                ensureSpace(neededHeight.coerceAtMost(pageHeight - 90f))

                y += 16f
                canvas.drawText(
                    "#${BengaliFormat.toBengaliDigits(idx + 1)}  ${BengaliFormat.toBengaliDigits(ord.orderNo)}",
                    margin + 4f,
                    y,
                    boldPaint
                )
                canvas.drawText(
                    BengaliFormat.formatTaka(ord.totalAmount),
                    pageWidth - margin - 4f,
                    y,
                    greenRightPaint
                )
                y += 14f
                canvas.drawText(
                    "অর্ডার তারিখ: ${BengaliFormat.formatDateTime(ord.createdAt)}",
                    margin + 10f,
                    y,
                    mutedPaint
                )
                y += 13f
                canvas.drawText(
                    "ডেলিভারি সম্পন্ন: ${BengaliFormat.formatDateTime(ord.deliveredAt ?: ord.createdAt)}",
                    margin + 10f,
                    y,
                    mutedPaint
                )

                if (items.isNotEmpty()) {
                    for (item in items) {
                        ensureSpace(16f)
                        y += 14f
                        val pName = if (item.productName.length > 30) item.productName.take(29) + "…" else item.productName
                        canvas.drawText("• $pName", margin + 12f, y, normalPaint)
                        canvas.drawText(
                            "${BengaliFormat.formatNumber(item.quantity)} ${item.unit} × ${BengaliFormat.formatTaka(item.rate)} = ${BengaliFormat.formatTaka(item.total)}",
                            pageWidth - margin - 4f,
                            y,
                            rightBoldPaint
                        )
                    }
                } else if (ord.itemsSummary.isNotBlank()) {
                    ensureSpace(16f)
                    y += 14f
                    canvas.drawText("• ${ord.itemsSummary}", margin + 12f, y, normalPaint)
                }

                y += 9f
                canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            }

            pdf.finishPage(page)
            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                pdf.writeTo(out)
            }
            pdf.close()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun buildStaffAdvanceMonthlyReportText(
        shopName: String,
        shopPhone: String,
        staffName: String,
        staffRole: String,
        monthLabel: String,
        advances: List<com.example.data.local.StaffAdvanceEntity>,
        isEnglish: Boolean = BengaliFormat.isEnglish
    ): String {
        val total = advances.sumOf { it.amount }
        val sb = StringBuilder()
        sb.appendLine("════ $shopName ════")
        if (shopPhone.isNotBlank()) {
            val phonePrefix = if (isEnglish) "Phone" else "ফোন"
            sb.appendLine("$phonePrefix: ${BengaliFormat.toEnglishDigits(shopPhone)}")
        }
        sb.appendLine(if (isEnglish) "Monthly Advance Report ($monthLabel)" else "মাসিক বেতন অ্যাডভান্স রিপোর্ট ($monthLabel)")
        sb.appendLine(if (isEnglish) "Staff: $staffName ($staffRole)" else "স্টাফ: $staffName ($staffRole)")
        sb.appendLine(
            if (isEnglish) "Total Entries: ${advances.size} | Total: ${BengaliFormat.formatTaka(total)}"
            else "মোট এন্ট্রি: ${BengaliFormat.toBengaliDigits(advances.size)} বার | মোট: ${BengaliFormat.formatTaka(total)}"
        )
        sb.appendLine("────────────────────────")
        advances.sortedBy { it.timestamp }.forEachIndexed { idx, adv ->
            val num = BengaliFormat.toBengaliDigits(idx + 1)
            val dateStr = BengaliFormat.formatCompactDate(adv.timestamp)
            val note = adv.note.ifBlank { if (isEnglish) "Salary Advance" else "বেতন অ্যাডভান্স" }
            sb.appendLine("$num. $dateStr — $note : ${BengaliFormat.formatTaka(adv.amount)}")
        }
        sb.appendLine("════════════════════════")
        sb.append(
            if (isEnglish) "Grand Total ($monthLabel): ${BengaliFormat.formatTaka(total)}"
            else "সর্বমোট ($monthLabel): ${BengaliFormat.formatTaka(total)}"
        )
        return sb.toString()
    }

    fun printStaffAdvanceMonthlyReport(
        context: Context,
        shopName: String,
        shopPhone: String,
        shopAddress: String,
        staffName: String,
        staffRole: String,
        staffPhone: String,
        monthLabel: String,
        advances: List<com.example.data.local.StaffAdvanceEntity>,
        isEnglish: Boolean = BengaliFormat.isEnglish
    ) {
        val sorted = advances.sortedBy { it.timestamp }
        val total = sorted.sumOf { it.amount }
        val rowsHtml = sorted.mapIndexed { idx, adv ->
            val note = adv.note.ifBlank { if (isEnglish) "Salary Advance" else "বেতন অ্যাডভান্স" }
            """
            <tr>
              <td>${BengaliFormat.toBengaliDigits(idx + 1)}</td>
              <td>${escapeHtml(BengaliFormat.formatCompactDate(adv.timestamp))}</td>
              <td>${escapeHtml(note)}</td>
              <td style="text-align:right"><b>${BengaliFormat.formatTaka(adv.amount)}</b></td>
            </tr>
            """.trimIndent()
        }.joinToString("\n")

        val reportTitle = if (isEnglish) "Monthly Advance Report" else "মাসিক অ্যাডভান্স রিপোর্ট"
        val staffLbl = if (isEnglish) "Staff" else "স্টাফ"
        val phoneLbl = if (isEnglish) "Phone" else "ফোন"
        val monthLbl = if (isEnglish) "Month" else "মাস"
        val entriesLbl = if (isEnglish) "Entries" else "মোট এন্ট্রি"
        val totalLbl = if (isEnglish) "Total" else "সর্বমোট"
        val colDate = if (isEnglish) "Date" else "তারিখ"
        val colDesc = if (isEnglish) "Description" else "বিবরণ"
        val colAmt = if (isEnglish) "Amount" else "টাকা"

        val html = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <style>
                body { font-family: sans-serif; color: #2d141c; padding: 16px; }
                .header { text-align: center; border-bottom: 2px solid #c44d66; padding-bottom: 10px; margin-bottom: 14px; }
                .brand { font-size: 20px; font-weight: bold; color: #a93750; }
                .sub { font-size: 12px; color: #70505a; margin-top: 3px; }
                .meta { display: flex; justify-content: space-between; font-size: 13px; margin-bottom: 14px; background: #fff6f8; padding: 10px; border-radius: 8px; border: 1px solid #efd4db; }
                table { width: 100%; border-collapse: collapse; font-size: 13px; margin-bottom: 12px; }
                th { background: #c44d66; color: #fff; padding: 8px 6px; text-align: left; }
                td { padding: 7px 6px; border-bottom: 1px solid #efd4db; }
                tfoot td { font-weight: bold; background: #fff6f8; border-top: 1.5px solid #c44d66; color: #a93750; }
                .footer { text-align: center; margin-top: 20px; font-size: 12px; color: #70505a; border-top: 1px dashed #c44d66; padding-top: 10px; }
              </style>
            </head>
            <body>
              <div class="header">
                <div class="brand">${escapeHtml(shopName)}</div>
                <div class="sub">${escapeHtml(shopAddress)} | $phoneLbl: ${BengaliFormat.toEnglishDigits(escapeHtml(shopPhone))}</div>
              </div>
              <div class="meta">
                <div>
                  <div><b>$staffLbl:</b> ${escapeHtml(staffName)} (${escapeHtml(staffRole)})</div>
                  <div><b>$phoneLbl:</b> ${BengaliFormat.toEnglishDigits(escapeHtml(staffPhone.ifBlank { "-" }))}</div>
                </div>
                <div style="text-align:right">
                  <div><b>$monthLbl:</b> ${escapeHtml(monthLabel)}</div>
                  <div><b>$entriesLbl:</b> ${BengaliFormat.toBengaliDigits(sorted.size)}</div>
                </div>
              </div>
              <table>
                <thead>
                  <tr>
                    <th>#</th>
                    <th>$colDate</th>
                    <th>$colDesc</th>
                    <th style="text-align:right">$colAmt</th>
                  </tr>
                </thead>
                <tbody>$rowsHtml</tbody>
                <tfoot>
                  <tr>
                    <td colspan="3">$totalLbl ($monthLabel)</td>
                    <td style="text-align:right">${BengaliFormat.formatTaka(total)}</td>
                  </tr>
                </tfoot>
              </table>
              <div class="footer">${escapeHtml(shopName)} — $reportTitle</div>
            </body>
            </html>
        """.trimIndent()

        printHtml(context, "${shopName}_${staffName}_Advance_${monthLabel}", html)
    }

    fun writeStaffAdvanceReportPdf(
        context: Context,
        outputUri: Uri,
        shopName: String,
        shopPhone: String,
        shopAddress: String,
        staff: com.example.data.local.StaffEntity,
        advances: List<com.example.data.local.StaffAdvanceEntity>,
        netPayable: Double,
        isEnglish: Boolean = BengaliFormat.isEnglish
    ): Boolean {
        return try {
            val baseTypeface = ResourcesCompat.getFont(context, R.font.hind_siliguri) ?: Typeface.DEFAULT
            val pdf = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            val margin = 32f

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 18f
                color = Color.parseColor("#A93750")
            }
            val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 11.5f
                color = Color.parseColor("#2D141C")
            }
            val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = baseTypeface
                textSize = 9.5f
                color = Color.parseColor("#70505A")
            }
            val greenLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = baseTypeface
                textSize = 9.5f
                color = Color.parseColor("#1E8E5A")
            }
            val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 10.5f
                color = Color.parseColor("#C44D66")
                textAlign = Paint.Align.RIGHT
            }
            val rightBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 10.5f
                color = Color.parseColor("#2D141C")
                textAlign = Paint.Align.RIGHT
            }
            val linePaint = Paint().apply {
                color = Color.parseColor("#EFD4DB")
                strokeWidth = 1f
            }
            val roseBgPaint = Paint().apply { color = Color.parseColor("#FFF6F8") }
            val debitBgPaint = Paint().apply { color = Color.parseColor("#FDECEF") }

            val totalAdv = advances.sumOf { it.amount }
            val chronological = advances.sortedWith(compareBy<com.example.data.local.StaffAdvanceEntity> { it.timestamp }.thenBy { it.id })
            val runningMap = mutableMapOf<Long, Double>()
            var running = 0.0
            for (adv in chronological) {
                running += adv.amount
                runningMap[adv.id] = running
            }
            val ordered = chronological.reversed()

            val col1End = margin + 290f
            val col2End = col1End + 115f
            val col3End = pageWidth - margin

            var pageNumber = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            var canvas = page.canvas
            var y = 40f

            fun drawHeader() {
                canvas.drawText(shopName, margin, y, titlePaint)
                y += 16f
                canvas.drawText(
                    "$shopAddress | ${if (isEnglish) "Phone" else "ফোন"}: ${BengaliFormat.toEnglishDigits(shopPhone)}",
                    margin,
                    y,
                    mutedPaint
                )
                y += 14f
                canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
                y += 18f

                canvas.drawRect(margin, y - 12f, pageWidth - margin, y + 36f, roseBgPaint)
                canvas.drawText(
                    "${if (isEnglish) "Staff" else "স্টাফ"}: ${staff.name} (${staff.role})",
                    margin + 8f,
                    y + 4f,
                    boldPaint
                )
                canvas.drawText(
                    "${if (isEnglish) "Phone" else "ফোন"}: ${BengaliFormat.toEnglishDigits(staff.phone.ifBlank { "-" })}",
                    margin + 8f,
                    y + 22f,
                    mutedPaint
                )
                canvas.drawText(
                    "${if (isEnglish) "Total Advance" else "মোট অগ্রিম"}: ${BengaliFormat.formatTaka(totalAdv)}",
                    pageWidth - margin - 8f,
                    y + 12f,
                    redPaint
                )
                y += 50f

                canvas.drawLine(margin, y, col3End, y, linePaint)
                y += 16f
                canvas.drawText(if (isEnglish) "Date & Description" else "তারিখ ও বিবরণ", margin + 4f, y, boldPaint)
                canvas.drawText(if (isEnglish) "Given" else "প্রদান/দিলাম", col2End - 6f, y, redPaint)
                canvas.drawText(if (isEnglish) "Total Paid" else "মোট প্রদেয়", col3End - 6f, y, rightBoldPaint)
                y += 8f
                canvas.drawLine(margin, y, col3End, y, linePaint)
            }

            drawHeader()

            for (adv in ordered) {
                if (y > pageHeight - 84f) {
                    pdf.finishPage(page)
                    pageNumber++
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                    canvas = page.canvas
                    y = 40f
                    drawHeader()
                }
                val rowTop = y
                val rowHeight = 40f
                canvas.drawRect(col1End, rowTop, col2End, rowTop + rowHeight, debitBgPaint)

                canvas.drawText(BengaliFormat.formatCompactDateTime(adv.timestamp), margin + 4f, rowTop + 13f, greenLeftPaint)
                canvas.drawText(if (isEnglish) "Advance Given" else "অ্যাডভান্স প্রদান", margin + 4f, rowTop + 26f, boldPaint)
                val desc = adv.note.ifBlank { if (isEnglish) "Salary Advance" else "বেতন অ্যাডভান্স" }
                val shortDesc = if (desc.length > 40) desc.take(39) + "…" else desc
                canvas.drawText(shortDesc, margin + 4f, rowTop + 37f, mutedPaint)

                canvas.drawText(BengaliFormat.formatNumber(adv.amount), col2End - 6f, rowTop + 25f, redPaint)
                canvas.drawText(BengaliFormat.formatTaka(runningMap[adv.id] ?: adv.amount), col3End - 6f, rowTop + 25f, rightBoldPaint)

                y += rowHeight
                canvas.drawLine(margin, y, col3End, y, linePaint)
            }

            y += 18f
            canvas.drawText(if (isEnglish) "Total" else "মোট", margin + 4f, y, boldPaint)
            canvas.drawText(BengaliFormat.formatNumber(totalAdv), col2End - 6f, y, redPaint)
            canvas.drawText(BengaliFormat.formatTaka(totalAdv), col3End - 6f, y, rightBoldPaint)
            y += 20f
            canvas.drawText(
                "${if (isEnglish) "Net Salary Payable" else "সব হিসাব শেষে মোট প্রদেয়"}: ${BengaliFormat.formatTaka(netPayable)}",
                margin + 4f,
                y,
                boldPaint
            )

            pdf.finishPage(page)
            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                pdf.writeTo(out)
            }
            pdf.close()
            true
        } catch (_: Exception) {
            false
        }
    }

    data class LoanPdfRow(
        val timestamp: Long,
        val isReturned: Boolean,
        val amount: Double,
        val note: String,
        val runningBalance: Double
    )

    fun buildLoanStatementShareText(
        shopName: String,
        shopPhone: String,
        partyName: String,
        rows: List<LoanPdfRow>,
        totalGiven: Double,
        totalReturned: Double,
        netBalance: Double,
        isEnglish: Boolean = false
    ): String = buildString {
        appendLine("📒 ${if (isEnglish) "Money Lent Statement" else "টাকা ধারের বিবরণ"} — $partyName")
        appendLine(shopName)
        if (shopPhone.isNotBlank()) appendLine("${if (isEnglish) "Phone" else "ফোন"}: ${BengaliFormat.toEnglishDigits(shopPhone)}")
        appendLine("-----------------------------")
        rows.sortedByDescending { it.timestamp }.forEach { r ->
            val kind = if (r.isReturned) {
                if (isEnglish) "Returned" else "ফেরত পেলাম"
            } else {
                if (isEnglish) "Lent" else "ধার দিলাম"
            }
            val sign = if (r.isReturned) "-" else "+"
            val notePart = if (r.note.isNotBlank()) " (${r.note})" else ""
            appendLine("${BengaliFormat.formatCompactDate(r.timestamp)} • $kind: $sign${BengaliFormat.formatTaka(r.amount)}$notePart")
        }
        appendLine("-----------------------------")
        appendLine("${if (isEnglish) "Total Lent" else "মোট ধার দিয়েছি"}: ${BengaliFormat.formatTaka(totalGiven)}")
        if (totalReturned > 0.005) {
            appendLine("${if (isEnglish) "Total Returned" else "মোট ফেরত পেয়েছি"}: ${BengaliFormat.formatTaka(totalReturned)}")
        }
        appendLine("${if (isEnglish) "Net Balance" else "মোট পাওনা"}: ${BengaliFormat.formatTaka(netBalance)}")
    }

    fun writeLoanStatementPdf(
        context: Context,
        outputUri: Uri,
        shopName: String,
        shopPhone: String,
        shopAddress: String,
        partyName: String,
        rows: List<LoanPdfRow>,
        totalGiven: Double,
        totalReturned: Double,
        netBalance: Double,
        isEnglish: Boolean = false
    ): Boolean {
        return try {
            val baseTypeface = ResourcesCompat.getFont(context, R.font.hind_siliguri) ?: Typeface.DEFAULT
            val pdf = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            val margin = 32f

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 18f
                color = Color.parseColor("#A93750")
            }
            val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 11.5f
                color = Color.parseColor("#2D141C")
            }
            val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = baseTypeface
                textSize = 9.5f
                color = Color.parseColor("#70505A")
            }
            val greenLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = baseTypeface
                textSize = 9.5f
                color = Color.parseColor("#1E8E5A")
            }
            val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 10.5f
                color = Color.parseColor("#C44D66")
                textAlign = Paint.Align.RIGHT
            }
            val greenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 10.5f
                color = Color.parseColor("#1E8E5A")
                textAlign = Paint.Align.RIGHT
            }
            val rightBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(baseTypeface, Typeface.BOLD)
                textSize = 10.5f
                color = Color.parseColor("#2D141C")
                textAlign = Paint.Align.RIGHT
            }
            val linePaint = Paint().apply {
                color = Color.parseColor("#EFD4DB")
                strokeWidth = 1f
            }
            val roseBgPaint = Paint().apply { color = Color.parseColor("#FFF6F8") }
            val debitBgPaint = Paint().apply { color = Color.parseColor("#FDECEF") }
            val creditBgPaint = Paint().apply { color = Color.parseColor("#EBF8F0") }

            var pageNumber = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            var canvas = page.canvas
            var y = 40f

            val col1End = margin + 235f
            val col2End = col1End + 95f
            val col3End = col2End + 95f
            val col4End = pageWidth - margin

            fun drawHeader() {
                canvas.drawText(shopName, margin, y, titlePaint)
                y += 16f
                val sub = listOf(shopAddress.trim(), BengaliFormat.toEnglishDigits(shopPhone.trim()))
                    .filter { it.isNotBlank() }
                    .joinToString(" | ")
                if (sub.isNotBlank()) {
                    canvas.drawText(sub, margin, y, mutedPaint)
                    y += 14f
                }
                canvas.drawLine(margin, y, col4End, y, linePaint)
                y += 18f

                canvas.drawRect(margin, y - 12f, col4End, y + 36f, roseBgPaint)
                canvas.drawText(partyName, margin + 8f, y + 6f, boldPaint)
                canvas.drawText(
                    if (isEnglish) "Money Lent Statement (${rows.size} entries)"
                    else "টাকা ধারের স্টেটমেন্ট (${BengaliFormat.toBengaliDigits(rows.size)}টি এন্ট্রি)",
                    margin + 8f,
                    y + 23f,
                    mutedPaint
                )
                val balLabel = when {
                    netBalance > 0.005 -> "${if (isEnglish) "Net Lent" else "মোট পাওনা"}: ${BengaliFormat.formatTaka(netBalance)}"
                    netBalance < -0.005 -> "${if (isEnglish) "Extra Returned" else "অতিরিক্ত ফেরত"}: ${BengaliFormat.formatTaka(-netBalance)}"
                    else -> if (isEnglish) "Settled: ৳ 0" else "পরিশোধিত: ৳ ০"
                }
                canvas.drawText(
                    balLabel,
                    col4End - 8f,
                    y + 13f,
                    if (netBalance > 0.005) redPaint else greenPaint
                )
                y += 50f

                canvas.drawLine(margin, y, col4End, y, linePaint)
                y += 16f
                canvas.drawText(if (isEnglish) "Date & Note" else "তারিখ ও নোট", margin + 4f, y, boldPaint)
                canvas.drawText(if (isEnglish) "Lent" else "ধার দিলাম", col2End - 6f, y, redPaint)
                canvas.drawText(if (isEnglish) "Returned" else "ফেরত পেলাম", col3End - 6f, y, greenPaint)
                canvas.drawText(if (isEnglish) "Balance" else "ব্যালেন্স", col4End - 6f, y, rightBoldPaint)
                y += 8f
                canvas.drawLine(margin, y, col4End, y, linePaint)
            }

            drawHeader()

            val ordered = rows.sortedByDescending { it.timestamp }
            for (r in ordered) {
                if (y > pageHeight - 72f) {
                    pdf.finishPage(page)
                    pageNumber++
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                    canvas = page.canvas
                    y = 40f
                    drawHeader()
                }
                val rowTop = y
                val rowHeight = 42f
                canvas.drawRect(col1End, rowTop, col2End, rowTop + rowHeight, debitBgPaint)
                canvas.drawRect(col2End, rowTop, col3End, rowTop + rowHeight, creditBgPaint)

                canvas.drawText(BengaliFormat.formatCompactDateTime(r.timestamp), margin + 4f, rowTop + 13f, greenLeftPaint)
                val typeLabel = if (r.isReturned) {
                    if (isEnglish) "Returned" else "ফেরত পেলাম"
                } else {
                    if (isEnglish) "Money Lent" else "ধার দিলাম"
                }
                canvas.drawText(typeLabel, margin + 4f, rowTop + 26f, boldPaint)
                val shortNote = if (r.note.length > 34) r.note.take(33) + "…" else r.note
                if (shortNote.isNotBlank()) {
                    canvas.drawText(shortNote, margin + 4f, rowTop + 37f, mutedPaint)
                }

                if (!r.isReturned && r.amount > 0.005) {
                    canvas.drawText(BengaliFormat.formatNumber(r.amount), col2End - 6f, rowTop + 25f, redPaint)
                }
                if (r.isReturned && r.amount > 0.005) {
                    canvas.drawText(BengaliFormat.formatNumber(r.amount), col3End - 6f, rowTop + 25f, greenPaint)
                }
                canvas.drawText(
                    BengaliFormat.formatTaka(r.runningBalance),
                    col4End - 6f,
                    rowTop + 25f,
                    if (r.runningBalance > 0.005) redPaint else greenPaint
                )

                y += rowHeight
                canvas.drawLine(margin, y, col4End, y, linePaint)
            }

            y += 18f
            canvas.drawText(if (isEnglish) "Total" else "মোট", margin + 4f, y, boldPaint)
            canvas.drawText(BengaliFormat.formatNumber(totalGiven), col2End - 6f, y, redPaint)
            canvas.drawText(BengaliFormat.formatNumber(totalReturned), col3End - 6f, y, greenPaint)
            canvas.drawText(BengaliFormat.formatTaka(netBalance), col4End - 6f, y, rightBoldPaint)

            pdf.finishPage(page)
            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                pdf.writeTo(out)
            }
            pdf.close()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun printHtml(context: Context, jobName: String, html: String) {
        val webView = WebView(context)
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                val adapter = webView.createPrintDocumentAdapter(jobName)
                printManager?.print(jobName, adapter, PrintAttributes.Builder().build())
            }
        }
        webView.loadDataWithBaseURL(null, html, "text/HTML", "UTF-8", null)
    }

    private fun escapeHtml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }
}
