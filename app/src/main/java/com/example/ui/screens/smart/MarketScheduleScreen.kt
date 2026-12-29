package com.example.ui.screens.smart

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.CustomerEntity
import com.example.data.local.MarketScheduleEntity
import com.example.data.local.MarketWeekdays
import com.example.ui.components.DragonCard
import com.example.ui.components.DragonSubTopBar
import com.example.ui.components.rememberPersistentLazyListState
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat

private enum class MarketFilterMode(val label: String) {
    ALL("সব এলাকা"),
    TODAY("আজকে"),
    OFF_DAYS("মার্কেট বন্ধ"),
    HAAT_DAYS("হাট বসে")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarketScheduleScreen(
    schedules: List<MarketScheduleEntity>,
    customers: List<CustomerEntity> = emptyList(),
    onBack: () -> Unit,
    onSave: (MarketScheduleEntity) -> Unit,
    onDelete: (Long) -> Unit,
    onOpenCustomerLedger: (Long) -> Unit = {},
    onCustomerCalled: (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val todayCode = remember { MarketWeekdays.todayCode() }
    val todayFullLabel = remember(todayCode) { MarketWeekdays.fullLabel(todayCode) }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var filterModeName by rememberSaveable { mutableStateOf(MarketFilterMode.ALL.name) }
    val filterMode = MarketFilterMode.entries.firstOrNull { it.name == filterModeName } ?: MarketFilterMode.ALL
    var selectedDayCode by rememberSaveable { mutableStateOf<String?>(null) } // null = all days
    val marketListState = rememberPersistentLazyListState(
        key = "market_${filterMode.name}_${selectedDayCode ?: "ALL"}_${if (searchQuery.isBlank()) "base" else "search"}"
    )
    var editingItem by remember { mutableStateOf<MarketScheduleEntity?>(null) }
    var showFormDialog by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<MarketScheduleEntity?>(null) }
    var viewingMarketCustomers by remember { mutableStateOf<MarketScheduleEntity?>(null) }

    val customersByArea = remember(customers) {
        customers
            .filter { it.marketArea.isNotBlank() }
            .groupBy { it.marketArea.trim().lowercase() }
    }

    val offAccent = if (isDark) Color(0xFFFCA5A5) else Color(0xFFDC2626)
    val offBg = if (isDark) Color(0xFF451A1F) else Color(0xFFFEE2E2)
    val haatAccent = if (isDark) Color(0xFF6EE7B7) else Color(0xFF047857)
    val haatBg = if (isDark) Color(0xFF064E3B) else Color(0xFFD1FAE5)

    val closedTodayCount = remember(schedules, todayCode) {
        schedules.count { todayCode in MarketWeekdays.parseCodes(it.offDays) }
    }
    val haatTodayCount = remember(schedules, todayCode) {
        schedules.count { todayCode in MarketWeekdays.parseCodes(it.haatDays) }
    }

    val filteredSchedules = remember(schedules, searchQuery, filterMode, selectedDayCode, todayCode) {
        val q = searchQuery.trim()
        schedules.filter { item ->
            val offSet = MarketWeekdays.parseCodes(item.offDays)
            val haatSet = MarketWeekdays.parseCodes(item.haatDays)

            val matchesQuery = q.isEmpty() ||
                item.areaName.contains(q, ignoreCase = true) ||
                item.subLocation.contains(q, ignoreCase = true) ||
                item.haatTimeOrNote.contains(q, ignoreCase = true) ||
                MarketWeekdays.orderedList(item.offDays).any { it.fullBn.contains(q) || it.shortBn.contains(q) } ||
                MarketWeekdays.orderedList(item.haatDays).any { it.fullBn.contains(q) || it.shortBn.contains(q) }

            val matchesMode = when (filterMode) {
                MarketFilterMode.ALL -> true
                MarketFilterMode.TODAY -> todayCode in offSet || todayCode in haatSet
                MarketFilterMode.OFF_DAYS -> offSet.isNotEmpty()
                MarketFilterMode.HAAT_DAYS -> haatSet.isNotEmpty()
            }

            val dayFilter = selectedDayCode
            val matchesDay = if (dayFilter == null) true else when (filterMode) {
                MarketFilterMode.OFF_DAYS -> dayFilter in offSet
                MarketFilterMode.HAAT_DAYS -> dayFilter in haatSet
                else -> dayFilter in offSet || dayFilter in haatSet
            }

            matchesQuery && matchesMode && matchesDay
        }.sortedWith(
            compareByDescending<MarketScheduleEntity> {
                val offSet = MarketWeekdays.parseCodes(it.offDays)
                val haatSet = MarketWeekdays.parseCodes(it.haatDays)
                todayCode in offSet || todayCode in haatSet
            }.thenBy { it.areaName.lowercase() }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editingItem = null
                    showFormDialog = true
                },
                icon = { Icon(Icons.Filled.AddLocationAlt, contentDescription = null) },
                text = { Text("নতুন এলাকা", fontWeight = FontWeight.SemiBold) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("market_schedule_add_fab")
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            DragonSubTopBar(
                title = "হাট ও বাজার বন্ধের সূচি",
                subtitle = "স্থান ভেদে সাপ্তাহিক বন্ধ ও হাটের তালিকা",
                onBack = onBack
            )

            LazyColumn(
                state = marketListState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .align(Alignment.CenterHorizontally),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = 96.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Live Today Summary Banner
                item(key = "summary_header") {
                    DragonCard(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDark) 0.28f else 0.42f)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.EventNote,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Column {
                                        Text(
                                            text = "আজ: $todayFullLabel",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "বার অনুযায়ী হাট ও বন্ধের হিসাব",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.mutedText
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Text(
                                        text = "মোট ${BengaliFormat.toBengaliDigits(schedules.size)} টি",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            Spacer(Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SummaryCountTile(
                                    title = "আজ মার্কেট বন্ধ",
                                    countText = "${BengaliFormat.toBengaliDigits(closedTodayCount)} টি",
                                    icon = Icons.Filled.Storefront,
                                    accent = offAccent,
                                    bg = offBg,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        filterModeName = MarketFilterMode.OFF_DAYS.name
                                        selectedDayCode = todayCode
                                    }
                                )
                                SummaryCountTile(
                                    title = "আজ হাট বসে",
                                    countText = "${BengaliFormat.toBengaliDigits(haatTodayCount)} টি",
                                    icon = Icons.Filled.Festival,
                                    accent = haatAccent,
                                    bg = haatBg,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        filterModeName = MarketFilterMode.HAAT_DAYS.name
                                        selectedDayCode = todayCode
                                    }
                                )
                            }
                        }
                    }
                }

                // 2. Search Bar
                item(key = "search_bar") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("বাজার, এলাকা, থানা বা বার লিখুন...") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = "মুছুন")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("market_schedule_search_input")
                    )
                }

                // 3. Mode Filter Chips
                item(key = "mode_filters") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MarketFilterMode.entries.forEach { mode ->
                            FilterChip(
                                selected = filterMode == mode,
                                onClick = {
                                    filterModeName = mode.name
                                    if (mode == MarketFilterMode.TODAY) {
                                        selectedDayCode = null
                                    }
                                },
                                label = {
                                    Text(
                                        text = mode.label,
                                        maxLines = 1,
                                        fontWeight = if (filterMode == mode) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                },
                                leadingIcon = if (filterMode == mode) {
                                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }
                }

                // 4. Day-of-Week Selector Strip
                item(key = "day_strip") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DayFilterChip(
                            label = "সব দিন",
                            selected = selectedDayCode == null,
                            isToday = false,
                            onClick = { selectedDayCode = null }
                        )
                        MarketWeekdays.ALL.forEach { day ->
                            DayFilterChip(
                                label = day.shortBn,
                                selected = selectedDayCode == day.code,
                                isToday = day.code == todayCode,
                                onClick = {
                                    selectedDayCode = if (selectedDayCode == day.code) null else day.code
                                }
                            )
                        }
                    }
                }

                // 5. List or Empty State
                if (filteredSchedules.isEmpty()) {
                    item(key = "empty_state") {
                        DragonCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                    modifier = Modifier.size(64.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Outlined.Storefront,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = if (schedules.isEmpty()) {
                                        "এখনো কোনো বাজার বা হাটের তথ্য নেই"
                                    } else {
                                        "এই ফিল্টারে কোনো এলাকা পাওয়া যায়নি"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = if (schedules.isEmpty()) {
                                        "কোন এলাকায় কোন বার মার্কেট বন্ধ থাকে এবং কোন বার হাট বসে তা যুক্ত করে রাখুন।"
                                    } else {
                                        "সার্চ লেখা বা দিনের ফিল্টার বদলে আবার চেষ্টা করুন।"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText
                                )
                                Spacer(Modifier.height(16.dp))
                                if (schedules.isEmpty()) {
                                    Button(
                                        onClick = {
                                            editingItem = null
                                            showFormDialog = true
                                        },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("প্রথম এলাকা যুক্ত করুন")
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = {
                                            searchQuery = ""
                                            filterModeName = MarketFilterMode.ALL.name
                                            selectedDayCode = null
                                        },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text("সব ফিল্টার রিসেট করুন")
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(filteredSchedules, key = { it.id }) { item ->
                        val areaCustomers = customersByArea[item.areaName.trim().lowercase()].orEmpty()
                        val areaTotalDue = areaCustomers.filter { it.currentBalance > 0.005 }.sumOf { it.currentBalance }
                        MarketScheduleCard(
                            item = item,
                            todayCode = todayCode,
                            customerCount = areaCustomers.size,
                            totalDue = areaTotalDue,
                            offAccent = offAccent,
                            offBg = offBg,
                            haatAccent = haatAccent,
                            haatBg = haatBg,
                            onViewCustomers = { viewingMarketCustomers = item },
                            onEdit = {
                                editingItem = item
                                showFormDialog = true
                            },
                            onDelete = { deleteCandidate = item }
                        )
                    }
                }
            }
        }
    }

    if (showFormDialog) {
        MarketScheduleFormDialog(
            initial = editingItem,
            offAccent = offAccent,
            offBg = offBg,
            haatAccent = haatAccent,
            haatBg = haatBg,
            onDismiss = {
                showFormDialog = false
                editingItem = null
            },
            onSave = { entity ->
                onSave(entity)
                showFormDialog = false
                editingItem = null
            }
        )
    }

    val selectedMarket = viewingMarketCustomers
    if (selectedMarket != null) {
        val marketCustomers = customersByArea[selectedMarket.areaName.trim().lowercase()].orEmpty()
            .sortedByDescending { it.currentBalance }
        MarketCustomersDialog(
            market = selectedMarket,
            customers = marketCustomers,
            todayCode = todayCode,
            offAccent = offAccent,
            offBg = offBg,
            haatAccent = haatAccent,
            haatBg = haatBg,
            onDismiss = { viewingMarketCustomers = null },
            onCall = { customerId, phone ->
                val clean = phone.trim()
                if (clean.isNotEmpty()) {
                    onCustomerCalled(customerId)
                    val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean"))
                    runCatching { context.startActivity(dialIntent) }
                }
            },
            onOpenLedger = { customerId ->
                viewingMarketCustomers = null
                onOpenCustomerLedger(customerId)
            }
        )
    }

    val pendingDelete = deleteCandidate
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            icon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = ext.danger) },
            title = { Text("এলাকা মুছে ফেলবেন?") },
            text = { Text("\"${pendingDelete.areaName}\" এর মার্কেট বন্ধ ও হাটের তালিকা মুছে যাবে।") },
            confirmButton = {
                Button(
                    onClick = {
                        onDelete(pendingDelete.id)
                        deleteCandidate = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger)
                ) {
                    Text("মুছে ফেলুন")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text("বাতিল")
                }
            }
        )
    }
}

@Composable
private fun SummaryCountTile(
    title: String,
    countText: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    bg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.30f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = accent.copy(alpha = 0.16f),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = countText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun DayFilterChip(
    label: String,
    selected: Boolean,
    isToday: Boolean,
    onClick: () -> Unit
) {
    val bgColor = when {
        selected -> MaterialTheme.colorScheme.primary
        isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.surface
    }
    val fgColor = when {
        selected -> MaterialTheme.colorScheme.onPrimary
        isToday -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val borderColor = when {
        selected -> MaterialTheme.colorScheme.primary
        isToday -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.minimumInteractiveComponentSize()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (isToday && !selected) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected || isToday) FontWeight.Bold else FontWeight.Medium,
                color = fgColor,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarketScheduleCard(
    item: MarketScheduleEntity,
    todayCode: String,
    customerCount: Int,
    totalDue: Double,
    offAccent: Color,
    offBg: Color,
    haatAccent: Color,
    haatBg: Color,
    onViewCustomers: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val ext = LocalDragonColors.current
    val offDays = remember(item.offDays) { MarketWeekdays.orderedList(item.offDays) }
    val haatDays = remember(item.haatDays) { MarketWeekdays.orderedList(item.haatDays) }
    val isClosedToday = remember(offDays, todayCode) { offDays.any { it.code == todayCode } }
    val isHaatToday = remember(haatDays, todayCode) { haatDays.any { it.code == todayCode } }

    DragonCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("market_schedule_card_${item.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.areaName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (item.subLocation.isNotBlank()) {
                        Text(
                            text = item.subLocation,
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isClosedToday || isHaatToday) {
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isClosedToday) {
                                StatusPill("আজ বন্ধ", offAccent, offBg)
                            }
                            if (isHaatToday) {
                                StatusPill("আজ হাট", haatAccent, haatBg)
                            }
                        }
                    }
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("market_edit_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "এডিট করুন",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("market_delete_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "মুছুন",
                        tint = ext.danger,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Spacer(Modifier.height(10.dp))

            // Off-days row
            DayBadgeRow(
                label = "বন্ধের দিন:",
                icon = Icons.Filled.DoNotDisturbOn,
                days = offDays,
                emptyText = "নেই (প্রতিদিন খোলা)",
                todayCode = todayCode,
                accent = offAccent,
                bg = offBg
            )

            Spacer(Modifier.height(8.dp))

            // Haat days row
            DayBadgeRow(
                label = "হাটের দিন:",
                icon = Icons.Filled.Festival,
                days = haatDays,
                emptyText = "নির্দিষ্ট হাট নেই",
                todayCode = todayCode,
                accent = haatAccent,
                bg = haatBg
            )

            if (item.haatTimeOrNote.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Schedule,
                            contentDescription = null,
                            tint = ext.mutedText,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = item.haatTimeOrNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (customerCount == 0) {
                            "কোনো কাস্টমার যুক্ত নেই"
                        } else {
                            "কাস্টমার: ${BengaliFormat.toBengaliDigits(customerCount)} জন"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (totalDue > 0.005) {
                        Text(
                            text = "মোট বাকি: ${BengaliFormat.formatTaka(totalDue)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = ext.danger
                        )
                    } else if (customerCount > 0) {
                        Text(
                            text = "মোট বাকি: ${BengaliFormat.formatTaka(0.0)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.mutedText
                        )
                    }
                }
                FilledTonalButton(
                    onClick = onViewCustomers,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("market_view_customers_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.People,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "কাস্টমার দেখুন",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun MarketCustomersDialog(
    market: MarketScheduleEntity,
    customers: List<CustomerEntity>,
    todayCode: String,
    offAccent: Color,
    offBg: Color,
    haatAccent: Color,
    haatBg: Color,
    onDismiss: () -> Unit,
    onCall: (Long, String) -> Unit,
    onOpenLedger: (Long) -> Unit
) {
    val ext = LocalDragonColors.current
    val totalDue = remember(customers) {
        customers.filter { it.currentBalance > 0.005 }.sumOf { it.currentBalance }
    }
    val isClosedToday = remember(market.offDays, todayCode) {
        todayCode in MarketWeekdays.parseCodes(market.offDays)
    }
    val isHaatToday = remember(market.haatDays, todayCode) {
        todayCode in MarketWeekdays.parseCodes(market.haatDays)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .widthIn(max = 520.dp)
                .heightIn(max = 620.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = market.areaName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "কাস্টমার: ${BengaliFormat.toBengaliDigits(customers.size)} জন • মোট বাকি: ${BengaliFormat.formatTaka(totalDue)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (totalDue > 0.005) ext.danger else ext.mutedText
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন")
                    }
                }

                if (isClosedToday || isHaatToday) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isClosedToday) StatusPill("আজ বন্ধ", offAccent, offBg)
                        if (isHaatToday) StatusPill("আজ হাট", haatAccent, haatBg)
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Spacer(Modifier.height(10.dp))

                if (customers.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PeopleOutline,
                            contentDescription = null,
                            tint = ext.mutedText,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "এই বাজারে কোনো কাস্টমার ট্যাগ করা নেই",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "কাস্টমার যুক্ত বা এডিট করার সময় \"${market.areaName}\" এলাকা নির্বাচন করুন।",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.mutedText
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(customers, key = { it.id }) { cust ->
                            Surface(
                                onClick = { onOpenLedger(cust.id) },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("market_customer_row_${cust.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = cust.name.trim().firstOrNull()?.uppercase() ?: "ক",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cust.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = cust.phone.ifBlank { "ফোন নম্বর নেই" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ext.mutedText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = if (cust.currentBalance > 0.005) {
                                                BengaliFormat.formatTaka(cust.currentBalance)
                                            } else {
                                                "পরিশোধিত"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (cust.currentBalance > 0.005) ext.danger else MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "খাতা খুলুন",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (cust.phone.isNotBlank()) {
                                        IconButton(
                                            onClick = { onCall(cust.id, cust.phone) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("market_customer_call_${cust.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Call,
                                                contentDescription = "কল করুন",
                                                tint = Color(0xFF059669),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("বন্ধ করুন")
                }
            }
        }
    }
}

@Composable
private fun StatusPill(text: String, accent: Color, bg: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        border = BorderStroke(0.8.dp, accent.copy(alpha = 0.4f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            fontWeight = FontWeight.Bold,
            color = accent,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayBadgeRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    days: List<com.example.data.local.MarketWeekday>,
    emptyText: String,
    todayCode: String,
    accent: Color,
    bg: Color
) {
    val ext = LocalDragonColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.widthIn(min = 68.dp)
        )
        Spacer(Modifier.width(6.dp))
        if (days.isEmpty()) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodySmall,
                color = ext.mutedText
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                days.forEach { day ->
                    val isToday = day.code == todayCode
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isToday) accent else bg,
                        border = BorderStroke(0.8.dp, accent.copy(alpha = if (isToday) 1f else 0.35f))
                    ) {
                        Text(
                            text = day.fullBn,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isToday) Color.White else accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarketScheduleFormDialog(
    initial: MarketScheduleEntity?,
    offAccent: Color,
    offBg: Color,
    haatAccent: Color,
    haatBg: Color,
    onDismiss: () -> Unit,
    onSave: (MarketScheduleEntity) -> Unit
) {
    var areaName by remember(initial) { mutableStateOf(initial?.areaName ?: "") }
    var subLocation by remember(initial) { mutableStateOf(initial?.subLocation ?: "") }
    var offDays by remember(initial) { mutableStateOf(MarketWeekdays.parseCodes(initial?.offDays ?: "")) }
    var haatDays by remember(initial) { mutableStateOf(MarketWeekdays.parseCodes(initial?.haatDays ?: "")) }
    var note by remember(initial) { mutableStateOf(initial?.haatTimeOrNote ?: "") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .widthIn(max = 520.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = if (initial == null) "নতুন এলাকা / বাজার যুক্ত করুন" else "তথ্য সম্পাদনা করুন",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "মার্কেট বন্ধ ও হাট বসার দিন নির্ধারণ করুন",
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalDragonColors.current.mutedText
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন")
                    }
                }

                Spacer(Modifier.height(14.dp))

                OutlinedTextField(
                    value = areaName,
                    onValueChange = {
                        areaName = it
                        errorMsg = null
                    },
                    label = { Text("বাজার বা এলাকার নাম *") },
                    placeholder = { Text("যেমন: নিউ মার্কেট, সাভার বাজার") },
                    leadingIcon = { Icon(Icons.Outlined.Storefront, contentDescription = null) },
                    singleLine = true,
                    isError = errorMsg != null,
                    supportingText = errorMsg?.let { msg -> { Text(msg) } },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("market_form_area_input")
                )

                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = subLocation,
                    onValueChange = { subLocation = it },
                    label = { Text("থানা / জেলা / ঠিকানা (ঐচ্ছিক)") },
                    placeholder = { Text("যেমন: বাগেরহাট সদর, খুলনা") },
                    leadingIcon = { Icon(Icons.Outlined.Place, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(16.dp))

                Text(
                    text = "সাপ্তাহিক মার্কেট বন্ধের দিন (একাধিক নির্বাচন করা যাবে)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = offAccent
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MarketWeekdays.ALL.forEach { day ->
                        val selected = day.code in offDays
                        Surface(
                            onClick = {
                                offDays = if (selected) offDays - day.code else offDays + day.code
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) offAccent else offBg.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, offAccent.copy(alpha = if (selected) 1f else 0.35f)),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = day.shortBn,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) Color.White else offAccent,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                Text(
                    text = "সাপ্তাহিক হাট বসার দিন (একাধিক নির্বাচন করা যাবে)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = haatAccent
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MarketWeekdays.ALL.forEach { day ->
                        val selected = day.code in haatDays
                        Surface(
                            onClick = {
                                haatDays = if (selected) haatDays - day.code else haatDays + day.code
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) haatAccent else haatBg.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, haatAccent.copy(alpha = if (selected) 1f else 0.35f)),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = day.shortBn,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) Color.White else haatAccent,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("হাটের সময় / বিশেষ মন্তব্য (ঐচ্ছিক)") },
                    placeholder = { Text("যেমন: সকাল ৭টা - দুপুর ২টা বড় হাট, অর্ধবেলা বন্ধ") },
                    leadingIcon = { Icon(Icons.Outlined.Schedule, contentDescription = null) },
                    minLines = 2,
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("বাতিল")
                    }
                    Button(
                        onClick = {
                            if (areaName.trim().isEmpty()) {
                                errorMsg = "অনুগ্রহ করে বাজার বা এলাকার নাম লিখুন"
                                return@Button
                            }
                            onSave(
                                MarketScheduleEntity(
                                    id = initial?.id ?: 0L,
                                    areaName = areaName.trim(),
                                    subLocation = subLocation.trim(),
                                    offDays = MarketWeekdays.serializeCodes(offDays),
                                    haatDays = MarketWeekdays.serializeCodes(haatDays),
                                    haatTimeOrNote = note.trim(),
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                        },
                        modifier = Modifier
                            .weight(1.3f)
                            .height(48.dp)
                            .testTag("market_form_save_btn")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("সংরক্ষণ করুন")
                    }
                }
            }
        }
    }
}
