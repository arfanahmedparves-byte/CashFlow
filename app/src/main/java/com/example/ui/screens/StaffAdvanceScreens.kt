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
import androidx.compose.foundation.lazy.items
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
import com.example.data.local.StaffAttendanceEntity
import com.example.data.local.StaffEntity
import com.example.ui.components.DragonCard
import com.example.ui.components.DragonSubTopBar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SmoothReveal
import com.example.ui.components.rememberPersistentLazyListState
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
            adv.effectiveYearMonthPair() == (currentYear to currentMonth)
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
            val staffAdvanceListState = rememberPersistentLazyListState("staff_advance_list")
            LazyColumn(
                state = staffAdvanceListState,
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
    attendanceList: List<StaffAttendanceEntity> = emptyList(),
    initialYear: Int = -1,
    initialMonth: Int = -1,
    settings: ShopSettings,
    onBack: () -> Unit,
    onAddAdvance: (staffId: Long, amount: Double, note: String, timestamp: Long, sheetYearMonth: String) -> Unit,
    onUpdateAdvance: (StaffAdvanceEntity) -> Unit = {},
    onDeleteAdvance: (advanceId: Long) -> Unit,
    onShowMessage: (String) -> Unit = {}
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
    val defaultYear = if (initialYear >= 2000) initialYear else nowCal.get(Calendar.YEAR)
    val defaultMonth = if (initialMonth in 0..11) initialMonth else nowCal.get(Calendar.MONTH)

    var selectedMonthFilter by remember { mutableStateOf<Pair<Int, Int>?>(defaultYear to defaultMonth) }
    var showMonthFilterMenu by remember { mutableStateOf(false) }

    val availableMonths = remember(staffAdvances, defaultYear, defaultMonth) {
        val set = linkedSetOf<Pair<Int, Int>>()
        set.add(defaultYear to defaultMonth)
        staffAdvances.forEach { adv ->
            set.add(adv.effectiveYearMonthPair())
        }
        set.sortedByDescending { (y, m) -> y * 100 + m }
    }

    val visibleAdvances = remember(staffAdvances, selectedMonthFilter) {
        val base = if (selectedMonthFilter == null) {
            staffAdvances
        } else {
            val targetPair = selectedMonthFilter!!
            staffAdvances.filter { adv ->
                adv.effectiveYearMonthPair() == targetPair
            }
        }
        base.sortedWith(compareByDescending<StaffAdvanceEntity> { it.timestamp }.thenByDescending { it.id })
    }
    val visibleTotal = remember(visibleAdvances) { visibleAdvances.sumOf { it.amount } }

    // Chronological cumulative running balance within the currently viewed scope (monthly or all-time)
    val runningBalanceMap = remember(visibleAdvances) {
        val sortedAsc = visibleAdvances.sortedWith(compareBy<StaffAdvanceEntity> { it.timestamp }.thenBy { it.id })
        val map = HashMap<Long, Double>(sortedAsc.size)
        var running = 0.0
        for (adv in sortedAsc) {
            running += adv.amount
            map[adv.id] = running
        }
        map
    }

    // Settlement Calculation Month (synced to passed/selected month; deducts ONLY that month's advances)
    var settleYear by remember { mutableIntStateOf(defaultYear) }
    var settleMonth by remember { mutableIntStateOf(defaultMonth) }

    val settleMonthAdvanceTotal = remember(staffAdvances, settleYear, settleMonth) {
        val targetPair = settleYear to settleMonth
        staffAdvances.filter { adv ->
            adv.effectiveYearMonthPair() == targetPair
        }.sumOf { it.amount }
    }

    val daysInSettleMonth = remember(settleYear, settleMonth) {
        Calendar.getInstance().apply { set(settleYear, settleMonth, 1) }.getActualMaximum(Calendar.DAY_OF_MONTH)
    }
    val settlePrefix = remember(settleYear, settleMonth) {
        "$settleYear-${(settleMonth + 1).toString().padStart(2, '0')}-"
    }
    val settleAttendance = remember(attendanceList, staff.id, settlePrefix) {
        attendanceList.filter { it.staffId == staff.id && it.dateKey.startsWith(settlePrefix) }
    }
    val absentCount = settleAttendance.count { it.status == "ABSENT" }
    val halfDayCount = settleAttendance.count { it.status == "HALF_DAY" }
    val effectiveAbsenceDays = absentCount + halfDayCount * 0.5
    val perDaySalary = if (daysInSettleMonth > 0) staff.monthlySalary / daysInSettleMonth.toDouble() else 0.0
    val absenceDeduction = perDaySalary * effectiveAbsenceDays
    val totalDeduction = absenceDeduction + settleMonthAdvanceTotal
    val netPayableAfterAll = (staff.monthlySalary - totalDeduction).coerceAtLeast(0.0)
    val excessDeduction = (totalDeduction - staff.monthlySalary).coerceAtLeast(0.0)
    val settleMonthLabel = BengaliFormat.formatMonthYear(settleYear, settleMonth)

    // Overflow & Dialog State
    var showOverflowMenu by remember { mutableStateOf(false) }

    // Add / Edit Advance Flow State
    var showEditorDialog by remember { mutableStateOf(false) }
    var editingAdvance by remember { mutableStateOf<StaffAdvanceEntity?>(null) }
    var draftSheetYearMonth by remember { mutableStateOf("") }
    var draftTimestamp by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var draftAmount by remember { mutableStateOf("") }
    var draftNote by remember { mutableStateOf("") }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var reopenEditorAfterPicker by remember { mutableStateOf(true) }
    var advanceToDelete by remember { mutableStateOf<StaffAdvanceEntity?>(null) }

    val pdfSaverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            val ok = PrintHelper.writeStaffAdvanceReportPdf(
                context = context,
                outputUri = uri,
                shopName = settings.shopName,
                shopPhone = settings.shopPhone,
                shopAddress = settings.shopAddress,
                staff = staff,
                advances = visibleAdvances,
                netPayable = netPayableAfterAll,
                isEnglish = s.isEn
            )
            onShowMessage(
                if (ok) {
                    if (s.isEn) "PDF saved successfully!" else "পিডিএফ সফলভাবে ডাউনলোড হয়েছে!"
                } else {
                    if (s.isEn) "Could not create PDF" else "পিডিএফ তৈরি করা যায়নি"
                }
            )
        }
    }

    fun formatYm(year: Int, monthZeroBased: Int): String =
        "$year-${(monthZeroBased + 1).toString().padStart(2, '0')}"

    fun openAddFlow() {
        val now = Calendar.getInstance()
        val activePair = selectedMonthFilter ?: (settleYear to settleMonth)
        val initialTs = if (activePair.first == now.get(Calendar.YEAR) && activePair.second == now.get(Calendar.MONTH)) {
            now.timeInMillis
        } else {
            Calendar.getInstance().apply {
                set(activePair.first, activePair.second, 1, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), 0)
            }.timeInMillis
        }
        editingAdvance = null
        draftSheetYearMonth = formatYm(activePair.first, activePair.second)
        draftTimestamp = initialTs
        draftAmount = ""
        draftNote = ""
        reopenEditorAfterPicker = true
        showDatePicker = true
    }

    fun openEditDialog(adv: StaffAdvanceEntity) {
        editingAdvance = adv
        draftSheetYearMonth = adv.effectiveYearMonth()
        draftTimestamp = adv.timestamp
        val rawNum = if (adv.amount % 1.0 == 0.0) adv.amount.toLong().toString() else adv.amount.toString()
        draftAmount = BengaliFormat.toBengaliDigits(rawNum)
        draftNote = adv.note
        showEditorDialog = true
    }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = if (s.isEn) "Advance Report" else "অ্যাডভান্স বিবরণ",
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = { openAddFlow() },
                        modifier = Modifier.testTag("add_advance_topbar_btn")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = s.addAdvanceBtn, tint = Color.White)
                    }
                    IconButton(
                        onClick = {
                            val safeName = staff.name.replace(" ", "_")
                            pdfSaverLauncher.launch("${safeName}_অ্যাডভান্স_রিপোর্ট.pdf")
                        },
                        modifier = Modifier.testTag("download_advance_pdf_btn")
                    ) {
                        Icon(
                            Icons.Outlined.PictureAsPdf,
                            contentDescription = if (s.isEn) "Download PDF" else "পিডিএফ ডাউনলোড",
                            tint = Color.White
                        )
                    }
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(
                                Icons.Filled.MoreVert,
                                contentDescription = if (s.isEn) "More options" else "আরও অপশন",
                                tint = Color.White
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (s.isEn) "Add Advance" else "টাকা প্রদান যোগ করুন") },
                                leadingIcon = { Icon(Icons.Outlined.AddCard, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    openAddFlow()
                                }
                            )
                            if (visibleAdvances.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text(if (s.isEn) "Share Report" else "রিপোর্ট শেয়ার করুন") },
                                    leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        val label = selectedMonthFilter?.let {
                                            BengaliFormat.formatMonthYear(it.first, it.second)
                                        } ?: if (s.isEn) "All Months" else "সকল মাস"
                                        val text = PrintHelper.buildStaffAdvanceMonthlyReportText(
                                            shopName = settings.shopName,
                                            shopPhone = settings.shopPhone,
                                            staffName = staff.name,
                                            staffRole = staff.role,
                                            monthLabel = label,
                                            advances = visibleAdvances,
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
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (s.isEn) "Print Report" else "রিপোর্ট প্রিন্ট করুন") },
                                    leadingIcon = { Icon(Icons.Outlined.Print, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        val label = selectedMonthFilter?.let {
                                            BengaliFormat.formatMonthYear(it.first, it.second)
                                        } ?: if (s.isEn) "All Months" else "সকল মাস"
                                        PrintHelper.printStaffAdvanceMonthlyReport(
                                            context = context,
                                            shopName = settings.shopName,
                                            shopPhone = settings.shopPhone,
                                            shopAddress = settings.shopAddress,
                                            staffName = staff.name,
                                            staffRole = staff.role,
                                            staffPhone = staff.phone,
                                            monthLabel = label,
                                            advances = visibleAdvances,
                                            isEnglish = s.isEn
                                        )
                                    }
                                )
                            }
                            if (staff.phone.isNotBlank()) {
                                DropdownMenuItem(
                                    text = { Text(if (s.isEn) "Call Staff" else "কল করুন") },
                                    leadingIcon = { Icon(Icons.Outlined.Call, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${staff.phone}")))
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, ext.cardBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val scopeTitle = selectedMonthFilter?.let { (y, m) ->
                            BengaliFormat.formatMonthYear(y, m)
                        } ?: if (s.isEn) "All Months" else "সকল মাস"
                        Text(
                            text = "$scopeTitle (${BengaliFormat.toBengaliDigits(visibleAdvances.size)})",
                            style = MaterialTheme.typography.labelMedium,
                            color = ext.mutedText
                        )
                        Text(
                            text = if (s.isEn) {
                                "Total: ${BengaliFormat.formatTaka(visibleTotal)}"
                            } else {
                                "মোট অগ্রিম: ${BengaliFormat.formatTaka(visibleTotal)}"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (visibleTotal > 0.0) ext.danger else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            val safeName = staff.name.replace(" ", "_")
                            pdfSaverLauncher.launch("${safeName}_অ্যাডভান্স_রিপোর্ট.pdf")
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(40.dp)
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (s.isEn) "Export PDF" else "পিডিএফ সেভ",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            // 1. Modern Staff & Advance Overview Card
            SmoothReveal(index = 0) {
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
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = staff.name.trim().firstOrNull()?.uppercase() ?: "S",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = staff.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (staff.phone.isNotBlank()) {
                                        "${staff.role} • ${BengaliFormat.toEnglishDigits(staff.phone)}"
                                    } else {
                                        staff.role
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (staff.phone.isNotBlank()) {
                                    FilledTonalIconButton(
                                        onClick = {
                                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${staff.phone}")))
                                        },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.Call,
                                            contentDescription = if (s.isEn) "Call" else "কল করুন",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                FilledIconButton(
                                    onClick = { openAddFlow() },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.AddCard,
                                        contentDescription = s.addAdvanceBtn,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        // Active Month Filter + Give Advance Pill Strip
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = ext.subtleSurface,
                                    border = BorderStroke(1.dp, ext.cardBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .minimumInteractiveComponentSize()
                                        .clickable { showMonthFilterMenu = true }
                                        .testTag("advance_month_filter_btn")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Outlined.CalendarMonth,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        val filterText = selectedMonthFilter?.let { (y, m) ->
                                            BengaliFormat.formatMonthYear(y, m)
                                        } ?: if (s.isEn) {
                                            "All Months (${staffAdvances.size})"
                                        } else {
                                            "সব মাস (${BengaliFormat.toBengaliDigits(staffAdvances.size)})"
                                        }
                                        Text(
                                            text = filterText,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.width(2.dp))
                                        Icon(
                                            Icons.Filled.ArrowDropDown,
                                            contentDescription = null,
                                            tint = ext.mutedText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = showMonthFilterMenu,
                                    onDismissRequest = { showMonthFilterMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (s.isEn) "All Months (${staffAdvances.size})" else "সব মাস (${BengaliFormat.toBengaliDigits(staffAdvances.size)} বার)",
                                                fontWeight = if (selectedMonthFilter == null) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            selectedMonthFilter = null
                                            showMonthFilterMenu = false
                                        }
                                    )
                                    availableMonths.forEach { ym ->
                                        val mTotal = staffAdvances.filter { adv ->
                                            adv.effectiveYearMonthPair() == ym
                                        }.sumOf { it.amount }
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "${BengaliFormat.formatMonthYear(ym.first, ym.second)} (${BengaliFormat.formatTaka(mTotal)})",
                                                    fontWeight = if (selectedMonthFilter == ym) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                selectedMonthFilter = ym
                                                settleYear = ym.first
                                                settleMonth = ym.second
                                                showMonthFilterMenu = false
                                            }
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .minimumInteractiveComponentSize()
                                    .clickable { openAddFlow() }
                                    .testTag("add_advance_inline_btn")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Filled.AddCircleOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (s.isEn) "Give Advance" else "টাকা প্রদান করুন",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        // Monthly Salary Settlement Summary Card (Monthly Scoped Deduction!)
                        DragonCard(
                            containerColor = ext.subtleSurface.copy(alpha = 0.75f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                if (settleMonth == 0) {
                                                    settleMonth = 11
                                                    settleYear--
                                                } else {
                                                    settleMonth--
                                                }
                                                if (selectedMonthFilter != null) {
                                                    selectedMonthFilter = settleYear to settleMonth
                                                }
                                            },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.ChevronLeft,
                                                contentDescription = if (s.isEn) "Prev Month" else "পূর্বের মাস",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Text(
                                            text = settleMonthLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        IconButton(
                                            onClick = {
                                                if (settleMonth == 11) {
                                                    settleMonth = 0
                                                    settleYear++
                                                } else {
                                                    settleMonth++
                                                }
                                                if (selectedMonthFilter != null) {
                                                    selectedMonthFilter = settleYear to settleMonth
                                                }
                                            },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.ChevronRight,
                                                contentDescription = if (s.isEn) "Next Month" else "পরের মাস",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    if (allTimeTotal > settleMonthAdvanceTotal + 0.005) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surface
                                        ) {
                                            Text(
                                                text = if (s.isEn) {
                                                    "All-Time: ${BengaliFormat.formatTaka(allTimeTotal)}"
                                                } else {
                                                    "সর্বমোট: ${BengaliFormat.formatTaka(allTimeTotal)}"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ext.mutedText,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }

                                // 3-metric compact breakdown: Salary | Leave Cut | Month Advance
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                            Text(
                                                text = if (s.isEn) "Salary" else "বেতন",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ext.mutedText
                                            )
                                            Text(
                                                text = BengaliFormat.formatTaka(staff.monthlySalary),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                            Text(
                                                text = if (s.isEn) "Leave Cut" else "অনুপস্থিতি",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ext.mutedText
                                            )
                                            Text(
                                                text = "- ${BengaliFormat.formatTaka(absenceDeduction)}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = if (absenceDeduction > 0.005) ext.danger else ext.mutedText,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                            Text(
                                                text = if (s.isEn) "Month Adv." else "মাসের অগ্রিম",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ext.mutedText
                                            )
                                            Text(
                                                text = "- ${BengaliFormat.formatTaka(settleMonthAdvanceTotal)}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = if (settleMonthAdvanceTotal > 0.005) ext.danger else ext.mutedText,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (excessDeduction > 0) ext.dangerBg else ext.successBg,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("advance_report_final_payable")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (excessDeduction > 0) {
                                                if (s.isEn) "Excess Advance ($settleMonthLabel)"
                                                else "অতিরিক্ত অগ্রিম ($settleMonthLabel)"
                                            } else {
                                                if (s.isEn) "Net Payable ($settleMonthLabel)"
                                                else "সব হিসাব শেষে প্রদেয় ($settleMonthLabel)"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (excessDeduction > 0) ext.danger else ext.success,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = BengaliFormat.formatTaka(if (excessDeduction > 0) excessDeduction else netPayableAfterAll),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (excessDeduction > 0) ext.danger else ext.success
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            // 4. Modern Ledger Table Header
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (s.isEn) "Date & Note (Tap to edit)" else "তারিখ ও বিবরণ (ট্যাপ করে এডিট)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1.6f)
                            .padding(horizontal = 4.dp, vertical = 8.dp)
                    )
                    VerticalDivider(color = ext.cardBorder)
                    Text(
                        text = if (s.isEn) "Given" else "প্রদান",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = ext.danger,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .weight(0.9f)
                            .padding(horizontal = 6.dp, vertical = 8.dp)
                    )
                    VerticalDivider(color = ext.cardBorder)
                    Text(
                        text = if (s.isEn) "Cumulative" else "মোট যোগ",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .weight(1.0f)
                            .padding(horizontal = 6.dp, vertical = 8.dp)
                    )
                }
            }
            HorizontalDivider(color = ext.cardBorder)

            // 5. Ledger Rows (Descending, Tapping any row opens full Edit/Delete)
            if (visibleAdvances.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyStateView(
                        icon = Icons.Outlined.ReceiptLong,
                        title = if (s.isEn) "No advance records for this month" else "এই মাসে কোনো অ্যাডভান্স লেনদেন নেই",
                        subtitle = if (s.isEn) {
                            "Tap 'Give Advance' or + above to add on any date"
                        } else {
                            "উপরের + বাটনে বা 'টাকা প্রদান করুন' এ ট্যাপ করে যেকোনো মাসের তারিখে টাকা দিন"
                        }
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.background),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(visibleAdvances, key = { it.id }) { adv ->
                        val rowDebitBg = ext.dangerBg.copy(alpha = 0.45f)
                        val runningBal = runningBalanceMap[adv.id] ?: adv.amount

                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { openEditDialog(adv) }
                                .testTag("advance_ledger_row_${adv.id}"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ext.cardBorder.copy(alpha = 0.7f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Col 1: Date/Time pill + Title + Edit badge + Description
                                Column(
                                    modifier = Modifier
                                        .weight(1.6f)
                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = ext.successBg.copy(alpha = 0.7f)
                                    ) {
                                        Text(
                                            text = BengaliFormat.formatCompactDateTime(adv.timestamp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = ext.success,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = if (s.isEn) "Advance Given" else "অগ্রিম প্রদান",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = if (s.isEn) "Edit" else "পরিবর্তন করুন",
                                            tint = ext.mutedText,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                    if (adv.note.isNotBlank()) {
                                        Text(
                                            text = adv.note,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ext.mutedText,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                VerticalDivider(color = ext.cardBorder)

                                // Col 2: Amount Given
                                Box(
                                    modifier = Modifier
                                        .weight(0.9f)
                                        .fillMaxHeight()
                                        .background(rowDebitBg)
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    Text(
                                        text = BengaliFormat.formatNumber(adv.amount),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = ext.danger,
                                        textAlign = TextAlign.End
                                    )
                                }

                                VerticalDivider(color = ext.cardBorder)

                                // Col 3: Cumulative Running Total within Scope
                                Box(
                                    modifier = Modifier
                                        .weight(1.0f)
                                        .fillMaxHeight()
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    Text(
                                        text = BengaliFormat.formatTaka(runningBal),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.End
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Calendar DatePicker Dialog (supports ANY month/year/date for both Add & Edit)
    if (showDatePicker) {
        val utcInitial = remember(draftTimestamp) {
            val localCal = Calendar.getInstance().apply { timeInMillis = draftTimestamp }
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
            onDismissRequest = {
                showDatePicker = false
                if (editingAdvance != null && reopenEditorAfterPicker) {
                    showEditorDialog = true
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val selectedUtc = dateState.selectedDateMillis
                        if (selectedUtc != null) {
                            val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = selectedUtc
                            }
                            val existingCal = Calendar.getInstance().apply { timeInMillis = draftTimestamp }
                            val updatedLocal = Calendar.getInstance().apply {
                                set(
                                    utcCal.get(Calendar.YEAR),
                                    utcCal.get(Calendar.MONTH),
                                    utcCal.get(Calendar.DAY_OF_MONTH),
                                    existingCal.get(Calendar.HOUR_OF_DAY),
                                    existingCal.get(Calendar.MINUTE),
                                    existingCal.get(Calendar.SECOND)
                                )
                            }
                            draftTimestamp = updatedLocal.timeInMillis
                        }
                        showDatePicker = false
                        if (reopenEditorAfterPicker) {
                            showEditorDialog = true
                        }
                    },
                    modifier = Modifier.testTag("advance_date_confirm_btn")
                ) {
                    Text(if (editingAdvance != null) s.ok else s.nextStepLabel)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showDatePicker = false
                        if (editingAdvance != null && reopenEditorAfterPicker) {
                            showEditorDialog = true
                        }
                    }
                ) {
                    Text(s.cancel)
                }
            }
        ) {
            DatePicker(state = dateState)
        }
    }

    // TimePicker Dialog (allows changing hour/minute on any entry)
    if (showTimePicker) {
        val initialCal = remember(draftTimestamp) {
            Calendar.getInstance().apply { timeInMillis = draftTimestamp }
        }
        val timeState = rememberTimePickerState(
            initialHour = initialCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = initialCal.get(Calendar.MINUTE),
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = {
                showTimePicker = false
                if (reopenEditorAfterPicker) showEditorDialog = true
            },
            title = {
                Text(if (s.isEn) "Select Time" else "সময় নির্বাচন করুন")
            },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    TimePicker(state = timeState)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val updated = Calendar.getInstance().apply {
                            timeInMillis = draftTimestamp
                            set(Calendar.HOUR_OF_DAY, timeState.hour)
                            set(Calendar.MINUTE, timeState.minute)
                            set(Calendar.SECOND, 0)
                        }
                        draftTimestamp = updated.timeInMillis
                        showTimePicker = false
                        if (reopenEditorAfterPicker) showEditorDialog = true
                    }
                ) {
                    Text(s.ok)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showTimePicker = false
                        if (reopenEditorAfterPicker) showEditorDialog = true
                    }
                ) {
                    Text(s.cancel)
                }
            }
        )
    }

    // Add OR Full Edit Advance Dialog (Date, Time, Amount, Description, Save/Delete)
    if (showEditorDialog) {
        val isEdit = editingAdvance != null
        val parsedAmount = BengaliFormat.parseAmount(draftAmount)

        AlertDialog(
            onDismissRequest = { showEditorDialog = false },
            title = {
                Text(
                    if (isEdit) {
                        if (s.isEn) "Edit Advance Info" else "অ্যাডভান্স তথ্য পরিবর্তন"
                    } else {
                        "${staff.name} — ${s.addAdvanceBtn}"
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Bound Sheet Month Badge (stays locked to originating attendance/salary sheet)
                    val sheetPair = remember(draftSheetYearMonth, settleYear, settleMonth) {
                        if (draftSheetYearMonth.length == 7 && draftSheetYearMonth[4] == '-') {
                            val y = draftSheetYearMonth.substring(0, 4).toIntOrNull() ?: settleYear
                            val m = (draftSheetYearMonth.substring(5, 7).toIntOrNull() ?: (settleMonth + 1)) - 1
                            y to m.coerceIn(0, 11)
                        } else {
                            settleYear to settleMonth
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ext.infoBg,
                        border = BorderStroke(1.dp, ext.info.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Outlined.EventNote,
                                contentDescription = null,
                                tint = ext.info,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (s.isEn) {
                                    "Sheet Month: ${BengaliFormat.formatMonthYear(sheetPair.first, sheetPair.second)}"
                                } else {
                                    "শীট মাস: ${BengaliFormat.formatMonthYear(sheetPair.first, sheetPair.second)} (এই মাসেই থাকবে)"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = ext.info
                            )
                        }
                    }

                    // Date Picker Row
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                showEditorDialog = false
                                reopenEditorAfterPicker = true
                                showDatePicker = true
                            }
                            .testTag("advance_editor_date_btn")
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
                                    text = BengaliFormat.formatDate(draftTimestamp),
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

                    // Time Picker Row
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ext.subtleSurface,
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                showEditorDialog = false
                                reopenEditorAfterPicker = true
                                showTimePicker = true
                            }
                            .testTag("advance_editor_time_btn")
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
                                    Icons.Outlined.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = BengaliFormat.formatTime(draftTimestamp),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = if (s.isEn) "Change Time" else "সময় বদলান",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    OutlinedTextField(
                        value = draftAmount,
                        onValueChange = { draftAmount = it },
                        label = { Text(s.amountReqLabel) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().testTag("advance_amount_input")
                    )

                    OutlinedTextField(
                        value = draftNote,
                        onValueChange = { draftNote = it },
                        label = { Text(s.descriptionLabel) },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("advance_note_input")
                    )

                    if (isEdit && editingAdvance != null) {
                        TextButton(
                            onClick = {
                                val target = editingAdvance
                                showEditorDialog = false
                                advanceToDelete = target
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = ext.danger),
                            modifier = Modifier.align(Alignment.Start).testTag("advance_editor_delete_btn")
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (s.isEn) "Delete Entry" else "এন্ট্রি মুছে ফেলুন")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (parsedAmount > 0.0) {
                            val currentEdit = editingAdvance
                            if (currentEdit != null) {
                                val resolvedSheetYm = draftSheetYearMonth.ifBlank { currentEdit.effectiveYearMonth() }
                                onUpdateAdvance(
                                    currentEdit.copy(
                                        amount = parsedAmount,
                                        note = draftNote.trim(),
                                        timestamp = draftTimestamp,
                                        sheetYearMonth = resolvedSheetYm
                                    )
                                )
                            } else {
                                val activePair = selectedMonthFilter ?: (settleYear to settleMonth)
                                val resolvedSheetYm = draftSheetYearMonth.ifBlank { formatYm(activePair.first, activePair.second) }
                                onAddAdvance(staff.id, parsedAmount, draftNote.trim(), draftTimestamp, resolvedSheetYm)
                                val sy = resolvedSheetYm.substring(0, 4).toIntOrNull() ?: settleYear
                                val sm = ((resolvedSheetYm.substring(5, 7).toIntOrNull() ?: (settleMonth + 1)) - 1).coerceIn(0, 11)
                                settleYear = sy
                                settleMonth = sm
                                if (selectedMonthFilter != null) {
                                    selectedMonthFilter = sy to sm
                                }
                            }
                            showEditorDialog = false
                            editingAdvance = null
                        }
                    },
                    enabled = parsedAmount > 0.0,
                    modifier = Modifier.testTag("save_advance_btn")
                ) {
                    Text(s.save)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showEditorDialog = false
                        editingAdvance = null
                    }
                ) {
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
