package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CustomerEntity
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerType
import com.example.data.local.ShopSettings
import com.example.ui.components.*
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import com.example.util.LocationCodeHelper
import com.example.util.PrintHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerLedgerScreen(
    customer: CustomerEntity?,
    entries: List<LedgerEntryEntity>,
    settings: ShopSettings,
    marketAreaOptions: List<String> = emptyList(),
    existingCustomers: List<CustomerEntity> = emptyList(),
    onBack: () -> Unit,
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
    onOpenInvoice: (Long) -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onUpdateCustomer: (CustomerEntity) -> Unit,
    onDeleteCustomer: () -> Unit,
    onUpdatePromisedDate: (Long?) -> Unit,
    onCompressPhoto: suspend (Uri) -> String?,
    onCustomerCalled: (Long) -> Unit = {},
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current

    var selectedPill by remember { mutableStateOf<LedgerType?>(null) } // null = সব
    val ledgerListState = rememberPersistentLazyListState(
        key = "ledger_${customer?.id ?: 0}_${selectedPill?.name ?: "ALL"}"
    )
    var showPillFilters by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showEntrySheet by remember { mutableStateOf(false) }
    var showPromisedDatePicker by remember { mutableStateOf(false) }
    var showMessageDialog by remember { mutableStateOf(false) }
    var showEditCustomerModal by remember { mutableStateOf(false) }
    var showDeleteCustomerConfirm by remember { mutableStateOf(false) }
    var zoomPhotoPath by remember { mutableStateOf<String?>(null) }
    var entryToDelete by remember { mutableStateOf<LedgerEntryEntity?>(null) }

    val pdfSaverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null && customer != null) {
            val ok = PrintHelper.writeCustomerLedgerPdf(
                context = context,
                outputUri = uri,
                shopName = settings.shopName,
                shopPhone = settings.shopPhone,
                shopAddress = settings.shopAddress,
                customer = customer,
                entries = entries
            )
            onShowMessage(if (ok) "পিডিএফ সফলভাবে ডাউনলোড হয়েছে!" else "পিডিএফ তৈরি করা যায়নি")
        }
    }

    val filteredEntries = remember(entries, selectedPill) {
        val base = if (selectedPill == null) entries else entries.filter { it.type == selectedPill!!.name }
        base.sortedWith(compareByDescending<LedgerEntryEntity> { it.timestamp }.thenByDescending { it.id })
    }

    val lastPaymentEntry = remember(entries) {
        entries
            .filter { it.depositAmount > 0.005 }
            .maxWithOrNull(compareBy<LedgerEntryEntity> { it.timestamp }.thenBy { it.id })
    }

    fun buildCurrentCustomerMessage(): String {
        val c = customer ?: return ""
        val paidAmount = (lastPaymentEntry?.depositAmount ?: 0.0).coerceAtLeast(0.0)
        val currentDue = c.currentBalance.coerceAtLeast(0.0)
        val previousDue = (c.currentBalance + paidAmount).coerceAtLeast(0.0)
        return PrintHelper.buildCustomerAccountMessage(
            customerName = c.name,
            previousBalance = previousDue,
            paidAmount = paidAmount,
            currentBalance = currentDue
        )
    }

    fun openSmsWithCustomerMessage() {
        val c = customer ?: return
        val msg = buildCurrentCustomerMessage()
        val cleanPhone = BengaliFormat.toEnglishDigits(c.phone).filter { it.isDigit() || it == '+' }
        if (cleanPhone.isBlank()) {
            onShowMessage("কাস্টমারের ফোন নম্বর পাওয়া যায়নি")
            showMessageDialog = true
            return
        }
        val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$cleanPhone")).apply {
            putExtra("sms_body", msg)
            putExtra(Intent.EXTRA_TEXT, msg)
        }
        try {
            context.startActivity(smsIntent)
        } catch (_: Exception) {
            showMessageDialog = true
        }
    }

    fun dialCurrentCustomer() {
        val c = customer ?: return
        val cleanPhone = BengaliFormat.toEnglishDigits(c.phone).filter { it.isDigit() || it == '+' }
        if (cleanPhone.isBlank()) {
            onShowMessage("কাস্টমারের ফোন নম্বর পাওয়া যায়নি")
            return
        }
        try {
            onCustomerCalled(c.id)
            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleanPhone")))
        } catch (_: Exception) {
            onShowMessage("ডায়ালার খোলা যায়নি")
        }
    }

    fun openCurrentCustomerMap() {
        val c = customer ?: return
        if (c.locationUrl.isBlank() && c.address.isBlank() && c.marketArea.isBlank()) {
            onShowMessage("ম্যাপ লিংক বা ঠিকানা যুক্ত করতে কাস্টমার এডিট করুন")
            return
        }
        openCustomerMap(
            context = context,
            locationUrl = c.locationUrl,
            address = c.address,
            marketArea = c.marketArea,
            onError = onShowMessage
        )
    }

    val totalSaleSum = remember(filteredEntries) { filteredEntries.sumOf { it.saleAmount } }
    val totalDepositSum = remember(filteredEntries) { filteredEntries.sumOf { it.depositAmount } }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = "লেনদেনের বিবরণ",
                onBack = onBack,
                actions = {
                    if (customer != null) {
                        IconButton(
                            onClick = { showEntrySheet = true },
                            modifier = Modifier.testTag("add_ledger_entry_btn")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "নতুন লেনদেন", tint = Color.White)
                        }
                        IconButton(
                            onClick = {
                                val safeName = customer.name.replace(" ", "_")
                                pdfSaverLauncher.launch("${safeName}_লেনদেন_বিবরণ.pdf")
                            },
                            modifier = Modifier.testTag("download_ledger_pdf_btn")
                        ) {
                            Icon(Icons.Outlined.PictureAsPdf, contentDescription = "পিডিএফ ডাউনলোড", tint = Color.White)
                        }
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "আরও অপশন", tint = Color.White)
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("পিডিএফ ডাউনলোড করুন") },
                                    leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        val safeName = customer.name.replace(" ", "_")
                                        pdfSaverLauncher.launch("${safeName}_লেনদেন_বিবরণ.pdf")
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (showPillFilters) "ফিল্টার পিল লুকান" else "ফিল্টার পিল দেখান") },
                                    leadingIcon = { Icon(Icons.Outlined.FilterList, contentDescription = null) },
                                    onClick = {
                                        showPillFilters = !showPillFilters
                                        showOverflowMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("নতুন লেনদেন যোগ করুন") },
                                    leadingIcon = { Icon(Icons.Outlined.AddCard, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showEntrySheet = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("কল করুন") },
                                    leadingIcon = { Icon(Icons.Outlined.Call, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        dialCurrentCustomer()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("ম্যাপে রাস্তা দেখুন") },
                                    leadingIcon = { Icon(Icons.Outlined.Map, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        openCurrentCustomerMap()
                                    }
                                )
                                if (customer.locationUrl.isNotBlank()) {
                                    DropdownMenuItem(
                                        text = { Text("ম্যাপ কোড কপি করুন") },
                                        leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            val ok = LocationCodeHelper.copyLocationToClipboard(
                                                context = context,
                                                name = customer.name,
                                                phone = customer.phone,
                                                address = customer.address,
                                                locationUrl = customer.locationUrl
                                            )
                                            onShowMessage(if (ok) "ম্যাপ কোড ও লিংক কপি হয়েছে" else "কপি করা যায়নি")
                                        },
                                        modifier = Modifier.testTag("ledger_menu_copy_map_code")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("লোকেশন শেয়ার করুন") },
                                        leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            LocationCodeHelper.shareLocation(
                                                context = context,
                                                name = customer.name,
                                                phone = customer.phone,
                                                address = customer.address,
                                                locationUrl = customer.locationUrl,
                                                onError = { onShowMessage(it) }
                                            )
                                        },
                                        modifier = Modifier.testTag("ledger_menu_share_map_code")
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("মেসেজ") },
                                    leadingIcon = { Icon(Icons.Outlined.Sms, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        openSmsWithCustomerMessage()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("কাস্টমার এডিট করুন") },
                                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showEditCustomerModal = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("কাস্টমার ডিলিট করুন", color = ext.danger) },
                                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = ext.danger) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showDeleteCustomerConfirm = true
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (customer != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, ext.cardBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "মোট",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1.45f)
                        )
                        Text(
                            text = BengaliFormat.formatNumber(totalSaleSum),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ext.danger,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(0.85f).padding(end = 3.dp)
                        )
                        Text(
                            text = BengaliFormat.formatNumber(totalDepositSum),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ext.success,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(0.85f).padding(end = 3.dp)
                        )
                        Box(
                            modifier = Modifier.weight(0.95f),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    val safeName = customer.name.replace(" ", "_")
                                    pdfSaverLauncher.launch("${safeName}_লেনদেন_বিবরণ.pdf")
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("PDF", style = MaterialTheme.typography.labelSmall)
                            }
                        }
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
                .background(MaterialTheme.colorScheme.background)
        ) {
            SmoothReveal(index = 0) {
            // 1. Customer Header Card matching Screenshot 2
            val bal = customer.currentBalance
            val (balLabel, balColor) = when {
                bal > 0.005 -> "বাকি: ${BengaliFormat.formatTaka(bal)}" to ext.danger
                bal < -0.005 -> "অগ্রিম: ${BengaliFormat.formatTaka(-bal)}" to ext.success
                else -> "পরিশোধিত: ৳০" to ext.success
            }
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = customer.name,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = BengaliFormat.toEnglishDigits(customer.phone),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (customer.address.isNotBlank() || customer.locationUrl.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .clickable { openCurrentCustomerMap() }
                                    .testTag("customer_ledger_address")
                            ) {
                                Icon(
                                    imageVector = if (customer.locationUrl.isNotBlank()) Icons.Filled.Map else Icons.Outlined.LocationOn,
                                    contentDescription = "ঠিকানা ও ম্যাপ",
                                    tint = if (customer.locationUrl.isNotBlank()) MaterialTheme.colorScheme.primary else ext.mutedText,
                                    modifier = Modifier.size(14.dp)
                                )
                                val plusCodeText = remember(customer.locationUrl) {
                                    LocationCodeHelper.extractCoords(customer.locationUrl)?.let { (lat, lng) ->
                                        LocationCodeHelper.encodePlusCode(lat, lng)
                                    }
                                }
                                Text(
                                    text = buildString {
                                        val addr = customer.address.trim()
                                        if (addr.isNotBlank()) append(addr)
                                        if (plusCodeText != null) {
                                            if (isNotEmpty()) append(" • ")
                                            append("কোড: $plusCodeText")
                                        } else if (isEmpty()) {
                                            append("গুগল ম্যাপ লোকেশন সেভ করা আছে")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (customer.locationUrl.isNotBlank()) MaterialTheme.colorScheme.primary else ext.mutedText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            if (customer.locationUrl.isNotBlank()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(top = 2.dp)
                                ) {
                                    AssistChip(
                                        onClick = {
                                            val ok = LocationCodeHelper.copyLocationToClipboard(
                                                context = context,
                                                name = customer.name,
                                                phone = customer.phone,
                                                address = customer.address,
                                                locationUrl = customer.locationUrl
                                            )
                                            onShowMessage(if (ok) "ম্যাপ কোড ও লিংক কপি হয়েছে" else "কপি করা যায়নি")
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Outlined.ContentCopy,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        },
                                        label = { Text("কোড কপি", style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("ledger_copy_map_code_chip")
                                    )
                                    AssistChip(
                                        onClick = {
                                            LocationCodeHelper.shareLocation(
                                                context = context,
                                                name = customer.name,
                                                phone = customer.phone,
                                                address = customer.address,
                                                locationUrl = customer.locationUrl,
                                                onError = { onShowMessage(it) }
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Outlined.Share,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        },
                                        label = { Text("শেয়ার", style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("ledger_share_map_code_chip")
                                    )
                                }
                            }
                        }
                    }
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = balLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = balColor
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { dialCurrentCustomer() },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ledger_header_call_btn")
                            ) {
                                Icon(
                                    Icons.Outlined.Call,
                                    contentDescription = "কল করুন",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = { openCurrentCustomerMap() },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ledger_header_map_btn")
                            ) {
                                Icon(
                                    imageVector = if (customer.locationUrl.isNotBlank()) Icons.Filled.Directions else Icons.Outlined.Map,
                                    contentDescription = "ম্যাপে রাস্তা দেখুন",
                                    tint = if (customer.locationUrl.isNotBlank()) ext.success else MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = { openSmsWithCustomerMessage() },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ledger_header_msg_btn")
                            ) {
                                Icon(
                                    Icons.Outlined.MailOutline,
                                    contentDescription = "মেসেজ",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
            }

            HorizontalDivider(color = ext.cardBorder)

            // 2. 2-Column Action Strip: পরিশোধের তারিখ দিয়েছে | মেসেজ
            Surface(color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clickable { showPromisedDatePicker = true }
                            .padding(vertical = 7.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Schedule,
                            contentDescription = null,
                            tint = ext.mutedText,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = customer.promisedPayDateMillis?.let {
                                "পরিশোধ: ${BengaliFormat.formatCompactDate(it)}"
                            } ?: "পরিশোধের তারিখ দিয়েছে",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (customer.promisedPayDateMillis != null) MaterialTheme.colorScheme.primary else ext.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    VerticalDivider(color = ext.cardBorder)

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clickable { openSmsWithCustomerMessage() }
                            .padding(vertical = 7.dp, horizontal = 4.dp)
                            .testTag("ledger_action_message_btn"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Sms,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "মেসেজ",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    }
                }
            }

            HorizontalDivider(color = ext.cardBorder)

            // Optional Pill Filters (accessible via menu or toggle)
            AnimatedVisibility(visible = showPillFilters) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedPill == null,
                            onClick = { selectedPill = null },
                            label = { Text("সব (${BengaliFormat.toBengaliDigits(entries.size)})") }
                        )
                    }
                    items(LedgerType.entries) { type ->
                        FilterChip(
                            selected = selectedPill == type,
                            onClick = { selectedPill = if (selectedPill == type) null else type },
                            label = { Text(type.labelBn) }
                        )
                    }
                }
            }

            // 3. 4-Column Ledger Table Header matching Screenshot 2
            Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(modifier = Modifier.weight(1.45f))
                    VerticalDivider(color = ext.cardBorder)
                    Text(
                        text = "দিলাম/\nবেচা",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = ext.danger,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .weight(0.85f)
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                    VerticalDivider(color = ext.cardBorder)
                    Text(
                        text = "পেলাম/\nআদায়",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = ext.success,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .weight(0.85f)
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                    VerticalDivider(color = ext.cardBorder)
                    Text(
                        text = "ব্যালেন্স",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .weight(0.95f)
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                }
            }
            HorizontalDivider(color = ext.cardBorder)

            // 4. Ledger Table Data Rows (Chronological Descending)
            if (filteredEntries.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyStateView(
                        icon = Icons.Outlined.ReceiptLong,
                        title = "কোনো লেনদেন নেই",
                        subtitle = "উপরের + বাটনে ট্যাপ করে নতুন লেনদেন যোগ করুন"
                    )
                }
            } else {
                LazyColumn(
                    state = ledgerListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    items(filteredEntries, key = { it.id }) { entry ->
                        val typeEnum = LedgerType.entries.firstOrNull { it.name == entry.type } ?: LedgerType.SALE
                        val rowDebitBg = ext.dangerBg.copy(alpha = 0.6f)
                        val rowCreditBg = ext.successBg.copy(alpha = 0.6f)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .clickable { onOpenInvoice(entry.id) }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Col 1: Date/time (green), Type (bold) + optional photo badge, Description
                            Column(
                                modifier = Modifier
                                    .weight(1.45f)
                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = BengaliFormat.formatCompactDateTime(entry.timestamp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.success
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = typeEnum.labelBn,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (!entry.photoPath.isNullOrBlank()) {
                                        Icon(
                                            imageVector = Icons.Outlined.Image,
                                            contentDescription = "রসিদ ছবি দেখুন",
                                            tint = ext.info,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable { zoomPhotoPath = entry.photoPath }
                                        )
                                    }
                                }
                                if (entry.description.isNotBlank() && entry.description != typeEnum.labelBn) {
                                    Text(
                                        text = entry.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.mutedText,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else if (entry.paymentMethod.isNotBlank()) {
                                    Text(
                                        text = entry.paymentMethod,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.mutedText,
                                        maxLines = 1
                                    )
                                }
                            }

                            VerticalDivider(color = ext.cardBorder)

                            // Col 2: দিলাম/বেচা (Soft Rose/Pink Tint)
                            Box(
                                modifier = Modifier
                                    .weight(0.85f)
                                    .fillMaxHeight()
                                    .background(rowDebitBg)
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                if (entry.saleAmount > 0.005) {
                                    Text(
                                        text = BengaliFormat.formatNumber(entry.saleAmount),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = ext.danger,
                                        textAlign = TextAlign.End
                                    )
                                }
                            }

                            VerticalDivider(color = ext.cardBorder)

                            // Col 3: পেলাম/আদায় (Soft Mint Green Tint)
                            Box(
                                modifier = Modifier
                                    .weight(0.85f)
                                    .fillMaxHeight()
                                    .background(rowCreditBg)
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                if (entry.depositAmount > 0.005) {
                                    Text(
                                        text = BengaliFormat.formatNumber(entry.depositAmount),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = ext.success,
                                        textAlign = TextAlign.End
                                    )
                                }
                            }

                            VerticalDivider(color = ext.cardBorder)

                            // Col 4: ব্যালেন্স
                            Box(
                                modifier = Modifier
                                    .weight(0.95f)
                                    .fillMaxHeight()
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Text(
                                    text = BengaliFormat.formatTaka(entry.balanceAfter),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (entry.balanceAfter > 0.005) ext.danger else ext.success,
                                    textAlign = TextAlign.End
                                )
                            }
                        }
                        HorizontalDivider(color = ext.cardBorder)
                    }
                }
            }
        }
    }

    // Add New Ledger Entry Modal Bottom Sheet (triggered from + in Top Bar)
    if (showEntrySheet && customer != null) {
        ModalBottomSheet(onDismissRequest = { showEntrySheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("নতুন লেনদেন এন্ট্রি — ${customer.name}", style = MaterialTheme.typography.titleLarge)
                QuickLedgerEntryForm(
                    customer = customer,
                    settings = settings,
                    initialType = LedgerType.PAYMENT,
                    onAddEntry = onAddEntry,
                    onCompressPhoto = onCompressPhoto,
                    onShowMessage = onShowMessage,
                    onEntrySaved = { entryId ->
                        showEntrySheet = false
                        onOpenInvoice(entryId)
                    }
                )
            }
        }
    }

    if (showEditCustomerModal && customer != null) {
        var editedMarketArea by remember(customer) { mutableStateOf(customer.marketArea) }
        var editedLocationUrl by remember(customer) { mutableStateOf(customer.locationUrl) }
        AddCustomerModal(
            existingCustomer = customer,
            existingCustomers = existingCustomers,
            marketAreaOptions = marketAreaOptions,
            showMarketAreaField = true,
            onSaveMarketArea = { editedMarketArea = it },
            showLocationUrlField = true,
            onSaveLocationUrl = { editedLocationUrl = it },
            onDismiss = { showEditCustomerModal = false },
            onSave = { name, phone, address, _ ->
                onUpdateCustomer(
                    customer.copy(
                        name = name.trim(),
                        phone = phone.trim(),
                        address = address.trim(),
                        marketArea = editedMarketArea.trim(),
                        locationUrl = editedLocationUrl.trim()
                    )
                )
                showEditCustomerModal = false
            }
        )
    }

    // Promised Payment Date Picker
    if (showPromisedDatePicker && customer != null) {
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = customer.promisedPayDateMillis ?: (System.currentTimeMillis() + 86_400_000L * 3)
        )
        DatePickerDialog(
            onDismissRequest = { showPromisedDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    onUpdatePromisedDate(dateState.selectedDateMillis)
                    showPromisedDatePicker = false
                }) { Text("সংরক্ষণ") }
            },
            dismissButton = {
                Row {
                    if (customer.promisedPayDateMillis != null) {
                        TextButton(onClick = {
                            onUpdatePromisedDate(null)
                            showPromisedDatePicker = false
                        }) { Text("মুছুন") }
                    }
                    TextButton(onClick = { showPromisedDatePicker = false }) { Text("বাতিল") }
                }
            }
        ) {
            DatePicker(state = dateState)
        }
    }

    // Fallback Customer Account Message Dialog (when SMS app unavailable or no phone number)
    if (showMessageDialog && customer != null) {
        val msg = buildCurrentCustomerMessage()
        AlertDialog(
            onDismissRequest = { showMessageDialog = false },
            title = { Text("মেসেজ") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(shape = RoundedCornerShape(10.dp), color = ext.subtleSurface) {
                        Text(msg, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Message", msg))
                    onShowMessage("মেসেজ কপি হয়েছে")
                    showMessageDialog = false
                }) { Text("কপি করুন") }
            },
            dismissButton = {
                OutlinedButton(onClick = {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, msg)
                    }
                    context.startActivity(Intent.createChooser(share, "মেসেজ পাঠান"))
                    showMessageDialog = false
                }) { Text("শেয়ার করুন") }
            }
        )
    }

    // Confirm Delete Entry Dialog
    if (entryToDelete != null) {
        AlertDialog(
            onDismissRequest = { entryToDelete = null },
            title = { Text("লেনদেন মুছবেন?") },
            text = { Text("এই লেনদেনটি মুছে ফেললে কাস্টমারের মোট ব্যালেন্স স্বয়ংক্রিয়ভাবে পুনরায় হিসাব হবে।") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteEntry(entryToDelete!!.id)
                        entryToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger)
                ) { Text("মুছে ফেলুন") }
            },
            dismissButton = {
                TextButton(onClick = { entryToDelete = null }) { Text("বাতিল") }
            }
        )
    }

    // Confirm Delete Customer Dialog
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
                    modifier = Modifier.testTag("confirm_delete_customer_btn")
                ) { Text("হ্যাঁ, ডিলিট করুন") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteCustomerConfirm = false }) { Text("বাতিল") }
            }
        )
    }

    if (zoomPhotoPath != null) {
        ZoomableImageDialog(
            imagePath = zoomPhotoPath!!,
            onDismiss = { zoomPhotoPath = null }
        )
    }
}
