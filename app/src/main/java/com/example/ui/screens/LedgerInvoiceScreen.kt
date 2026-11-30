package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.CustomerEntity
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.LedgerType
import com.example.data.local.ShopSettings
import com.example.ui.components.DragonSubTopBar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SmoothReveal
import com.example.ui.components.ZoomableImageDialog
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import java.io.File
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedgerInvoiceScreen(
    customer: CustomerEntity?,
    entries: List<LedgerEntryEntity>,
    entryId: Long,
    settings: ShopSettings,
    onBack: () -> Unit,
    onUpdateEntry: (LedgerEntryEntity) -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onCompressPhoto: suspend (Uri) -> String?,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current

    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showEditSheet by remember { mutableStateOf(false) }
    var zoomPhotoPath by remember { mutableStateOf<String?>(null) }

    val entryIndex = remember(entries, entryId) {
        entries.indexOfFirst { it.id == entryId }
    }
    val entry = if (entryIndex >= 0) entries[entryIndex] else null
    val previousBalance = if (entryIndex > 0) entries[entryIndex - 1].balanceAfter else 0.0
    val currentBalance = entry?.balanceAfter ?: (customer?.currentBalance ?: 0.0)

    fun buildInvoiceShareMessage(): String {
        if (customer == null || entry == null) return ""
        val typeLabel = LedgerType.entries.firstOrNull { it.name == entry.type }?.labelBn ?: entry.type
        val prevLabel = if (previousBalance < -0.005) "পূর্বে অগ্রিম" else "পূর্বে বাকি"
        val currLabel = when {
            currentBalance > 0.005 -> "বর্তমান বাকি"
            currentBalance < -0.005 -> "বর্তমান অগ্রিম"
            else -> "বর্তমান ব্যালেন্স"
        }
        return buildString {
            appendLine("════ ${settings.shopName} ════")
            if (settings.shopPhone.isNotBlank()) {
                appendLine("ফোন: ${BengaliFormat.toEnglishDigits(settings.shopPhone)}")
            }
            appendLine("কাস্টমার: ${customer.name} (${BengaliFormat.toEnglishDigits(customer.phone)})")
            appendLine("ধরন: $typeLabel")
            appendLine("তারিখ: ${BengaliFormat.formatDateTime(entry.timestamp)}")
            appendLine("────────────────────")
            appendLine("$prevLabel: ${BengaliFormat.formatTaka(abs(previousBalance))}")
            appendLine("বিক্রি: ${BengaliFormat.formatTaka(entry.saleAmount)}")
            appendLine("জমা: ${BengaliFormat.formatTaka(entry.depositAmount)}")
            appendLine("$currLabel: ${BengaliFormat.formatTaka(abs(currentBalance))}")
            if (entry.description.isNotBlank() && entry.description != typeLabel) {
                appendLine("বিবরণ: ${entry.description}")
            }
            append("ধন্যবাদ, ${settings.shopName}")
        }
    }

    fun shareToPackageOrChooser(pkg: String?, title: String) {
        val msg = buildInvoiceShareMessage()
        if (msg.isBlank()) return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, msg)
            if (pkg != null) setPackage(pkg)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                val fallback = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, msg)
                }
                context.startActivity(Intent.createChooser(fallback, title))
            } catch (_: Exception) {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Invoice", msg))
                onShowMessage("শেয়ার অ্যাপ পাওয়া যায়নি; ইনভয়েস মেসেজ কপি হয়েছে")
            }
        }
    }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = "লেনদেনের বিবরণ",
                onBack = onBack
            )
        },
        bottomBar = {
            if (customer != null && entry != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "লেনদেন রেকর্ড শেয়ার করি",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ShareChannelTile(
                                label = "হোয়াটসঅ্যাপ",
                                icon = Icons.Outlined.Chat,
                                iconTint = Color(0xFF16A34A),
                                containerColor = Color(0xFFE7F8EE),
                                testTag = "invoice_share_whatsapp",
                                onClick = { shareToPackageOrChooser("com.whatsapp", "হোয়াটসঅ্যাপে শেয়ার") }
                            )
                            ShareChannelTile(
                                label = "হিসাব মেসেজ",
                                icon = Icons.Outlined.Sms,
                                iconTint = MaterialTheme.colorScheme.primary,
                                containerColor = ext.dangerBg,
                                testTag = "invoice_share_hisab_msg",
                                onClick = {
                                    val msg = buildInvoiceShareMessage()
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Invoice", msg))
                                    onShowMessage("হিসাব মেসেজ কপি হয়েছে")
                                }
                            )
                            ShareChannelTile(
                                label = "এস এম এস",
                                icon = Icons.Outlined.Email,
                                iconTint = Color(0xFF374151),
                                containerColor = ext.subtleSurface,
                                testTag = "invoice_share_sms",
                                onClick = {
                                    val msg = buildInvoiceShareMessage()
                                    val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${customer.phone}")).apply {
                                        putExtra("sms_body", msg)
                                    }
                                    try {
                                        context.startActivity(smsIntent)
                                    } catch (_: Exception) {
                                        shareToPackageOrChooser(null, "এসএমএস পাঠান")
                                    }
                                }
                            )
                            ShareChannelTile(
                                label = "মেসেঞ্জার",
                                icon = Icons.AutoMirrored.Filled.Send,
                                iconTint = Color(0xFF1E88E5),
                                containerColor = Color(0xFFE8F2FF),
                                testTag = "invoice_share_messenger",
                                onClick = { shareToPackageOrChooser("com.facebook.orca", "মেসেঞ্জারে শেয়ার") }
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (customer == null || entry == null) {
            EmptyStateView(
                icon = Icons.Outlined.ReceiptLong,
                title = "ইনভয়েস পাওয়া যায়নি",
                subtitle = "এই লেনদেনটি হয়তো মুছে ফেলা হয়েছে",
                modifier = Modifier.padding(innerPadding)
            )
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            SmoothReveal(index = 0) {
            // Main Invoice Receipt Card matching Screenshot 2
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.cardBorder),
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Checkmark Badge & Status Message
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF1E8E5A),
                            modifier = Modifier.size(56.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "সফল",
                                    tint = Color.White,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }
                        Text(
                            text = "লেনদেনটি রেকর্ড করা হয়েছে।",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(Modifier.height(2.dp))

                    // Customer Avatar + Name + Phone
                    val initial = customer.name.trim().firstOrNull()?.toString() ?: "ক"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF1565C0),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = initial,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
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
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ext.mutedText
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(2.dp))

                    // Previous Balance Row ("পূর্বে বাকি")
                    val prevLabel = if (previousBalance < -0.005) "পূর্বে অগ্রিম" else "পূর্বে বাকি"
                    val prevColor = if (previousBalance > 0.005) ext.danger else ext.success
                    InvoiceSummaryRow(
                        label = prevLabel,
                        value = BengaliFormat.formatTaka(abs(previousBalance)),
                        valueColor = prevColor
                    )

                    // Sale Row ("বিক্রি")
                    InvoiceSummaryRow(
                        label = "বিক্রি",
                        value = BengaliFormat.formatTaka(entry.saleAmount),
                        valueColor = ext.danger
                    )

                    // Deposit Row ("জমা")
                    InvoiceSummaryRow(
                        label = "জমা",
                        value = BengaliFormat.formatTaka(entry.depositAmount),
                        valueColor = ext.success
                    )

                    HorizontalDivider(color = ext.cardBorder)

                    // Current Balance Row ("বর্তমান বাকি")
                    val currLabel = when {
                        currentBalance > 0.005 -> "বর্তমান বাকি"
                        currentBalance < -0.005 -> "বর্তমান অগ্রিম"
                        else -> "বর্তমান ব্যালেন্স"
                    }
                    val currColor = if (currentBalance > 0.005) ext.danger else ext.success
                    InvoiceSummaryRow(
                        label = currLabel,
                        value = BengaliFormat.formatTaka(abs(currentBalance)),
                        valueColor = currColor,
                        bold = true
                    )

                    // Optional Description & Photo Metadata
                    val typeLabel = LedgerType.entries.firstOrNull { it.name == entry.type }?.labelBn ?: ""
                    val hasCustomDesc = entry.description.isNotBlank() && entry.description != typeLabel
                    if (hasCustomDesc || !entry.photoPath.isNullOrBlank()) {
                        HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.6f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${typeLabel.ifBlank { "লেনদেন" }} • ${BengaliFormat.formatDateTime(entry.timestamp)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.mutedText
                                )
                                if (hasCustomDesc) {
                                    Text(
                                        text = entry.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            if (!entry.photoPath.isNullOrBlank()) {
                                AsyncImage(
                                    model = File(entry.photoPath),
                                    contentDescription = "রসিদ ছবি",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { zoomPhotoPath = entry.photoPath }
                                )
                            }
                        }
                    }
                }
            }
            }

            // Action Buttons Row: "মুছুন" | "পরিবর্তন করুন"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.2.dp, ext.danger),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ext.danger),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("invoice_delete_btn")
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("মুছুন", fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = { showEditSheet = true },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("invoice_edit_btn")
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("পরিবর্তন করুন", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    if (showDeleteConfirm && entry != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("লেনদেন মুছবেন?") },
            text = { Text("এই লেনদেনটি মুছে ফেললে কাস্টমারের ব্যালেন্স স্বয়ংক্রিয়ভাবে আপডেট হবে।") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteEntry(entry.id)
                        onBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger),
                    modifier = Modifier.testTag("confirm_invoice_delete_btn")
                ) { Text("হ্যাঁ, মুছুন") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("বাতিল") }
            }
        )
    }

    if (showEditSheet && customer != null && entry != null) {
        ModalBottomSheet(onDismissRequest = { showEditSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("লেনদেন পরিবর্তন করুন — ${customer.name}", style = MaterialTheme.typography.titleLarge)
                QuickLedgerEntryForm(
                    customer = customer,
                    settings = settings,
                    existingEntry = entry,
                    onAddEntry = { _, _, _, _, _, _, _, _ -> },
                    onUpdateEntry = { updated ->
                        onUpdateEntry(updated)
                        showEditSheet = false
                    },
                    onCompressPhoto = onCompressPhoto,
                    onShowMessage = onShowMessage,
                    onEntrySaved = { showEditSheet = false }
                )
            }
        }
    }

    if (zoomPhotoPath != null) {
        ZoomableImageDialog(
            imagePath = zoomPhotoPath!!,
            onDismiss = { zoomPhotoPath = null }
        )
    }
}

@Composable
private fun InvoiceSummaryRow(
    label: String,
    value: String,
    valueColor: Color,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = if (bold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
            color = valueColor
        )
    }
}

@Composable
private fun ShareChannelTile(
    label: String,
    icon: ImageVector,
    iconTint: Color,
    containerColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag(testTag)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = containerColor,
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}
