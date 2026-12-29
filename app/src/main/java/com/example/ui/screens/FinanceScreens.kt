package com.example.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.example.ui.components.rememberPersistentLazyListState
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import com.example.util.LocalAppStrings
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
    val dueCollectionListState = rememberPersistentLazyListState("due_collection")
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
            state = dueCollectionListState,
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
    val cashboxListState = rememberPersistentLazyListState("cashbox")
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
            state = cashboxListState,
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
fun BusinessNotesScreen(
    notes: List<BusinessNoteEntity>,
    onBack: () -> Unit,
    onAddNote: (title: String, content: String, tag: String, isPinned: Boolean, timestamp: Long) -> Unit,
    onUpdateNote: (note: BusinessNoteEntity, silent: Boolean, customUpdatedAt: Long?) -> Unit = { _, _, _ -> },
    onDeleteNote: (Long) -> Unit,
    onOpenLoanStatement: (partyName: String) -> Unit = {}
) {
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedTagFilter by rememberSaveable { mutableStateOf("ALL") }
    val notesListState = rememberPersistentLazyListState("notes_$selectedTagFilter")
    var showEditorDialog by remember { mutableStateOf(false) }
    var showLoanEntryDialog by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<BusinessNoteEntity?>(null) }
    var noteToDelete by remember { mutableStateOf<BusinessNoteEntity?>(null) }

    val availableTags = remember {
        listOf("টাকা ধার", "বকেয়া", "ক্রয়", "জরুরি", "সাধারণ")
    }

    fun tagDisplayLabel(tag: String): String = if (!s.isEn) tag else when (tag) {
        "টাকা ধার" -> "Money Lent"
        "বকেয়া" -> "Due / Receivable"
        "ক্রয়" -> "Purchase"
        "জরুরি" -> "Urgent"
        else -> "General"
    }

    @Composable
    fun tagColors(tag: String): Pair<Color, Color> = when (tag) {
        "টাকা ধার" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
        "বকেয়া" -> ext.dangerBg to ext.danger
        "জরুরি" -> ext.dangerBg to ext.danger
        "ক্রয়" -> ext.successBg to ext.success
        else -> ext.subtleSurface to MaterialTheme.colorScheme.onSurfaceVariant
    }

    val loanParties = remember(notes) {
        LoanNoteCodec.groupParties(notes)
    }

    val nonLoanNotes = remember(notes) {
        notes.filter { it.tag != LoanNoteCodec.LOAN_TAG }
    }

    val filteredLoanParties = remember(loanParties, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) {
            loanParties
        } else {
            loanParties.filter { party ->
                party.displayName.lowercase().contains(q) ||
                    party.entries.any { it.noteText.lowercase().contains(q) }
            }
        }
    }

    val filteredNonLoanNotes = remember(nonLoanNotes, searchQuery, selectedTagFilter) {
        val q = searchQuery.trim().lowercase()
        nonLoanNotes.filter { n ->
            val matchesTag = selectedTagFilter == "ALL" || n.tag == selectedTagFilter
            val matchesSearch = q.isBlank() ||
                n.title.lowercase().contains(q) ||
                n.content.lowercase().contains(q) ||
                n.tag.lowercase().contains(q)
            matchesTag && matchesSearch
        }
    }

    val allFeedItems = remember(filteredLoanParties, filteredNonLoanNotes, selectedTagFilter) {
        if (selectedTagFilter != "ALL") {
            emptyList()
        } else {
            (filteredLoanParties.map { BusinessAllFeedItem.LoanPartyItem(it) } +
                filteredNonLoanNotes.map { BusinessAllFeedItem.RegularNoteItem(it) })
                .sortedWith(
                    compareByDescending<BusinessAllFeedItem> { it.sortPinned }
                        .thenByDescending { it.sortTimestamp }
                )
        }
    }

    val totalDisplayCount = remember(loanParties, nonLoanNotes) {
        loanParties.size + nonLoanNotes.size
    }
    val pinnedCount = remember(loanParties, nonLoanNotes) {
        loanParties.count { it.isPinned } + nonLoanNotes.count { it.isPinned }
    }
    val totalLoanNet = remember(loanParties) { loanParties.sumOf { it.netBalance.coerceAtLeast(0.0) } }
    val isLoanTab = selectedTagFilter == LoanNoteCodec.LOAN_TAG
    val isAllTab = selectedTagFilter == "ALL"

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = s.modNotes,
                subtitle = if (s.isEn) {
                    "$totalDisplayCount saved items • $pinnedCount pinned"
                } else {
                    "মোট ${BengaliFormat.toBengaliDigits(totalDisplayCount)}টি হিসাব/নোট • পিন করা ${BengaliFormat.toBengaliDigits(pinnedCount)}টি"
                },
                onBack = onBack
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (isLoanTab) {
                        showLoanEntryDialog = true
                    } else {
                        editingNote = null
                        showEditorDialog = true
                    }
                },
                icon = {
                    Icon(
                        if (isLoanTab) Icons.Filled.AddCard else Icons.Filled.NoteAdd,
                        contentDescription = null
                    )
                },
                text = {
                    Text(
                        if (isLoanTab) {
                            if (s.isEn) "Add Loan" else "নতুন টাকা ধার"
                        } else {
                            if (s.isEn) "New Note" else "নতুন নোট"
                        }
                    )
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                modifier = Modifier.testTag("add_note_fab")
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Summary + Search + Filter Header
            Surface(
                shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.subtleSurface,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                Text(
                                    text = if (s.isEn) "All Notes" else "মোট নোট",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.mutedText
                                )
                                Text(
                                    text = BengaliFormat.toBengaliDigits(totalDisplayCount),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier
                                .weight(1.25f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { selectedTagFilter = LoanNoteCodec.LOAN_TAG }
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                Text(
                                    text = if (s.isEn) "Total Money Lent" else "মোট টাকা ধার",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = BengaliFormat.formatTaka(totalLoanNet),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.successBg.copy(alpha = 0.7f),
                            modifier = Modifier.weight(0.95f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                Text(
                                    text = if (s.isEn) "Pinned" else "পিন করা",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.success
                                )
                                Text(
                                    text = BengaliFormat.toBengaliDigits(pinnedCount),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = ext.success
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                if (isLoanTab) {
                                    if (s.isEn) "Search person name or loan note..."
                                    else "নাম বা ধারের নোট খুঁজুন..."
                                } else {
                                    if (s.isEn) "Search lending, reminders or notes..."
                                    else "কাউকে টাকা ধার, বাজার বা রিমাইন্ডার খুঁজুন..."
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Filled.Close, contentDescription = s.clear)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("business_notes_search")
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = isAllTab,
                                onClick = { selectedTagFilter = "ALL" },
                                label = { Text(if (s.isEn) "All" else "সব") }
                            )
                        }
                        items(availableTags) { tag ->
                            FilterChip(
                                selected = selectedTagFilter == tag,
                                onClick = {
                                    selectedTagFilter = if (selectedTagFilter == tag) "ALL" else tag
                                },
                                label = { Text(tagDisplayLabel(tag)) },
                                modifier = Modifier.testTag("note_filter_chip_$tag")
                            )
                        }
                    }
                }
            }

            if (isLoanTab) {
                if (filteredLoanParties.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyStateView(
                            icon = Icons.Outlined.AccountBalanceWallet,
                            title = if (loanParties.isEmpty()) {
                                if (s.isEn) "No money lent records yet" else "কোনো টাকা ধারের হিসাব নেই"
                            } else {
                                if (s.isEn) "No matching name" else "এই নামে কোনো হিসাব পাওয়া যায়নি"
                            },
                            subtitle = if (s.isEn) {
                                "Tap 'Add Loan' below to enter person name, date, amount and note"
                            } else {
                                "নিচের 'নতুন টাকা ধার' বাটনে ট্যাপ করে নাম, তারিখ, টাকার পরিমাণ ও নোট লিখুন"
                            }
                        )
                    }
                } else {
                    LazyColumn(
                        state = notesListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 92.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(filteredLoanParties, key = { _, p -> p.partyKey }) { idx, party ->
                            val cardNode: @Composable () -> Unit = {
                                LoanPartySummaryCard(
                                    party = party,
                                    tagLabel = tagDisplayLabel(LoanNoteCodec.LOAN_TAG),
                                    onOpenStatement = { onOpenLoanStatement(party.displayName) },
                                    onTogglePin = {
                                        val nextPinned = !party.isPinned
                                        party.entries.forEach { item ->
                                            onUpdateNote(
                                                item.noteEntity.copy(isPinned = nextPinned),
                                                true,
                                                item.timestamp
                                            )
                                        }
                                    }
                                )
                            }
                            if (idx < 6) {
                                SmoothReveal(index = idx) { cardNode() }
                            } else {
                                cardNode()
                            }
                        }
                    }
                }
            } else if (isAllTab) {
                if (allFeedItems.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyStateView(
                            icon = Icons.Outlined.EditNote,
                            title = if (notes.isEmpty()) {
                                if (s.isEn) "No business notes yet" else "কোনো ব্যবসায়িক নোট নেই"
                            } else {
                                if (s.isEn) "No matching notes" else "এই ফিল্টারে কোনো নোট পাওয়া যায়নি"
                            },
                            subtitle = if (s.isEn) {
                                "Record money lent, reminders, market lists or important notes"
                            } else {
                                "কাউকে টাকা ধার দেওয়া, বাজার তালিকা বা জরুরি রিমাইন্ডার লিখে রাখুন"
                            }
                        )
                    }
                } else {
                    LazyColumn(
                        state = notesListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 92.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(allFeedItems, key = { _, item -> item.listKey }) { idx, item ->
                            val cardNode: @Composable () -> Unit = {
                                when (item) {
                                    is BusinessAllFeedItem.LoanPartyItem -> {
                                        LoanPartySummaryCard(
                                            party = item.party,
                                            tagLabel = tagDisplayLabel(LoanNoteCodec.LOAN_TAG),
                                            onOpenStatement = { onOpenLoanStatement(item.party.displayName) },
                                            onTogglePin = {
                                                val nextPinned = !item.party.isPinned
                                                item.party.entries.forEach { entry ->
                                                    onUpdateNote(
                                                        entry.noteEntity.copy(isPinned = nextPinned),
                                                        true,
                                                        entry.timestamp
                                                    )
                                                }
                                            }
                                        )
                                    }
                                    is BusinessAllFeedItem.RegularNoteItem -> {
                                        val (badgeBg, badgeFg) = tagColors(item.note.tag)
                                        RegularBusinessNoteCard(
                                            note = item.note,
                                            tagLabel = tagDisplayLabel(item.note.tag),
                                            badgeBg = badgeBg,
                                            badgeFg = badgeFg,
                                            onEdit = {
                                                editingNote = item.note
                                                showEditorDialog = true
                                            },
                                            onTogglePin = {
                                                onUpdateNote(
                                                    item.note.copy(isPinned = !item.note.isPinned),
                                                    true,
                                                    item.note.updatedAt
                                                )
                                            },
                                            onDelete = { noteToDelete = item.note }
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
            } else if (filteredNonLoanNotes.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyStateView(
                        icon = Icons.Outlined.EditNote,
                        title = if (notes.isEmpty()) {
                            if (s.isEn) "No business notes yet" else "কোনো ব্যবসায়িক নোট নেই"
                        } else {
                            if (s.isEn) "No matching notes" else "এই ফিল্টারে কোনো নোট পাওয়া যায়নি"
                        },
                        subtitle = if (s.isEn) {
                            "Record money lent, reminders, market lists or important notes"
                        } else {
                            "কাউকে টাকা ধার দেওয়া, বাজার তালিকা বা জরুরি রিমাইন্ডার লিখে রাখুন"
                        }
                    )
                }
            } else {
                LazyColumn(
                    state = notesListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(filteredNonLoanNotes, key = { _, n -> n.id }) { idx, note ->
                        val (badgeBg, badgeFg) = tagColors(note.tag)
                        val cardNode: @Composable () -> Unit = {
                            RegularBusinessNoteCard(
                                note = note,
                                tagLabel = tagDisplayLabel(note.tag),
                                badgeBg = badgeBg,
                                badgeFg = badgeFg,
                                onEdit = {
                                    editingNote = note
                                    showEditorDialog = true
                                },
                                onTogglePin = {
                                    onUpdateNote(note.copy(isPinned = !note.isPinned), true, note.updatedAt)
                                },
                                onDelete = { noteToDelete = note }
                            )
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

    if (showLoanEntryDialog) {
        LoanEntryEditorDialog(
            initialPartyName = "",
            allowPartyNameEdit = true,
            existingSuggestions = loanParties.map { it.displayName },
            existingEntry = null,
            onDismiss = { showLoanEntryDialog = false },
            onSave = { partyName, txType, amount, noteText, timestamp, isPinned ->
                val encodedContent = LoanNoteCodec.encode(
                    type = txType,
                    amount = amount,
                    noteText = noteText,
                    isEnglish = s.isEn
                )
                onAddNote(
                    partyName,
                    encodedContent,
                    LoanNoteCodec.LOAN_TAG,
                    isPinned,
                    timestamp
                )
                showLoanEntryDialog = false
            }
        )
    }

    if (showEditorDialog) {
        val currentEdit = editingNote
        var title by remember(currentEdit) { mutableStateOf(currentEdit?.title.orEmpty()) }
        var content by remember(currentEdit) { mutableStateOf(currentEdit?.content.orEmpty()) }
        var amountHelper by remember(currentEdit) { mutableStateOf("") }
        var tag by remember(currentEdit) { mutableStateOf(currentEdit?.tag ?: "সাধারণ") }
        var pinned by remember(currentEdit) { mutableStateOf(currentEdit?.isPinned ?: false) }

        AlertDialog(
            onDismissRequest = { showEditorDialog = false },
            title = {
                Text(
                    if (currentEdit != null) {
                        if (s.isEn) "Edit Note" else "নোট সম্পাদনা"
                    } else {
                        if (s.isEn) "New Business Note" else "নতুন ব্যবসায়িক নোট"
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(availableTags) { t ->
                            FilterChip(
                                selected = tag == t,
                                onClick = {
                                    if (currentEdit == null && t == LoanNoteCodec.LOAN_TAG) {
                                        showEditorDialog = false
                                        showLoanEntryDialog = true
                                    } else {
                                        tag = t
                                    }
                                },
                                label = { Text(tagDisplayLabel(t)) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = {
                            Text(
                                if (tag == "টাকা ধার") {
                                    if (s.isEn) "Person Name / Title *" else "ব্যক্তির নাম / শিরোনাম *"
                                } else {
                                    if (s.isEn) "Title *" else "শিরোনাম *"
                                }
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (currentEdit == null && (tag == "টাকা ধার" || tag == "বকেয়া")) {
                        OutlinedTextField(
                            value = amountHelper,
                            onValueChange = { amountHelper = it },
                            label = { Text(if (s.isEn) "Amount (৳ Optional)" else "টাকার পরিমাণ (ঐচ্ছিক)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text(if (s.isEn) "Note Details *" else "বিস্তারিত বিবরণ *") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { pinned = !pinned },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = pinned, onCheckedChange = { pinned = it })
                        Text(if (s.isEn) "Pin to top" else "উপরে পিন করে রাখুন")
                    }
                }
            },
            confirmButton = {
                val parsedAmt = BengaliFormat.parseAmount(amountHelper)
                val canSave = title.isNotBlank() && (content.isNotBlank() || parsedAmt > 0.0)
                Button(
                    onClick = {
                        val finalContent = buildString {
                            if (currentEdit == null && parsedAmt > 0.0) {
                                append(
                                    if (s.isEn) "Amount: ${BengaliFormat.formatTaka(parsedAmt)}"
                                    else "টাকার পরিমাণ: ${BengaliFormat.formatTaka(parsedAmt)}"
                                )
                                if (content.isNotBlank()) append("\n")
                            }
                            append(content.trim())
                        }.trim()
                        if (title.isNotBlank() && finalContent.isNotBlank()) {
                            if (currentEdit != null) {
                                onUpdateNote(
                                    currentEdit.copy(
                                        title = title.trim(),
                                        content = finalContent,
                                        tag = tag,
                                        isPinned = pinned
                                    ),
                                    false,
                                    null
                                )
                            } else {
                                onAddNote(title.trim(), finalContent, tag, pinned, System.currentTimeMillis())
                            }
                            showEditorDialog = false
                        }
                    },
                    enabled = canSave
                ) { Text(s.save) }
            },
            dismissButton = {
                TextButton(onClick = { showEditorDialog = false }) { Text(s.cancel) }
            }
        )
    }

    if (noteToDelete != null) {
        val target = noteToDelete!!
        AlertDialog(
            onDismissRequest = { noteToDelete = null },
            title = { Text(if (s.isEn) "Delete Note?" else "নোট মুছে ফেলবেন?") },
            text = {
                Text(
                    if (s.isEn) "Delete \"${target.title}\"?"
                    else "\"${target.title}\" নোটটি স্থায়ীভাবে মুছে ফেলবেন?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteNote(target.id)
                        noteToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger, contentColor = Color.White)
                ) { Text(s.delete) }
            },
            dismissButton = {
                TextButton(onClick = { noteToDelete = null }) { Text(s.cancel) }
            }
        )
    }
}

private sealed interface BusinessAllFeedItem {
    val sortPinned: Boolean
    val sortTimestamp: Long
    val listKey: String

    data class LoanPartyItem(val party: LoanPartySummary) : BusinessAllFeedItem {
        override val sortPinned: Boolean get() = party.isPinned
        override val sortTimestamp: Long get() = party.latestTimestamp
        override val listKey: String get() = "loan_${party.partyKey}"
    }

    data class RegularNoteItem(val note: BusinessNoteEntity) : BusinessAllFeedItem {
        override val sortPinned: Boolean get() = note.isPinned
        override val sortTimestamp: Long get() = note.updatedAt
        override val listKey: String get() = "note_${note.id}"
    }
}

@Composable
private fun LoanPartySummaryCard(
    party: LoanPartySummary,
    tagLabel: String,
    onOpenStatement: () -> Unit,
    onTogglePin: () -> Unit
) {
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (party.isPinned) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (party.isPinned) 1.5.dp else 1.dp,
            color = if (party.isPinned) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                ext.cardBorder
            }
        ),
        tonalElevation = if (party.isPinned) 2.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable { onOpenStatement() }
            .testTag("loan_party_card_${party.partyKey}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = tagLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (party.isPinned) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    Icons.Filled.PushPin,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = if (s.isEn) "Pinned" else "পিন",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onTogglePin,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = if (party.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (s.isEn) "Toggle Pin" else "পিন পরিবর্তন",
                            tint = if (party.isPinned) MaterialTheme.colorScheme.primary else ext.mutedText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = if (s.isEn) "View Statement" else "স্টেটমেন্ট দেখুন",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Text(
                text = party.displayName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (party.netBalance > 0.005) {
                    ext.dangerBg.copy(alpha = 0.72f)
                } else {
                    ext.successBg.copy(alpha = 0.72f)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (party.totalReturned > 0.005) {
                                if (s.isEn) "Net Receivable" else "মোট পাওনা (বাকি)"
                            } else {
                                if (s.isEn) "Total Money Lent" else "মোট ধার দিয়েছি"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (party.netBalance > 0.005) ext.danger else ext.success
                        )
                        Text(
                            text = BengaliFormat.formatTaka(party.netBalance),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (party.netBalance > 0.005) ext.danger else ext.success
                        )
                    }
                    if (party.totalReturned > 0.005) {
                        Text(
                            text = if (s.isEn) {
                                "Lent: ${BengaliFormat.formatTaka(party.totalGiven)} • Returned: ${BengaliFormat.formatTaka(party.totalReturned)}"
                            } else {
                                "ধার দিয়েছি: ${BengaliFormat.formatTaka(party.totalGiven)} • ফেরত: ${BengaliFormat.formatTaka(party.totalReturned)}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.mutedText
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Outlined.Schedule,
                        contentDescription = null,
                        tint = ext.mutedText,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (s.isEn) {
                            "${party.entryCount} entries • ${BengaliFormat.formatCompactDate(party.latestTimestamp)}"
                        } else {
                            "${BengaliFormat.toBengaliDigits(party.entryCount)}টি এন্ট্রি • ${BengaliFormat.formatCompactDate(party.latestTimestamp)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.mutedText
                    )
                }
                Text(
                    text = if (s.isEn) "Statement →" else "স্টেটমেন্ট দেখুন →",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun RegularBusinessNoteCard(
    note: BusinessNoteEntity,
    tagLabel: String,
    badgeBg: Color,
    badgeFg: Color,
    onEdit: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit
) {
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (note.isPinned) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (note.isPinned) 1.5.dp else 1.dp,
            color = if (note.isPinned) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                ext.cardBorder
            }
        ),
        tonalElevation = if (note.isPinned) 2.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable { onEdit() }
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = badgeBg
                    ) {
                        Text(
                            text = tagLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (note.isPinned) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    Icons.Filled.PushPin,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = if (s.isEn) "Pinned" else "পিন",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onTogglePin,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = if (note.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (s.isEn) "Toggle Pin" else "পিন পরিবর্তন",
                            tint = if (note.isPinned) MaterialTheme.colorScheme.primary else ext.mutedText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = s.delete,
                            tint = ext.danger,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            Text(
                text = note.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = note.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Outlined.Schedule,
                        contentDescription = null,
                        tint = ext.mutedText,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = BengaliFormat.formatDateTime(note.updatedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.mutedText
                    )
                }
                Text(
                    text = if (s.isEn) "Tap to edit" else "এডিট করতে ট্যাপ করুন",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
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
                                painter = painterResource(id = R.drawable.app_icon_fg),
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
