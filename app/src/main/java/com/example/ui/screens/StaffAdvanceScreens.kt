package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ShopSettings
import com.example.data.local.StaffAdvanceEntity
import com.example.data.local.StaffEntity
import com.example.ui.components.DragonCard
import com.example.ui.components.DragonSubTopBar
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import com.example.util.LocalAppStrings
import com.example.util.PrintHelper
import java.util.Calendar
import java.util.TimeZone

@Composable
fun StaffAdvanceListScreen(
    staffList: List<StaffEntity>,
    advanceList: List<StaffAdvanceEntity>,
    onBack: () -> Unit,
    onOpenStaffAdvance: (Long) -> Unit,
    onOpenStaffModule: () -> Unit
) {
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current
    var searchQuery by remember { mutableStateOf("") }

    val totalByStaff = remember(advanceList) {
        advanceList.groupBy { it.staffId }
            .mapValues { (_, list) -> list.sumOf { it.amount } to list.size }
    }

    val nowCal = remember { Calendar.getInstance() }
    val currentYear = nowCal.get(Calendar.YEAR)
    val currentMonth = nowCal.get(Calendar.MONTH)

    val grandTotalAdvance = remember(advanceList) {
        advanceList.sumOf { it.amount }
    }
    val currentMonthTotalAdvance = remember(advanceList, currentYear, currentMonth) {
        advanceList.filter { adv ->
            val c = Calendar.getInstance().apply { timeInMillis = adv.timestamp }
            c.get(Calendar.YEAR) == currentYear && c.get(Calendar.MONTH) == currentMonth
        }.sumOf { it.amount }
    }

    val filteredStaff = remember(staffList, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) staffList
        else staffList.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.role.contains(q, ignoreCase = true) ||
                it.phone.contains(q, ignoreCase = true)
        }
    }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = s.advanceTitle,
                subtitle = s.advanceSubtitle,
                onBack = onBack
            )
        }
    ) { innerPadding ->
        if (staffList.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    EmptyStateView(
                        icon = Icons.Outlined.Badge,
                        title = if (s.isEn) "No staff added yet" else "কোনো স্টাফ যুক্ত নেই",
                        subtitle = if (s.isEn) "Add staff first in the Staff module to manage salary advances."
                        else "অ্যাডভান্স হিসাব রাখতে প্রথমে স্টাফ মডিউল থেকে স্টাফ যুক্ত করুন।"
                    )
                    Button(
                        onClick = onOpenStaffModule,
                        modifier = Modifier.height(48.dp).testTag("go_to_staff_btn")
                    ) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (s.isEn) "Open Staff Module" else "স্টাফ যুক্ত করুন")
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Summary strip
                item(key = "advance_summary_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DragonCard(
                            modifier = Modifier.weight(1f),
                            containerColor = ext.dangerBg
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    s.allMonthsTotalLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ext.danger
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    BengaliFormat.formatTaka(grandTotalAdvance),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = ext.danger,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        DragonCard(
                            modifier = Modifier.weight(1f),
                            containerColor = ext.infoBg
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    s.monthAdvanceTotalLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ext.info
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    BengaliFormat.formatTaka(currentMonthTotalAdvance),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = ext.info,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Search Bar when helpful
                if (staffList.size > 4) {
                    item(key = "staff_adv_search") {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = {
                                Text(if (s.isEn) "Search staff by name..." else "স্টাফের নাম দিয়ে খুঁজুন...")
                            },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Filled.Clear, contentDescription = s.clear)
                                    }
                                }
                            },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth().testTag("advance_staff_search")
                        )
                    }
                }

                item(key = "staff_list_heading") {
                    Text(
                        text = if (s.isEn) {
                            "All Staff (${staffList.size}) — Tap to view or add advance"
                        } else {
                            "সকল স্টাফ (${BengaliFormat.toBengaliDigits(staffList.size)} জন) — অ্যাডভান্স দেখতে ট্যাপ করুন"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = ext.mutedText,
                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                    )
                }

                items(filteredStaff, key = { it.id }) { staff ->
                    val stats = totalByStaff[staff.id]
                    val staffTotalAdvance = stats?.first ?: 0.0
                    val entryCount = stats?.second ?: 0

                    DragonCard(
                        onClick = { onOpenStaffAdvance(staff.id) },
                        modifier = Modifier.testTag("advance_staff_card_${staff.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = staff.name.take(1).ifBlank { "S" },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = staff.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sub = buildString {
                                    append(staff.role)
                                    if (entryCount > 0) {
                                        append(" • ")
                                        append(
                                            if (s.isEn) "$entryCount entries"
                                            else "${BengaliFormat.toBengaliDigits(entryCount)} বার"
                                        )
                                    }
                                }
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = s.totalAdvanceLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.mutedText
                                )
                                Text(
                                    text = BengaliFormat.formatTaka(staffTotalAdvance),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (staffTotalAdvance > 0.005) ext.danger else ext.mutedText
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = ext.mutedText
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffAdvanceDetailScreen(
    staff: StaffEntity?,
    advanceList: List<StaffAdvanceEntity>,
    settings: ShopSettings,
    onBack: () -> Unit,
    onAddAdvance: (staffId: Long, amount: Double, note: String, timestamp: Long) -> Unit,
    onDeleteAdvance: (advanceId: Long) -> Unit
) {
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current
    val context = LocalContext.current

    if (staff == null) {
        Scaffold(
            topBar = {
                DragonSubTopBar(title = s.advanceTitle, onBack = onBack)
            }
        ) { innerPadding ->
            EmptyStateView(
                icon = Icons.Outlined.Badge,
                title = if (s.isEn) "Staff not found" else "স্টাফ পাওয়া যায়নি",
                subtitle = if (s.isEn) "Please go back and select a staff member" else "অনুগ্রহ করে ফিরে গিয়ে স্টাফ নির্বাচন করুন",
                modifier = Modifier.padding(innerPadding)
            )
        }
        return
    }

    val staffAdvances = remember(advanceList, staff.id) {
        advanceList.filter { it.staffId == staff.id }
    }
    val allTimeTotal = remember(staffAdvances) { staffAdvances.sumOf { it.amount } }

    val nowCal = remember { Calendar.getInstance() }
    var calYear by remember { mutableIntStateOf(nowCal.get(Calendar.YEAR)) }
    var calMonth by remember { mutableIntStateOf(nowCal.get(Calendar.MONTH)) }

    // Distinct (year, month) pairs that have advances + current month, newest first
    val quickMonths = remember(staffAdvances) {
        val currentYm = nowCal.get(Calendar.YEAR) to nowCal.get(Calendar.MONTH)
        val set = linkedSetOf(currentYm)
        staffAdvances.forEach { adv ->
            val c = Calendar.getInstance().apply { timeInMillis = adv.timestamp }
            set.add(c.get(Calendar.YEAR) to c.get(Calendar.MONTH))
        }
        set.sortedByDescending { (y, m) -> y * 100 + m }
    }

    val monthlyAdvances = remember(staffAdvances, calYear, calMonth) {
        staffAdvances.filter { adv ->
            val c = Calendar.getInstance().apply { timeInMillis = adv.timestamp }
            c.get(Calendar.YEAR) == calYear && c.get(Calendar.MONTH) == calMonth
        }.sortedBy { it.timestamp }
    }

    val monthTotal = remember(monthlyAdvances) { monthlyAdvances.sumOf { it.amount } }
    val monthLabel = BengaliFormat.formatMonthYear(calYear, calMonth)

    // Group daily totals for date-wise summary strip if multiple entries on same day
    val dateWiseTotals = remember(monthlyAdvances) {
        monthlyAdvances.groupBy { adv ->
            val c = Calendar.getInstance().apply { timeInMillis = adv.timestamp }
            BengaliFormat.dateKey(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
        }.map { (dateKey, list) ->
            val firstTs = list.first().timestamp
            Triple(dateKey, BengaliFormat.formatCompactDate(firstTs), list.sumOf { it.amount } to list.size)
        }
    }

    // Two-step Add Flow: 1) DatePicker Calendar -> 2) Amount + Description Dialog
    var showDatePicker by remember { mutableStateOf(false) }
    var showAmountNoteDialog by remember { mutableStateOf(false) }
    var pendingTimestamp by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var reopenDialogAfterDatePick by remember { mutableStateOf(true) }
    var advanceToDelete by remember { mutableStateOf<StaffAdvanceEntity?>(null) }

    fun openAddFlow() {
        val now = Calendar.getInstance()
        val initialTs = if (now.get(Calendar.YEAR) == calYear && now.get(Calendar.MONTH) == calMonth) {
            now.timeInMillis
        } else {
            Calendar.getInstance().apply {
                set(calYear, calMonth, 1, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), 0)
            }.timeInMillis
        }
        pendingTimestamp = initialTs
        reopenDialogAfterDatePick = true
        showDatePicker = true
    }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = staff.name,
                subtitle = "${staff.role} • ${s.allMonthsTotalLabel}: ${BengaliFormat.formatTaka(allTimeTotal)}",
                onBack = onBack,
                actions = {
                    if (monthlyAdvances.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                val text = PrintHelper.buildStaffAdvanceMonthlyReportText(
                                    shopName = settings.shopName,
                                    shopPhone = settings.shopPhone,
                                    staffName = staff.name,
                                    staffRole = staff.role,
                                    monthLabel = monthLabel,
                                    advances = monthlyAdvances,
                                    isEnglish = s.isEn
                                )
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, text)
                                }
                                context.startActivity(
                                    Intent.createChooser(
                                        shareIntent,
                                        if (s.isEn) "Share Advance Report" else "অ্যাডভান্স রিপোর্ট শেয়ার করুন"
                                    )
                                )
                            },
                            modifier = Modifier.testTag("share_advance_report_btn")
                        ) {
                            Icon(
                                Icons.Outlined.Share,
                                contentDescription = if (s.isEn) "Share Report" else "রিপোর্ট শেয়ার",
                                tint = Color.White
                            )
                        }
                        IconButton(
                            onClick = {
                                PrintHelper.printStaffAdvanceMonthlyReport(
                                    context = context,
                                    shopName = settings.shopName,
                                    shopPhone = settings.shopPhone,
                                    shopAddress = settings.shopAddress,
                                    staffName = staff.name,
                                    staffRole = staff.role,
                                    staffPhone = staff.phone,
                                    monthLabel = monthLabel,
                                    advances = monthlyAdvances,
                                    isEnglish = s.isEn
                                )
                            },
                            modifier = Modifier.testTag("print_advance_report_btn")
                        ) {
                            Icon(
                                Icons.Outlined.Print,
                                contentDescription = if (s.isEn) "Print Report" else "রিপোর্ট প্রিন্ট",
                                tint = Color.White
                            )
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { openAddFlow() },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                modifier = Modifier.testTag("add_advance_fab")
            ) {
                Icon(Icons.Filled.Add, contentDescription = s.addAdvanceBtn)
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Month Switcher (< Month Year >)
            item(key = "month_switcher") {
                DragonCard {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    if (calMonth == 0) {
                                        calMonth = 11
                                        calYear--
                                    } else {
                                        calMonth--
                                    }
                                },
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("adv_prev_month_btn")
                            ) {
                                Icon(
                                    Icons.Filled.ChevronLeft,
                                    contentDescription = if (s.isEn) "Previous Month" else "পূর্বের মাস"
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = monthLabel,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = s.monthAdvanceReportTitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.mutedText
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (calMonth == 11) {
                                        calMonth = 0
                                        calYear++
                                    } else {
                                        calMonth++
                                    }
                                },
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("adv_next_month_btn")
                            ) {
                                Icon(
                                    Icons.Filled.ChevronRight,
                                    contentDescription = if (s.isEn) "Next Month" else "পরের মাস"
                                )
                            }
                        }

                        if (quickMonths.size > 1) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(quickMonths, key = { "${it.first}_${it.second}" }) { (y, m) ->
                                    val mTotal = staffAdvances.filter { adv ->
                                        val c = Calendar.getInstance().apply { timeInMillis = adv.timestamp }
                                        c.get(Calendar.YEAR) == y && c.get(Calendar.MONTH) == m
                                    }.sumOf { it.amount }
                                    val isSelected = y == calYear && m == calMonth
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            calYear = y
                                            calMonth = m
                                        },
                                        label = {
                                            Text(
                                                "${BengaliFormat.formatMonthYear(y, m)} (${BengaliFormat.formatTaka(mTotal)})",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Monthly Summary Card
            item(key = "monthly_summary") {
                DragonCard(containerColor = ext.dangerBg) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "$monthLabel — ${s.monthAdvanceTotalLabel}",
                                style = MaterialTheme.typography.labelMedium,
                                color = ext.danger
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = BengaliFormat.formatTaka(monthTotal),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = ext.danger
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (s.isEn) {
                                    "${monthlyAdvances.size} payments • All-time: ${BengaliFormat.formatTaka(allTimeTotal)}"
                                } else {
                                    "${BengaliFormat.toBengaliDigits(monthlyAdvances.size)} বার • সর্বমোট: ${BengaliFormat.formatTaka(allTimeTotal)}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.mutedText
                            )
                        }
                        FilledTonalButton(
                            onClick = { openAddFlow() },
                            modifier = Modifier.testTag("add_advance_inline_btn")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(s.add)
                        }
                    }
                }
            }

            // 3. Date-wise Report Table
            if (monthlyAdvances.isEmpty()) {
                item(key = "empty_month") {
                    DragonCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Outlined.CalendarMonth,
                                contentDescription = null,
                                tint = ext.mutedText,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = s.noAdvanceThisMonth,
                                style = MaterialTheme.typography.titleSmall,
                                color = ext.mutedText,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = if (s.isEn) {
                                    "Tap + below to select a date and record an advance for $monthLabel"
                                } else {
                                    "নিচের + বাটনে চাপ দিয়ে তারিখ সিলেক্ট করে $monthLabel মাসের অ্যাডভান্স যোগ করুন"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.mutedText,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                // Report Header
                item(key = "report_table_header") {
                    DragonCard {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = s.advanceEntryDateCol,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1.1f)
                                )
                                Text(
                                    text = s.advanceEntryDescCol,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1.3f)
                                )
                                Text(
                                    text = s.advanceEntryAmountCol,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(0.9f)
                                )
                                Spacer(Modifier.width(32.dp))
                            }

                            monthlyAdvances.forEachIndexed { idx, adv ->
                                if (idx > 0) {
                                    HorizontalDivider(color = ext.cardBorder)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1.1f)) {
                                        Text(
                                            text = BengaliFormat.formatCompactDate(adv.timestamp),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = BengaliFormat.formatTime(adv.timestamp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.mutedText
                                        )
                                    }
                                    Text(
                                        text = adv.note.ifBlank {
                                            if (s.isEn) "Salary Advance" else "বেতন অ্যাডভান্স"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1.3f).padding(horizontal = 4.dp),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = BengaliFormat.formatTaka(adv.amount),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = ext.danger,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.weight(0.9f)
                                    )
                                    IconButton(
                                        onClick = { advanceToDelete = adv },
                                        modifier = Modifier.size(36.dp).testTag("delete_advance_${adv.id}")
                                    ) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = s.delete,
                                            tint = ext.mutedText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), thickness = 1.2.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(ext.subtleSurface)
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (s.isEn) {
                                        "Monthly Total ($monthLabel)"
                                    } else {
                                        "মোট অ্যাডভান্স ($monthLabel)"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = BengaliFormat.formatTaka(monthTotal),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = ext.danger
                                )
                            }
                        }
                    }
                }

                // Date-wise aggregated summary when multiple days or entries exist
                if (dateWiseTotals.size < monthlyAdvances.size) {
                    item(key = "datewise_summary_card") {
                        DragonCard {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (s.isEn) "Daily Totals ($monthLabel)" else "তারিখভিত্তিক মোট হিসাব ($monthLabel)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                dateWiseTotals.forEach { (dKey, formattedDate, pair) ->
                                    val (daySum, count) = pair
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (count > 1) {
                                                if (s.isEn) "$formattedDate ($count times)"
                                                else "$formattedDate (${BengaliFormat.toBengaliDigits(count)} বার)"
                                            } else {
                                                formattedDate
                                            },
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        Text(
                                            text = BengaliFormat.formatTaka(daySum),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = ext.danger
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Step 1: DatePicker Calendar Dialog
    if (showDatePicker) {
        val utcInitial = remember(pendingTimestamp) {
            val localCal = Calendar.getInstance().apply { timeInMillis = pendingTimestamp }
            Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(
                    localCal.get(Calendar.YEAR),
                    localCal.get(Calendar.MONTH),
                    localCal.get(Calendar.DAY_OF_MONTH),
                    12, 0, 0
                )
            }.timeInMillis
        }
        val dateState = rememberDatePickerState(initialSelectedDateMillis = utcInitial)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                Button(
                    onClick = {
                        val selectedUtc = dateState.selectedDateMillis
                        if (selectedUtc != null) {
                            val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = selectedUtc
                            }
                            val now = Calendar.getInstance()
                            val localPicked = Calendar.getInstance().apply {
                                set(
                                    utcCal.get(Calendar.YEAR),
                                    utcCal.get(Calendar.MONTH),
                                    utcCal.get(Calendar.DAY_OF_MONTH),
                                    now.get(Calendar.HOUR_OF_DAY),
                                    now.get(Calendar.MINUTE),
                                    now.get(Calendar.SECOND)
                                )
                            }
                            pendingTimestamp = localPicked.timeInMillis
                        }
                        showDatePicker = false
                        if (reopenDialogAfterDatePick) {
                            showAmountNoteDialog = true
                        }
                    },
                    modifier = Modifier.testTag("advance_date_confirm_btn")
                ) {
                    Text(s.nextStepLabel)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(s.cancel)
                }
            }
        ) {
            DatePicker(state = dateState)
        }
    }

    // Step 2: Amount & Description Dialog Box
    if (showAmountNoteDialog) {
        var amountStr by remember { mutableStateOf("") }
        var noteStr by remember { mutableStateOf("") }
        val parsedAmount = BengaliFormat.parseAmount(amountStr)

        AlertDialog(
            onDismissRequest = { showAmountNoteDialog = false },
            title = {
                Text("${staff.name} — ${s.addAdvanceBtn}")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Selected Date Display + Change Date
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                showAmountNoteDialog = false
                                reopenDialogAfterDatePick = true
                                showDatePicker = true
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.CalendarToday,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = BengaliFormat.formatDate(pendingTimestamp),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = s.changeDateLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    OutlinedTextField(
                        value = amountStr,
                        onValueChange = { amountStr = it },
                        label = { Text(s.amountReqLabel) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().testTag("advance_amount_input")
                    )

                    OutlinedTextField(
                        value = noteStr,
                        onValueChange = { noteStr = it },
                        label = { Text(s.descriptionLabel) },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("advance_note_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (parsedAmount > 0.0) {
                            onAddAdvance(staff.id, parsedAmount, noteStr.trim(), pendingTimestamp)
                            val savedCal = Calendar.getInstance().apply { timeInMillis = pendingTimestamp }
                            calYear = savedCal.get(Calendar.YEAR)
                            calMonth = savedCal.get(Calendar.MONTH)
                            showAmountNoteDialog = false
                        }
                    },
                    enabled = parsedAmount > 0.0,
                    modifier = Modifier.testTag("save_advance_btn")
                ) {
                    Text(s.save)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAmountNoteDialog = false }) {
                    Text(s.cancel)
                }
            }
        )
    }

    // Delete Confirmation Dialog
    if (advanceToDelete != null) {
        val target = advanceToDelete!!
        AlertDialog(
            onDismissRequest = { advanceToDelete = null },
            title = {
                Text(if (s.isEn) "Delete Advance?" else "অ্যাডভান্স মুছে ফেলবেন?")
            },
            text = {
                Text(
                    if (s.isEn) {
                        "Delete ${BengaliFormat.formatTaka(target.amount)} on ${BengaliFormat.formatCompactDate(target.timestamp)}?"
                    } else {
                        "${BengaliFormat.formatCompactDate(target.timestamp)} তারিখের ${BengaliFormat.formatTaka(target.amount)} অ্যাডভান্স মুছে ফেলবেন?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteAdvance(target.id)
                        advanceToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger, contentColor = Color.White)
                ) {
                    Text(s.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { advanceToDelete = null }) {
                    Text(s.cancel)
                }
            }
        )
    }
}
