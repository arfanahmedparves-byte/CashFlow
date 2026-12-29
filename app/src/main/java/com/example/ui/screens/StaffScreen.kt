package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.StaffAdvanceEntity
import com.example.data.local.StaffAttendanceEntity
import com.example.data.local.StaffEntity
import com.example.data.local.StaffSalaryPaymentEntity
import com.example.ui.components.DragonCard
import com.example.ui.components.DragonSubTopBar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.rememberPersistentLazyListState
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import com.example.util.LocalAppStrings
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Calendar

private val HalfDayOrange = Color(0xFFF97316)

@Composable
fun StaffScreen(
    staffList: List<StaffEntity>,
    attendanceList: List<StaffAttendanceEntity>,
    advanceList: List<StaffAdvanceEntity> = emptyList(),
    salaryPayments: List<StaffSalaryPaymentEntity> = emptyList(),
    onBack: () -> Unit,
    onAddStaff: (name: String, role: String, phone: String, salary: Double) -> Unit,
    onUpdateStaff: (StaffEntity) -> Unit = {},
    onDeleteStaff: (StaffEntity) -> Unit = {},
    onSetAttendance: (staffId: Long, dateKey: String, status: String?, reason: String) -> Unit,
    onEnsureAutoAttendance: () -> Unit = {},
    onOpenAdvanceReport: (staffId: Long, year: Int, month: Int) -> Unit = { _, _, _ -> },
    onMarkSalaryPaid: (staffId: Long, yearMonth: String, paidAmount: Double) -> Unit = { _, _, _ -> }
) {
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current

    LaunchedEffect(staffList.size) {
        onEnsureAutoAttendance()
    }

    LaunchedEffect(Unit) {
        onEnsureAutoAttendance()
        val now = Calendar.getInstance()
        if (now.get(Calendar.HOUR_OF_DAY) < 12) {
            val noon = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 12)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 2)
                set(Calendar.MILLISECOND, 0)
            }
            delay((noon.timeInMillis - now.timeInMillis).coerceAtLeast(1_000L))
            onEnsureAutoAttendance()
        }
    }

    var selectedStaffId by remember { mutableStateOf<Long?>(null) }
    val staffListState = rememberPersistentLazyListState("staff_${selectedStaffId ?: 0}")
    val selectedStaff = staffList.firstOrNull { it.id == selectedStaffId } ?: staffList.firstOrNull()

    val nowCal = remember { Calendar.getInstance() }
    var calYear by remember { mutableIntStateOf(nowCal.get(Calendar.YEAR)) }
    var calMonth by remember { mutableIntStateOf(nowCal.get(Calendar.MONTH)) }

    var showTopMenu by remember { mutableStateOf(false) }
    var showAddStaffDialog by remember { mutableStateOf(false) }
    var showEditStaffDialog by remember { mutableStateOf(false) }
    var showDeleteStaffDialog by remember { mutableStateOf(false) }
    var showAbsenceDialogForDateKey by remember { mutableStateOf<String?>(null) }
    var showQuickAbsenceForm by remember { mutableStateOf(false) }

    val currentYearMonth = remember(calYear, calMonth) {
        "$calYear-${(calMonth + 1).toString().padStart(2, '0')}"
    }
    val currentSalaryPayment = remember(salaryPayments, selectedStaff, currentYearMonth) {
        val sid = selectedStaff?.id ?: -1L
        salaryPayments.firstOrNull { it.staffId == sid && it.yearMonth == currentYearMonth }
    }

    val monthCal = remember(calYear, calMonth) {
        Calendar.getInstance().apply {
            set(calYear, calMonth, 1)
        }
    }
    val firstDayOffset = monthCal.get(Calendar.DAY_OF_WEEK) - 1 // Sunday=0
    val daysInMonth = monthCal.getActualMaximum(Calendar.DAY_OF_MONTH)

    val staffAttendanceMap = remember(attendanceList, selectedStaff, calYear, calMonth) {
        val sid = selectedStaff?.id ?: -1L
        val prefix = "$calYear-${(calMonth + 1).toString().padStart(2, '0')}-"
        attendanceList
            .filter { it.staffId == sid && it.dateKey.startsWith(prefix) }
            .associateBy { it.dateKey }
    }

    val presentCount = staffAttendanceMap.values.count { it.status == "PRESENT" }
    val halfDayCount = staffAttendanceMap.values.count { it.status == "HALF_DAY" }
    val absentCount = staffAttendanceMap.values.count { it.status == "ABSENT" }
    val absenceOrHalfList = staffAttendanceMap.values
        .filter { it.status == "ABSENT" || it.status == "HALF_DAY" }
        .sortedByDescending { it.dateKey }

    val staffTotalAdvance = remember(advanceList, selectedStaff, currentYearMonth) {
        val sid = selectedStaff?.id ?: -1L
        advanceList.filter { adv ->
            adv.staffId == sid && adv.effectiveYearMonth() == currentYearMonth
        }.sumOf { it.amount }
    }

    val monthlySalary = selectedStaff?.monthlySalary ?: 0.0
    val perDaySalary = if (daysInMonth > 0) monthlySalary / daysInMonth.toDouble() else 0.0
    val effectiveAbsenceDays = absentCount + halfDayCount * 0.5
    val absenceDeduction = perDaySalary * effectiveAbsenceDays
    val totalDeduction = absenceDeduction + staffTotalAdvance
    val netSalary = (monthlySalary - totalDeduction).coerceAtLeast(0.0)
    val excessDeduction = (totalDeduction - monthlySalary).coerceAtLeast(0.0)

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = s.staffTitle,
                subtitle = s.staffSubtitle,
                onBack = onBack,
                actions = {
                    Box {
                        IconButton(
                            onClick = { showTopMenu = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("staff_more_menu_btn")
                        ) {
                            Icon(
                                Icons.Filled.MoreVert,
                                contentDescription = if (s.isEn) "Staff Options" else "স্টাফ মেনু",
                                tint = Color.White
                            )
                        }
                        DropdownMenu(
                            expanded = showTopMenu,
                            onDismissRequest = { showTopMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(if (s.isEn) "Add New Staff" else "নতুন স্টাফ যোগ করুন")
                                },
                                leadingIcon = {
                                    Icon(Icons.Filled.PersonAdd, contentDescription = null)
                                },
                                onClick = {
                                    showTopMenu = false
                                    showAddStaffDialog = true
                                },
                                modifier = Modifier.testTag("staff_menu_add")
                            )
                            if (selectedStaff != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(if (s.isEn) "Edit Staff Info" else "স্টাফ তথ্য এডিট")
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Edit, contentDescription = null)
                                    },
                                    onClick = {
                                        showTopMenu = false
                                        showEditStaffDialog = true
                                    },
                                    modifier = Modifier.testTag("staff_menu_edit")
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (s.isEn) "Delete Staff" else "স্টাফ ডিলিট করুন",
                                            color = ext.danger
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.Delete,
                                            contentDescription = null,
                                            tint = ext.danger
                                        )
                                    },
                                    onClick = {
                                        showTopMenu = false
                                        showDeleteStaffDialog = true
                                    },
                                    modifier = Modifier.testTag("staff_menu_delete")
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (staffList.isEmpty()) {
            EmptyStateView(
                icon = Icons.Outlined.Badge,
                title = if (s.isEn) "No staff added yet" else "কোনো স্টাফ যুক্ত নেই",
                subtitle = if (s.isEn) "Tap ⋮ at top right to add staff" else "উপরের থ্রি-ডট (⋮) মেনু থেকে নতুন স্টাফ যোগ করুন",
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            LazyColumn(
                state = staffListState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Staff Selector Chips
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(staffList, key = { it.id }) { st ->
                            FilterChip(
                                selected = st.id == selectedStaff?.id,
                                onClick = { selectedStaffId = st.id },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Person,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text("${st.name} (${st.role})") }
                            )
                        }
                    }
                }

                // 2. Salary & Attendance Summary
                if (selectedStaff != null) {
                    item {
                        DragonCard {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(selectedStaff.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${selectedStaff.role} • ${BengaliFormat.toEnglishDigits(selectedStaff.phone)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.mutedText
                                    )
                                }
                                HorizontalDivider(color = ext.cardBorder)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = ext.subtleSurface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val monthText = if (s.isEn) {
                                            "${BengaliFormat.formatMonthYear(calYear, calMonth)} ($daysInMonth days)"
                                        } else {
                                            "${BengaliFormat.formatMonthYear(calYear, calMonth)} (${BengaliFormat.toBengaliDigits(daysInMonth)} দিনের মাস)"
                                        }
                                        Text(
                                            monthText,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            "${s.dailyRate}: ${BengaliFormat.formatTaka(perDaySalary)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.mutedText
                                        )
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(s.monthlySalary, style = MaterialTheme.typography.bodyMedium, color = ext.mutedText)
                                        Text(BengaliFormat.formatTaka(monthlySalary), style = MaterialTheme.typography.titleSmall)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        val absLabel = if (s.isEn) {
                                            "Leave (${BengaliFormat.formatNumber(effectiveAbsenceDays)} d × ${BengaliFormat.formatTaka(perDaySalary)})"
                                        } else {
                                            "অনুপস্থিতি/অর্ধ দিবস (${BengaliFormat.formatNumber(effectiveAbsenceDays)} দিন × ${BengaliFormat.formatTaka(perDaySalary)})"
                                        }
                                        Text(
                                            absLabel,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (effectiveAbsenceDays > 0) ext.danger else ext.mutedText,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            "- ${BengaliFormat.formatTaka(absenceDeduction)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (absenceDeduction > 0) ext.danger else ext.mutedText
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { onOpenAdvanceReport(selectedStaff.id, calYear, calMonth) }
                                            .padding(vertical = 4.dp)
                                            .testTag("staff_advance_row"),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                s.advanceLabel,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (staffTotalAdvance > 0.005) ext.danger else MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Icon(
                                                Icons.Outlined.Assessment,
                                                contentDescription = if (s.isEn) "Advance Report" else "অগ্রিম রিপোর্ট",
                                                tint = if (staffTotalAdvance > 0.005) ext.danger else MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                        Text(
                                            "- ${BengaliFormat.formatTaka(staffTotalAdvance)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (staffTotalAdvance > 0.005) ext.danger else ext.mutedText,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.testTag("staff_advance_deduction_text")
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            s.totalDeductionLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = ext.danger,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            BengaliFormat.formatTaka(totalDeduction),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = ext.danger
                                        )
                                    }
                                }
                                HorizontalDivider(color = ext.cardBorder)
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (excessDeduction > 0) ext.dangerBg else ext.successBg,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                s.netPayableLabel,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (excessDeduction > 0) ext.danger else ext.success
                                            )
                                            if (excessDeduction > 0) {
                                                Text(
                                                    if (s.isEn) {
                                                        "Excess advance/deduction: ${BengaliFormat.formatTaka(excessDeduction)}"
                                                    } else {
                                                        "অতিরিক্ত কর্তন/অ্যাডভান্স: ${BengaliFormat.formatTaka(excessDeduction)}"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = ext.danger
                                                )
                                            }
                                        }
                                        Text(
                                            BengaliFormat.formatTaka(netSalary),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (excessDeduction > 0) ext.danger else ext.success
                                        )
                                    }
                                }

                                // Salary Payment Action / Permanent Paid Status
                                if (currentSalaryPayment == null) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = ext.subtleSurface,
                                        border = BorderStroke(1.dp, ext.cardBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = if (s.isEn) "Pay Salary" else "বেতন পরিশোধ করুন",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Button(
                                                onClick = {
                                                    onMarkSalaryPaid(selectedStaff.id, currentYearMonth, netSalary)
                                                },
                                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("staff_pay_salary_btn")
                                            ) {
                                                Text(
                                                    text = if (s.isEn) "Pay" else "পরিশোধ",
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = ext.successBg,
                                        border = BorderStroke(1.dp, ext.success.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("staff_salary_paid_status")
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
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    Icons.Filled.CheckCircle,
                                                    contentDescription = null,
                                                    tint = ext.success,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Text(
                                                    text = if (s.isEn) "Salary Paid" else "বেতন পরিশোধ হয়েছে",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = ext.success
                                                )
                                            }
                                            Text(
                                                text = BengaliFormat.formatCompactDateTime(currentSalaryPayment.paidAtTimestamp),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = ext.success,
                                                textAlign = TextAlign.End
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3. Monthly Attendance Calendar (Green = Present, Orange = Half Day, Red = Absent)
                    item {
                        DragonCard {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = {
                                        if (calMonth == 0) {
                                            calMonth = 11
                                            calYear--
                                        } else {
                                            calMonth--
                                        }
                                    }) {
                                        Icon(
                                            Icons.Filled.ChevronLeft,
                                            contentDescription = if (s.isEn) "Previous month" else "পূর্বের মাস"
                                        )
                                    }
                                    Text(
                                        BengaliFormat.formatMonthYear(calYear, calMonth),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    IconButton(onClick = {
                                        if (calMonth == 11) {
                                            calMonth = 0
                                            calYear++
                                        } else {
                                            calMonth++
                                        }
                                    }) {
                                        Icon(
                                            Icons.Filled.ChevronRight,
                                            contentDescription = if (s.isEn) "Next month" else "পরের মাস"
                                        )
                                    }
                                }

                                // Auto-attendance info banner
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.Schedule,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = s.autoAttendanceBanner,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }

                                // Legend + Counts
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AttendanceLegendPill(
                                        color = ext.success,
                                        label = "${s.presentLabel}: ${BengaliFormat.toBengaliDigits(presentCount)}"
                                    )
                                    AttendanceLegendPill(
                                        color = HalfDayOrange,
                                        label = "${s.halfDayLabel}: ${BengaliFormat.toBengaliDigits(halfDayCount)}"
                                    )
                                    AttendanceLegendPill(
                                        color = ext.danger,
                                        label = "${s.absentLabel}: ${BengaliFormat.toBengaliDigits(absentCount)}"
                                    )
                                }

                                // Weekday headers
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    BengaliFormat.monthNamesShort().forEach { dayName ->
                                        Text(
                                            text = dayName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.mutedText,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }

                                // Calendar Grid
                                val cells = List(firstDayOffset) { null } + (1..daysInMonth).toList()

                                cells.chunked(7).forEach { week ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        for (idx in 0 until 7) {
                                            val day = week.getOrNull(idx)
                                            if (day == null) {
                                                Spacer(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(40.dp)
                                                )
                                            } else {
                                                val dateKey = BengaliFormat.dateKey(calYear, calMonth, day)
                                                val record = staffAttendanceMap[dateKey]
                                                val bg = when (record?.status) {
                                                    "PRESENT" -> ext.success
                                                    "HALF_DAY" -> HalfDayOrange
                                                    "ABSENT" -> ext.danger
                                                    else -> ext.subtleSurface
                                                }
                                                val fg = when (record?.status) {
                                                    "PRESENT", "HALF_DAY", "ABSENT" -> Color.White
                                                    else -> MaterialTheme.colorScheme.onSurface
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(40.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(bg)
                                                        .clickable {
                                                            showAbsenceDialogForDateKey = dateKey
                                                        }
                                                        .testTag("staff_cal_day_$day"),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = BengaliFormat.toBengaliDigits(day),
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = if (record != null) FontWeight.Bold else FontWeight.Medium,
                                                        color = fg
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        s.tapDateHint,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.mutedText,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { showQuickAbsenceForm = true }) {
                                        Text(s.addAbsenceBtn)
                                    }
                                }
                            }
                        }
                    }

                    // 4. Absences & Half Days with Reasons
                    item {
                        Text(s.absenceListTitle, style = MaterialTheme.typography.titleMedium)
                    }
                    if (absenceOrHalfList.isEmpty()) {
                        item {
                            DragonCard {
                                Text(
                                    s.noAbsences,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    } else {
                        items(absenceOrHalfList, key = { it.id }) { ab ->
                            val isHalf = ab.status == "HALF_DAY"
                            val statusColor = if (isHalf) HalfDayOrange else ext.danger
                            val statusLabel = if (isHalf) s.halfDayLabel else s.absentLabel
                            DragonCard {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                BengaliFormat.toBengaliDigits(ab.dateKey),
                                                style = MaterialTheme.typography.titleSmall,
                                                color = statusColor
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = statusColor.copy(alpha = 0.14f)
                                            ) {
                                                Text(
                                                    text = statusLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = statusColor,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            ab.reason.ifBlank {
                                                if (s.isEn) "No reason noted" else "কারণ উল্লেখ করা হয়নি"
                                            },
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    IconButton(onClick = {
                                        onSetAttendance(selectedStaff.id, ab.dateKey, "PRESENT", "")
                                    }) {
                                        Icon(
                                            Icons.Filled.CheckCircle,
                                            contentDescription = if (s.isEn) "Mark Present" else "উপস্থিত করুন",
                                            tint = ext.success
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

    // Day Tap Dialog: Mark Present / Half Day / Absent with Reason / Clear
    if (showAbsenceDialogForDateKey != null && selectedStaff != null) {
        val dKey = showAbsenceDialogForDateKey!!
        val existing = staffAttendanceMap[dKey]
        var reason by remember(dKey) { mutableStateOf(existing?.reason ?: "") }
        AlertDialog(
            onDismissRequest = { showAbsenceDialogForDateKey = null },
            title = {
                Text(
                    if (s.isEn) "Date: ${BengaliFormat.toBengaliDigits(dKey)}"
                    else "তারিখ: ${BengaliFormat.toBengaliDigits(dKey)}"
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (s.isEn) "Select attendance for ${selectedStaff.name}:"
                        else "${selectedStaff.name}-এর উপস্থিতি নির্বাচন করুন:"
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = {
                            Text(
                                if (s.isEn) "Note / Reason (optional)"
                                else "বিবরণ / কারণ (ঐচ্ছিক)"
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = {
                                onSetAttendance(selectedStaff.id, dKey, "PRESENT", "")
                                showAbsenceDialogForDateKey = null
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ext.success,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("att_mark_present_btn")
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.presentLabel, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = {
                                onSetAttendance(selectedStaff.id, dKey, "HALF_DAY", reason)
                                showAbsenceDialogForDateKey = null
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HalfDayOrange,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("att_mark_halfday_btn")
                        ) {
                            Icon(Icons.Filled.Timelapse, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.halfDayLabel, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = {
                                onSetAttendance(selectedStaff.id, dKey, "ABSENT", reason)
                                showAbsenceDialogForDateKey = null
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ext.danger,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("att_mark_absent_btn")
                        ) {
                            Icon(Icons.Filled.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.absentLabel, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAbsenceDialogForDateKey = null }) {
                    Text(s.close)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    onSetAttendance(selectedStaff.id, dKey, null, "")
                    showAbsenceDialogForDateKey = null
                }) { Text(s.clear, color = ext.danger) }
            }
        )
    }

    // Quick Add Leave / Half Day Form (Day + Type + Reason)
    if (showQuickAbsenceForm && selectedStaff != null) {
        var dayStr by remember { mutableStateOf(Calendar.getInstance().get(Calendar.DAY_OF_MONTH).toString()) }
        var statusChoice by remember { mutableStateOf("ABSENT") }
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showQuickAbsenceForm = false },
            title = {
                Text(if (s.isEn) "Add Leave / Half Day" else "অনুপস্থিতি / অর্ধ দিবস যোগ")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${if (s.isEn) "Month" else "মাস"}: ${BengaliFormat.formatMonthYear(calYear, calMonth)}")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = statusChoice == "ABSENT",
                            onClick = { statusChoice = "ABSENT" },
                            label = { Text(s.absentLabel) }
                        )
                        FilterChip(
                            selected = statusChoice == "HALF_DAY",
                            onClick = { statusChoice = "HALF_DAY" },
                            label = { Text(s.halfDayLabel) }
                        )
                    }
                    OutlinedTextField(
                        value = dayStr,
                        onValueChange = { dayStr = it },
                        label = {
                            Text(
                                if (s.isEn) "Day of month (1-$daysInMonth)"
                                else "দিনের সংখ্যা (১-${BengaliFormat.toBengaliDigits(daysInMonth)})"
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text(if (s.isEn) "Reason (optional)" else "কারণ (ঐচ্ছিক)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val d = BengaliFormat.toEnglishDigits(dayStr).toIntOrNull()?.coerceIn(1, daysInMonth) ?: 1
                    val key = BengaliFormat.dateKey(calYear, calMonth, d)
                    onSetAttendance(selectedStaff.id, key, statusChoice, reason)
                    showQuickAbsenceForm = false
                }) { Text(s.save) }
            },
            dismissButton = {
                TextButton(onClick = { showQuickAbsenceForm = false }) { Text(s.cancel) }
            }
        )
    }

    // Add Staff Dialog
    if (showAddStaffDialog) {
        var name by remember { mutableStateOf("") }
        var role by remember { mutableStateOf(if (s.isEn) "Salesperson" else "বিক্রয়কর্মী") }
        var phone by remember { mutableStateOf("") }
        var salaryStr by remember { mutableStateOf("12000") }
        AlertDialog(
            onDismissRequest = { showAddStaffDialog = false },
            title = { Text(if (s.isEn) "Add New Staff" else "নতুন স্টাফ যুক্ত করুন") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(if (s.isEn) "Name *" else "নাম *") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = role,
                        onValueChange = { role = it },
                        label = { Text(if (s.isEn) "Role" else "পদবি") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text(if (s.isEn) "Phone Number" else "মোবাইল নম্বর") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                    )
                    OutlinedTextField(
                        value = salaryStr,
                        onValueChange = { salaryStr = it },
                        label = { Text(if (s.isEn) "Monthly Salary (৳)" else "মাসিক বেতন (৳)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onAddStaff(name, role, phone, BengaliFormat.parseAmount(salaryStr))
                            showAddStaffDialog = false
                        }
                    },
                    enabled = name.isNotBlank()
                ) { Text(s.add) }
            },
            dismissButton = { TextButton(onClick = { showAddStaffDialog = false }) { Text(s.cancel) } }
        )
    }

    // Edit Selected Staff Dialog
    if (showEditStaffDialog && selectedStaff != null) {
        var name by remember(selectedStaff.id) { mutableStateOf(selectedStaff.name) }
        var role by remember(selectedStaff.id) { mutableStateOf(selectedStaff.role) }
        var phone by remember(selectedStaff.id) { mutableStateOf(selectedStaff.phone) }
        var salaryStr by remember(selectedStaff.id) {
            mutableStateOf(
                if (selectedStaff.monthlySalary % 1.0 == 0.0) {
                    selectedStaff.monthlySalary.toLong().toString()
                } else {
                    selectedStaff.monthlySalary.toString()
                }
            )
        }
        AlertDialog(
            onDismissRequest = { showEditStaffDialog = false },
            title = { Text(if (s.isEn) "Edit Staff Info" else "স্টাফ তথ্য সম্পাদনা") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(if (s.isEn) "Name *" else "নাম *") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = role,
                        onValueChange = { role = it },
                        label = { Text(if (s.isEn) "Role" else "পদবি") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text(if (s.isEn) "Phone Number" else "মোবাইল নম্বর") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                    )
                    OutlinedTextField(
                        value = salaryStr,
                        onValueChange = { salaryStr = it },
                        label = { Text(if (s.isEn) "Monthly Salary (৳)" else "মাসিক বেতন (৳)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onUpdateStaff(
                                selectedStaff.copy(
                                    name = name.trim(),
                                    role = role.trim().ifBlank { if (s.isEn) "Staff" else "বিক্রয়কর্মী" },
                                    phone = phone.trim(),
                                    monthlySalary = BengaliFormat.parseAmount(salaryStr)
                                )
                            )
                            showEditStaffDialog = false
                        }
                    },
                    enabled = name.isNotBlank()
                ) { Text(s.save) }
            },
            dismissButton = {
                TextButton(onClick = { showEditStaffDialog = false }) { Text(s.cancel) }
            }
        )
    }

    // Delete Selected Staff Confirmation Dialog
    if (showDeleteStaffDialog && selectedStaff != null) {
        AlertDialog(
            onDismissRequest = { showDeleteStaffDialog = false },
            icon = {
                Icon(Icons.Outlined.DeleteForever, contentDescription = null, tint = ext.danger)
            },
            title = { Text(if (s.isEn) "Delete Staff?" else "স্টাফ ডিলিট করবেন?") },
            text = {
                Text(
                    if (s.isEn) {
                        "Are you sure you want to delete \"${selectedStaff.name}\"? Their attendance and advance records will also be removed."
                    } else {
                        "আপনি কি নিশ্চিতভাবে \"${selectedStaff.name}\"-কে ডিলিট করতে চান? এর ফলে এই স্টাফের উপস্থিতি ও অ্যাডভান্স রেকর্ডও মুছে যাবে।"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val toDelete = selectedStaff
                        val remaining = staffList.firstOrNull { it.id != toDelete.id }
                        selectedStaffId = remaining?.id
                        onDeleteStaff(toDelete)
                        showDeleteStaffDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger)
                ) { Text(if (s.isEn) "Delete" else "ডিলিট") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteStaffDialog = false }) { Text(s.cancel) }
            }
        )
    }
}

@Composable
private fun AttendanceLegendPill(
    color: Color,
    label: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
