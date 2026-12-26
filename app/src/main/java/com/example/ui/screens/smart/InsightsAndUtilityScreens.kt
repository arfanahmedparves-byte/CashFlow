package com.example.ui.screens.smart

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.ScannedReceiptResult
import com.example.data.local.*
import com.example.ui.components.DragonCard
import com.example.ui.components.DragonSubTopBar
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.LocalDragonColors
import com.example.ui.viewmodel.ReceiptScanUiState
import com.example.util.BengaliFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ==================== 1. AI Receipt / Memo Scanner Screen ====================
@Composable
fun ReceiptScannerScreen(
    scanState: ReceiptScanUiState,
    onScanBitmap: (Bitmap) -> Unit,
    onImportResult: (ScannedReceiptResult) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current
    val scope = rememberCoroutineScope()
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    // Zero-permission Android Photo Picker (Google Play policy compliant)
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            val raw = BitmapFactory.decodeStream(stream)
                            if (raw != null && (raw.width > 1280 || raw.height > 1280)) {
                                val scale = 1280f / maxOf(raw.width, raw.height)
                                Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt(), (raw.height * scale).toInt(), true)
                            } else raw
                        }
                    }.getOrNull()
                }
                if (bmp != null) {
                    previewBitmap = bmp
                    onScanBitmap(bmp)
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        DragonSubTopBar(
            title = "AI রসিদ / মেমো স্ক্যানার",
            subtitle = "ছবি থেকে পণ্য ও হিসাব অটো পড়ুন",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                DragonCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (previewBitmap != null) {
                            Image(
                                bitmap = previewBitmap!!.asImageBitmap(),
                                contentDescription = "নির্বাচিত মেমোর ছবি",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(210.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        } else {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Filled.DocumentScanner,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(44.dp)
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text("রসিদ, ক্যাশ মেমো বা সাপ্লায়ার বিল বাছাই করুন", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }

                        Button(
                            onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            enabled = scanState !is ReceiptScanUiState.Scanning,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pick_receipt_photo_btn")
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("গ্যালারি থেকে মেমোর ছবি দিন")
                        }
                    }
                }
            }

            when (scanState) {
                is ReceiptScanUiState.Idle -> {
                    item {
                        Text(
                            "বাংলা বা ইংরেজি হাতে লেখা ও প্রিন্ট করা মেমো থেকে পণ্যের নাম, পরিমাণ, দর ও মোট হিসাব স্বয়ংক্রিয়ভাবে বের করে সরাসরি ক্রয় ও স্টকে যোগ করা যাবে।",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.mutedText
                        )
                    }
                }
                is ReceiptScanUiState.Scanning -> {
                    item {
                        DragonCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                Column {
                                    Text("রসিদ বিশ্লেষণ করা হচ্ছে...", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("পণ্য ও হিসাব পড়া হচ্ছে, অনুগ্রহ করে একটু অপেক্ষা করুন।", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                                }
                            }
                        }
                    }
                }
                is ReceiptScanUiState.Error -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.danger.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, ext.danger.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("স্ক্যান সম্পন্ন হয়নি", fontWeight = FontWeight.Bold, color = ext.danger)
                                Text(scanState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                                TextButton(onClick = onClear) { Text("বন্ধ করুন") }
                            }
                        }
                    }
                }
                is ReceiptScanUiState.Success -> {
                    val res = scanState.result
                    item {
                        DragonCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = ext.success)
                                    Spacer(Modifier.width(8.dp))
                                    Text("স্ক্যান সফল হয়েছে", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                }
                                if (res.partyName.isNotBlank()) {
                                    Text("পার্টি / দোকান: ${res.partyName}", style = MaterialTheme.typography.bodyMedium)
                                }
                                if (res.dateText.isNotBlank()) {
                                    Text("তারিখ: ${res.dateText}", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                                }
                                HorizontalDivider()
                                if (res.items.isEmpty()) {
                                    Text("কোনো আলাদা পণ্য তালিকা পাওয়া যায়নি।", color = ext.mutedText)
                                } else {
                                    res.items.forEach { item ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                "${item.name} (${BengaliFormat.formatNumber(item.quantity)} × ${BengaliFormat.formatTaka(item.unitPrice)})",
                                                style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                BengaliFormat.formatTaka(item.lineTotal),
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider()
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("সর্বমোট বিল", fontWeight = FontWeight.Bold)
                                    Text(BengaliFormat.formatTaka(res.grandTotal), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                }
                                if (res.paidAmount > 0 || res.dueAmount > 0) {
                                    Text(
                                        "পরিশোধ: ${BengaliFormat.formatTaka(res.paidAmount)}  •  বাকি: ${BengaliFormat.formatTaka(res.dueAmount)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.mutedText
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Button(
                                    onClick = { onImportResult(res) },
                                    enabled = res.items.isNotEmpty(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Filled.AddShoppingCart, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("ক্রয় ও স্টকে যুক্ত করুন")
                                }
                                TextButton(onClick = onClear, modifier = Modifier.align(Alignment.End)) {
                                    Text("বাতিল করুন")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ==================== 2. Weekly / Monthly Auto Business Report Card ====================
@Composable
fun BusinessReportScreen(
    shopName: String,
    sales: List<SaleEntity>,
    purchases: List<PurchaseEntity>,
    ledgerEntries: List<LedgerEntryEntity>,
    paymentBreakdowns: List<PaymentBreakdownEntity>,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current
    val now = remember { System.currentTimeMillis() }
    val dayMs = 24L * 60L * 60L * 1000L

    val thisWeekSales = remember(sales, now) { sales.filter { it.timestamp >= now - 7 * dayMs }.sumOf { it.grandTotal } }
    val lastWeekSales = remember(sales, now) { sales.filter { it.timestamp in (now - 14 * dayMs) until (now - 7 * dayMs) }.sumOf { it.grandTotal } }
    val thisMonthSales = remember(sales, now) { sales.filter { it.timestamp >= now - 30 * dayMs }.sumOf { it.grandTotal } }
    val lastMonthSales = remember(sales, now) { sales.filter { it.timestamp in (now - 60 * dayMs) until (now - 30 * dayMs) }.sumOf { it.grandTotal } }
    val thisMonthPurchase = remember(purchases, now) { purchases.filter { it.timestamp >= now - 30 * dayMs }.sumOf { it.totalCost } }
    val thisMonthCollection = remember(ledgerEntries, now) {
        ledgerEntries.filter { it.timestamp >= now - 30 * dayMs && it.type == LedgerType.PAYMENT.name }.sumOf { it.depositAmount }
    }

    val topProducts = remember(sales, now) {
        val counts = mutableMapOf<String, Double>()
        sales.filter { it.timestamp >= now - 30 * dayMs }.forEach { sale ->
            LineItemDto.fromJson(sale.itemsJson).forEach { li ->
                counts[li.productName] = (counts[li.productName] ?: 0.0) + li.total
            }
        }
        counts.entries.sortedByDescending { it.value }.take(5)
    }

    val cashMix = remember(paymentBreakdowns, now) { paymentBreakdowns.filter { it.timestamp >= now - 30 * dayMs && it.direction == "IN" }.sumOf { it.cashAmount } }
    val bkashMix = remember(paymentBreakdowns, now) { paymentBreakdowns.filter { it.timestamp >= now - 30 * dayMs && it.direction == "IN" }.sumOf { it.bkashAmount } }
    val nagadMix = remember(paymentBreakdowns, now) { paymentBreakdowns.filter { it.timestamp >= now - 30 * dayMs && it.direction == "IN" }.sumOf { it.nagadAmount } }
    val bankMix = remember(paymentBreakdowns, now) { paymentBreakdowns.filter { it.timestamp >= now - 30 * dayMs && it.direction == "IN" }.sumOf { it.bankAmount } }

    fun shareReport() {
        val text = buildString {
            appendLine("📊 $shopName — ব্যবসার রিপোর্ট কার্ড")
            appendLine("━━━━━━━━━━━━━━")
            appendLine("গত ৭ দিনের বিক্রি: ${BengaliFormat.formatTaka(thisWeekSales)} (আগের সপ্তাহ: ${BengaliFormat.formatTaka(lastWeekSales)})")
            appendLine("গত ৩০ দিনের বিক্রি: ${BengaliFormat.formatTaka(thisMonthSales)} (আগের মাস: ${BengaliFormat.formatTaka(lastMonthSales)})")
            appendLine("৩০ দিনের ক্রয়: ${BengaliFormat.formatTaka(thisMonthPurchase)}")
            appendLine("৩০ দিনের বাকি আদায়: ${BengaliFormat.formatTaka(thisMonthCollection)}")
            if (topProducts.isNotEmpty()) {
                appendLine()
                appendLine("সেরা পণ্য:")
                topProducts.forEachIndexed { idx, e ->
                    appendLine("${idx + 1}. ${e.key} — ${BengaliFormat.formatTaka(e.value)}")
                }
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "রিপোর্ট শেয়ার করুন"))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        DragonSubTopBar(
            title = "ব্যবসার রিপোর্ট কার্ড",
            subtitle = "সাপ্তাহিক ও মাসিক তুলনামূলক বিশ্লেষণ",
            onBack = onBack,
            actions = {
                IconButton(onClick = { shareReport() }, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Filled.Share, contentDescription = "রিপোর্ট শেয়ার করুন", tint = Color.White)
                }
            }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                DragonCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("সাপ্তাহিক বিক্রি তুলনা", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MiniMetricTile("এই সপ্তাহ", BengaliFormat.formatTaka(thisWeekSales), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                            MiniMetricTile("গত সপ্তাহ", BengaliFormat.formatTaka(lastWeekSales), ext.mutedText, Modifier.weight(1f))
                        }
                        val diff = thisWeekSales - lastWeekSales
                        Text(
                            if (diff >= 0) "গত সপ্তাহের চেয়ে ${BengaliFormat.formatTaka(diff)} বেশি বিক্রি" else "গত সপ্তাহের চেয়ে ${BengaliFormat.formatTaka(-diff)} কম বিক্রি",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (diff >= 0) ext.success else ext.danger,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            item {
                DragonCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("মাসিক সারসংক্ষেপ (৩০ দিন)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MiniMetricTile("মাসিক বিক্রি", BengaliFormat.formatTaka(thisMonthSales), Color(0xFF0D9488), Modifier.weight(1f))
                            MiniMetricTile("আগের মাস", BengaliFormat.formatTaka(lastMonthSales), ext.mutedText, Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MiniMetricTile("মোট ক্রয়", BengaliFormat.formatTaka(thisMonthPurchase), Color(0xFFD97706), Modifier.weight(1f))
                            MiniMetricTile("বাকি আদায়", BengaliFormat.formatTaka(thisMonthCollection), ext.success, Modifier.weight(1f))
                        }
                    }
                }
            }

            item {
                DragonCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("সেরা বিক্রি হওয়া পণ্য (৩০ দিন)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (topProducts.isEmpty()) {
                            Text("গত ৩০ দিনে কোনো POS বিক্রির তথ্য নেই।", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                        } else {
                            topProducts.forEachIndexed { idx, entry ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("${BengaliFormat.toBengaliDigits(idx + 1)}. ${entry.key}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text(BengaliFormat.formatTaka(entry.value), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }

            item {
                DragonCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("পেমেন্ট মাধ্যম (৩০ দিন)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MiniMetricTile("ক্যাশ", BengaliFormat.formatTaka(cashMix), Color(0xFF059669), Modifier.weight(1f))
                            MiniMetricTile("বিকাশ", BengaliFormat.formatTaka(bkashMix), Color(0xFFE11D48), Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MiniMetricTile("নগদ (MFS)", BengaliFormat.formatTaka(nagadMix), Color(0xFFEA580C), Modifier.weight(1f))
                            MiniMetricTile("ব্যাংক", BengaliFormat.formatTaka(bankMix), Color(0xFF2563EB), Modifier.weight(1f))
                        }
                    }
                }
            }

            item {
                Button(onClick = { shareReport() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("হোয়াটসঅ্যাপ / মেসেজে রিপোর্ট শেয়ার করুন")
                }
            }
        }
    }
}

// ==================== 3. 30-Day Recycle Bin (Trash) Screen ====================
@Composable
fun RecycleBinScreen(
    trashItems: List<TrashItemEntity>,
    onBack: () -> Unit,
    onRestore: (TrashItemEntity) -> Unit,
    onDeletePermanently: (Long) -> Unit,
    onEmptyTrash: () -> Unit
) {
    val ext = LocalDragonColors.current
    var showEmptyConfirm by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        DragonSubTopBar(
            title = "৩০ দিনের রিসাইকেল বিন",
            subtitle = "ভুল করে মুছে যাওয়া তথ্য পুনরুদ্ধার করুন",
            onBack = onBack,
            actions = {
                if (trashItems.isNotEmpty()) {
                    IconButton(onClick = { showEmptyConfirm = true }, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = "সব মুছুন", tint = Color.White)
                    }
                }
            }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (trashItems.isEmpty()) {
                item {
                    EmptyStateView(
                        icon = Icons.Filled.RestoreFromTrash,
                        title = "রিসাইকেল বিন খালি",
                        subtitle = "কোনো কাস্টমার, পণ্য, অর্ডার, স্টাফ বা নোট মুছলে এখানে ৩০ দিন সংরক্ষিত থাকে।"
                    )
                }
            } else {
                items(trashItems, key = { it.id }) { item ->
                    val elapsedDays = ((System.currentTimeMillis() - item.deletedAtMillis) / (24L * 60L * 60L * 1000L)).toInt()
                    val leftDays = (30 - elapsedDays).coerceAtLeast(1)
                    val typeLabel = when (item.entityType) {
                        TrashEntityType.CUSTOMER -> "কাস্টমার"
                        TrashEntityType.PRODUCT -> "পণ্য"
                        TrashEntityType.ORDER -> "অর্ডার"
                        TrashEntityType.STAFF -> "স্টাফ"
                        else -> "নোট"
                    }
                    DragonCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "$typeLabel • ${BengaliFormat.toBengaliDigits(leftDays)} দিন বাকি",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(item.displayTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                if (item.subtitle.isNotBlank()) {
                                    Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                                }
                            }
                            TextButton(onClick = { onRestore(item) }) {
                                Text("ফিরিয়ে আনুন", fontWeight = FontWeight.Bold)
                            }
                            IconButton(
                                onClick = { onDeletePermanently(item.id) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Filled.DeleteForever, contentDescription = "স্থায়ীভাবে মুছুন", tint = ext.danger)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            title = { Text("রিসাইকেল বিন খালি করবেন?") },
            text = { Text("সকল আইটেম স্থায়ীভাবে মুছে যাবে এবং আর ফিরিয়ে আনা যাবে না।") },
            confirmButton = {
                Button(
                    onClick = {
                        onEmptyTrash()
                        showEmptyConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger)
                ) { Text("খালি করুন") }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyConfirm = false }) { Text("বাতিল") }
            }
        )
    }
}

// ==================== Shared Mini Metric Tile ====================
@Composable
internal fun MiniMetricTile(
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = tint.copy(alpha = 0.1f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

