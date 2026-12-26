package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.data.local.CustomerEntity
import com.example.data.local.ProductEntity
import com.example.data.local.SaleEntity
import com.example.data.local.ShopSettings
import java.io.File
import java.io.FileOutputStream

object PdfCsvExporter {

    private fun exportsDir(context: Context): File {
        return File(context.cacheDir, "exports").apply { mkdirs() }
    }

    private fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    private fun csvEscape(value: String): String {
        val clean = value.replace("\"", "\"\"")
        return "\"$clean\""
    }

    fun exportCustomersCsv(context: Context, customers: List<CustomerEntity>) {
        val file = File(exportsDir(context), "customers_report_${System.currentTimeMillis()}.csv")
        val sb = StringBuilder()
        sb.append('\uFEFF') // UTF-8 BOM for proper Bengali rendering in Excel
        sb.appendLine("নাম,ফোন,ঠিকানা,বর্তমান বাকি,ক্রেডিট লিমিট")
        customers.forEach { c ->
            sb.appendLine(
                listOf(
                    csvEscape(c.name),
                    csvEscape(c.phone),
                    csvEscape(c.address),
                    c.currentBalance.toString(),
                    c.creditLimit.toString()
                ).joinToString(",")
            )
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
        shareFile(context, file, "text/csv", "কাস্টমার তালিকা Excel/CSV শেয়ার করুন")
    }

    fun exportProductsCsv(context: Context, products: List<ProductEntity>) {
        val file = File(exportsDir(context), "products_stock_${System.currentTimeMillis()}.csv")
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.appendLine("পণ্যের নাম,ক্যাটাগরি,ব্র্যান্ড,বারকোড,কেনা দাম,খুচরা দাম,পাইকারি দাম,স্টক,একক")
        products.forEach { p ->
            sb.appendLine(
                listOf(
                    csvEscape(p.name),
                    csvEscape(p.category),
                    csvEscape(p.brand),
                    csvEscape(p.barcode),
                    p.purchasePrice.toString(),
                    p.sellingPrice.toString(),
                    p.wholesalePrice.toString(),
                    p.stock.toString(),
                    csvEscape(p.stockUnit)
                ).joinToString(",")
            )
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
        shareFile(context, file, "text/csv", "পণ্যের স্টক Excel/CSV শেয়ার করুন")
    }

    fun exportSalesCsv(context: Context, sales: List<SaleEntity>) {
        val file = File(exportsDir(context), "sales_report_${System.currentTimeMillis()}.csv")
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.appendLine("ইনভয়েস,কাস্টমার,মোট বিল,পরিশোধ,বাকি,বিবরণ,তারিখ")
        sales.forEach { s ->
            sb.appendLine(
                listOf(
                    csvEscape(s.invoiceNo),
                    csvEscape(s.customerName),
                    s.grandTotal.toString(),
                    s.paidAmount.toString(),
                    s.dueAmount.toString(),
                    csvEscape(s.itemsSummary),
                    csvEscape(BengaliFormat.formatDateTime(s.timestamp))
                ).joinToString(",")
            )
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
        shareFile(context, file, "text/csv", "বিক্রির রিপোর্ট Excel/CSV শেয়ার করুন")
    }

    fun exportTablePdf(
        context: Context,
        title: String,
        subtitle: String,
        lines: List<String>,
        filePrefix: String = "report"
    ) {
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val doc = PdfDocument()

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 18f
            isFakeBoldText = true
        }
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 11f
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 11f
        }
        val linePaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 1f
        }

        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas = page.canvas
        var y = 48f

        canvas.drawText(title, margin, y, titlePaint)
        y += 18f
        canvas.drawText(subtitle, margin, y, subPaint)
        y += 12f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 22f

        for (row in lines) {
            if (y > pageHeight - 48f) {
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = 48f
            }
            val safeRow = if (row.length > 95) row.take(92) + "..." else row
            canvas.drawText(safeRow, margin, y, bodyPaint)
            y += 18f
        }

        doc.finishPage(page)
        val file = File(exportsDir(context), "${filePrefix}_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        shareFile(context, file, "application/pdf", "$title শেয়ার করুন")
    }

    fun shareSaleReceiptPdf(context: Context, settings: ShopSettings, sale: SaleEntity) {
        val lines = buildList {
            add("ইনভয়েস নং: ${sale.invoiceNo}")
            add("তারিখ: ${BengaliFormat.formatDateTime(sale.timestamp)}")
            add("কাস্টমার: ${sale.customerName}${if (sale.customerPhone.isNotBlank()) " (${sale.customerPhone})" else ""}")
            add("------------------------------------------------------------")
            add("পণ্য: ${sale.itemsSummary}")
            add("------------------------------------------------------------")
            add("সাবটোটাল: ${BengaliFormat.formatTaka(sale.subtotal)}")
            if (sale.discount > 0) add("ছাড়: ${BengaliFormat.formatTaka(sale.discount)}")
            add("সর্বমোট বিল: ${BengaliFormat.formatTaka(sale.grandTotal)}")
            add("পরিশোধিত: ${BengaliFormat.formatTaka(sale.paidAmount)}")
            add("বাকি: ${BengaliFormat.formatTaka(sale.dueAmount)}")
            add("")
            add("আমাদের সাথে লেনদেনের জন্য আন্তরিক ধন্যবাদ!")
        }
        val subtitle = listOfNotNull(
            settings.shopPhone.takeIf { it.isNotBlank() }?.let { "ফোন: $it" },
            settings.shopAddress.takeIf { it.isNotBlank() }
        ).joinToString(" • ").ifBlank { "ডিজিটাল ক্যাশ মেমো" }

        exportTablePdf(
            context = context,
            title = settings.shopName.ifBlank { "CashFlow" },
            subtitle = subtitle,
            lines = lines,
            filePrefix = "receipt_${sale.invoiceNo}"
        )
    }
}
