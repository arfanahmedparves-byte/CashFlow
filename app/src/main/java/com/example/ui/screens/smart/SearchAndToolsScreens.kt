package com.example.ui.screens.smart

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.ui.components.DragonCard
import com.example.ui.components.DragonSubTopBar
import com.example.ui.components.EmptyStateView
import com.example.ui.navigation.Routes
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import com.example.util.MarketReminderScheduler
import com.example.util.PdfCsvExporter
import com.example.util.ReminderNotificationHelper

// ==================== 1. Global Search Screen ====================
@Composable
fun GlobalSearchScreen(
    customers: List<CustomerEntity>,
    suppliers: List<SupplierEntity>,
    products: List<ProductEntity>,
    orders: List<OrderEntity>,
    sales: List<SaleEntity>,
    notes: List<BusinessNoteEntity>,
    staffList: List<StaffEntity>,
    onBack: () -> Unit,
    onOpenCustomer: (Long) -> Unit,
    onOpenProduct: (Long) -> Unit,
    onNavigate: (String) -> Unit
) {
    val ext = LocalDragonColors.current
    var query by remember { mutableStateOf("") }
    val q = query.trim()

    val matchedCustomers = remember(q, customers) {
        if (q.isEmpty()) emptyList() else customers.filter { it.name.contains(q, true) || it.phone.contains(q, true) }.take(8)
    }
    val matchedSuppliers = remember(q, suppliers) {
        if (q.isEmpty()) emptyList() else suppliers.filter { it.name.contains(q, true) || it.phone.contains(q, true) || it.companyName.contains(q, true) }.take(6)
    }
    val matchedProducts = remember(q, products) {
        if (q.isEmpty()) emptyList() else products.filter { it.name.contains(q, true) || it.barcode.contains(q, true) || it.category.contains(q, true) }.take(8)
    }
    val matchedOrders = remember(q, orders) {
        if (q.isEmpty()) emptyList() else orders.filter { it.orderNo.contains(q, true) || it.customerName.contains(q, true) || it.itemsSummary.contains(q, true) }.take(6)
    }
    val matchedSales = remember(q, sales) {
        if (q.isEmpty()) emptyList() else sales.filter { it.invoiceNo.contains(q, true) || it.customerName.contains(q, true) || it.itemsSummary.contains(q, true) }.take(6)
    }
    val matchedNotes = remember(q, notes) {
        if (q.isEmpty()) emptyList() else notes.filter { it.title.contains(q, true) || it.content.contains(q, true) }.take(6)
    }
    val matchedStaff = remember(q, staffList) {
        if (q.isEmpty()) emptyList() else staffList.filter { it.name.contains(q, true) || it.phone.contains(q, true) }.take(5)
    }
    val hasAny = matchedCustomers.isNotEmpty() || matchedSuppliers.isNotEmpty() || matchedProducts.isNotEmpty() ||
        matchedOrders.isNotEmpty() || matchedSales.isNotEmpty() || matchedNotes.isNotEmpty() || matchedStaff.isNotEmpty()

    Column(modifier = Modifier.fillMaxSize()) {
        DragonSubTopBar(
            title = "গ্লোবাল সার্চ",
            subtitle = "কাস্টমার, পণ্য, অর্ডার, বিল ও নোট একসাথে খুঁজুন",
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.CenterHorizontally)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("নাম, ফোন, বারকোড, ইনভয়েস বা নোট লিখুন...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Clear, contentDescription = "মুছুন")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .testTag("global_search_input")
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (q.isEmpty()) {
                    item {
                        EmptyStateView(
                            icon = Icons.Filled.Search,
                            title = "এক সার্চে সব খুঁজুন",
                            subtitle = "কাস্টমারের নাম/ফোন, পণ্যের বারকোড, অর্ডার নম্বর, ইনভয়েস বা নোট লিখে সাথে সাথে খুঁজে বের করুন।"
                        )
                    }
                } else if (!hasAny) {
                    item {
                        EmptyStateView(
                            icon = Icons.Filled.SearchOff,
                            title = "কোনো ফলাফল পাওয়া যায়নি",
                            subtitle = "“$q” দিয়ে কোনো তথ্য মেলেনি।"
                        )
                    }
                } else {
                    if (matchedCustomers.isNotEmpty()) {
                        item { SearchSectionTitle("কাস্টমার (${BengaliFormat.toBengaliDigits(matchedCustomers.size)})") }
                        items(matchedCustomers, key = { "c_${it.id}" }) { c ->
                            SearchResultCard(Icons.Filled.People, c.name, "${c.phone} • বাকি: ${BengaliFormat.formatTaka(c.currentBalance)}") {
                                onOpenCustomer(c.id)
                            }
                        }
                    }
                    if (matchedProducts.isNotEmpty()) {
                        item { SearchSectionTitle("পণ্য (${BengaliFormat.toBengaliDigits(matchedProducts.size)})") }
                        items(matchedProducts, key = { "p_${it.id}" }) { p ->
                            SearchResultCard(Icons.Filled.Inventory2, p.name, "দাম: ${BengaliFormat.formatTaka(p.sellingPrice)} • স্টক: ${BengaliFormat.formatNumber(p.stock)}") {
                                onOpenProduct(p.id)
                            }
                        }
                    }
                    if (matchedSuppliers.isNotEmpty()) {
                        item { SearchSectionTitle("সাপ্লায়ার (${BengaliFormat.toBengaliDigits(matchedSuppliers.size)})") }
                        items(matchedSuppliers, key = { "sup_${it.id}" }) { sp ->
                            SearchResultCard(Icons.Filled.Store, sp.name, sp.phone.ifBlank { sp.companyName }) {
                                onNavigate(Routes.SUPPLIERS)
                            }
                        }
                    }
                    if (matchedOrders.isNotEmpty()) {
                        item { SearchSectionTitle("অর্ডার (${BengaliFormat.toBengaliDigits(matchedOrders.size)})") }
                        items(matchedOrders, key = { "ord_${it.id}" }) { o ->
                            SearchResultCard(Icons.Filled.ShoppingBag, "${o.orderNo} — ${o.customerName}", BengaliFormat.formatTaka(o.totalAmount)) {
                                onNavigate(Routes.ORDERS)
                            }
                        }
                    }
                    if (matchedSales.isNotEmpty()) {
                        item { SearchSectionTitle("বিক্রি ইনভয়েস (${BengaliFormat.toBengaliDigits(matchedSales.size)})") }
                        items(matchedSales, key = { "s_${it.id}" }) { sl ->
                            SearchResultCard(Icons.Filled.Receipt, "${sl.invoiceNo} — ${sl.customerName}", BengaliFormat.formatTaka(sl.grandTotal)) {
                                onNavigate(Routes.printer(sl.id))
                            }
                        }
                    }
                    if (matchedNotes.isNotEmpty()) {
                        item { SearchSectionTitle("নোট (${BengaliFormat.toBengaliDigits(matchedNotes.size)})") }
                        items(matchedNotes, key = { "n_${it.id}" }) { n ->
                            SearchResultCard(Icons.Filled.EditNote, n.title.ifBlank { "নোট" }, n.content.take(60)) {
                                onNavigate(Routes.BUSINESS_NOTES)
                            }
                        }
                    }
                    if (matchedStaff.isNotEmpty()) {
                        item { SearchSectionTitle("স্টাফ (${BengaliFormat.toBengaliDigits(matchedStaff.size)})") }
                        items(matchedStaff, key = { "st_${it.id}" }) { st ->
                            SearchResultCard(Icons.Filled.Badge, st.name, "${st.role} • ${st.phone}") {
                                onNavigate(Routes.STAFF)
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun SearchSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
    )
}

@Composable
private fun SearchResultCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val ext = LocalDragonColors.current
    DragonCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ext.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = ext.mutedText)
        }
    }
}

// ==================== 2. Excel / PDF Export & Receipt Share Center ====================
@Composable
fun ExportCenterScreen(
    settings: ShopSettings,
    customers: List<CustomerEntity>,
    products: List<ProductEntity>,
    sales: List<SaleEntity>,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current

    Column(modifier = Modifier.fillMaxSize()) {
        DragonSubTopBar(
            title = "PDF ও Excel এক্সপোর্ট / রসিদ",
            subtitle = "রিপোর্ট ফাইল সেভ ও গ্রাহককে রসিদ শেয়ার করুন",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text("এক ক্লিকে Excel (CSV) এক্সপোর্ট", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            item {
                ExportActionCard("কাস্টমার খাতা তালিকা (Excel/CSV)", "${BengaliFormat.toBengaliDigits(customers.size)} জন কাস্টমার", Icons.Filled.TableChart, Color(0xFF059669)) {
                    PdfCsvExporter.exportCustomersCsv(context, customers)
                }
            }
            item {
                ExportActionCard("পণ্যের স্টক তালিকা (Excel/CSV)", "${BengaliFormat.toBengaliDigits(products.size)} টি পণ্য", Icons.Filled.Inventory2, Color(0xFF2563EB)) {
                    PdfCsvExporter.exportProductsCsv(context, products)
                }
            }
            item {
                ExportActionCard("বিক্রির সম্পূর্ণ রিপোর্ট (Excel/CSV)", "${BengaliFormat.toBengaliDigits(sales.size)} টি ইনভয়েস", Icons.Filled.PointOfSale, Color(0xFF7C3AED)) {
                    PdfCsvExporter.exportSalesCsv(context, sales)
                }
            }

            item {
                Text("এক ক্লিকে PDF রিপোর্ট", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            }
            item {
                ExportActionCard("কাস্টমার বাকি PDF রিপোর্ট", "দোকানের নামসহ প্রিন্টযোগ্য PDF", Icons.Filled.PictureAsPdf, Color(0xFFDC2626)) {
                    val lines = customers.map { "${it.name} (${it.phone}) — বাকি: ${BengaliFormat.formatTaka(it.currentBalance)}" }
                    PdfCsvExporter.exportTablePdf(context, "${settings.shopName} — কাস্টমার খাতা", "মোট কাস্টমার: ${customers.size}", lines, "customers_pdf")
                }
            }
            item {
                ExportActionCard("পণ্যের স্টক PDF রিপোর্ট", "দাম ও বর্তমান মজুদসহ PDF", Icons.Filled.PictureAsPdf, Color(0xFFD97706)) {
                    val lines = products.map { "${it.name} — স্টক: ${BengaliFormat.formatNumber(it.stock)} ${it.stockUnit} • দর: ${BengaliFormat.formatTaka(it.sellingPrice)}" }
                    PdfCsvExporter.exportTablePdf(context, "${settings.shopName} — স্টক রিপোর্ট", "মোট পণ্য: ${products.size}", lines, "stock_pdf")
                }
            }

            item {
                Text("সাম্প্রতিক বিক্রির অটো PDF রসিদ শেয়ার", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            }
            if (sales.isEmpty()) {
                item { Text("এখনো কোনো বিক্রি রেকর্ড হয়নি।", color = ext.mutedText) }
            } else {
                items(sales.take(15), key = { "rc_${it.id}" }) { sale ->
                    DragonCard(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${sale.invoiceNo} — ${sale.customerName}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "${BengaliFormat.formatTaka(sale.grandTotal)} • ${BengaliFormat.formatDateTime(sale.timestamp)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText
                                )
                            }
                            FilledTonalButton(onClick = { PdfCsvExporter.shareSaleReceiptPdf(context, settings, sale) }) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("PDF")
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun ExportActionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    val ext = LocalDragonColors.current
    DragonCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(shape = RoundedCornerShape(12.dp), color = tint.copy(alpha = 0.14f), modifier = Modifier.size(44.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = tint)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
            }
            Icon(Icons.Filled.FileDownload, contentDescription = "এক্সপোর্ট", tint = tint)
        }
    }
}

// ==================== 3. Smart Reminders Notification Screen ====================
@Composable
fun RemindersScreen(
    settings: ShopSettings,
    customers: List<CustomerEntity>,
    products: List<ProductEntity>,
    cheques: List<ChequeInstallmentEntity>,
    marketSchedules: List<MarketScheduleEntity> = emptyList(),
    onToggleReminders: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current
    val now = remember { System.currentTimeMillis() }
    val dayMs = 24L * 60L * 60L * 1000L
    val todayCode = remember { MarketWeekdays.todayCode() }
    val tomorrowCode = remember { MarketWeekdays.tomorrowCode() }

    val duePromised = remember(customers, now) {
        customers.filter { it.promisedPayDateMillis != null && it.promisedPayDateMillis <= now + dayMs && it.currentBalance > 0.005 }
    }
    val dueCheques = remember(cheques, now) {
        cheques.filter { it.status == ChequeStatus.PENDING && it.dueDateMillis <= now + 3 * dayMs }
    }
    val lowStock = remember(products) { products.filter { it.stock <= 5.0 } }

    val customersByArea = remember(customers) {
        customers
            .filter { it.marketArea.isNotBlank() }
            .groupBy { it.marketArea.trim().lowercase() }
    }
    val todayHaatMarkets = remember(marketSchedules, todayCode) {
        marketSchedules.filter { todayCode in MarketWeekdays.parseCodes(it.haatDays) }
    }
    val todayOffMarkets = remember(marketSchedules, todayCode) {
        marketSchedules.filter { todayCode in MarketWeekdays.parseCodes(it.offDays) }
    }
    val tomorrowHaatMarkets = remember(marketSchedules, tomorrowCode) {
        marketSchedules.filter { tomorrowCode in MarketWeekdays.parseCodes(it.haatDays) }
    }
    val tomorrowOffMarkets = remember(marketSchedules, tomorrowCode) {
        marketSchedules.filter { tomorrowCode in MarketWeekdays.parseCodes(it.offDays) }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            MarketReminderScheduler.scheduleDailyAlarm(context)
            onToggleReminders(true)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        DragonSubTopBar(
            title = "স্মার্ট রিমাইন্ডার",
            subtitle = "বকেয়া তারিখ, হাট ও বাজার বন্ধ, চেক ও লো স্টক অ্যালার্ট",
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
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("অটো রিমাইন্ডার নোটিফিকেশন", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("অ্যাপ ওপেন করলেই আজকের হাট/বন্ধ, বাকি তারিখ, চেক ও লো স্টক অ্যালার্ট দেখাবে (ব্যাকগ্রাউন্ড অ্যালার্ম বন্ধ — চার্জ সেভ করে)", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                            }
                            Switch(
                                checked = settings.reminderNotificationsEnabled,
                                onCheckedChange = { enable ->
                                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !ReminderNotificationHelper.hasNotificationPermission(context)) {
                                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        if (enable) {
                                            MarketReminderScheduler.scheduleDailyAlarm(context)
                                        } else {
                                            MarketReminderScheduler.cancelDailyAlarm(context)
                                        }
                                        onToggleReminders(enable)
                                    }
                                },
                                modifier = Modifier.testTag("reminders_toggle_switch")
                            )
                        }
                        Button(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !ReminderNotificationHelper.hasNotificationPermission(context)) {
                                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    return@Button
                                }
                                val marketSummary = MarketReminderScheduler.buildDailySummaryText(
                                    schedules = marketSchedules,
                                    todayCode = todayCode,
                                    tomorrowCode = tomorrowCode
                                )?.second
                                val summaryBody = buildList {
                                    if (duePromised.isNotEmpty()) add("${duePromised.size} জন কাস্টমারের বাকির তারিখ হয়েছে")
                                    if (dueCheques.isNotEmpty()) add("${dueCheques.size} টি চেক/কিস্তির তারিখ আসন্ন")
                                    if (lowStock.isNotEmpty()) add("${lowStock.size} টি পণ্যের স্টক কম")
                                    if (!marketSummary.isNullOrBlank()) add(marketSummary)
                                }.joinToString(" • ").ifBlank { "আজ কোনো জরুরি রিমাইন্ডার নেই!" }
                                ReminderNotificationHelper.postReminder(
                                    context,
                                    1001,
                                    "${settings.shopName} — দৈনিক রিমাইন্ডার",
                                    summaryBody
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("send_reminder_now_btn")
                        ) {
                            Icon(Icons.Filled.NotificationsActive, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("এখনই ফোনে রিমাইন্ডার পাঠান")
                        }
                    }
                }
            }

            item { SearchSectionTitle("আজ হাট বসে (${BengaliFormat.toBengaliDigits(todayHaatMarkets.size)})") }
            if (todayHaatMarkets.isEmpty()) {
                item { Text("আজ (${MarketWeekdays.fullLabel(todayCode)}) কোনো হাট নির্ধারিত নেই।", style = MaterialTheme.typography.bodySmall, color = ext.mutedText) }
            } else {
                items(todayHaatMarkets, key = { "th_${it.id}" }) { m ->
                    val list = customersByArea[m.areaName.trim().lowercase()].orEmpty()
                    val due = list.filter { it.currentBalance > 0.005 }.sumOf { it.currentBalance }
                    DragonCard(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Festival, contentDescription = null, tint = Color(0xFF059669))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(m.areaName, fontWeight = FontWeight.Bold)
                                Text(
                                    "কাস্টমার: ${BengaliFormat.toBengaliDigits(list.size)} জন • বাকি: ${BengaliFormat.formatTaka(due)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (due > 0.005) ext.danger else ext.mutedText
                                )
                            }
                            Text("আজ হাট", style = MaterialTheme.typography.labelSmall, color = Color(0xFF059669), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item { SearchSectionTitle("আজ মার্কেট বন্ধ (${BengaliFormat.toBengaliDigits(todayOffMarkets.size)})") }
            if (todayOffMarkets.isEmpty()) {
                item { Text("আজ (${MarketWeekdays.fullLabel(todayCode)}) কোনো বাজার বন্ধ নেই।", style = MaterialTheme.typography.bodySmall, color = ext.mutedText) }
            } else {
                items(todayOffMarkets, key = { "to_${it.id}" }) { m ->
                    val list = customersByArea[m.areaName.trim().lowercase()].orEmpty()
                    val due = list.filter { it.currentBalance > 0.005 }.sumOf { it.currentBalance }
                    DragonCard(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Storefront, contentDescription = null, tint = ext.danger)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(m.areaName, fontWeight = FontWeight.Bold)
                                Text(
                                    "কাস্টমার: ${BengaliFormat.toBengaliDigits(list.size)} জন • বাকি: ${BengaliFormat.formatTaka(due)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText
                                )
                            }
                            Text("আজ বন্ধ", style = MaterialTheme.typography.labelSmall, color = ext.danger, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item {
                val totalTomorrow = tomorrowHaatMarkets.size + tomorrowOffMarkets.size
                SearchSectionTitle("আগামীকালের হাট ও বন্ধ (${BengaliFormat.toBengaliDigits(totalTomorrow)})")
            }
            if (tomorrowHaatMarkets.isEmpty() && tomorrowOffMarkets.isEmpty()) {
                item { Text("আগামীকাল (${MarketWeekdays.fullLabel(tomorrowCode)}) কোনো হাট বা বন্ধ নেই।", style = MaterialTheme.typography.bodySmall, color = ext.mutedText) }
            } else {
                items(tomorrowHaatMarkets, key = { "tmh_${it.id}" }) { m ->
                    val list = customersByArea[m.areaName.trim().lowercase()].orEmpty()
                    val due = list.filter { it.currentBalance > 0.005 }.sumOf { it.currentBalance }
                    DragonCard(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Festival, contentDescription = null, tint = Color(0xFF047857))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(m.areaName, fontWeight = FontWeight.Bold)
                                Text(
                                    "কাস্টমার: ${BengaliFormat.toBengaliDigits(list.size)} জন • বাকি: ${BengaliFormat.formatTaka(due)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (due > 0.005) ext.danger else ext.mutedText
                                )
                            }
                            Text("আগামীকাল হাট", style = MaterialTheme.typography.labelSmall, color = Color(0xFF047857), fontWeight = FontWeight.Bold)
                        }
                    }
                }
                items(tomorrowOffMarkets, key = { "tmo_${it.id}" }) { m ->
                    val list = customersByArea[m.areaName.trim().lowercase()].orEmpty()
                    val due = list.filter { it.currentBalance > 0.005 }.sumOf { it.currentBalance }
                    DragonCard(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.DoNotDisturbOn, contentDescription = null, tint = Color(0xFFDC2626))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(m.areaName, fontWeight = FontWeight.Bold)
                                Text(
                                    "কাস্টমার: ${BengaliFormat.toBengaliDigits(list.size)} জন • বাকি: ${BengaliFormat.formatTaka(due)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText
                                )
                            }
                            Text("আগামীকাল বন্ধ", style = MaterialTheme.typography.labelSmall, color = Color(0xFFDC2626), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item { SearchSectionTitle("বকেয়া প্রতিশ্রুতি তারিখ (${BengaliFormat.toBengaliDigits(duePromised.size)})") }
            if (duePromised.isEmpty()) {
                item { Text("কোনো কাস্টমারের বকেয়া তারিখ আজ/পার হয়নি।", style = MaterialTheme.typography.bodySmall, color = ext.mutedText) }
            } else {
                items(duePromised, key = { "dp_${it.id}" }) { c ->
                    DragonCard(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Event, contentDescription = null, tint = ext.danger)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(c.name, fontWeight = FontWeight.Bold)
                                Text("বাকি: ${BengaliFormat.formatTaka(c.currentBalance)}", style = MaterialTheme.typography.bodySmall, color = ext.danger)
                            }
                            Text(BengaliFormat.formatDate(c.promisedPayDateMillis ?: now), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            item { SearchSectionTitle("আসন্ন চেক ও কিস্তি (${BengaliFormat.toBengaliDigits(dueCheques.size)})") }
            if (dueCheques.isEmpty()) {
                item { Text("আগামী ৩ দিনে কোনো চেক/কিস্তি নেই।", style = MaterialTheme.typography.bodySmall, color = ext.mutedText) }
            } else {
                items(dueCheques, key = { "dc_${it.id}" }) { ch ->
                    DragonCard(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.ReceiptLong, contentDescription = null, tint = Color(0xFFD97706))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ch.partyName, fontWeight = FontWeight.Bold)
                                Text("বাকি: ${BengaliFormat.formatTaka(ch.amount - ch.paidAmount)}", style = MaterialTheme.typography.bodySmall)
                            }
                            Text(BengaliFormat.formatDate(ch.dueDateMillis), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            item { SearchSectionTitle("লো স্টক পণ্য (${BengaliFormat.toBengaliDigits(lowStock.size)})") }
            if (lowStock.isEmpty()) {
                item { Text("সব পণ্যের স্টক পর্যাপ্ত আছে।", style = MaterialTheme.typography.bodySmall, color = ext.mutedText) }
            } else {
                items(lowStock.take(15), key = { "ls_${it.id}" }) { p ->
                    DragonCard(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = Color(0xFFD97706))
                            Spacer(Modifier.width(10.dp))
                            Text(p.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            Text("${BengaliFormat.formatNumber(p.stock)} ${p.stockUnit}", color = ext.danger, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

// ==================== 4. Pinned Products & Custom Home Shortcuts ====================
@Composable
fun ShortcutsAndPinsScreen(
    settings: ShopSettings,
    products: List<ProductEntity>,
    onTogglePinProduct: (Long) -> Unit,
    onSaveModuleOrder: (List<String>) -> Unit,
    onBack: () -> Unit
) {
    val ext = LocalDragonColors.current
    var tabIndex by remember { mutableIntStateOf(0) }

    val defaultModules = remember {
        listOf(
            Routes.CUSTOMERS to "কাস্টমার",
            Routes.SUPPLIERS to "সাপ্লায়ার",
            Routes.PRODUCTS to "পণ্য",
            Routes.POS_SALE to "বিক্রি",
            Routes.ORDERS to "অর্ডার",
            Routes.PURCHASE to "ক্রয়",
            Routes.BUSINESS_NOTES to "নোট",
            Routes.CATALOG to "ক্যাটালগ",
            Routes.DELIVERED_ORDERS to "ডেলিভারি",
            Routes.MONTHLY_ORDERS to "মাসিক অর্ডার",
            Routes.STAFF to "স্টাফ",
            Routes.MARKET_SCHEDULE to "হাট ও বন্ধ",
            Routes.HISAB_PAY to "বাকি আদায়",
            Routes.printer() to "প্রিন্টার",
            Routes.CALCULATOR to "ক্যালকুলেটর",
            Routes.AI_AGENT to "AI এজেন্ট"
        )
    }

    val currentOrder = remember(settings.customModuleOrder) {
        if (settings.customModuleOrder.isEmpty()) defaultModules.map { it.first }
        else {
            val existing = settings.customModuleOrder.filter { key -> defaultModules.any { it.first == key } }
            (existing + defaultModules.map { it.first }).distinct()
        }
    }
    val labelMap = remember(defaultModules) { defaultModules.toMap() }

    Column(modifier = Modifier.fillMaxSize()) {
        DragonSubTopBar(
            title = "প্রিয় পণ্য ও শর্টকাট",
            subtitle = "সবচেয়ে বেশি দরকারি আইটেম উপরে সাজান",
            onBack = onBack
        )

        TabRow(selectedTabIndex = tabIndex) {
            Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("প্রিয় পণ্য পিন") })
            Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("হোম মডিউল সাজান") })
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (tabIndex == 0) {
                items(products, key = { it.id }) { p ->
                    val pinned = p.id in settings.pinnedProductIds
                    DragonCard(modifier = Modifier.fillMaxWidth(), onClick = { onTogglePinProduct(p.id) }) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (pinned) Icons.Filled.PushPin else Icons.Filled.Inventory2,
                                contentDescription = null,
                                tint = if (pinned) MaterialTheme.colorScheme.primary else ext.mutedText
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(BengaliFormat.formatTaka(p.sellingPrice), style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                            }
                            Text(if (pinned) "পিন করা" else "পিন করুন", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                item {
                    OutlinedButton(onClick = { onSaveModuleOrder(emptyList()) }, modifier = Modifier.fillMaxWidth()) {
                        Text("ডিফল্ট ক্রমে ফিরিয়ে আনুন")
                    }
                }
                items(currentOrder.size, key = { currentOrder[it] }) { idx ->
                    val route = currentOrder[idx]
                    val title = labelMap[route] ?: route
                    DragonCard(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${BengaliFormat.toBengaliDigits(idx + 1)}. $title", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            IconButton(
                                onClick = {
                                    if (idx > 0) {
                                        val mutable = currentOrder.toMutableList()
                                        val tmp = mutable[idx - 1]
                                        mutable[idx - 1] = mutable[idx]
                                        mutable[idx] = tmp
                                        onSaveModuleOrder(mutable)
                                    }
                                },
                                enabled = idx > 0
                            ) { Icon(Icons.Filled.ArrowUpward, contentDescription = "উপরে নিন") }
                            IconButton(
                                onClick = {
                                    if (idx < currentOrder.lastIndex) {
                                        val mutable = currentOrder.toMutableList()
                                        val tmp = mutable[idx + 1]
                                        mutable[idx + 1] = mutable[idx]
                                        mutable[idx] = tmp
                                        onSaveModuleOrder(mutable)
                                    }
                                },
                                enabled = idx < currentOrder.lastIndex
                            ) { Icon(Icons.Filled.ArrowDownward, contentDescription = "নিচে নিন") }
                        }
                    }
                }
            }
        }
    }
}
