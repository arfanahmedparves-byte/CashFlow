package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.*
import com.example.ui.components.DragonCard
import com.example.ui.components.DragonSubTopBar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SmoothReveal
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import com.example.util.PrintHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DueCollectionScreen(
    customers: List<CustomerEntity>,
    ledgerEntries: List<LedgerEntryEntity>,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onRecordCollection: (customerId: Long, amount: Double, method: String, note: String) -> Unit
) {
    val ext = LocalDragonColors.current
    val dueCustomers = remember(customers) {
        customers.sortedByDescending { it.currentBalance }
    }
    var selectedCustomer by remember(dueCustomers) {
        mutableStateOf(dueCustomers.firstOrNull { it.currentBalance > 0 } ?: dueCustomers.firstOrNull())
    }
    var expanded by remember { mutableStateOf(false) }
    var amountStr by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("নগদ") }
    var note by remember { mutableStateOf("") }

    val recentCollections = remember(ledgerEntries) {
        ledgerEntries.filter { it.type == LedgerType.PAYMENT.name || it.depositAmount > 0 }.take(15)
    }

    Scaffold(
        topBar = {
            if (showBackButton) {
                DragonSubTopBar(
                    title = "বাকি আদায় (হিসাব পে)",
                    subtitle = "কাস্টমারের বকেয়া জমা রেকর্ড করুন",
                    onBack = onBack
                )
            } else {
                DragonSubTopBar(
                    title = "হিসাব পে — বাকি আদায়",
                    subtitle = "মোট বকেয়া কাস্টমার: ${BengaliFormat.toBengaliDigits(customers.count { it.currentBalance > 0.005 })} জন",
                    onBack = onBack
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmoothReveal(index = 0) {
                DragonCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("বাকি আদায় এন্ট্রি", style = MaterialTheme.typography.titleMedium)

                        ExposedDropdownMenuBox(
                            expanded = expanded,
                            onExpandedChange = { expanded = !expanded }
                        ) {
                            OutlinedTextField(
                                value = selectedCustomer?.let {
                                    "${it.name} (বাকি: ${BengaliFormat.formatTaka(it.currentBalance)})"
                                } ?: "কাস্টমার নির্বাচন করুন",
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("কাস্টমার") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                dueCustomers.forEach { c ->
                                    DropdownMenuItem(
                                        text = { Text("${c.name} • বাকি ${BengaliFormat.formatTaka(c.currentBalance)}") },
                                        onClick = {
                                            selectedCustomer = c
                                            expanded = false
                                        }
                                    )
                                }
                            }
                        }

                        if (selectedCustomer != null) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ext.dangerBg
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("বর্তমান বাকি:", style = MaterialTheme.typography.labelLarge, color = ext.danger)
                                    Text(
                                        BengaliFormat.formatTaka(selectedCustomer!!.currentBalance),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = ext.danger
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = amountStr,
                            onValueChange = { amountStr = it },
                            label = { Text("আদায়কৃত টাকার পরিমাণ (৳) *") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth().testTag("due_collection_amount")
                        )

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf("নগদ", "বিকাশ", "নগদ ওয়ালেট", "রকেট", "ব্যাংক")) { m ->
                                FilterChip(
                                    selected = method == m,
                                    onClick = { method = m },
                                    label = { Text(m) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            label = { Text("বিবরণ / রসিদ নং (ঐচ্ছিক)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = {
                                val c = selectedCustomer ?: return@Button
                                val amt = BengaliFormat.parseAmount(amountStr)
                                if (amt > 0.0) {
                                    onRecordCollection(c.id, amt, method, note)
                                    amountStr = ""
                                    note = ""
                                }
                            },
                            enabled = selectedCustomer != null && BengaliFormat.parseAmount(amountStr) > 0.0,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_due_collection_btn")
                        ) {
                            Icon(Icons.Filled.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("আদায় সংরক্ষণ করুন")
                        }
                    }
                }
                }
            }

            item {
                SmoothReveal(index = 1) {
                Text("সাম্প্রতিক আদায় ও জমা", style = MaterialTheme.typography.titleMedium)
                }
            }
            itemsIndexed(recentCollections, key = { _, e -> e.id }) { idx, entry ->
                val custName = customers.firstOrNull { it.id == entry.customerId }?.name ?: "কাস্টমার"
                val cardContent: @Composable () -> Unit = {
                    DragonCard {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(custName, style = MaterialTheme.typography.titleSmall)
                                Text(entry.description, style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                                Text(
                                    BengaliFormat.formatDateTime(entry.timestamp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.mutedText
                                )
                            }
                            Text(
                                "+${BengaliFormat.formatTaka(entry.depositAmount)}",
                                style = MaterialTheme.typography.titleSmall,
                                color = ext.success
                            )
                        }
                    }
                }
                if (idx < 6) {
                    SmoothReveal(index = (idx + 2).coerceAtMost(7)) { cardContent() }
                } else {
                    cardContent()
                }
            }
        }
    }
}

@Composable
fun StatementCashboxScreen(
    customers: List<CustomerEntity>,
    sales: List<SaleEntity>,
    ledgerEntries: List<LedgerEntryEntity>,
    purchases: List<PurchaseEntity>,
    staffAdvances: List<StaffAdvanceEntity>,
    onBack: () -> Unit,
    onOpenCustomerLedger: (Long) -> Unit
) {
    val ext = LocalDragonColors.current
    val totalSales = remember(sales) { sales.sumOf { it.grandTotal } }
    val totalDeposits = remember(ledgerEntries) { ledgerEntries.sumOf { it.depositAmount } }
    val totalDue = remember(customers) { customers.filter { it.currentBalance > 0.005 }.sumOf { it.currentBalance } }
    val totalPurchases = remember(purchases) { purchases.sumOf { it.totalCost } }
    val totalAdvances = remember(staffAdvances) { staffAdvances.sumOf { it.amount } }
    val netCash = (totalDeposits - totalPurchases - totalAdvances)

    val dueCustomers = remember(customers) {
        customers.filter { it.currentBalance > 0.005 }.sortedByDescending { it.currentBalance }
    }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = "ক্যাশবক্স ও স্টেটমেন্ট",
                subtitle = "মোট বিক্রয়, জমা, বকেয়া ও কাস্টমার রিপোর্ট",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SmoothReveal(index = 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DragonCard(modifier = Modifier.weight(1f), containerColor = ext.infoBg) {
                        Column(Modifier.padding(14.dp)) {
                            Text("মোট বিক্রয়", style = MaterialTheme.typography.labelMedium, color = ext.info)
                            Text(BengaliFormat.formatTaka(totalSales), style = MaterialTheme.typography.titleLarge, color = ext.info)
                        }
                    }
                    DragonCard(modifier = Modifier.weight(1f), containerColor = ext.successBg) {
                        Column(Modifier.padding(14.dp)) {
                            Text("মোট জমা", style = MaterialTheme.typography.labelMedium, color = ext.success)
                            Text(BengaliFormat.formatTaka(totalDeposits), style = MaterialTheme.typography.titleLarge, color = ext.success)
                        }
                    }
                }
                }
            }

            item {
                SmoothReveal(index = 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DragonCard(modifier = Modifier.weight(1f), containerColor = ext.dangerBg) {
                        Column(Modifier.padding(14.dp)) {
                            Text("মোট বাকি", style = MaterialTheme.typography.labelMedium, color = ext.danger)
                            Text(BengaliFormat.formatTaka(totalDue), style = MaterialTheme.typography.titleLarge, color = ext.danger)
                        }
                    }
                    DragonCard(modifier = Modifier.weight(1f)) {
                        Column(Modifier.padding(14.dp)) {
                            Text("নিট ক্যাশ ব্যালেন্স", style = MaterialTheme.typography.labelMedium, color = ext.mutedText)
                            Text(
                                BengaliFormat.formatTaka(netCash),
                                style = MaterialTheme.typography.titleLarge,
                                color = if (netCash >= 0) ext.success else ext.danger
                            )
                        }
                    }
                }
                }
            }

            item {
                SmoothReveal(index = 2) {
                DragonCard {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("খরচ ও স্টক ক্রয় সারাংশ", style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("মোট পণ্য ক্রয়:", style = MaterialTheme.typography.bodySmall)
                            Text(BengaliFormat.formatTaka(totalPurchases), style = MaterialTheme.typography.labelLarge)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("স্টাফ বেতন অ্যাডভান্স:", style = MaterialTheme.typography.bodySmall)
                            Text(BengaliFormat.formatTaka(totalAdvances), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                }
            }

            item {
                SmoothReveal(index = 3) {
                Text("কাস্টমারভিত্তিক বকেয়া সারাংশ", style = MaterialTheme.typography.titleMedium)
                }
            }

            if (dueCustomers.isEmpty()) {
                item {
                    SmoothReveal(index = 4) {
                    EmptyStateView(
                        icon = Icons.Outlined.CheckCircleOutline,
                        title = "কোনো কাস্টমারের বকেয়া নেই",
                        subtitle = "সকল কাস্টমারের হিসাব পরিশোধিত রয়েছে"
                    )
                    }
                }
            } else {
                itemsIndexed(dueCustomers, key = { _, c -> c.id }) { idx, c ->
                    val cardContent: @Composable () -> Unit = {
                        DragonCard(onClick = { onOpenCustomerLedger(c.id) }) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(c.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        BengaliFormat.toEnglishDigits(c.phone),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.mutedText
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        BengaliFormat.formatTaka(c.currentBalance),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ext.danger
                                    )
                                    Text("খাতা দেখুন →", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                    if (idx < 6) {
                        SmoothReveal(index = (idx + 4).coerceAtMost(9)) { cardContent() }
                    } else {
                        cardContent()
                    }
                }
            }
        }
    }
}

@Composable
fun TagadaMessagesScreen(
    customers: List<CustomerEntity>,
    shopName: String,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current
    val dueCustomers = remember(customers) {
        customers.filter { it.currentBalance > 0.005 }.sortedByDescending { it.currentBalance }
    }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = "তাগাদা মেসেজ",
                subtitle = "${BengaliFormat.toBengaliDigits(dueCustomers.size)} জন বকেয়া কাস্টমার",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        if (dueCustomers.isEmpty()) {
            EmptyStateView(
                icon = Icons.Outlined.MarkChatRead,
                title = "কোনো বকেয়া কাস্টমার নেই",
                subtitle = "বাকি থাকা কাস্টমারদের তাগাদা মেসেজ এখানে তৈরি হবে",
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(dueCustomers, key = { _, c -> c.id }) { idx, c ->
                    val msg = PrintHelper.buildTagadaMessage(shopName, c.name, c.currentBalance)
                    val cardNode: @Composable () -> Unit = {
                    DragonCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(c.name, style = MaterialTheme.typography.titleMedium)
                                    Text(BengaliFormat.toEnglishDigits(c.phone), style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                                }
                                Text(
                                    "বকেয়া: ${BengaliFormat.formatTaka(c.currentBalance)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ext.danger
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ext.subtleSurface
                            ) {
                                Text(
                                    msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("Tagada", msg))
                                        onShowMessage("${c.name}-এর তাগাদা মেসেজ কপি হয়েছে")
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("এক ক্লিকে কপি")
                                }
                                OutlinedButton(
                                    onClick = {
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, msg)
                                        }
                                        context.startActivity(Intent.createChooser(share, "তাগাদা পাঠান"))
                                    },
                                    modifier = Modifier.weight(0.75f)
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("শেয়ার")
                                }
                            }
                        }
                    }
                    }
                    if (idx < 6) {
                        SmoothReveal(index = idx) { cardNode() }
                    } else {
                        cardNode()
                    }
                }
            }
        }
    }
}

@Composable
fun BusinessNotesScreen(
    notes: List<BusinessNoteEntity>,
    onBack: () -> Unit,
    onAddNote: (title: String, content: String, tag: String, isPinned: Boolean) -> Unit,
    onDeleteNote: (Long) -> Unit
) {
    val ext = LocalDragonColors.current
    var showAddDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = "ব্যবসায়িক নোট",
                subtitle = "মোট ${BengaliFormat.toBengaliDigits(notes.size)}টি সংরক্ষিত নোট",
                onBack = onBack
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                icon = { Icon(Icons.Filled.NoteAdd, contentDescription = null) },
                text = { Text("নতুন নোট") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                modifier = Modifier.testTag("add_note_fab")
            )
        }
    ) { innerPadding ->
        if (notes.isEmpty()) {
            EmptyStateView(
                icon = Icons.Outlined.EditNote,
                title = "কোনো ব্যবসায়িক নোট নেই",
                subtitle = "গুরুত্বপূর্ণ বাজার তালিকা বা রিমাইন্ডার লিখে রাখুন",
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(notes, key = { _, n -> n.id }) { idx, note ->
                    val cardNode: @Composable () -> Unit = {
                    DragonCard(
                        containerColor = if (note.isPinned) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.surface
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    if (note.isPinned) {
                                        Icon(
                                            Icons.Filled.PushPin,
                                            contentDescription = "পিন করা",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text(note.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Surface(shape = RoundedCornerShape(6.dp), color = ext.subtleSurface) {
                                    Text(
                                        note.tag,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                                IconButton(onClick = { onDeleteNote(note.id) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "মুছুন", tint = ext.danger)
                                }
                            }
                            Text(note.content, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                BengaliFormat.formatDateTime(note.updatedAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.mutedText
                            )
                        }
                    }
                    }
                    if (idx < 6) {
                        SmoothReveal(index = idx) { cardNode() }
                    } else {
                        cardNode()
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var title by remember { mutableStateOf("") }
        var content by remember { mutableStateOf("") }
        var tag by remember { mutableStateOf("সাধারণ") }
        var pinned by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("নতুন ব্যবসায়িক নোট") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("শিরোনাম *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("বিস্তারিত নোট *") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("সাধারণ", "ক্রয়", "বকেয়া", "জরুরি")) { t ->
                            FilterChip(selected = tag == t, onClick = { tag = t }, label = { Text(t) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = pinned, onCheckedChange = { pinned = it })
                        Text("উপরে পিন করে রাখুন")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (title.isNotBlank() && content.isNotBlank()) {
                            onAddNote(title, content, tag, pinned)
                            showAddDialog = false
                        }
                    },
                    enabled = title.isNotBlank() && content.isNotBlank()
                ) { Text("সংরক্ষণ") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("বাতিল") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrinterPreviewScreen(
    sales: List<SaleEntity>,
    initialSaleId: Long,
    settings: ShopSettings,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current

    var selectedSale by remember(sales, initialSaleId) {
        mutableStateOf(
            sales.firstOrNull { it.id == initialSaleId } ?: sales.firstOrNull()
        )
    }
    var dropdownExpanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = "প্রিন্টার — ইনভয়েস / মেমো",
                subtitle = "প্রিন্ট প্রিভিউ ও PDF রিসিট",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        if (sales.isEmpty() || selectedSale == null) {
            EmptyStateView(
                icon = Icons.Outlined.Print,
                title = "কোনো ইনভয়েস পাওয়া যায়নি",
                subtitle = "প্রথমে একটি বিক্রয় সম্পন্ন করুন",
                modifier = Modifier.padding(innerPadding)
            )
            return@Scaffold
        }

        val sale = selectedSale!!
        val items = remember(sale.itemsJson) { LineItemDto.fromJson(sale.itemsJson) }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmoothReveal(index = 0) {
                ExposedDropdownMenuBox(
                    expanded = dropdownExpanded,
                    onExpandedChange = { dropdownExpanded = !dropdownExpanded }
                ) {
                    OutlinedTextField(
                        value = "${BengaliFormat.toBengaliDigits(sale.invoiceNo)} • ${sale.customerName} (${BengaliFormat.formatTaka(sale.grandTotal)})",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("ইনভয়েস নির্বাচন করুন") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = dropdownExpanded, onDismissRequest = { dropdownExpanded = false }) {
                        sales.forEach { s ->
                            DropdownMenuItem(
                                text = {
                                    Text("${BengaliFormat.toBengaliDigits(s.invoiceNo)} • ${s.customerName} (${BengaliFormat.formatTaka(s.grandTotal)})")
                                },
                                onClick = {
                                    selectedSale = s
                                    dropdownExpanded = false
                                }
                            )
                        }
                    }
                }
                }
            }

            // Thermal / Memo Preview Card
            item {
                SmoothReveal(index = 1) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    border = BorderStroke(1.5.dp, ext.cardBorder),
                    shadowElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_dragon_logo),
                                contentDescription = "লোগো",
                                modifier = Modifier.size(48.dp).clip(CircleShape),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                settings.shopName,
                                style = MaterialTheme.typography.titleLarge,
                                color = Color(0xFFA93750)
                            )
                            val subLine = listOf(
                                settings.shopAddress.trim(),
                                BengaliFormat.toEnglishDigits(settings.shopPhone.trim())
                            ).filter { it.isNotBlank() }.joinToString(" • ")
                            if (subLine.isNotBlank()) {
                                Text(
                                    subLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF70505A),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        HorizontalDivider(color = Color(0xFFC44D66), thickness = 1.5.dp)

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text("কাস্টমার: ${sale.customerName}", style = MaterialTheme.typography.labelMedium, color = Color(0xFF2D141C))
                                if (sale.customerPhone.isNotBlank()) {
                                    Text("ফোন: ${BengaliFormat.toEnglishDigits(sale.customerPhone)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF70505A))
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("মেমো: ${BengaliFormat.toBengaliDigits(sale.invoiceNo)}", style = MaterialTheme.typography.labelMedium, color = Color(0xFF2D141C))
                                Text(BengaliFormat.formatDateTime(sale.timestamp), style = MaterialTheme.typography.labelSmall, color = Color(0xFF70505A))
                            }
                        }

                        HorizontalDivider(color = Color(0xFFEFD4DB))

                        Row(Modifier.fillMaxWidth()) {
                            Text("পণ্য", style = MaterialTheme.typography.labelMedium, color = Color(0xFFA93750), modifier = Modifier.weight(1.5f))
                            Text("পরিমাণ", style = MaterialTheme.typography.labelMedium, color = Color(0xFFA93750), textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
                            Text("মোট", style = MaterialTheme.typography.labelMedium, color = Color(0xFFA93750), textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                        }

                        items.forEach { it ->
                            Row(Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1.5f)) {
                                    Text(it.productName, style = MaterialTheme.typography.bodySmall, color = Color(0xFF2D141C))
                                    Text("@ ${BengaliFormat.formatTaka(it.rate)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF70505A))
                                }
                                Text(
                                    "${BengaliFormat.formatNumber(it.quantity)} ${it.unit}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF2D141C),
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(0.8f)
                                )
                                Text(
                                    BengaliFormat.formatTaka(it.total),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF2D141C),
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(0.9f)
                                )
                            }
                        }

                        HorizontalDivider(color = Color(0xFFEFD4DB))

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("মোট বিল:", style = MaterialTheme.typography.bodySmall, color = Color(0xFF2D141C))
                            Text(BengaliFormat.formatTaka(sale.subtotal), style = MaterialTheme.typography.bodySmall, color = Color(0xFF2D141C))
                        }
                        if (sale.discount > 0) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("ডিসকাউন্ট:", style = MaterialTheme.typography.bodySmall, color = Color(0xFF2D141C))
                                Text("-${BengaliFormat.formatTaka(sale.discount)}", style = MaterialTheme.typography.bodySmall, color = Color(0xFF2D141C))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("সর্বমোট:", style = MaterialTheme.typography.titleMedium, color = Color(0xFFA93750))
                            Text(BengaliFormat.formatTaka(sale.grandTotal), style = MaterialTheme.typography.titleMedium, color = Color(0xFFA93750))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("জমা:", style = MaterialTheme.typography.bodySmall, color = Color(0xFF1E8E5A))
                            Text(BengaliFormat.formatTaka(sale.paidAmount), style = MaterialTheme.typography.labelLarge, color = Color(0xFF1E8E5A))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("বাকি:", style = MaterialTheme.typography.bodySmall, color = Color(0xFFDC2626))
                            Text(BengaliFormat.formatTaka(sale.dueAmount), style = MaterialTheme.typography.labelLarge, color = Color(0xFFDC2626))
                        }

                        HorizontalDivider(color = Color(0xFFC44D66), thickness = 1.dp)
                        Text(
                            "ধন্যবাদ! আবার আসবেন — ${settings.shopName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF70505A),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                }
            }

            item {
                SmoothReveal(index = 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            PrintHelper.printSaleInvoice(
                                context = context,
                                shopName = settings.shopName,
                                shopPhone = settings.shopPhone,
                                shopAddress = settings.shopAddress,
                                sale = sale,
                                items = items
                            )
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("প্রিন্ট / PDF")
                    }
                    OutlinedButton(
                        onClick = {
                            val text = PrintHelper.buildSaleShareText(
                                settings.shopName,
                                settings.shopPhone,
                                sale,
                                items
                            )
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            context.startActivity(Intent.createChooser(share, "মেমো শেয়ার করুন"))
                        },
                        modifier = Modifier.weight(0.8f).height(48.dp)
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("শেয়ার")
                    }
                }
                }
            }
        }
    }
}
