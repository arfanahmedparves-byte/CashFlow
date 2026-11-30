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
import androidx.compose.ui.unit.dp
import com.example.data.local.StaffAdvanceEntity
import com.example.data.local.StaffAttendanceEntity
import com.example.data.local.StaffEntity
import com.example.ui.components.DragonCard
import com.example.ui.components.DragonSubTopBar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SmoothReveal
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import java.util.Calendar

@Composable
fun StaffScreen(
    staffList: List<StaffEntity>,
    attendanceList: List<StaffAttendanceEntity>,
    advanceList: List<StaffAdvanceEntity>,
    onBack: () -> Unit,
    onAddStaff: (name: String, role: String, phone: String, salary: Double) -> Unit,
    onSetAttendance: (staffId: Long, dateKey: String, status: String?, reason: String) -> Unit,
    onAddAdvance: (staffId: Long, amount: Double, note: String, timestamp: Long) -> Unit
) {
    val ext = LocalDragonColors.current
    var selectedStaffId by remember(staffList) { mutableStateOf(staffList.firstOrNull()?.id) }
    val selectedStaff = staffList.firstOrNull { it.id == selectedStaffId } ?: staffList.firstOrNull()

    val nowCal = remember { Calendar.getInstance() }
    var calYear by remember { mutableIntStateOf(nowCal.get(Calendar.YEAR)) }
    var calMonth by remember { mutableIntStateOf(nowCal.get(Calendar.MONTH)) }

    var showAddStaffDialog by remember { mutableStateOf(false) }
    var showAbsenceDialogForDateKey by remember { mutableStateOf<String?>(null) }
    var showQuickAbsenceForm by remember { mutableStateOf(false) }
    var showAdvanceDialog by remember { mutableStateOf(false) }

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

    val staffAdvances = remember(advanceList, selectedStaff) {
        val sid = selectedStaff?.id ?: -1L
        advanceList.filter { it.staffId == sid }
    }

    val monthlyAdvances = remember(staffAdvances, calYear, calMonth) {
        staffAdvances.filter { adv ->
            val c = Calendar.getInstance().apply { timeInMillis = adv.timestamp }
            c.get(Calendar.YEAR) == calYear && c.get(Calendar.MONTH) == calMonth
        }
    }

    val presentCount = staffAttendanceMap.values.count { it.status == "PRESENT" }
    val absentList = staffAttendanceMap.values.filter { it.status == "ABSENT" }.sortedByDescending { it.dateKey }

    val monthlySalary = selectedStaff?.monthlySalary ?: 0.0
    val perDaySalary = if (daysInMonth > 0) monthlySalary / daysInMonth.toDouble() else 0.0
    val absenceDeduction = perDaySalary * absentList.size
    val monthAdvanceTotal = monthlyAdvances.sumOf { it.amount }
    val totalDeduction = absenceDeduction + monthAdvanceTotal
    val netSalary = (monthlySalary - totalDeduction).coerceAtLeast(0.0)
    val excessDeduction = (totalDeduction - monthlySalary).coerceAtLeast(0.0)

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = "স্টাফ ও অ্যাডভান্স",
                subtitle = "মাসিক উপস্থিতি ক্যালেন্ডার ও বেতন হিসাব",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { showAddStaffDialog = true }) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = "নতুন স্টাফ", tint = Color.White)
                    }
                }
            )
        }
    ) { innerPadding ->
        if (staffList.isEmpty()) {
            EmptyStateView(
                icon = Icons.Outlined.Badge,
                title = "কোনো স্টাফ যুক্ত নেই",
                subtitle = "উপরের + বাটনে ট্যাপ করে স্টাফ যুক্ত করুন",
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Staff Selector Chips
                item {
                    SmoothReveal(index = 0) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(staffList, key = { it.id }) { st ->
                            FilterChip(
                                selected = st.id == selectedStaff?.id,
                                onClick = { selectedStaffId = st.id },
                                leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("${st.name} (${st.role})") }
                            )
                        }
                    }
                    }
                }

                // 2. Salary & Attendance Summary
                if (selectedStaff != null) {
                    item {
                        SmoothReveal(index = 1) {
                        DragonCard {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(selectedStaff.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "${selectedStaff.role} • ${BengaliFormat.toEnglishDigits(selectedStaff.phone)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ext.mutedText
                                        )
                                    }
                                    FilledTonalButton(onClick = { showAdvanceDialog = true }) {
                                        Icon(Icons.Filled.Payments, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("অ্যাডভান্স দিন")
                                    }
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
                                        Text(
                                            "${BengaliFormat.formatMonthYear(calYear, calMonth)} (${BengaliFormat.toBengaliDigits(daysInMonth)} দিনের মাস)",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            "দৈনিক হার: ${BengaliFormat.formatTaka(perDaySalary)}",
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
                                        Text("মাসিক বেতন", style = MaterialTheme.typography.bodyMedium, color = ext.mutedText)
                                        Text(BengaliFormat.formatTaka(monthlySalary), style = MaterialTheme.typography.titleSmall)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            "অনুপস্থিতি (${BengaliFormat.toBengaliDigits(absentList.size)} দিন × ${BengaliFormat.formatTaka(perDaySalary)})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (absentList.isNotEmpty()) ext.danger else ext.mutedText
                                        )
                                        Text(
                                            "- ${BengaliFormat.formatTaka(absenceDeduction)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (absenceDeduction > 0) ext.danger else ext.mutedText
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            "মাসিক অ্যাডভান্স (${BengaliFormat.toBengaliDigits(monthlyAdvances.size)} বার)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (monthAdvanceTotal > 0) ext.danger else ext.mutedText
                                        )
                                        Text(
                                            "- ${BengaliFormat.formatTaka(monthAdvanceTotal)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (monthAdvanceTotal > 0) ext.danger else ext.mutedText
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            "মোট কর্তন (অনুপস্থিতি + অ্যাডভান্স)",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = ext.danger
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
                                        Column {
                                            Text(
                                                "বাকি প্রদেয় (বেতন পাবে)",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (excessDeduction > 0) ext.danger else ext.success
                                            )
                                            if (excessDeduction > 0) {
                                                Text(
                                                    "অতিরিক্ত কর্তন/অ্যাডভান্স: ${BengaliFormat.formatTaka(excessDeduction)}",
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
                            }
                        }
                        }
                    }

                    // 3. Monthly Attendance Calendar (Green = Present, Red = Absent)
                    item {
                        DragonCard {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                        Icon(Icons.Filled.ChevronLeft, contentDescription = "পূর্বের মাস")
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
                                        Icon(Icons.Filled.ChevronRight, contentDescription = "পরের মাস")
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    Text(
                                        "উপস্থিত: ${BengaliFormat.toBengaliDigits(presentCount)} দিন",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ext.success
                                    )
                                    Text(
                                        "অনুপস্থিত: ${BengaliFormat.toBengaliDigits(absentList.size)} দিন",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ext.danger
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
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        for (idx in 0 until 7) {
                                            val day = week.getOrNull(idx)
                                            if (day == null) {
                                                Spacer(modifier = Modifier.weight(1f).height(40.dp))
                                            } else {
                                                val dateKey = BengaliFormat.dateKey(calYear, calMonth, day)
                                                val record = staffAttendanceMap[dateKey]
                                                val bg = when (record?.status) {
                                                    "PRESENT" -> ext.success
                                                    "ABSENT" -> ext.danger
                                                    else -> ext.subtleSurface
                                                }
                                                val fg = when (record?.status) {
                                                    "PRESENT", "ABSENT" -> Color.White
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
                                                        },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = BengaliFormat.toBengaliDigits(day),
                                                        style = MaterialTheme.typography.labelLarge,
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
                                        "তারিখে ট্যাপ করে উপস্থিত/অনুপস্থিত মার্ক করুন",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.mutedText
                                    )
                                    TextButton(onClick = { showQuickAbsenceForm = true }) {
                                        Text("+ অনুপস্থিতি যোগ")
                                    }
                                }
                            }
                        }
                    }

                    // 4. Absences with Reasons
                    item {
                        Text("অনুপস্থিতির তালিকা ও কারণ", style = MaterialTheme.typography.titleMedium)
                    }
                    if (absentList.isEmpty()) {
                        item {
                            DragonCard {
                                Text(
                                    "এই মাসে কোনো অনুপস্থিতি নেই",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    } else {
                        items(absentList, key = { it.id }) { ab ->
                            DragonCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            BengaliFormat.toBengaliDigits(ab.dateKey),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = ext.danger
                                        )
                                        Text(
                                            ab.reason.ifBlank { "কারণ উল্লেখ করা হয়নি" },
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    IconButton(onClick = {
                                        onSetAttendance(selectedStaff.id, ab.dateKey, "PRESENT", "")
                                    }) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = "উপস্থিত করুন", tint = ext.success)
                                    }
                                }
                            }
                        }
                    }

                    // 5. Salary Advances History
                    item {
                        Text("বেতন অ্যাডভান্স ইতিহাস", style = MaterialTheme.typography.titleMedium)
                    }
                    if (staffAdvances.isEmpty()) {
                        item {
                            DragonCard {
                                Text(
                                    "কোনো অ্যাডভান্স রেকর্ড নেই",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    } else {
                        items(staffAdvances, key = { it.id }) { adv ->
                            DragonCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(adv.note, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            BengaliFormat.formatDateTime(adv.timestamp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.mutedText
                                        )
                                    }
                                    Text(
                                        BengaliFormat.formatTaka(adv.amount),
                                        style = MaterialTheme.typography.titleSmall,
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

    // Day Tap Dialog: Mark Present / Absent with Reason / Clear
    if (showAbsenceDialogForDateKey != null && selectedStaff != null) {
        val dKey = showAbsenceDialogForDateKey!!
        val existing = staffAttendanceMap[dKey]
        var reason by remember(dKey) { mutableStateOf(existing?.reason ?: "") }
        AlertDialog(
            onDismissRequest = { showAbsenceDialogForDateKey = null },
            title = { Text("তারিখ: ${BengaliFormat.toBengaliDigits(dKey)}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${selectedStaff.name}-এর উপস্থিতি নির্বাচন করুন:")
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("অনুপস্থিতির কারণ (যদি অনুপস্থিত হয়)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = {
                            onSetAttendance(selectedStaff.id, dKey, "PRESENT", "")
                            showAbsenceDialogForDateKey = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ext.success)
                    ) { Text("উপস্থিত") }
                    Button(
                        onClick = {
                            onSetAttendance(selectedStaff.id, dKey, "ABSENT", reason)
                            showAbsenceDialogForDateKey = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ext.danger)
                    ) { Text("অনুপস্থিত") }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    onSetAttendance(selectedStaff.id, dKey, null, "")
                    showAbsenceDialogForDateKey = null
                }) { Text("মুছুন") }
            }
        )
    }

    // Quick Add Absence Form (Day + Reason)
    if (showQuickAbsenceForm && selectedStaff != null) {
        var dayStr by remember { mutableStateOf(Calendar.getInstance().get(Calendar.DAY_OF_MONTH).toString()) }
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showQuickAbsenceForm = false },
            title = { Text("অনুপস্থিতি যোগ করুন") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("মাস: ${BengaliFormat.formatMonthYear(calYear, calMonth)}")
                    OutlinedTextField(
                        value = dayStr,
                        onValueChange = { dayStr = it },
                        label = { Text("দিনের সংখ্যা (১-${BengaliFormat.toBengaliDigits(daysInMonth)})") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("অনুপস্থিতির কারণ") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val d = BengaliFormat.toEnglishDigits(dayStr).toIntOrNull()?.coerceIn(1, daysInMonth) ?: 1
                    val key = BengaliFormat.dateKey(calYear, calMonth, d)
                    onSetAttendance(selectedStaff.id, key, "ABSENT", reason)
                    showQuickAbsenceForm = false
                }) { Text("সংরক্ষণ") }
            },
            dismissButton = {
                TextButton(onClick = { showQuickAbsenceForm = false }) { Text("বাতিল") }
            }
        )
    }

    // Add Staff Dialog
    if (showAddStaffDialog) {
        var name by remember { mutableStateOf("") }
        var role by remember { mutableStateOf("বিক্রয়কর্মী") }
        var phone by remember { mutableStateOf("") }
        var salaryStr by remember { mutableStateOf("12000") }
        AlertDialog(
            onDismissRequest = { showAddStaffDialog = false },
            title = { Text("নতুন স্টাফ যুক্ত করুন") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("নাম *") }, singleLine = true)
                    OutlinedTextField(value = role, onValueChange = { role = it }, label = { Text("পদবি") }, singleLine = true)
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("মোবাইল নম্বর") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                    )
                    OutlinedTextField(
                        value = salaryStr,
                        onValueChange = { salaryStr = it },
                        label = { Text("মাসিক বেতন (৳)") },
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
                ) { Text("যুক্ত করুন") }
            },
            dismissButton = { TextButton(onClick = { showAddStaffDialog = false }) { Text("বাতিল") } }
        )
    }

    // Add Salary Advance Dialog
    if (showAdvanceDialog && selectedStaff != null) {
        var amountStr by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdvanceDialog = false },
            title = { Text("${selectedStaff.name} — বেতন অ্যাডভান্স") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = amountStr,
                        onValueChange = { amountStr = it },
                        label = { Text("টাকার পরিমাণ (৳) *") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("বিবরণ / কারণ") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amt = BengaliFormat.parseAmount(amountStr)
                        if (amt > 0) {
                            val now = Calendar.getInstance()
                            val advTimestamp = if (
                                now.get(Calendar.YEAR) == calYear && now.get(Calendar.MONTH) == calMonth
                            ) {
                                now.timeInMillis
                            } else {
                                Calendar.getInstance().apply {
                                    set(calYear, calMonth, 15, 12, 0, 0)
                                }.timeInMillis
                            }
                            onAddAdvance(selectedStaff.id, amt, note, advTimestamp)
                            showAdvanceDialog = false
                        }
                    },
                    enabled = BengaliFormat.parseAmount(amountStr) > 0
                ) { Text("সংরক্ষণ") }
            },
            dismissButton = { TextButton(onClick = { showAdvanceDialog = false }) { Text("বাতিল") } }
        )
    }
}
