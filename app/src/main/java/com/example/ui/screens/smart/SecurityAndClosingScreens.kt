package com.example.ui.screens.smart

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.data.local.*
import com.example.ui.components.DragonCard
import com.example.ui.components.DragonSubTopBar
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import com.example.util.PinLockHelper
import java.util.Calendar

// ==================== 1. App Lock Gate (PIN + Biometric) ====================
@Composable
fun AppLockGateScreen(
    settings: ShopSettings,
    onUnlock: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val ext = LocalDragonColors.current
    var pinInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val canBio = remember(context) { PinLockHelper.canUseBiometric(context) && settings.appLockBiometricEnabled }

    LaunchedEffect(canBio) {
        if (canBio && activity != null) {
            PinLockHelper.showBiometricPrompt(
                activity = activity,
                onSuccess = onUnlock,
                onError = { errorMsg = it }
            )
        }
    }

    fun appendDigit(d: String) {
        if (pinInput.length < 4) {
            pinInput += d
            errorMsg = null
            if (pinInput.length == 4) {
                if (PinLockHelper.verifyPin(pinInput, settings.appLockPinHash)) {
                    onUnlock()
                } else {
                    errorMsg = "ভুল PIN দিয়েছেন। আবার চেষ্টা করুন।"
                    pinInput = ""
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(68.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Lock, contentDescription = "অ্যাপ লক", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(settings.shopName.ifBlank { "CashFlow" }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("৪ ডিজিটের PIN দিয়ে আনলক করুন", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)

        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(4) { idx ->
                val filled = idx < pinInput.length
                Surface(
                    shape = CircleShape,
                    color = if (filled) MaterialTheme.colorScheme.primary else Color.Transparent,
                    border = BorderStroke(2.dp, if (filled) MaterialTheme.colorScheme.primary else ext.mutedText),
                    modifier = Modifier.size(18.dp)
                ) {}
            }
        }

        if (errorMsg != null) {
            Spacer(Modifier.height(10.dp))
            Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = ext.danger)
        }

        Spacer(Modifier.height(26.dp))
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { r ->
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    r.forEach { d ->
                        FilledTonalIconButton(
                            onClick = { appendDigit(d) },
                            modifier = Modifier.size(66.dp)
                        ) {
                            Text(BengaliFormat.toBengaliDigits(d), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                if (canBio && activity != null) {
                    IconButton(
                        onClick = {
                            PinLockHelper.showBiometricPrompt(
                                activity = activity,
                                onSuccess = onUnlock,
                                onError = { errorMsg = it }
                            )
                        },
                        modifier = Modifier.size(66.dp)
                    ) {
                        Icon(Icons.Filled.Fingerprint, contentDescription = "ফিঙ্গারপ্রিন্ট আনলক", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                    }
                } else {
                    Spacer(Modifier.size(66.dp))
                }
                FilledTonalIconButton(
                    onClick = { appendDigit("0") },
                    modifier = Modifier.size(66.dp)
                ) {
                    Text("০", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                IconButton(
                    onClick = { if (pinInput.isNotEmpty()) pinInput = pinInput.dropLast(1) },
                    modifier = Modifier.size(66.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "মুছুন")
                }
            }
        }
    }
}

// ==================== 2. App Lock Settings Screen ====================
@Composable
fun AppLockSettingsScreen(
    settings: ShopSettings,
    onBack: () -> Unit,
    onSaveLock: (enabled: Boolean, pinHash: String, biometricEnabled: Boolean) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current
    val bioAvailable = remember(context) { PinLockHelper.canUseBiometric(context) }

    var enabled by remember(settings.appLockEnabled) { mutableStateOf(settings.appLockEnabled) }
    var bioEnabled by remember(settings.appLockBiometricEnabled) { mutableStateOf(settings.appLockBiometricEnabled) }
    var pinTxt by remember { mutableStateOf("") }
    var confirmTxt by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        DragonSubTopBar(
            title = "PIN ও ফিঙ্গারপ্রিন্ট লক",
            subtitle = "দোকানের হিসাব নিরাপদ রাখুন",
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
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("অ্যাপ লক চালু করুন", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("অ্যাপ খোলার সময় PIN বা ফিঙ্গারপ্রিন্ট চাইবে", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                            }
                            Switch(checked = enabled, onCheckedChange = { enabled = it })
                        }

                        if (enabled) {
                            OutlinedTextField(
                                value = pinTxt,
                                onValueChange = { if (it.length <= 4) pinTxt = it.filter { ch -> ch.isDigit() } },
                                label = { Text(if (settings.appLockPinHash.isNotBlank()) "নতুন ৪ ডিজিটের PIN (বদলাতে চাইলে)" else "৪ ডিজিটের PIN দিন") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = confirmTxt,
                                onValueChange = { if (it.length <= 4) confirmTxt = it.filter { ch -> ch.isDigit() } },
                                label = { Text("PIN নিশ্চিত করুন") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("ফিঙ্গারপ্রিন্ট / ফেস আনলক", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        if (bioAvailable) "আপনার ফোনে ফিঙ্গারপ্রিন্ট সাপোর্ট আছে" else "এই ফোনে ফিঙ্গারপ্রিন্ট সেটআপ নেই",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.mutedText
                                    )
                                }
                                Switch(
                                    checked = bioEnabled && bioAvailable,
                                    onCheckedChange = { bioEnabled = it },
                                    enabled = bioAvailable
                                )
                            }
                        }

                        if (msg != null) {
                            Text(msg!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }

                        Button(
                            onClick = {
                                if (!enabled) {
                                    onSaveLock(false, settings.appLockPinHash, false)
                                    msg = "অ্যাপ লক বন্ধ করা হয়েছে।"
                                } else {
                                    val finalHash = when {
                                        pinTxt.length == 4 && pinTxt == confirmTxt -> PinLockHelper.hashPin(pinTxt)
                                        pinTxt.isEmpty() && settings.appLockPinHash.isNotBlank() -> settings.appLockPinHash
                                        else -> {
                                            msg = "দয়া করে একই ৪ ডিজিটের PIN দুইবার দিন।"
                                            return@Button
                                        }
                                    }
                                    onSaveLock(true, finalHash, bioEnabled && bioAvailable)
                                    pinTxt = ""
                                    confirmTxt = ""
                                    msg = "অ্যাপ লক সফলভাবে সেভ হয়েছে!"
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("save_app_lock_btn")
                        ) {
                            Text("সংরক্ষণ করুন")
                        }
                    }
                }
            }
        }
    }
}

// ==================== 3. Day-End Cash Closing Screen ====================
@Composable
fun CashClosingScreen(
    sales: List<SaleEntity>,
    ledgerEntries: List<LedgerEntryEntity>,
    purchases: List<PurchaseEntity>,
    staffAdvances: List<StaffAdvanceEntity>,
    closings: List<CashClosingEntity>,
    onBack: () -> Unit,
    onSaveClosing: (CashClosingEntity) -> Unit,
    onDeleteClosing: (Long) -> Unit
) {
    val ext = LocalDragonColors.current
    val startOfToday = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val todayCashSales = remember(sales, startOfToday) {
        sales.filter { it.timestamp >= startOfToday }.sumOf { it.paidAmount }
    }
    val todayCollections = remember(ledgerEntries, startOfToday) {
        ledgerEntries.filter { it.timestamp >= startOfToday && it.type == LedgerType.PAYMENT.name }.sumOf { it.depositAmount }
    }
    val todayExpenses = remember(purchases, staffAdvances, startOfToday) {
        purchases.filter { it.timestamp >= startOfToday }.sumOf { it.totalCost } +
            staffAdvances.filter { it.timestamp >= startOfToday }.sumOf { it.amount }
    }

    var openingTxt by remember { mutableStateOf("0") }
    var countedTxt by remember { mutableStateOf("") }
    var noteTxt by remember { mutableStateOf("") }

    val opening = BengaliFormat.parseAmount(openingTxt)
    val expected = opening + todayCashSales + todayCollections - todayExpenses
    val counted = BengaliFormat.parseAmount(countedTxt)
    val diff = counted - expected

    Column(modifier = Modifier.fillMaxSize()) {
        DragonSubTopBar(
            title = "দিনশেষে ক্যাশ মিলানো",
            subtitle = "ক্যাশবক্সের হিসাব এক নজরে যাচাই করুন",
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
                        Text("আজকের ক্যাশ হিসাব", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = openingTxt,
                            onValueChange = { openingTxt = it },
                            label = { Text("সকালে শুরুর ক্যাশ (৳)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MiniMetricTile("নগদ বিক্রি", BengaliFormat.formatTaka(todayCashSales), ext.success, Modifier.weight(1f))
                            MiniMetricTile("বাকি আদায়", BengaliFormat.formatTaka(todayCollections), Color(0xFF0284C7), Modifier.weight(1f))
                            MiniMetricTile("ক্রয়/খরচ", BengaliFormat.formatTaka(todayExpenses), ext.danger, Modifier.weight(1f))
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("হাতে থাকার কথা", fontWeight = FontWeight.Bold)
                                Text(BengaliFormat.formatTaka(expected), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        OutlinedTextField(
                            value = countedTxt,
                            onValueChange = { countedTxt = it },
                            label = { Text("বাস্তবে ক্যাশ গুনে পাওয়া টাকা (৳)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (countedTxt.isNotBlank()) {
                            val (statusLabel, statusTint) = when {
                                kotlin.math.abs(diff) < 1.0 -> "হিসাব একদম মিলেছে!" to ext.success
                                diff > 0 -> "অতিরিক্ত আছে: ${BengaliFormat.formatTaka(diff)}" to Color(0xFF2563EB)
                                else -> "ঘাটতি আছে: ${BengaliFormat.formatTaka(-diff)}" to ext.danger
                            }
                            Text(statusLabel, fontWeight = FontWeight.Bold, color = statusTint)
                        }
                        OutlinedTextField(
                            value = noteTxt,
                            onValueChange = { noteTxt = it },
                            label = { Text("নোট (ঐচ্ছিক)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                onSaveClosing(
                                    CashClosingEntity(
                                        dateKey = BengaliFormat.todayDateKey(),
                                        openingCash = opening,
                                        cashSales = todayCashSales,
                                        collections = todayCollections,
                                        expensesAndPurchases = todayExpenses,
                                        expectedCash = expected,
                                        countedCash = counted,
                                        difference = diff,
                                        note = noteTxt.trim()
                                    )
                                )
                                countedTxt = ""
                                noteTxt = ""
                            },
                            enabled = countedTxt.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().testTag("save_cash_closing_btn")
                        ) {
                            Text("আজকের ক্লোজিং সংরক্ষণ করুন")
                        }
                    }
                }
            }

            item {
                Text("পূর্ববর্তী ক্লোজিং ইতিহাস", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }

            if (closings.isEmpty()) {
                item {
                    EmptyStateView(
                        icon = Icons.Filled.AccountBalanceWallet,
                        title = "এখনো কোনো ক্লোজিং সেভ হয়নি",
                        subtitle = "প্রতিদিন রাতে ক্যাশ মিলিয়ে সেভ রাখলে পুরো মাসের রেকর্ড থাকবে।"
                    )
                }
            } else {
                items(closings, key = { it.id }) { row ->
                    val diffColor = when {
                        kotlin.math.abs(row.difference) < 1.0 -> ext.success
                        row.difference > 0 -> Color(0xFF2563EB)
                        else -> ext.danger
                    }
                    DragonCard(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(BengaliFormat.formatDateTime(row.timestamp), style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                                Text("থাকার কথা: ${BengaliFormat.formatTaka(row.expectedCash)}  •  আছে: ${BengaliFormat.formatTaka(row.countedCash)}", style = MaterialTheme.typography.bodySmall)
                                Text(
                                    if (kotlin.math.abs(row.difference) < 1.0) "পার্থক্য: মিল" else "পার্থক্য: ${BengaliFormat.formatTaka(row.difference)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = diffColor,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            IconButton(onClick = { onDeleteClosing(row.id) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "মুছুন", tint = ext.mutedText)
                            }
                        }
                    }
                }
            }
        }
    }
}
