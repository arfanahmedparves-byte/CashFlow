package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.CustomerEntity
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerType
import com.example.data.local.ShopSettings
import com.example.data.local.SupplierEntity
import com.example.data.local.SupplierTransactionEntity
import com.example.ui.components.*
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import com.example.util.LocalAppStrings
import com.example.util.PrintHelper
import com.example.util.SmartSearch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomersScreen(
    customers: List<CustomerEntity>,
    ledgerEntries: List<LedgerEntryEntity>,
    settings: ShopSettings,
    marketSchedules: List<com.example.data.local.MarketScheduleEntity> = emptyList(),
    onBack: () -> Unit,
    onAddCustomer: (String, String, String, Double) -> Unit,
    onAddCustomerWithMarket: ((String, String, String, Double, String) -> Unit)? = null,
    onAddCustomerFull: ((String, String, String, Double, String, String) -> Unit)? = null,
    onOpenQuickEntry: (Long) -> Unit,
    onOpenLedger: (Long) -> Unit,
    onCustomerCalled: (Long) -> Unit = {},
    onShowMessage: (String) -> Unit
) {
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var filterMode by rememberSaveable { mutableStateOf("ALL") } // ALL, DUE, PAID, NO_MAP
    var hideZeroBalance by rememberSaveable { mutableStateOf(false) }
    var sortByDue by rememberSaveable { mutableStateOf(false) }
    val customersListState = rememberPersistentLazyListState(
        key = "customers_${filterMode}_${hideZeroBalance}_${sortByDue}_${if (query.isBlank()) "base" else "search"}"
    )
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var pendingMarketArea by remember { mutableStateOf("") }
    var pendingLocationUrl by remember { mutableStateOf("") }

    val todayCode = remember { com.example.data.local.MarketWeekdays.todayCode() }
    val scheduleByName = remember(marketSchedules) {
        marketSchedules.associateBy { it.areaName.trim().lowercase() }
    }
    val allMarketNames = remember(marketSchedules, customers) {
        (marketSchedules.map { it.areaName.trim() } + customers.map { it.marketArea.trim() })
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .sorted()
    }

    val latestLedgerByCustomer = remember(ledgerEntries) {
        ledgerEntries
            .sortedWith(compareByDescending<LedgerEntryEntity> { it.timestamp }.thenByDescending { it.id })
            .groupBy { it.customerId }
            .mapValues { (_, list) -> list.firstOrNull() }
    }

    val filtered = remember(customers, query, filterMode, hideZeroBalance, sortByDue) {
        val q = query.trim()
        val base = customers.filter { c ->
            val matchesQuery = SmartSearch.matches(q, c.name, c.phone, c.address, c.marketArea)
            val matchesFilter = when (filterMode) {
                "DUE" -> c.currentBalance > 0.005
                "PAID" -> c.currentBalance <= 0.005
                "NO_MAP" -> c.locationUrl.isBlank()
                else -> true
            }
            val matchesZeroToggle = !hideZeroBalance || kotlin.math.abs(c.currentBalance) > 0.005
            matchesQuery && matchesFilter && matchesZeroToggle
        }
        if (sortByDue) base.sortedByDescending { it.currentBalance } else base
    }

    val dueCount = remember(customers) { customers.count { it.currentBalance > 0.005 } }
    val noMapCount = remember(customers) { customers.count { it.locationUrl.isBlank() } }

    val totalDue = remember(filtered) {
        filtered.filter { it.currentBalance > 0.005 }.sumOf { it.currentBalance }
    }

    val pdfSaverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            val ok = PrintHelper.writeCustomerListPdf(
                context = context,
                outputUri = uri,
                shopName = settings.shopName,
                shopPhone = settings.shopPhone,
                shopAddress = settings.shopAddress,
                customers = filtered
            )
            onShowMessage(if (ok) "কাস্টমার রিপোর্ট পিডিএফ ডাউনলোড হয়েছে" else "পিডিএফ তৈরি করা যায়নি")
        }
    }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = s.modCustomers,
                onBack = onBack,
                actions = {
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = if (s.isEn) "More options" else "আরও অপশন", tint = Color.White)
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (s.isEn) "Download PDF" else "পিডিএফ ডাউনলোড করুন") },
                                leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    pdfSaverLauncher.launch("customers_report.pdf")
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (sortByDue) (if (s.isEn) "Sort by Recent" else "সাম্প্রতিক অনুযায়ী সাজান")
                                        else (if (s.isEn) "Sort by Due" else "বাকি অনুযায়ী সাজান")
                                    )
                                },
                                leadingIcon = { Icon(Icons.Outlined.Sort, contentDescription = null) },
                                onClick = {
                                    sortByDue = !sortByDue
                                    showOverflowMenu = false
                                }
                            )
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                icon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
                text = { Text(if (s.isEn) "New Customer" else "নতুন কাস্টমার") },
                shape = RoundedCornerShape(28.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                modifier = Modifier.testTag("add_customer_fab")
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 12.dp)
        ) {
            SmoothReveal(index = 0) {
            // Filter pill row matching Screenshot 1
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item {
                        val allCount = BengaliFormat.toBengaliDigits(customers.size)
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (filterMode == "ALL") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                            border = if (filterMode == "ALL") null else BorderStroke(1.dp, ext.cardBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .height(38.dp)
                                .clickable { filterMode = "ALL" }
                                .testTag("customers_all_filter_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                Text(
                                    text = "${if (s.isEn) "All" else "সব"} ($allCount)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (filterMode == "ALL") Color.White else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    item {
                        val dueCountText = BengaliFormat.toBengaliDigits(dueCount)
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (filterMode == "DUE") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                            border = if (filterMode == "DUE") null else BorderStroke(1.dp, ext.cardBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .height(38.dp)
                                .clickable { filterMode = if (filterMode == "DUE") "ALL" else "DUE" }
                                .testTag("customers_due_filter_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                Text(
                                    text = "${s.dueLabel} ($dueCountText)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (filterMode == "DUE") Color.White else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    item {
                        val noMapCountText = BengaliFormat.toBengaliDigits(noMapCount)
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (filterMode == "NO_MAP") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                            border = if (filterMode == "NO_MAP") null else BorderStroke(1.dp, ext.cardBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .height(38.dp)
                                .clickable { filterMode = if (filterMode == "NO_MAP") "ALL" else "NO_MAP" }
                                .testTag("customers_no_map_filter_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.LocationOff,
                                    contentDescription = if (s.isEn) "Customers without map location" else "ম্যাপ লোকেশন ছাড়া কাস্টমার",
                                    tint = if (filterMode == "NO_MAP") Color.White else ext.mutedText,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "${if (s.isEn) "No Map" else "ম্যাপ নেই"} ($noMapCountText)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (filterMode == "NO_MAP") Color.White else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.width(6.dp))

                // Right-side Hide-Zero toggle + Report/PDF Icon Button
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (hideZeroBalance) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                        border = if (hideZeroBalance) null else BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(38.dp)
                            .clickable { hideZeroBalance = !hideZeroBalance }
                            .testTag("customers_hide_zero_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (hideZeroBalance) Icons.Filled.VisibilityOff else Icons.Outlined.VisibilityOff,
                                contentDescription = if (s.isEn) "Hide zero balance" else "শূন্য বাকি লুকান",
                                tint = if (hideZeroBalance) Color.White else ext.mutedText,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (s.isEn) "Hide 0" else "০ লুকান",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (hideZeroBalance) Color.White else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier
                            .size(38.dp)
                            .clickable {
                                pdfSaverLauncher.launch("কাস্টমার_তালিকা_রিপোর্ট.pdf")
                            }
                            .testTag("customers_pdf_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.ListAlt,
                                contentDescription = "কাস্টমার রিপোর্ট পিডিএফ",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
            }

            SmoothReveal(index = 1, modifier = Modifier.weight(1f)) {
            // Main bordered white/surface table card matching Screenshot 1
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 12.dp),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.cardBorder)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Search Row ("খুঁজুন")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Search,
                            contentDescription = null,
                            tint = ext.mutedText,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(if (s.isEn) "Search" else "খুঁজুন", color = ext.mutedText, style = MaterialTheme.typography.bodyLarge)
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth().testTag("customers_search_input")
                            )
                        }
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Filled.Clear, contentDescription = s.clear, tint = ext.mutedText, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    HorizontalDivider(color = ext.cardBorder)

                    // Summary Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (s.isEn) "Total" else "মোট",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "${BengaliFormat.formatTaka(totalDue)} (${s.dueLabel})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = ext.danger
                        )
                    }

                    HorizontalDivider(color = ext.cardBorder)

                    if (filtered.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ext.subtleSurface.copy(alpha = 0.45f))
                                .padding(horizontal = 14.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.SwipeRight,
                                    contentDescription = null,
                                    tint = ext.success,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (s.isEn) "Swipe right: Call" else "ডানে সোয়াইপ: কল",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.mutedText
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (s.isEn) "Swipe left: Quick Entry" else "বামে সোয়াইপ: দ্রুত এন্ট্রি",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.mutedText
                                )
                                Icon(
                                    imageVector = Icons.Outlined.SwipeLeft,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                        HorizontalDivider(color = ext.cardBorder)
                    }

                    if (filtered.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            EmptyStateView(
                                icon = Icons.Outlined.PeopleOutline,
                                title = "কোনো কাস্টমার পাওয়া যায়নি",
                                subtitle = "নতুন কাস্টমার যুক্ত করতে নিচের বাটনে চাপ দিন"
                            )
                        }
                    } else {
                        LazyColumn(
                            state = customersListState,
                            contentPadding = PaddingValues(bottom = 84.dp)
                        ) {
                            items(filtered, key = { it.id }) { c ->
                                val lastEntry = latestLedgerByCustomer[c.id]
                                val lastTag = if (lastEntry != null) {
                                    val typeLabel = LedgerType.entries.firstOrNull { it.name == lastEntry.type }?.labelBn ?: ""
                                    val amt = if (lastEntry.saleAmount > 0.0) lastEntry.saleAmount else lastEntry.depositAmount
                                    if (amt > 0.0) "$typeLabel ৳${BengaliFormat.formatNumber(amt)}" else typeLabel
                                } else {
                                    if (c.openingBalance > 0.0) "জের ৳${BengaliFormat.formatNumber(c.openingBalance)}" else "নতুন খাতা"
                                }

                                val bal = c.currentBalance
                                val balText = when {
                                    bal > 0.005 -> BengaliFormat.formatNumber(bal)
                                    bal < -0.005 -> BengaliFormat.formatNumber(-bal)
                                    else -> "০"
                                }
                                val balColor = when {
                                    bal > 0.005 -> ext.danger
                                    bal < -0.005 -> ext.success
                                    else -> ext.mutedText
                                }

                                val swipeState = rememberSwipeToDismissBoxState(
                                    confirmValueChange = { value ->
                                        when (value) {
                                            SwipeToDismissBoxValue.StartToEnd -> {
                                                val cleanPhone = BengaliFormat.toEnglishDigits(c.phone)
                                                    .filter { it.isDigit() || it == '+' }
                                                if (cleanPhone.isBlank()) {
                                                    onShowMessage("ফোন নম্বর দেওয়া নেই")
                                                } else {
                                                    try {
                                                        onCustomerCalled(c.id)
                                                        context.startActivity(
                                                            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleanPhone"))
                                                        )
                                                    } catch (_: Exception) {
                                                        onShowMessage("ডায়ালার খোলা যায়নি")
                                                    }
                                                }
                                                false
                                            }
                                            SwipeToDismissBoxValue.EndToStart -> {
                                                onOpenQuickEntry(c.id)
                                                false
                                            }
                                            SwipeToDismissBoxValue.Settled -> false
                                        }
                                    }
                                )

                                SwipeToDismissBox(
                                    state = swipeState,
                                    backgroundContent = {
                                        val dir = swipeState.dismissDirection
                                        val bgColor = when (dir) {
                                            SwipeToDismissBoxValue.StartToEnd -> ext.success
                                            SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.primary
                                            SwipeToDismissBoxValue.Settled -> Color.Transparent
                                        }
                                        val align = when (dir) {
                                            SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
                                            else -> Alignment.CenterEnd
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(bgColor)
                                                .padding(horizontal = 20.dp),
                                            contentAlignment = align
                                        ) {
                                            if (dir == SwipeToDismissBoxValue.StartToEnd) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Call,
                                                        contentDescription = "কল করুন",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                    Text(
                                                        text = "কল করুন",
                                                        color = Color.White,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            } else if (dir == SwipeToDismissBoxValue.EndToStart) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Text(
                                                        text = "দ্রুত এন্ট্রি",
                                                        color = Color.White,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Icon(
                                                        imageVector = Icons.Filled.EditNote,
                                                        contentDescription = "দ্রুত এন্ট্রি",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    content = {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(IntrinsicSize.Min)
                                                .background(MaterialTheme.colorScheme.surface)
                                                .clickable { onOpenQuickEntry(c.id) }
                                                .testTag("customer_row_${c.id}"),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(start = 12.dp, end = 10.dp, top = 11.dp, bottom = 11.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                                    modifier = Modifier.size(40.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = Icons.Outlined.Person,
                                                            contentDescription = null,
                                                            tint = ext.mutedText,
                                                            modifier = Modifier.size(22.dp)
                                                        )
                                                    }
                                                }
                                                Spacer(Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Text(
                                                            text = c.name,
                                                            style = MaterialTheme.typography.titleMedium.copy(
                                                                fontSize = 15.5.sp,
                                                                lineHeight = 20.sp
                                                            ),
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false)
                                                        )
                                                        if (c.locationUrl.isNotBlank()) {
                                                            Icon(
                                                                imageVector = Icons.Filled.LocationOn,
                                                                contentDescription = "ম্যাপ লিংক সংরক্ষিত",
                                                                tint = MaterialTheme.colorScheme.primary,
                                                                modifier = Modifier.size(14.dp)
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = BengaliFormat.toEnglishDigits(c.phone),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = ext.mutedText,
                                                        maxLines = 1
                                                    )
                                                    if (c.marketArea.isNotBlank()) {
                                                        val sched = scheduleByName[c.marketArea.trim().lowercase()]
                                                        val isOffToday = sched != null && todayCode in com.example.data.local.MarketWeekdays.parseCodes(sched.offDays)
                                                        val isHaatToday = sched != null && todayCode in com.example.data.local.MarketWeekdays.parseCodes(sched.haatDays)
                                                        val tagText = when {
                                                            isHaatToday -> "${c.marketArea} • আজ হাট"
                                                            isOffToday -> "${c.marketArea} • আজ বন্ধ"
                                                            else -> c.marketArea
                                                        }
                                                        val tagColor = when {
                                                            isHaatToday -> Color(0xFF047857)
                                                            isOffToday -> ext.danger
                                                            else -> MaterialTheme.colorScheme.primary
                                                        }
                                                        Text(
                                                            text = tagText,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = tagColor,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                Column(horizontalAlignment = Alignment.End) {
                                                    Text(
                                                        text = balText,
                                                        style = MaterialTheme.typography.titleMedium.copy(
                                                            fontSize = 15.5.sp,
                                                            lineHeight = 20.sp
                                                        ),
                                                        fontWeight = FontWeight.Bold,
                                                        color = balColor,
                                                        textAlign = TextAlign.End
                                                    )
                                                    Text(
                                                        text = lastTag,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = ext.mutedText,
                                                        maxLines = 1
                                                    )
                                                }
                                            }

                                            VerticalDivider(color = ext.cardBorder, thickness = 1.dp)

                                            // Right-side Report Icon Cell matching Screenshot 1
                                            Box(
                                                modifier = Modifier
                                                    .width(54.dp)
                                                    .fillMaxHeight()
                                                    .background(ext.subtleSurface.copy(alpha = 0.55f))
                                                    .clickable { onOpenLedger(c.id) }
                                                    .testTag("customer_report_btn_${c.id}"),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.ListAlt,
                                                    contentDescription = "${c.name} এর লেনদেন বিবরণ",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                        }
                                    }
                                )
                                HorizontalDivider(color = ext.cardBorder)
                            }
                        }
                    }
                }
            }
            }
        }
    }

    if (showAddDialog) {
        AddCustomerModal(
            existingCustomers = customers,
            marketAreaOptions = allMarketNames,
            showMarketAreaField = true,
            onSaveMarketArea = { pendingMarketArea = it },
            showLocationUrlField = true,
            onSaveLocationUrl = { pendingLocationUrl = it },
            onDismiss = {
                pendingMarketArea = ""
                pendingLocationUrl = ""
                showAddDialog = false
            },
            onSave = { name, phone, address, opening ->
                when {
                    onAddCustomerFull != null -> {
                        onAddCustomerFull(name, phone, address, opening, pendingMarketArea, pendingLocationUrl)
                    }
                    onAddCustomerWithMarket != null -> {
                        onAddCustomerWithMarket(name, phone, address, opening, pendingMarketArea)
                    }
                    else -> onAddCustomer(name, phone, address, opening)
                }
                pendingMarketArea = ""
                pendingLocationUrl = ""
                showAddDialog = false
            }
        )
    }
}

@Composable
fun SuppliersScreen(
    suppliers: List<SupplierEntity>,
    transactions: List<SupplierTransactionEntity>,
    onBack: () -> Unit,
    onSaveSupplier: (
        existingId: Long?,
        name: String,
        entityType: String,
        companyName: String,
        phone: String,
        address: String,
        category: String,
        notes: String,
        direction: String,
        amount: Double,
        txDescription: String,
        txTimestamp: Long
    ) -> Unit,
    onAddSupplierTx: (Long, String, Double, String, Long) -> Unit,
    onDeleteSupplier: (SupplierEntity) -> Unit
) {
    val ext = LocalDragonColors.current
    val str = LocalAppStrings.current
    val context = LocalContext.current
    var showSupplierModal by remember { mutableStateOf(false) }
    var editingSupplier by remember { mutableStateOf<SupplierEntity?>(null) }
    var selectedSupplierForHistory by remember { mutableStateOf<SupplierEntity?>(null) }
    var supplierToDelete by remember { mutableStateOf<SupplierEntity?>(null) }
    val suppliersListState = rememberPersistentLazyListState("suppliers_list")

    val totalDebo = remember(suppliers) { suppliers.sumOf { it.payableAmount } }
    val totalPabo = remember(suppliers) { suppliers.sumOf { it.receivableAmount } }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = str.modSuppliers,
                subtitle = if (str.isEn) "Total ${suppliers.size} suppliers" else "মোট ${BengaliFormat.toBengaliDigits(suppliers.size)} জন সাপ্লায়ার",
                onBack = onBack
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editingSupplier = null
                    showSupplierModal = true
                },
                icon = { Icon(Icons.Filled.AddBusiness, contentDescription = null) },
                text = { Text(if (str.isEn) "New Supplier" else "নতুন সাপ্লায়ার") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                modifier = Modifier.testTag("add_supplier_fab")
            )
        }
    ) { innerPadding ->
        LazyColumn(
            state = suppliersListState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SmoothReveal(index = 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DragonCard(modifier = Modifier.weight(1f), containerColor = ext.dangerBg) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("সাপ্লায়ার দেবো", style = MaterialTheme.typography.labelMedium, color = ext.danger)
                            Text(
                                BengaliFormat.formatTaka(totalDebo),
                                style = MaterialTheme.typography.titleLarge,
                                color = ext.danger
                            )
                        }
                    }
                    DragonCard(modifier = Modifier.weight(1f), containerColor = ext.successBg) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("সাপ্লায়ার পাবো", style = MaterialTheme.typography.labelMedium, color = ext.success)
                            Text(
                                BengaliFormat.formatTaka(totalPabo),
                                style = MaterialTheme.typography.titleLarge,
                                color = ext.success
                            )
                        }
                    }
                }
                }
            }

            if (suppliers.isEmpty()) {
                item {
                    EmptyStateView(
                        icon = Icons.Outlined.Store,
                        title = "কোনো সাপ্লায়ার নেই",
                        subtitle = "ব্যক্তি বা কোম্পানি সাপ্লায়ার যুক্ত করুন"
                    )
                }
            } else {
                items(suppliers, key = { it.id }) { s ->
                    DragonCard(onClick = { selectedSupplierForHistory = s }) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                if (s.entityType == "COMPANY") Icons.Filled.Business else Icons.Filled.Person,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(s.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            if (s.entityType == "COMPANY") "কোম্পানি • ${s.companyName.ifBlank { s.category }}"
                                            else "ব্যক্তি • ${s.category.ifBlank { "সাপ্লায়ার" }}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.mutedText
                                        )
                                    }
                                }
                                if (s.phone.isNotBlank()) {
                                    IconButton(onClick = {
                                        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${s.phone}")))
                                    }) {
                                        Icon(Icons.Filled.Call, contentDescription = "কল", tint = ext.success)
                                    }
                                }
                                IconButton(
                                    onClick = { supplierToDelete = s },
                                    modifier = Modifier.testTag("delete_supplier_btn_${s.id}")
                                ) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "সাপ্লায়ার ডিলিট করুন",
                                        tint = ext.danger
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "দেবো: ${BengaliFormat.formatTaka(s.payableAmount)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ext.danger
                                )
                                Text(
                                    "পাবো: ${BengaliFormat.formatTaka(s.receivableAmount)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ext.success
                                )
                                TextButton(onClick = {
                                    editingSupplier = s
                                    showSupplierModal = true
                                }) {
                                    Text("এন্ট্রি / এডিট")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSupplierModal) {
        SupplierEntryModal(
            existing = editingSupplier,
            onDismiss = { showSupplierModal = false },
            onSave = { name, entityType, companyName, phone, address, category, notes, direction, amount, desc, ts ->
                onSaveSupplier(
                    editingSupplier?.id,
                    name,
                    entityType,
                    companyName,
                    phone,
                    address,
                    category,
                    notes,
                    direction,
                    amount,
                    desc,
                    ts
                )
                showSupplierModal = false
            }
        )
    }

    if (selectedSupplierForHistory != null) {
        val sup = selectedSupplierForHistory!!
        val supTxs = remember(transactions, sup.id) { transactions.filter { it.supplierId == sup.id } }
        var quickAmount by remember { mutableStateOf("") }
        var quickDirection by remember { mutableStateOf("DEBO") }
        var quickDesc by remember { mutableStateOf("") }
        var quickTs by remember { mutableStateOf(System.currentTimeMillis()) }

        AlertDialog(
            onDismissRequest = { selectedSupplierForHistory = null },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${sup.name} — লেনদেন",
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(
                        onClick = {
                            selectedSupplierForHistory = null
                            editingSupplier = sup
                            showSupplierModal = true
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = "এডিট করুন")
                    }
                    IconButton(
                        onClick = {
                            selectedSupplierForHistory = null
                            supplierToDelete = sup
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "ডিলিট করুন", tint = ext.danger)
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = quickDirection == "DEBO",
                            onClick = { quickDirection = "DEBO" },
                            label = { Text("দেবো") }
                        )
                        FilterChip(
                            selected = quickDirection == "PABO",
                            onClick = { quickDirection = "PABO" },
                            label = { Text("পাবো") }
                        )
                    }
                    DateTimePickerRow(timestamp = quickTs, onTimestampChange = { quickTs = it })
                    OutlinedTextField(
                        value = quickAmount,
                        onValueChange = { quickAmount = it },
                        label = { Text("টাকার পরিমাণ (৳)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = quickDesc,
                        onValueChange = { quickDesc = it },
                        label = { Text("বিবরণ") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val amt = BengaliFormat.parseAmount(quickAmount)
                            if (amt > 0) {
                                onAddSupplierTx(sup.id, quickDirection, amt, quickDesc, quickTs)
                                selectedSupplierForHistory = null
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("লেনদেন যুক্ত করুন") }

                    if (supTxs.isNotEmpty()) {
                        HorizontalDivider()
                        LazyColumn(modifier = Modifier.heightIn(max = 180.dp)) {
                            items(supTxs, key = { it.id }) { tx ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(tx.description, style = MaterialTheme.typography.bodySmall)
                                        Text(
                                            BengaliFormat.formatDateTime(tx.timestamp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.mutedText
                                        )
                                    }
                                    Text(
                                        "${if (tx.direction == "DEBO") "দেবো" else "পাবো"} ${BengaliFormat.formatTaka(tx.amount)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (tx.direction == "DEBO") ext.danger else ext.success
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedSupplierForHistory = null }) { Text("বন্ধ করুন") }
            }
        )
    }

    if (supplierToDelete != null) {
        val target = supplierToDelete!!
        AlertDialog(
            onDismissRequest = { supplierToDelete = null },
            title = { Text("সাপ্লায়ার ডিলিট করবেন?") },
            text = {
                Text("\"${target.name}\" এবং তার সকল লেনদেনের হিসাব স্থায়ীভাবে মুছে যাবে। আপনি কি নিশ্চিত?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSupplier(target)
                        supplierToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger),
                    modifier = Modifier.testTag("confirm_delete_supplier_btn")
                ) { Text("হ্যাঁ, ডিলিট করুন") }
            },
            dismissButton = {
                TextButton(onClick = { supplierToDelete = null }) { Text("বাতিল") }
            }
        )
    }
}

@Composable
private fun SupplierEntryModal(
    existing: SupplierEntity?,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        entityType: String,
        companyName: String,
        phone: String,
        address: String,
        category: String,
        notes: String,
        direction: String,
        amount: Double,
        txDescription: String,
        txTimestamp: Long
    ) -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0 = জের, 1 = অন্যান্য তথ্য
    var entityType by remember { mutableStateOf(existing?.entityType ?: "PERSON") }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var companyName by remember { mutableStateOf(existing?.companyName ?: "") }
    var phone by remember { mutableStateOf(existing?.phone ?: "") }
    var address by remember { mutableStateOf(existing?.address ?: "") }
    var category by remember { mutableStateOf(existing?.category ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var direction by remember { mutableStateOf("DEBO") }
    var amountStr by remember { mutableStateOf("") }
    var txDesc by remember { mutableStateOf("") }
    var txTimestamp by remember { mutableStateOf(System.currentTimeMillis()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "নতুন সাপ্লায়ার" else "সাপ্লায়ার আপডেট") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // ব্যক্তি / কোম্পানি নির্বাচন
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = entityType == "PERSON",
                        onClick = { entityType = "PERSON" },
                        leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("ব্যক্তি") }
                    )
                    FilterChip(
                        selected = entityType == "COMPANY",
                        onClick = { entityType = "COMPANY" },
                        leadingIcon = { Icon(Icons.Filled.Business, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("কোম্পানি") }
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (entityType == "COMPANY") "প্রতিষ্ঠান / ব্যক্তির নাম *" else "সাপ্লায়ারের নাম *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // জের ও অন্যান্য তথ্য ট্যাব
                TabRow(selectedTabIndex = activeTab) {
                    Tab(selected = activeTab == 0, onClick = { activeTab = 0 }, text = { Text("জের") })
                    Tab(selected = activeTab == 1, onClick = { activeTab = 1 }, text = { Text("অন্যান্য তথ্য") })
                }

                if (activeTab == 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = direction == "PABO",
                            onClick = { direction = "PABO" },
                            label = { Text("পাবো") }
                        )
                        FilterChip(
                            selected = direction == "DEBO",
                            onClick = { direction = "DEBO" },
                            label = { Text("দেবো") }
                        )
                    }
                    OutlinedTextField(
                        value = amountStr,
                        onValueChange = { amountStr = it },
                        label = { Text("টাকার পরিমাণ (৳)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    DateTimePickerRow(timestamp = txTimestamp, onTimestampChange = { txTimestamp = it })
                    OutlinedTextField(
                        value = txDesc,
                        onValueChange = { txDesc = it },
                        label = { Text("বিবরণ") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    if (entityType == "COMPANY") {
                        OutlinedTextField(
                            value = companyName,
                            onValueChange = { companyName = it },
                            label = { Text("কোম্পানির নাম") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("মোবাইল নম্বর") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text("ঠিকানা") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text("ক্যাটাগরি (যেমন: খাদ্য, প্রসাধনী)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("অতিরিক্ত নোট") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(
                            name,
                            entityType,
                            companyName,
                            phone,
                            address,
                            category,
                            notes,
                            direction,
                            BengaliFormat.parseAmount(amountStr),
                            txDesc,
                            txTimestamp
                        )
                    }
                },
                enabled = name.isNotBlank()
            ) { Text("সংরক্ষণ করুন") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বাতিল") }
        }
    )
}
