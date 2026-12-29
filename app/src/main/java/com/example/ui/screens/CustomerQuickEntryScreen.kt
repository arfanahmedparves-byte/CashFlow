package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.CustomerEntity
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerType
import com.example.data.local.ShopSettings
import com.example.ui.components.AddCustomerModal
import com.example.ui.components.EmptyStateView
import com.example.ui.components.PhotoSourceBottomSheet
import com.example.ui.components.SmoothReveal
import com.example.ui.components.ZoomableImageDialog
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import com.example.util.PrintHelper
import java.io.File
import java.util.Calendar

@Composable
fun CustomerQuickEntryScreen(
    customer: CustomerEntity?,
    settings: ShopSettings,
    existingCustomers: List<CustomerEntity> = emptyList(),
    onBack: () -> Unit,
    onOpenAllLedger: () -> Unit,
    onOpenInvoice: (Long) -> Unit,
    onUpdateCustomer: (CustomerEntity) -> Unit,
    onDeleteCustomer: () -> Unit,
    onAddEntry: (
        type: LedgerType,
        saleAmount: Double,
        depositAmount: Double,
        description: String,
        paymentMethod: String,
        photoPath: String?,
        timestamp: Long,
        onEntryCreated: (Long, Double) -> Unit
    ) -> Unit,
    onCompressPhoto: suspend (Uri) -> String?,
    onShowMessage: (String) -> Unit
) {
    val ext = LocalDragonColors.current
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showEditCustomerModal by remember { mutableStateOf(false) }
    var showDeleteCustomerConfirm by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("quick_entry_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "ফিরে যান",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (customer != null) {
                        val initial = customer.name.trim().firstOrNull()?.toString() ?: "ক"
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = initial,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = customer.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (customer.phone.isNotBlank()) {
                                Text(
                                    text = BengaliFormat.toEnglishDigits(customer.phone),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText,
                                    maxLines = 1
                                )
                            }
                        }
                        Box {
                            IconButton(
                                onClick = { showOverflowMenu = true },
                                modifier = Modifier.testTag("customer_quick_more_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = "আরও অপশন",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("কাস্টমার এডিট করুন") },
                                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showEditCustomerModal = true
                                    },
                                    modifier = Modifier.testTag("menu_edit_customer")
                                )
                                DropdownMenuItem(
                                    text = { Text("সকল লেনদেন দেখুন") },
                                    leadingIcon = { Icon(Icons.Outlined.ListAlt, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenAllLedger()
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("কাস্টমার ডিলিট করুন", color = ext.danger) },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = ext.danger)
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        showDeleteCustomerConfirm = true
                                    },
                                    modifier = Modifier.testTag("menu_delete_customer")
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "কাস্টমার হিসাব",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        if (customer == null) {
            EmptyStateView(
                icon = Icons.Outlined.PersonOff,
                title = "কাস্টমার পাওয়া যায়নি",
                subtitle = "তালিকা থেকে একটি বৈধ কাস্টমার নির্বাচন করুন",
                modifier = Modifier.padding(innerPadding)
            )
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Balance & "সকল লেনদেন >" row
            val bal = customer.currentBalance
            val (balPrefix, balAmountText, balColor) = when {
                bal > 0.005 -> Triple("বাকি: ", BengaliFormat.formatNumber(bal), ext.danger)
                bal < -0.005 -> Triple("অগ্রিম: ", BengaliFormat.formatNumber(-bal), ext.success)
                else -> Triple("পরিশোধিত: ", "৳০", ext.success)
            }
            SmoothReveal(index = 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = balPrefix,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = balAmountText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = balColor
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenAllLedger() }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("all_transactions_link"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "সকল লেনদেন",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = ext.info
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = ext.info,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            }

            SmoothReveal(index = 1) {
            QuickLedgerEntryForm(
                customer = customer,
                settings = settings,
                initialType = LedgerType.PAYMENT,
                onAddEntry = onAddEntry,
                onCompressPhoto = onCompressPhoto,
                onShowMessage = onShowMessage,
                onEntrySaved = { entryId -> onOpenInvoice(entryId) }
            )
            }
        }
    }

    if (showEditCustomerModal && customer != null) {
        var editedLocationUrl by remember(customer) { mutableStateOf(customer.locationUrl) }
        AddCustomerModal(
            existingCustomer = customer,
            existingCustomers = existingCustomers,
            showLocationUrlField = true,
            onSaveLocationUrl = { editedLocationUrl = it },
            onDismiss = { showEditCustomerModal = false },
            onSave = { name, phone, address, _ ->
                onUpdateCustomer(
                    customer.copy(
                        name = name.trim(),
                        phone = phone.trim(),
                        address = address.trim(),
                        locationUrl = editedLocationUrl.trim()
                    )
                )
                showEditCustomerModal = false
            }
        )
    }

    if (showDeleteCustomerConfirm && customer != null) {
        val hasDue = customer.currentBalance > 0.005
        AlertDialog(
            onDismissRequest = { showDeleteCustomerConfirm = false },
            title = { Text("কাস্টমার ডিলিট করবেন?") },
            text = {
                Text(
                    if (hasDue) {
                        "\"${customer.name}\"-এর কাছে এখনো ${BengaliFormat.formatTaka(customer.currentBalance)} বাকি রয়েছে। ডিলিট করলে কাস্টমার ও তার সকল লেনদেন স্থায়ীভাবে মুছে যাবে।"
                    } else {
                        "\"${customer.name}\"-কে এবং তার সকল লেনদেন স্থায়ীভাবে ডিলিট করতে চান?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteCustomerConfirm = false
                        onDeleteCustomer()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger),
                    modifier = Modifier.testTag("confirm_delete_customer_quick_btn")
                ) { Text("হ্যাঁ, ডিলিট করুন") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteCustomerConfirm = false }) { Text("বাতিল") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickLedgerEntryForm(
    customer: CustomerEntity,
    settings: ShopSettings,
    initialType: LedgerType = LedgerType.PAYMENT,
    existingEntry: LedgerEntryEntity? = null,
    onAddEntry: (
        type: LedgerType,
        saleAmount: Double,
        depositAmount: Double,
        description: String,
        paymentMethod: String,
        photoPath: String?,
        timestamp: Long,
        onEntryCreated: (Long, Double) -> Unit
    ) -> Unit,
    onUpdateEntry: ((LedgerEntryEntity) -> Unit)? = null,
    onCompressPhoto: suspend (Uri) -> String?,
    onShowMessage: (String) -> Unit,
    onEntrySaved: (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current

    val initialEntryType = remember(existingEntry) {
        existingEntry?.let { e ->
            LedgerType.entries.firstOrNull { it.name == e.type }
        } ?: initialType
    }
    val initialAmount = remember(existingEntry) {
        existingEntry?.let { e ->
            val amt = if (e.saleAmount > 0.0) e.saleAmount else e.depositAmount
            if (amt > 0.0) {
                if (amt % 1.0 == 0.0) amt.toLong().toString() else amt.toString()
            } else ""
        } ?: ""
    }

    var entryType by remember(existingEntry) { mutableStateOf(initialEntryType) }
    var isJerDue by remember(existingEntry) {
        mutableStateOf(existingEntry?.let { it.saleAmount >= it.depositAmount } ?: true)
    }
    var entryTimestamp by remember(existingEntry) {
        mutableStateOf(existingEntry?.timestamp ?: System.currentTimeMillis())
    }
    var amountInput by remember(existingEntry) { mutableStateOf(initialAmount) }
    var descInput by remember(existingEntry) { mutableStateOf(existingEntry?.description ?: "") }
    var copyMessageToggle by remember { mutableStateOf(false) }
    var attachedPhotoPath by remember(existingEntry) { mutableStateOf(existingEntry?.photoPath) }
    var isCompressingPhoto by remember { mutableStateOf(false) }

    var showPhotoSourceSheet by remember { mutableStateOf(false) }
    var zoomPhotoPath by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 6 Pill Buttons matching Screenshots 2 & 3
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(LedgerType.entries) { type ->
                val selected = entryType == type
                val pillColor = when (type) {
                    LedgerType.SALE, LedgerType.GIVE -> ext.danger
                    LedgerType.PAYMENT, LedgerType.RECEIVE, LedgerType.ADVANCE_PAY -> ext.success
                    LedgerType.OPENING_DUE -> Color(0xFF1E88E5)
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (selected) pillColor else MaterialTheme.colorScheme.surface,
                    border = if (selected) null else BorderStroke(1.2.dp, pillColor.copy(alpha = 0.75f)),
                    modifier = Modifier
                        .clickable { entryType = type }
                        .testTag("ledger_pill_${type.name}")
                ) {
                    Text(
                        text = type.labelBn,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) Color.White else pillColor,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Date & Time Picker Field matching Screenshot 2/3
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "তারিখ ও সময়",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showDatePicker = true }
                    .testTag("ledger_datetime_picker")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = BengaliFormat.formatDateTime(entryTimestamp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Icon(
                        imageVector = Icons.Outlined.CalendarToday,
                        contentDescription = "তারিখ পরিবর্তন করুন",
                        tint = ext.mutedText,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Amount Input (Screenshot 2: single field; Screenshot 3 for জের: বাকি | জমা toggle + field)
        if (entryType == LedgerType.OPENING_DUE) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier.height(54.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isJerDue) ext.dangerBg else Color.Transparent,
                            border = if (isJerDue) BorderStroke(1.2.dp, ext.danger) else null,
                            modifier = Modifier
                                .fillMaxHeight()
                                .clickable { isJerDue = true }
                                .testTag("jer_due_toggle")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            ) {
                                Text(
                                    text = "বাকি",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isJerDue) ext.danger else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (!isJerDue) ext.successBg else Color.Transparent,
                            border = if (!isJerDue) BorderStroke(1.2.dp, ext.success) else null,
                            modifier = Modifier
                                .fillMaxHeight()
                                .clickable { isJerDue = false }
                                .testTag("jer_deposit_toggle")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            ) {
                                Text(
                                    text = "জমা",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (!isJerDue) ext.success else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { amountInput = it },
                    placeholder = { Text("টাকার পরিমাণ") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_ledger_amount_input")
                )
            }
        } else {
            OutlinedTextField(
                value = amountInput,
                onValueChange = { amountInput = it },
                placeholder = { Text("টাকার পরিমাণ") },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("quick_ledger_amount_input")
            )
        }

        // #111 Live Balance Preview While Typing Entry
        val parsedAmtPreview = BengaliFormat.parseAmount(amountInput)
        if (parsedAmtPreview > 0.005) {
            val isDebitPreview = when (entryType) {
                LedgerType.SALE, LedgerType.GIVE -> true
                LedgerType.PAYMENT, LedgerType.RECEIVE, LedgerType.ADVANCE_PAY -> false
                LedgerType.OPENING_DUE -> isJerDue
            }
            val currentBal = customer.currentBalance
            val baseBal = if (existingEntry != null) {
                currentBal - (existingEntry.saleAmount - existingEntry.depositAmount)
            } else {
                currentBal
            }
            val projectedBal = baseBal + (if (isDebitPreview) parsedAmtPreview else -parsedAmtPreview)

            val (curLabel, curColor) = when {
                currentBal > 0.005 -> "বাকি ${BengaliFormat.formatTaka(currentBal)}" to ext.danger
                currentBal < -0.005 -> "অগ্রিম ${BengaliFormat.formatTaka(-currentBal)}" to ext.success
                else -> "পরিশোধিত (৳০)" to ext.success
            }
            val (projLabel, projColor, projBg) = when {
                projectedBal > 0.005 -> Triple(
                    "বাকি ${BengaliFormat.formatTaka(projectedBal)}",
                    ext.danger,
                    ext.dangerBg
                )
                projectedBal < -0.005 -> Triple(
                    "অগ্রিম ${BengaliFormat.formatTaka(-projectedBal)}",
                    ext.success,
                    ext.successBg
                )
                else -> Triple(
                    "পরিশোধিত (৳০)",
                    ext.success,
                    ext.successBg
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = projBg,
                border = BorderStroke(1.dp, projColor.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_balance_preview_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "বর্তমান",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.mutedText
                        )
                        Text(
                            text = curLabel,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = curColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = projColor,
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .size(20.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = "এই এন্ট্রির পর",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.mutedText
                        )
                        Text(
                            text = projLabel,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = projColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Description Field
        OutlinedTextField(
            value = descInput,
            onValueChange = { descInput = it },
            placeholder = { Text("বিবরণ") },
            minLines = 3,
            maxLines = 4,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("quick_ledger_desc_input")
        )

        // হিসাব মেসেজ Switch & ছবি Button Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable { copyMessageToggle = !copyMessageToggle }
            ) {
                Switch(
                    checked = copyMessageToggle,
                    onCheckedChange = { copyMessageToggle = it }
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "হিসাব মেসেজ",
                    style = MaterialTheme.typography.bodyLarge,
                    color = ext.mutedText
                )
            }

            OutlinedButton(
                onClick = { showPhotoSourceSheet = true },
                enabled = !isCompressingPhoto,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.testTag("attach_photo_btn")
            ) {
                if (isCompressingPhoto) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = Icons.Outlined.PhotoCamera,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (attachedPhotoPath != null) "ছবি বদলান" else "ছবি",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        if (attachedPhotoPath != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ext.subtleSurface)
                    .padding(8.dp)
            ) {
                AsyncImage(
                    model = File(attachedPhotoPath!!),
                    contentDescription = "সংযুক্ত ছবি",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { zoomPhotoPath = attachedPhotoPath }
                )
                Text(
                    text = "ছবি সংযুক্ত হয়েছে",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { attachedPhotoPath = null }) {
                    Icon(Icons.Filled.Close, contentDescription = "বাদ দিন")
                }
            }
        }

        // Confirm Button ("নিশ্চিত করুন")
        Button(
            onClick = {
                val amt = BengaliFormat.parseAmount(amountInput)
                if (amt <= 0.0) {
                    onShowMessage("সঠিক টাকার পরিমাণ লিখুন")
                    return@Button
                }

                val isDebit = when (entryType) {
                    LedgerType.SALE, LedgerType.GIVE -> true
                    LedgerType.PAYMENT, LedgerType.RECEIVE, LedgerType.ADVANCE_PAY -> false
                    LedgerType.OPENING_DUE -> isJerDue
                }
                val saleAmt = if (isDebit) amt else 0.0
                val depAmt = if (!isDebit) amt else 0.0
                val defaultDesc = if (entryType == LedgerType.OPENING_DUE) {
                    if (isJerDue) "জের (বাকি)" else "জের (জমা)"
                } else {
                    entryType.labelBn
                }
                val savedDesc = descInput.trim().ifBlank { defaultDesc }
                val savedPhoto = attachedPhotoPath
                val savedTs = entryTimestamp
                val savedType = entryType
                val shouldCopy = copyMessageToggle

                if (existingEntry != null && onUpdateEntry != null) {
                    onUpdateEntry(
                        existingEntry.copy(
                            type = savedType.name,
                            saleAmount = saleAmt,
                            depositAmount = depAmt,
                            description = savedDesc,
                            paymentMethod = savedType.labelBn,
                            photoPath = savedPhoto,
                            timestamp = savedTs
                        )
                    )
                    onEntrySaved(existingEntry.id)
                } else {
                    onAddEntry(
                        savedType,
                        saleAmt,
                        depAmt,
                        savedDesc,
                        savedType.labelBn,
                        savedPhoto,
                        savedTs
                    ) { entryId, updatedBal ->
                        if (shouldCopy) {
                            val msg = PrintHelper.buildLedgerEntryMessage(
                                shopName = settings.shopName,
                                customerName = customer.name,
                                saleAmount = saleAmt,
                                depositAmount = depAmt,
                                newBalance = updatedBal,
                                description = savedDesc,
                                timestamp = savedTs
                            )
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Ledger", msg))
                            onShowMessage("হিসাব সংরক্ষিত ও মেসেজ কপি হয়েছে")
                        }
                        onEntrySaved(entryId)
                    }
                    amountInput = ""
                    descInput = ""
                    attachedPhotoPath = null
                    entryTimestamp = System.currentTimeMillis()
                }
            },
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("confirm_ledger_entry_btn")
        ) {
            Text(
                text = "নিশ্চিত করুন",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }

    if (showPhotoSourceSheet) {
        PhotoSourceBottomSheet(
            onDismiss = { showPhotoSourceSheet = false },
            onCompressPhoto = onCompressPhoto,
            onPhotoAttached = { attachedPhotoPath = it },
            onShowMessage = onShowMessage,
            onCompressingChange = { isCompressingPhoto = it }
        )
    }

    if (showDatePicker) {
        val dateState = rememberDatePickerState(initialSelectedDateMillis = entryTimestamp)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val selected = dateState.selectedDateMillis
                    if (selected != null) {
                        val oldCal = Calendar.getInstance().apply { timeInMillis = entryTimestamp }
                        val newCal = Calendar.getInstance().apply {
                            timeInMillis = selected
                            set(Calendar.HOUR_OF_DAY, oldCal.get(Calendar.HOUR_OF_DAY))
                            set(Calendar.MINUTE, oldCal.get(Calendar.MINUTE))
                        }
                        entryTimestamp = newCal.timeInMillis
                    }
                    showDatePicker = false
                    showTimePicker = true
                }) { Text("সময় নির্বাচন") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("বাতিল") }
            }
        ) {
            DatePicker(state = dateState)
        }
    }

    if (showTimePicker) {
        val cal = Calendar.getInstance().apply { timeInMillis = entryTimestamp }
        val timeState = rememberTimePickerState(
            initialHour = cal.get(Calendar.HOUR_OF_DAY),
            initialMinute = cal.get(Calendar.MINUTE)
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val updated = Calendar.getInstance().apply {
                        timeInMillis = entryTimestamp
                        set(Calendar.HOUR_OF_DAY, timeState.hour)
                        set(Calendar.MINUTE, timeState.minute)
                    }
                    entryTimestamp = updated.timeInMillis
                    showTimePicker = false
                }) { Text("ঠিক আছে") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("বাতিল") }
            },
            text = { TimePicker(state = timeState) }
        )
    }

    if (zoomPhotoPath != null) {
        ZoomableImageDialog(
            imagePath = zoomPhotoPath!!,
            onDismiss = { zoomPhotoPath = null }
        )
    }
}
