package com.example.ui.screens

import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.CatalogTagEntity
import com.example.data.local.CustomerEntity
import com.example.data.local.LineItemDto
import com.example.data.local.OrderEntity
import com.example.data.local.ParkedBillEntity
import com.example.data.local.ProductEntity
import com.example.data.local.ShopSettings
import com.example.ui.components.*
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import com.example.util.ContactHelper
import com.example.util.PrintHelper
import com.example.util.SmartSearch
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToLong

private data class PosCartRow(
    val uid: Long,
    val productId: Long,
    val productName: String,
    val unit: String,
    val catalogSellingPrice: Double,
    val rateText: String,
    val qtyText: String
) {
    val rate: Double get() = BengaliFormat.parseAmount(rateText)
    val qty: Double get() = BengaliFormat.parseAmount(qtyText)
    val total: Double get() = (rate * qty).coerceAtLeast(0.0)
}

private fun formatEditablePosNum(value: Double): String {
    if (value == 0.0) return ""
    val rounded = (value * 100.0).roundToLong() / 100.0
    val whole = rounded.toLong()
    return if (rounded == whole.toDouble()) whole.toString() else rounded.toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PosSaleScreen(
    customers: List<CustomerEntity>,
    products: List<ProductEntity>,
    catalogTags: List<CatalogTagEntity>,
    onBack: () -> Unit,
    onAddCustomer: (
        name: String,
        phone: String,
        address: String,
        openingBalance: Double,
        onDone: (Long) -> Unit
    ) -> Unit,
    onSaveProduct: (product: ProductEntity, onDone: (Long) -> Unit) -> Unit,
    onAddCatalogTag: (kind: String, name: String) -> Unit,
    onDeleteCatalogTag: (id: Long) -> Unit,
    onCompleteSale: (
        customer: CustomerEntity?,
        items: List<LineItemDto>,
        discount: Double,
        paidAmount: Double,
        timestamp: Long,
        onCompleted: (Long) -> Unit
    ) -> Unit,
    onOpenInvoicePrinter: (Long) -> Unit,
    onShowMessage: (String) -> Unit,
    parkedBills: List<ParkedBillEntity> = emptyList(),
    onParkBill: ((ParkedBillEntity) -> Unit)? = null,
    onDeleteParkedBill: ((Long) -> Unit)? = null,
    onAddCustomerWithLocation: ((name: String, phone: String, address: String, openingBalance: Double, locationUrl: String, onDone: (Long) -> Unit) -> Unit)? = null
) {
    val ext = LocalDragonColors.current
    val posListState = rememberPersistentLazyListState("pos_sale")
    var saleTimestamp by remember { mutableStateOf(System.currentTimeMillis()) }
    var selectedCustomer by remember { mutableStateOf<CustomerEntity?>(null) }

    var showCustomerPicker by remember { mutableStateOf(false) }
    var showAddCustomerModal by remember { mutableStateOf(false) }
    var pendingSelectCustomerId by remember { mutableStateOf<Long?>(null) }

    var showProductPicker by remember { mutableStateOf(false) }
    var showNewProductEditor by remember { mutableStateOf(false) }
    var pendingAddProductId by remember { mutableStateOf<Long?>(null) }
    var productPendingEntry by remember { mutableStateOf<ProductEntity?>(null) }

    val cartRows = remember { mutableStateListOf<PosCartRow>() }
    var nextRowUid by remember { mutableLongStateOf(1L) }
    var bargainingRowIndex by remember { mutableStateOf<Int?>(null) }
    var showParkedBillsDialog by remember { mutableStateOf(false) }
    var showHoldNoteDialog by remember { mutableStateOf(false) }
    var holdBillLabel by remember { mutableStateOf("") }
    var holdBillNote by remember { mutableStateOf("") }
    var activeRestoredParkedId by remember { mutableStateOf<Long?>(null) }

    var discountStr by remember { mutableStateOf("") }
    var paidStr by remember { mutableStateOf("") }
    var paidEditedManually by remember { mutableStateOf(false) }
    var completedSaleId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(customers, pendingSelectCustomerId) {
        val targetId = pendingSelectCustomerId ?: return@LaunchedEffect
        val match = customers.firstOrNull { it.id == targetId }
        if (match != null) {
            selectedCustomer = match
            pendingSelectCustomerId = null
        }
    }

    LaunchedEffect(products, pendingAddProductId) {
        val targetId = pendingAddProductId ?: return@LaunchedEffect
        val match = products.firstOrNull { it.id == targetId }
        if (match != null) {
            productPendingEntry = match
            pendingAddProductId = null
        }
    }

    val subtotal = cartRows.sumOf { it.total }
    val discount = BengaliFormat.parseAmount(discountStr).coerceAtLeast(0.0)
    val grandTotal = (subtotal - discount).coerceAtLeast(0.0)

    LaunchedEffect(grandTotal, selectedCustomer, paidEditedManually) {
        if (!paidEditedManually) {
            paidStr = if (selectedCustomer == null && grandTotal > 0.0) {
                formatEditablePosNum(grandTotal)
            } else {
                ""
            }
        }
    }

    val paidAmount = if (!paidEditedManually && selectedCustomer == null) {
        grandTotal
    } else {
        BengaliFormat.parseAmount(paidStr).coerceAtLeast(0.0)
    }
    val dueAmount = (grandTotal - paidAmount).coerceAtLeast(0.0)

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            DragonSubTopBar(
                title = "নতুন বিক্রয়",
                subtitle = "পণ্য যোগ ও ম্যানুয়াল মূল্য নির্ধারণ",
                onBack = onBack,
                actions = {
                    if (onParkBill != null) {
                        TextButton(
                            onClick = { showParkedBillsDialog = true },
                            colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("pos_parked_bills_btn")
                        ) {
                            Icon(
                                Icons.Outlined.PauseCircleOutline,
                                contentDescription = "হোল্ড বিল",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (parkedBills.isNotEmpty()) {
                                    "হোল্ড (${BengaliFormat.toBengaliDigits(parkedBills.size)})"
                                } else "হোল্ড",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            state = posListState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Date & Time + Customer Selector
            item {
                SmoothReveal(index = 0) {
                DragonCard {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "তারিখ ও সময়",
                            style = MaterialTheme.typography.labelMedium,
                            color = ext.mutedText
                        )
                        DateTimePickerRow(
                            timestamp = saleTimestamp,
                            onTimestampChange = { saleTimestamp = it }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (selectedCustomer != null) MaterialTheme.colorScheme.primary else ext.cardBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { showCustomerPicker = true }
                                    .testTag("pos_customer_selector")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        if (selectedCustomer == null) {
                                            Text(
                                                "গ্রাহক নির্বাচন করুন (ঐচ্ছিক)",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = ext.mutedText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        } else {
                                            val c = selectedCustomer!!
                                            Text(
                                                c.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val phoneLabel = if (c.phone.isNotBlank()) {
                                                "${BengaliFormat.toEnglishDigits(c.phone)} • "
                                            } else ""
                                            Text(
                                                "${phoneLabel}জের: ${BengaliFormat.formatTaka(c.currentBalance)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (c.currentBalance > 0) ext.danger else ext.success,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (selectedCustomer != null) {
                                            IconButton(
                                                onClick = {
                                                    selectedCustomer = null
                                                    paidEditedManually = false
                                                },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    Icons.Filled.Close,
                                                    contentDescription = "গ্রাহক সরান",
                                                    tint = ext.mutedText,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        Icon(
                                            Icons.Filled.ChevronRight,
                                            contentDescription = null,
                                            tint = ext.mutedText
                                        )
                                    }
                                }
                            }

                            FilledTonalIconButton(
                                onClick = { showAddCustomerModal = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("pos_add_customer_btn")
                            ) {
                                Icon(
                                    Icons.Filled.PersonAdd,
                                    contentDescription = "নতুন কাস্টমার যোগ"
                                )
                            }
                        }
                    }
                }
                }
            }

            // 2. Add/Modify Product + Quick New Product Buttons
            item {
                SmoothReveal(index = 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showProductPicker = true }
                            .testTag("pos_open_product_picker_btn")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Outlined.AddCircleOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "পণ্য যোগ বা পরিবর্তন করুন",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = { showNewProductEditor = true },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("pos_create_new_product_btn"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("নতুন পণ্য", maxLines = 1)
                    }
                }
                }
            }

            // 3. Empty Cart Helper OR Interactive Table + Summary (Matching Screenshot)
            if (cartRows.isEmpty()) {
                item {
                    SmoothReveal(index = 2) {
                    DragonCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Outlined.ShoppingCart,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                "বিক্রির তালিকায় এখনো কোনো পণ্য নেই",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "উপরের \"পণ্য যোগ বা পরিবর্তন করুন\" বা \"নতুন পণ্য\" বাটনে চাপ দিয়ে পণ্য যোগ করুন ও ম্যানুয়ালি দাম বসান",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.mutedText,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    }
                }
            } else {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Table Header: | 🗑 | পণ্য | বিক্রয়মূল্য | মূল্য | পরি: | মোট |
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.width(34.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "মুছুন",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    "পণ্য",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1.4f).padding(horizontal = 2.dp)
                                )
                                Text(
                                    "বিক্রয়মূল্য",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(0.95f)
                                )
                                Text(
                                    "মূল্য",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1.0f)
                                )
                                Text(
                                    "পরি:",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1.0f)
                                )
                                Text(
                                    "মোট",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1.05f).padding(end = 6.dp)
                                )
                            }

                            HorizontalDivider(color = ext.cardBorder)

                            // Editable Cart Rows
                            cartRows.forEachIndexed { idx, row ->
                                val liveProd = products.firstOrNull { it.id == row.productId }
                                val overStock = liveProd != null && row.qty > liveProd.stock
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier.width(34.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        IconButton(
                                            onClick = { cartRows.removeAt(idx) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.DeleteOutline,
                                                contentDescription = "বাদ দিন",
                                                tint = ext.danger,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    Column(
                                        modifier = Modifier
                                            .weight(1.4f)
                                            .padding(horizontal = 3.dp)
                                    ) {
                                        Text(
                                            text = row.productName,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (overStock) {
                                            Text(
                                                text = "স্টক: ${BengaliFormat.formatNumber(liveProd!!.stock)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 10.sp,
                                                color = ext.warning
                                            )
                                        }
                                    }

                                    Column(
                                        modifier = Modifier
                                            .weight(0.95f)
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { bargainingRowIndex = idx }
                                            .padding(vertical = 4.dp, horizontal = 2.dp)
                                            .testTag("pos_bargain_price_btn_$idx"),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = if (row.catalogSellingPrice > 0) {
                                                BengaliFormat.formatNumber(row.catalogSellingPrice)
                                            } else "—",
                                            style = MaterialTheme.typography.bodySmall,
                                            textAlign = TextAlign.Center,
                                            color = if (row.catalogSellingPrice > 0) MaterialTheme.colorScheme.primary else ext.mutedText
                                        )
                                        Text(
                                            text = "দরদাম",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 9.sp,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                                            maxLines = 1
                                        )
                                    }

                                    Column(
                                        modifier = Modifier
                                            .weight(1.0f)
                                            .padding(horizontal = 2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        val priceDiff = if (row.catalogSellingPrice > 0.0) {
                                            row.rate - row.catalogSellingPrice
                                        } else 0.0
                                        PosCompactNumberField(
                                            value = row.rateText,
                                            onValueChange = { newText ->
                                                cartRows[idx] = row.copy(rateText = newText)
                                            },
                                            placeholder = "দাম",
                                            isError = row.rate <= 0.0,
                                            modifier = Modifier.heightIn(min = 34.dp)
                                        )
                                        if (row.catalogSellingPrice > 0.0 && abs(priceDiff) > 0.005) {
                                            val diffText = if (priceDiff < 0) {
                                                "-৳${BengaliFormat.formatNumber(abs(priceDiff))}"
                                            } else {
                                                "+৳${BengaliFormat.formatNumber(priceDiff)}"
                                            }
                                            Text(
                                                text = diffText,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (priceDiff < 0) ext.warning else ext.success,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .clickable { bargainingRowIndex = idx }
                                                    .testTag("pos_price_diff_$idx")
                                            )
                                        } else {
                                            Text(
                                                text = " ",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 10.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }

                                    Column(
                                        modifier = Modifier
                                            .weight(1.0f)
                                            .padding(horizontal = 2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        PosCompactNumberField(
                                            value = row.qtyText,
                                            onValueChange = { newText ->
                                                cartRows[idx] = row.copy(qtyText = newText)
                                            },
                                            placeholder = "১",
                                            isError = row.qty <= 0.0,
                                            modifier = Modifier.heightIn(min = 34.dp)
                                        )
                                        Text(
                                            text = row.unit,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 10.sp,
                                            color = ext.mutedText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Text(
                                        text = BengaliFormat.formatNumber(row.total),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier
                                            .weight(1.05f)
                                            .padding(end = 6.dp)
                                    )
                                }
                                HorizontalDivider(color = ext.cardBorder)
                            }

                            // Summary Rows: সর্বমোট, ডিসকাউন্ট, পরিশোধ, বকেয়া
                            PosSummaryTableRow(
                                borderColor = ext.cardBorder,
                                leftContent = {
                                    Text(
                                        "সর্বমোট (${BengaliFormat.toBengaliDigits(cartRows.size)} টি পণ্য)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                rightContent = {
                                    Text(
                                        BengaliFormat.formatTaka(subtotal),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            )

                            PosSummaryTableRow(
                                borderColor = ext.cardBorder,
                                leftContent = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("ডিসকাউন্ট", style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            "পণ্যের উপর: ${BengaliFormat.formatTaka(discount)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.danger
                                        )
                                    }
                                },
                                rightContent = {
                                    PosCompactNumberField(
                                        value = discountStr,
                                        onValueChange = { discountStr = it },
                                        placeholder = "০",
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            )

                            if (discount > 0.0) {
                                PosSummaryTableRow(
                                    borderColor = ext.cardBorder,
                                    leftContent = {
                                        Text(
                                            "নিট বিল (ডিসকাউন্ট বাদে)",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Medium
                                        )
                                    },
                                    rightContent = {
                                        Text(
                                            BengaliFormat.formatTaka(grandTotal),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                )
                            }

                            PosSummaryTableRow(
                                borderColor = ext.cardBorder,
                                leftContent = {
                                    Text("পরিশোধ", style = MaterialTheme.typography.bodyMedium)
                                },
                                rightContent = {
                                    PosCompactNumberField(
                                        value = paidStr,
                                        onValueChange = {
                                            paidEditedManually = true
                                            paidStr = it
                                        },
                                        placeholder = "০",
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            )

                            PosSummaryTableRow(
                                borderColor = ext.cardBorder,
                                showBottomDivider = false,
                                leftContent = {
                                    Text(
                                        "বকেয়া",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (dueAmount > 0.005) ext.danger else ext.success
                                    )
                                },
                                rightContent = {
                                    Text(
                                        BengaliFormat.formatTaka(dueAmount),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (dueAmount > 0.005) ext.danger else ext.success
                                    )
                                }
                            )
                        }
                    }
                }

                // 4. Confirm Sale Button
                item {
                    Button(
                        onClick = {
                            if (cartRows.any { it.rate <= 0.0 || it.qty <= 0.0 }) {
                                onShowMessage("সব পণ্যের সঠিক ম্যানুয়াল দাম ও পরিমাণ লিখুন")
                                return@Button
                            }
                            if (dueAmount > 0.005 && selectedCustomer == null) {
                                onShowMessage("বকেয়া বিক্রয়ের জন্য গ্রাহক নির্বাচন করুন অথবা সম্পূর্ণ টাকা পরিশোধ করুন")
                                return@Button
                            }
                            val lineItems = cartRows.map { row ->
                                LineItemDto(
                                    productId = row.productId,
                                    productName = row.productName,
                                    unit = row.unit,
                                    rate = row.rate,
                                    quantity = row.qty,
                                    total = row.total
                                )
                            }
                            onCompleteSale(
                                selectedCustomer,
                                lineItems,
                                discount,
                                paidAmount,
                                saleTimestamp
                            ) { newSaleId ->
                                completedSaleId = newSaleId
                                cartRows.clear()
                                discountStr = ""
                                paidStr = ""
                                paidEditedManually = false
                                activeRestoredParkedId?.let { rid ->
                                    onDeleteParkedBill?.invoke(rid)
                                    activeRestoredParkedId = null
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("complete_sale_btn")
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "নিশ্চিত করুন",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (onParkBill != null && cartRows.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                holdBillLabel = selectedCustomer?.name
                                    ?: "হোল্ড বিল #${BengaliFormat.toBengaliDigits(parkedBills.size + 1)}"
                                holdBillNote = ""
                                showHoldNoteDialog = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("pos_hold_bill_btn")
                        ) {
                            Icon(
                                Icons.Outlined.PauseCircleOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "বিল হোল্ড করে রাখুন (পরে শেষ করবেন)",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (completedSaleId != null) {
                item {
                    DragonCard(containerColor = ext.successBg) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "বিক্রয় সম্পন্ন! মেমো প্রিন্ট করবেন?",
                                style = MaterialTheme.typography.titleSmall,
                                color = ext.success
                            )
                            Button(onClick = { onOpenInvoicePrinter(completedSaleId!!) }) {
                                Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("প্রিন্ট")
                            }
                        }
                    }
                }
            }
        }
    }

    // Customer Picker Modal (with search + Add Customer from Phone Contacts)
    if (showCustomerPicker) {
        PosCustomerPickerDialog(
            customers = customers,
            selectedCustomerId = selectedCustomer?.id,
            onSelectCustomer = { cust ->
                selectedCustomer = cust
                paidEditedManually = false
                showCustomerPicker = false
            },
            onAddNewCustomer = {
                showCustomerPicker = false
                showAddCustomerModal = true
            },
            onDismiss = { showCustomerPicker = false }
        )
    }

    // Add Customer Modal (already includes Phone Contacts + Directory + GPS Map Code)
    if (showAddCustomerModal) {
        var newLocUrl by remember { mutableStateOf("") }
        AddCustomerModal(
            existingCustomers = customers,
            showLocationUrlField = true,
            onSaveLocationUrl = { newLocUrl = it },
            onDismiss = { showAddCustomerModal = false },
            onSave = { name, phone, address, opening ->
                if (onAddCustomerWithLocation != null) {
                    onAddCustomerWithLocation(name, phone, address, opening, newLocUrl) { newCustId ->
                        pendingSelectCustomerId = newCustId
                    }
                } else {
                    onAddCustomer(name, phone, address, opening) { newCustId ->
                        pendingSelectCustomerId = newCustId
                    }
                }
                showAddCustomerModal = false
            }
        )
    }

    // #186 Save Current Cart as Parked Bill Dialog
    if (showHoldNoteDialog && onParkBill != null) {
        AlertDialog(
            onDismissRequest = { showHoldNoteDialog = false },
            title = {
                Text(
                    "বিল হোল্ড করে রাখুন",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "মোট ${BengaliFormat.toBengaliDigits(cartRows.size)}টি পণ্য • ${BengaliFormat.formatTaka(grandTotal)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = holdBillLabel,
                        onValueChange = { holdBillLabel = it },
                        label = { Text("বিলের নাম / চেনার উপায়") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hold_bill_label_input")
                    )
                    OutlinedTextField(
                        value = holdBillNote,
                        onValueChange = { holdBillNote = it },
                        label = { Text("নোট (ঐচ্ছিক)") },
                        placeholder = { Text("যেমন: টাকা আনতে গেছে") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hold_bill_note_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val lineItems = cartRows.map { row ->
                            LineItemDto(
                                productId = row.productId,
                                productName = row.productName,
                                unit = row.unit,
                                rate = row.rate,
                                quantity = row.qty,
                                total = row.total
                            )
                        }
                        val bill = ParkedBillEntity(
                            id = activeRestoredParkedId ?: 0L,
                            label = holdBillLabel.trim().ifBlank {
                                selectedCustomer?.name ?: "হোল্ড বিল #${BengaliFormat.toBengaliDigits(parkedBills.size + 1)}"
                            },
                            customerId = selectedCustomer?.id,
                            customerName = selectedCustomer?.name.orEmpty(),
                            customerPhone = selectedCustomer?.phone.orEmpty(),
                            itemsJson = LineItemDto.toJson(lineItems),
                            discount = discount,
                            paidAmount = paidAmount,
                            paidEditedManually = paidEditedManually,
                            note = holdBillNote.trim(),
                            totalAmount = grandTotal,
                            createdAt = System.currentTimeMillis()
                        )
                        onParkBill(bill)
                        cartRows.clear()
                        selectedCustomer = null
                        discountStr = ""
                        paidStr = ""
                        paidEditedManually = false
                        activeRestoredParkedId = null
                        showHoldNoteDialog = false
                    },
                    modifier = Modifier.testTag("confirm_hold_bill_btn")
                ) {
                    Text("হোল্ড করুন")
                }
            },
            dismissButton = {
                TextButton(onClick = { showHoldNoteDialog = false }) { Text("বাতিল") }
            }
        )
    }

    // #186 Parked Bills List Dialog
    if (showParkedBillsDialog) {
        AlertDialog(
            onDismissRequest = { showParkedBillsDialog = false },
            title = {
                Text(
                    "হোল্ড করা বিলসমূহ (${BengaliFormat.toBengaliDigits(parkedBills.size)})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                if (parkedBills.isEmpty()) {
                    Text(
                        "এখন কোনো বিল হোল্ড করা নেই। কোনো কাস্টমার টাকা আনতে বা ফোন করতে গেলে \"বিল হোল্ড করে রাখুন\" বাটনে চাপ দিন।",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.mutedText
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(parkedBills, key = { it.id }) { parked ->
                            val parsedItems = remember(parked.itemsJson) { LineItemDto.fromJson(parked.itemsJson) }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ext.subtleSurface,
                                border = BorderStroke(1.dp, ext.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("parked_bill_item_${parked.id}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = parked.label.ifBlank { parked.customerName.ifBlank { "হোল্ড বিল" } },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = BengaliFormat.formatTaka(parked.totalAmount),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = "${BengaliFormat.toBengaliDigits(parsedItems.size)}টি পণ্য • ${BengaliFormat.formatTime(parked.createdAt)}" +
                                            if (parked.note.isNotBlank()) " • ${parked.note}" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.mutedText,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TextButton(
                                            onClick = { onDeleteParkedBill?.invoke(parked.id) },
                                            colors = ButtonDefaults.textButtonColors(contentColor = ext.danger),
                                            modifier = Modifier.testTag("delete_parked_bill_${parked.id}")
                                        ) {
                                            Text("মুছুন")
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        Button(
                                            onClick = {
                                                // If current cart has unsaved items, auto-park it first? Better to warn or just swap cleanly.
                                                if (cartRows.isNotEmpty() && onParkBill != null) {
                                                    val currentItems = cartRows.map { r ->
                                                        LineItemDto(r.productId, r.productName, r.unit, r.rate, r.qty, r.total)
                                                    }
                                                    onParkBill(
                                                        ParkedBillEntity(
                                                            label = selectedCustomer?.name
                                                                ?: "হোল্ড বিল #${BengaliFormat.toBengaliDigits(parkedBills.size + 1)}",
                                                            customerId = selectedCustomer?.id,
                                                            customerName = selectedCustomer?.name.orEmpty(),
                                                            customerPhone = selectedCustomer?.phone.orEmpty(),
                                                            itemsJson = LineItemDto.toJson(currentItems),
                                                            discount = discount,
                                                            paidAmount = paidAmount,
                                                            paidEditedManually = paidEditedManually,
                                                            totalAmount = grandTotal,
                                                            createdAt = System.currentTimeMillis()
                                                        )
                                                    )
                                                }
                                                cartRows.clear()
                                                parsedItems.forEach { dto ->
                                                    val catalogPrice = products.firstOrNull { it.id == dto.productId }?.sellingPrice ?: dto.rate
                                                    cartRows.add(
                                                        PosCartRow(
                                                            uid = nextRowUid++,
                                                            productId = dto.productId,
                                                            productName = dto.productName,
                                                            unit = dto.unit,
                                                            catalogSellingPrice = catalogPrice,
                                                            rateText = formatEditablePosNum(dto.rate),
                                                            qtyText = formatEditablePosNum(dto.quantity)
                                                        )
                                                    )
                                                }
                                                selectedCustomer = parked.customerId?.let { cid ->
                                                    customers.firstOrNull { it.id == cid }
                                                }
                                                discountStr = if (parked.discount > 0.0) formatEditablePosNum(parked.discount) else ""
                                                paidEditedManually = parked.paidEditedManually
                                                paidStr = if (parked.paidEditedManually && parked.paidAmount > 0.0) {
                                                    formatEditablePosNum(parked.paidAmount)
                                                } else ""
                                                activeRestoredParkedId = null
                                                onDeleteParkedBill?.invoke(parked.id)
                                                showParkedBillsDialog = false
                                                onShowMessage("\"${parked.label}\" বিল পুনরায় খোলা হয়েছে")
                                            },
                                            modifier = Modifier.testTag("restore_parked_bill_${parked.id}")
                                        ) {
                                            Text("খুলুন")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showParkedBillsDialog = false }) { Text("বন্ধ করুন") }
            }
        )
    }

    // Temporary Bill-Only Bargaining Price Dialog (#106)
    val bIdx = bargainingRowIndex
    if (bIdx != null && bIdx in cartRows.indices) {
        val targetRow = cartRows[bIdx]
        var tempRateText by remember(targetRow.uid) { mutableStateOf(targetRow.rateText) }
        val basePrice = targetRow.catalogSellingPrice
        val parsedTemp = BengaliFormat.parseAmount(tempRateText)
        val delta = if (basePrice > 0.0) parsedTemp - basePrice else 0.0

        AlertDialog(
            onDismissRequest = { bargainingRowIndex = null },
            title = {
                Text(
                    "দরদাম / বিলের দাম",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        targetRow.productName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (basePrice > 0.0) {
                        Text(
                            "মূল বিক্রয়মূল্য: ${BengaliFormat.formatTaka(basePrice)} / ${targetRow.unit}",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.mutedText
                        )
                    }
                    OutlinedTextField(
                        value = tempRateText,
                        onValueChange = { tempRateText = it },
                        label = { Text("এই বিলের জন্য একক দাম (৳)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pos_bargain_rate_input")
                    )
                    if (basePrice > 0.0 && parsedTemp > 0.0 && abs(delta) > 0.005) {
                        Text(
                            text = if (delta < 0) {
                                "মূল দামের চেয়ে ${BengaliFormat.formatTaka(abs(delta))} কম"
                            } else {
                                "মূল দামের চেয়ে ${BengaliFormat.formatTaka(delta)} বেশি"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (delta < 0) ext.warning else ext.success
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val currentBase = if (parsedTemp > 0.0) parsedTemp else basePrice
                        val quickOptions = listOf(
                            "-৳১০" to (currentBase - 10.0),
                            "-৳২০" to (currentBase - 20.0),
                            "-৳৫০" to (currentBase - 50.0),
                            "-৳১০০" to (currentBase - 100.0),
                            "-৫%" to ((basePrice.takeIf { it > 0 } ?: currentBase) * 0.95),
                            "-১০%" to ((basePrice.takeIf { it > 0 } ?: currentBase) * 0.90),
                            "+৳৫০" to (currentBase + 50.0)
                        )
                        items(quickOptions) { (label, newPrice) ->
                            val clamped = newPrice.coerceAtLeast(1.0)
                            AssistChip(
                                onClick = { tempRateText = formatEditablePosNum(clamped) },
                                label = { Text(label) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ext.subtleSurface
                    ) {
                        Text(
                            "শুধু এই বিলের জন্য দাম বদলাবে, পণ্যের মূল দাম পরিবর্তন হবে না।",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.mutedText,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (basePrice > 0.0 && abs(parsedTemp - basePrice) > 0.005) {
                        TextButton(
                            onClick = {
                                cartRows[bIdx] = targetRow.copy(rateText = formatEditablePosNum(basePrice))
                                bargainingRowIndex = null
                            },
                            modifier = Modifier.testTag("pos_bargain_reset_btn")
                        ) {
                            Text("মূল দাম ফিরিয়ে আনুন")
                        }
                    }
                    Button(
                        onClick = {
                            if (parsedTemp > 0.0) {
                                cartRows[bIdx] = targetRow.copy(rateText = tempRateText.trim())
                            }
                            bargainingRowIndex = null
                        },
                        enabled = parsedTemp > 0.0,
                        modifier = Modifier.testTag("pos_bargain_apply_btn")
                    ) {
                        Text("প্রয়োগ করুন")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { bargainingRowIndex = null }) {
                    Text("বাতিল")
                }
            }
        )
    }

    // Product Picker Modal (with search + Brand Filter + Add New Product + tap to enter manual price & qty)
    if (showProductPicker) {
        PosProductPickerDialog(
            products = products,
            catalogTags = catalogTags,
            cartQuantities = cartRows.groupBy { it.productId }.mapValues { entry -> entry.value.sumOf { it.qty } },
            onSelectProduct = { prod ->
                productPendingEntry = prod
            },
            onCreateNewProduct = {
                showNewProductEditor = true
            },
            onDismiss = { showProductPicker = false }
        )
    }

    // Manual Price & Quantity Dialog when adding a product to the sale
    if (productPendingEntry != null) {
        val prod = productPendingEntry!!
        PosManualPriceQtyDialog(
            product = prod,
            onDismiss = { productPendingEntry = null },
            onAdd = { manualRate, qty ->
                cartRows.add(
                    PosCartRow(
                        uid = nextRowUid++,
                        productId = prod.id,
                        productName = prod.name,
                        unit = prod.stockUnit.ifBlank { "পিস" },
                        catalogSellingPrice = prod.sellingPrice,
                        rateText = formatEditablePosNum(manualRate),
                        qtyText = formatEditablePosNum(qty)
                    )
                )
                productPendingEntry = null
                showProductPicker = false
            }
        )
    }

    // Full New Product Editor Dialog directly inside POS Sale
    if (showNewProductEditor) {
        ProductEditorDialog(
            existing = null,
            catalogTags = catalogTags,
            products = products,
            defaultCategory = null,
            defaultBrand = null,
            onAddCatalogTag = onAddCatalogTag,
            onDeleteCatalogTag = onDeleteCatalogTag,
            onDismiss = { showNewProductEditor = false },
            onSave = { newProduct ->
                onSaveProduct(newProduct) { newProdId ->
                    pendingAddProductId = newProdId
                }
                showNewProductEditor = false
            }
        )
    }
}

@Composable
private fun PosCompactNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    textAlign: TextAlign = TextAlign.Center
) {
    val ext = LocalDragonColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (isError) ext.danger else ext.cardBorder,
                shape = RoundedCornerShape(6.dp)
            )
            .background(
                color = if (isError) ext.dangerBg.copy(alpha = 0.45f) else ext.subtleSurface.copy(alpha = 0.45f),
                shape = RoundedCornerShape(6.dp)
            )
            .padding(horizontal = 6.dp, vertical = 6.dp),
        contentAlignment = if (textAlign == TextAlign.End) Alignment.CenterEnd else Alignment.Center
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodySmall,
                color = ext.mutedText.copy(alpha = 0.7f),
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth()
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                textAlign = textAlign
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun PosSummaryTableRow(
    borderColor: Color,
    showBottomDivider: Boolean = true,
    leftContent: @Composable BoxScope.() -> Unit,
    rightContent: @Composable BoxScope.() -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(0.68f)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
            content = leftContent
        )
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(borderColor)
        )
        Box(
            modifier = Modifier
                .weight(0.32f)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterEnd,
            content = rightContent
        )
    }
    if (showBottomDivider) {
        HorizontalDivider(color = borderColor)
    }
}

@Composable
private fun PosCustomerPickerDialog(
    customers: List<CustomerEntity>,
    selectedCustomerId: Long?,
    onSelectCustomer: (CustomerEntity?) -> Unit,
    onAddNewCustomer: () -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalDragonColors.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(customers, query) {
        val q = query.trim()
        if (q.isEmpty()) customers
        else customers.filter { SmartSearch.matches(q, it.name, it.phone, it.address, it.marketArea) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("গ্রাহক নির্বাচন করুন") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onAddNewCustomer,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("+ নতুন কাস্টমার (ফোন কন্টাক্ট সহ)")
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("নাম বা মোবাইল দিয়ে খুঁজুন...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        Surface(
                            onClick = { onSelectCustomer(null) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selectedCustomerId == null) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else ext.subtleSurface
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "সাধারণ / নগদ কাস্টমার (গ্রাহক ছাড়া)",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                if (selectedCustomerId == null) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    items(filtered, key = { it.id }) { cust ->
                        val isSel = cust.id == selectedCustomerId
                        Surface(
                            onClick = { onSelectCustomer(cust) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, if (isSel) MaterialTheme.colorScheme.primary else ext.cardBorder)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(cust.name, style = MaterialTheme.typography.titleSmall)
                                    if (cust.phone.isNotBlank()) {
                                        Text(
                                            BengaliFormat.toEnglishDigits(cust.phone),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ext.mutedText
                                        )
                                    }
                                }
                                Text(
                                    BengaliFormat.formatTaka(cust.currentBalance),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (cust.currentBalance > 0) ext.danger else ext.success
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("বন্ধ করুন") }
        }
    )
}

@Composable
private fun PosProductPickerDialog(
    products: List<ProductEntity>,
    catalogTags: List<CatalogTagEntity> = emptyList(),
    cartQuantities: Map<Long, Double>,
    onSelectProduct: (ProductEntity) -> Unit,
    onCreateNewProduct: () -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalDragonColors.current
    var query by remember { mutableStateOf("") }
    var selectedBrand by remember { mutableStateOf<String?>(null) }

    val availableBrands = remember(catalogTags, products) {
        (catalogTags.filter { it.kind == "BRAND" }.map { it.name } + products.map { it.brand })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }

    val filtered = remember(products, query, selectedBrand) {
        val q = query.trim()
        products.filter { prod ->
            val matchesBrand = selectedBrand == null || prod.brand.trim().equals(selectedBrand, ignoreCase = true)
            val matchesQuery = q.isEmpty() || SmartSearch.matches(q, prod.name, prod.category, prod.brand, prod.details, prod.barcode)
            matchesBrand && matchesQuery
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("বিক্রয়ের পণ্য নির্বাচন করুন") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onCreateNewProduct,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Filled.AddBox, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("+ নতুন পণ্য তৈরি ও যোগ করুন")
                }

                if (availableBrands.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = selectedBrand == null,
                                onClick = { selectedBrand = null },
                                label = { Text("সব ব্র্যান্ড") }
                            )
                        }
                        items(availableBrands) { br ->
                            FilterChip(
                                selected = selectedBrand == br,
                                onClick = { selectedBrand = if (selectedBrand == br) null else br },
                                label = { Text(br) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("পণ্যের নাম, ক্যাটাগরি বা ব্র্যান্ড...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (filtered.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ext.subtleSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "কোনো পণ্য পাওয়া যায়নি। উপরের \"+ নতুন পণ্য তৈরি ও যোগ করুন\" বাটনে চাপ দিয়ে নতুন পণ্য যোগ করুন।",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.mutedText,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { it.id }) { prod ->
                            val inCartQty = cartQuantities[prod.id] ?: 0.0
                            Surface(
                                onClick = { onSelectProduct(prod) },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (inCartQty > 0) MaterialTheme.colorScheme.primary else ext.cardBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(prod.name, style = MaterialTheme.typography.titleSmall)
                                        val meta = listOfNotNull(
                                            prod.category.takeIf { it.isNotBlank() },
                                            prod.brand.takeIf { it.isNotBlank() }
                                        ).joinToString(" • ")
                                        if (meta.isNotBlank()) {
                                            Text(
                                                meta,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ext.mutedText
                                            )
                                        }
                                        Text(
                                            "বিক্রয়মূল্য: ${BengaliFormat.formatTaka(prod.sellingPrice)} • স্টক: ${BengaliFormat.formatNumber(prod.stock)} ${prod.stockUnit}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ext.mutedText
                                        )
                                    }
                                    if (inCartQty > 0) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                "${BengaliFormat.formatNumber(inCartQty)} ${prod.stockUnit}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    } else {
                                        Icon(
                                            Icons.Filled.AddCircle,
                                            contentDescription = "যোগ করুন",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("বন্ধ করুন") }
        }
    )
}

@Composable
private fun PosManualPriceQtyDialog(
    product: ProductEntity,
    onDismiss: () -> Unit,
    onAdd: (manualRate: Double, qty: Double) -> Unit
) {
    val ext = LocalDragonColors.current
    var rateStr by remember(product.id) { mutableStateOf("") }
    var qtyStr by remember(product.id) { mutableStateOf("1") }

    val rateVal = BengaliFormat.parseAmount(rateStr)
    val qtyVal = BengaliFormat.parseAmount(qtyStr)
    val lineTotal = (rateVal * qtyVal).coerceAtLeast(0.0)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(product.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "স্টক: ${BengaliFormat.formatNumber(product.stock)} ${product.stockUnit}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (product.stock <= 0.0) ext.warning else ext.mutedText
                    )
                    if (product.sellingPrice > 0.0) {
                        Text(
                            "তালিকার দাম: ${BengaliFormat.formatTaka(product.sellingPrice)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (product.sellingPrice > 0.0) {
                    AssistChip(
                        onClick = { rateStr = formatEditablePosNum(product.sellingPrice) },
                        leadingIcon = { Icon(Icons.Filled.PriceCheck, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("তালিকার দাম (${BengaliFormat.formatTaka(product.sellingPrice)}) ব্যবহার করুন") }
                    )
                }

                OutlinedTextField(
                    value = rateStr,
                    onValueChange = { rateStr = it },
                    label = { Text("পন্যের দাম / মূল্য (ম্যানুয়াল ৳) *") },
                    placeholder = { Text("দাম লিখুন...") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("pos_manual_price_input")
                )

                OutlinedTextField(
                    value = qtyStr,
                    onValueChange = { qtyStr = it },
                    label = { Text("পরিমাণ (${product.stockUnit}) *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("pos_manual_qty_input")
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("মোট টাকা (অটো হিসাব)", style = MaterialTheme.typography.labelLarge)
                        Text(
                            BengaliFormat.formatTaka(lineTotal),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(rateVal, qtyVal) },
                enabled = rateVal > 0.0 && qtyVal > 0.0,
                modifier = Modifier.testTag("pos_confirm_add_item_btn")
            ) {
                Text("তালিকায় যোগ করুন")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বাতিল") }
        }
    )
}

@Composable
fun OrdersScreen(
    orders: List<OrderEntity>,
    customers: List<CustomerEntity>,
    products: List<ProductEntity>,
    catalogTags: List<CatalogTagEntity> = emptyList(),
    onBack: () -> Unit,
    onAddCustomer: (
        name: String,
        phone: String,
        address: String,
        openingBalance: Double,
        onDone: (Long) -> Unit
    ) -> Unit = { _, _, _, _, _ -> },
    onCreateOrder: (
        customer: CustomerEntity?,
        customerName: String,
        customerPhone: String,
        deliveryAddress: String,
        deliveryDateMillis: Long,
        items: List<LineItemDto>,
        notes: String,
        saveAsCustomer: Boolean
    ) -> Unit,
    onUpdateOrder: (
        existing: OrderEntity,
        customer: CustomerEntity?,
        customerName: String,
        customerPhone: String,
        deliveryAddress: String,
        deliveryDateMillis: Long,
        items: List<LineItemDto>,
        notes: String
    ) -> Unit,
    onDeleteOrder: (OrderEntity) -> Unit,
    onMarkDelivered: (OrderEntity, Boolean) -> Unit
) {
    val ext = LocalDragonColors.current
    val ordersListState = rememberPersistentLazyListState("orders_pending")
    val pendingOrders = remember(orders) { orders.filter { it.status == "PENDING" } }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingOrder by remember { mutableStateOf<OrderEntity?>(null) }
    var detailOrderId by remember { mutableStateOf<Long?>(null) }
    var orderToDelete by remember { mutableStateOf<OrderEntity?>(null) }

    val detailOrder = remember(orders, detailOrderId) {
        detailOrderId?.let { id -> orders.firstOrNull { it.id == id } }
    }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = "পেন্ডিং অর্ডার",
                subtitle = "${BengaliFormat.toBengaliDigits(pendingOrders.size)}টি অর্ডার ডেলিভারির অপেক্ষায়",
                onBack = onBack
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editingOrder = null
                    showCreateDialog = true
                },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("নতুন অর্ডার") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                modifier = Modifier.testTag("add_order_fab")
            )
        }
    ) { innerPadding ->
        if (pendingOrders.isEmpty()) {
            EmptyStateView(
                icon = Icons.Outlined.ShoppingBag,
                title = "কোনো পেন্ডিং অর্ডার নেই",
                subtitle = "নিচের বাটনে ট্যাপ করে নতুন অর্ডার তৈরি করুন",
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            LazyColumn(
                state = ordersListState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(pendingOrders, key = { _, o -> o.id }) { idx, ord ->
                    var cardMenuExpanded by remember { mutableStateOf(false) }
                    val cardNode: @Composable () -> Unit = {
                    DragonCard(
                        onClick = { detailOrderId = ord.id },
                        modifier = Modifier.testTag("order_card_${ord.id}")
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = ext.warningBg
                                ) {
                                    Text(
                                        "${BengaliFormat.toBengaliDigits(ord.orderNo)} • পেন্ডিং",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ext.warning,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        BengaliFormat.formatTaka(ord.totalAmount),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Box {
                                        IconButton(
                                            onClick = { cardMenuExpanded = true },
                                            modifier = Modifier.size(34.dp).testTag("order_card_menu_${ord.id}")
                                        ) {
                                            Icon(Icons.Filled.MoreVert, contentDescription = "অর্ডার অপশন")
                                        }
                                        DropdownMenu(
                                            expanded = cardMenuExpanded,
                                            onDismissRequest = { cardMenuExpanded = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("বিস্তারিত দেখুন") },
                                                leadingIcon = { Icon(Icons.Outlined.Visibility, contentDescription = null) },
                                                onClick = {
                                                    cardMenuExpanded = false
                                                    detailOrderId = ord.id
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("অর্ডার এডিট করুন") },
                                                leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                                onClick = {
                                                    cardMenuExpanded = false
                                                    editingOrder = ord
                                                    showCreateDialog = true
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("অর্ডার ডিলিট করুন", color = ext.danger) },
                                                leadingIcon = {
                                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = ext.danger)
                                                },
                                                onClick = {
                                                    cardMenuExpanded = false
                                                    orderToDelete = ord
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            Text(ord.customerName, style = MaterialTheme.typography.titleSmall)
                            if (ord.deliveryAddress.isNotBlank()) {
                                Text("ঠিকানা: ${ord.deliveryAddress}", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                            }
                            Text(
                                "ডেলিভারি তারিখ: ${BengaliFormat.formatDate(ord.deliveryDateMillis)}",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(ord.itemsSummary, style = MaterialTheme.typography.bodySmall)
                            if (ord.notes.isNotBlank()) {
                                Text("নোট: ${ord.notes}", style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onMarkDelivered(ord, true) },
                                    modifier = Modifier.weight(1f).testTag("deliver_order_${ord.id}")
                                ) {
                                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("ডেলিভারি সফল (নগদ)")
                                }
                                OutlinedButton(
                                    onClick = { onMarkDelivered(ord, false) },
                                    modifier = Modifier.weight(0.7f)
                                ) {
                                    Text("বাকিতে সফল", maxLines = 1)
                                }
                            }
                        }
                    }
                    }
                    if (idx < 6) {
                        SmoothReveal(index = idx) { cardNode() }
                    } else {
                        cardNode()
                    }
                }
            }
        }
    }

    if (detailOrder != null) {
        OrderDetailDialog(
            order = detailOrder,
            onDismiss = { detailOrderId = null },
            onEdit = {
                editingOrder = detailOrder
                showCreateDialog = true
            },
            onDelete = {
                orderToDelete = detailOrder
            },
            onMarkDelivered = { paidInFull ->
                onMarkDelivered(detailOrder, paidInFull)
                detailOrderId = null
            }
        )
    }

    if (showCreateDialog) {
        OrderEditorDialog(
            existing = editingOrder,
            customers = customers,
            products = products,
            catalogTags = catalogTags,
            onAddCustomer = onAddCustomer,
            onDismiss = {
                showCreateDialog = false
                editingOrder = null
            },
            onSave = { cust, name, phone, addr, date, items, notes, saveAsCustomer ->
                val target = editingOrder
                if (target == null) {
                    onCreateOrder(cust, name, phone, addr, date, items, notes, saveAsCustomer)
                } else {
                    onUpdateOrder(target, cust, name, phone, addr, date, items, notes)
                }
                showCreateDialog = false
                editingOrder = null
            }
        )
    }

    if (orderToDelete != null) {
        val target = orderToDelete!!
        AlertDialog(
            onDismissRequest = { orderToDelete = null },
            title = { Text("অর্ডার ডিলিট করবেন?") },
            text = {
                Text("${BengaliFormat.toBengaliDigits(target.orderNo)} (${target.customerName}) স্থায়ীভাবে মুছে ফেলতে চান?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteOrder(target)
                        if (detailOrderId == target.id) detailOrderId = null
                        orderToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger),
                    modifier = Modifier.testTag("confirm_delete_order_btn")
                ) { Text("হ্যাঁ, ডিলিট করুন") }
            },
            dismissButton = {
                TextButton(onClick = { orderToDelete = null }) { Text("বাতিল") }
            }
        )
    }
}

@Composable
private fun OrderDetailDialog(
    order: OrderEntity,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMarkDelivered: ((Boolean) -> Unit)? = null
) {
    val ext = LocalDragonColors.current
    var menuExpanded by remember { mutableStateOf(false) }
    val items = remember(order.itemsJson) { LineItemDto.fromJson(order.itemsJson) }
    val isPending = order.status == "PENDING"

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                DragonSubTopBar(
                    title = "অর্ডারের বিবরণ",
                    subtitle = BengaliFormat.toBengaliDigits(order.orderNo),
                    onBack = onDismiss,
                    actions = {
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.testTag("order_detail_more_btn")
                            ) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "অর্ডার অপশন", tint = Color.White)
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("অর্ডার এডিট করুন") },
                                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onEdit()
                                    },
                                    modifier = Modifier.testTag("order_detail_edit_item")
                                )
                                DropdownMenuItem(
                                    text = { Text("অর্ডার ডিলিট করুন", color = ext.danger) },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = ext.danger)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onDelete()
                                    },
                                    modifier = Modifier.testTag("order_detail_delete_item")
                                )
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    DragonCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isPending) ext.warningBg else ext.successBg
                                ) {
                                    Text(
                                        text = if (isPending) "পেন্ডিং অর্ডার" else "ডেলিভারি সফল",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isPending) ext.warning else ext.success,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    text = BengaliFormat.formatTaka(order.totalAmount),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            HorizontalDivider(color = ext.cardBorder)
                            Text(order.customerName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            if (order.customerPhone.isNotBlank()) {
                                Text("ফোন: ${BengaliFormat.toEnglishDigits(order.customerPhone)}", style = MaterialTheme.typography.bodyMedium)
                            }
                            if (order.deliveryAddress.isNotBlank()) {
                                Text("ডেলিভারি ঠিকানা: ${order.deliveryAddress}", style = MaterialTheme.typography.bodyMedium, color = ext.mutedText)
                            }
                            Text(
                                "ডেলিভারি তারিখ: ${BengaliFormat.formatDateTime(order.deliveryDateMillis)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (order.notes.isNotBlank()) {
                                Text("নোট: ${order.notes}", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                            }
                        }
                    }
                }

                item {
                    Text("অর্ডারকৃত পণ্যের তালিকা", style = MaterialTheme.typography.titleMedium)
                }

                if (items.isEmpty()) {
                    item {
                        DragonCard {
                            Text(
                                order.itemsSummary,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    items(items) { item ->
                        DragonCard {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.productName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${BengaliFormat.formatNumber(item.quantity)} ${item.unit} × ${BengaliFormat.formatTaka(item.rate)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.mutedText
                                    )
                                }
                                Text(
                                    BengaliFormat.formatTaka(item.total),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                if (isPending && onMarkDelivered != null) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onMarkDelivered(true) },
                                modifier = Modifier.weight(1f)
                            ) { Text("ডেলিভারি সফল (নগদ)") }
                            OutlinedButton(
                                onClick = { onMarkDelivered(false) },
                                modifier = Modifier.weight(0.75f)
                            ) { Text("বাকিতে সফল") }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OrderEditorDialog(
    existing: OrderEntity?,
    customers: List<CustomerEntity>,
    products: List<ProductEntity>,
    catalogTags: List<CatalogTagEntity> = emptyList(),
    onAddCustomer: ((String, String, String, Double, (Long) -> Unit) -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (CustomerEntity?, String, String, String, Long, List<LineItemDto>, String, Boolean) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current
    var selectedCustomer by remember(existing, customers) {
        mutableStateOf(
            if (existing != null) {
                existing.customerId?.let { cid -> customers.firstOrNull { it.id == cid } }
            } else {
                customers.firstOrNull()
            }
        )
    }
    var pendingNewCustomerId by remember { mutableStateOf<Long?>(null) }
    var showAddCustomerModal by remember { mutableStateOf(false) }
    var showFallbackDirectory by remember { mutableStateOf(false) }
    var phoneBookNote by remember { mutableStateOf<String?>(null) }
    var saveNewCustomerToList by remember { mutableStateOf(true) }

    var custExpanded by remember { mutableStateOf(false) }
    var customName by remember(existing) {
        mutableStateOf(if (existing != null && selectedCustomer == null) existing.customerName else "")
    }
    var customPhone by remember(existing) {
        mutableStateOf(if (existing != null && selectedCustomer == null) existing.customerPhone else "")
    }
    var deliveryAddress by remember(existing) {
        mutableStateOf(existing?.deliveryAddress ?: selectedCustomer?.address ?: "")
    }
    var deliveryDateMillis by remember(existing) {
        mutableStateOf(existing?.deliveryDateMillis ?: (System.currentTimeMillis() + 86_400_000L))
    }
    var notes by remember(existing) { mutableStateOf(existing?.notes ?: "") }

    LaunchedEffect(customers, pendingNewCustomerId) {
        val targetId = pendingNewCustomerId ?: return@LaunchedEffect
        val match = customers.firstOrNull { it.id == targetId }
        if (match != null) {
            selectedCustomer = match
            if (match.address.isNotBlank()) deliveryAddress = match.address
            pendingNewCustomerId = null
        }
    }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (uri != null) {
            val extracted = ContactHelper.extractRichContactFromUri(context, uri)
            if (extracted != null) {
                val pickedName = extracted.name.trim()
                val pickedPhone = BengaliFormat.toEnglishDigits(extracted.phone.trim())
                val pickedAddress = extracted.companyOrAddress.trim()
                val matchedExisting = customers.firstOrNull { c ->
                    (pickedPhone.isNotBlank() && BengaliFormat.toEnglishDigits(c.phone) == pickedPhone) ||
                        (pickedName.isNotBlank() && c.name.equals(pickedName, ignoreCase = true))
                }
                if (matchedExisting != null) {
                    selectedCustomer = matchedExisting
                    if (deliveryAddress.isBlank()) {
                        deliveryAddress = pickedAddress.ifBlank { matchedExisting.address }
                    }
                    phoneBookNote = "ফোন বুক থেকে \"${matchedExisting.name}\" নির্বাচিত হয়েছে"
                } else {
                    selectedCustomer = null
                    customName = pickedName
                    customPhone = pickedPhone
                    if (deliveryAddress.isBlank() && pickedAddress.isNotBlank()) {
                        deliveryAddress = pickedAddress
                    }
                    saveNewCustomerToList = true
                    phoneBookNote = "ফোন বুক থেকে তথ্য যোগ হয়েছে"
                }
            } else {
                showFallbackDirectory = true
            }
        }
    }

    val launchPhoneBook = {
        val intent = Intent(
            Intent.ACTION_PICK,
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        )
        try {
            contactPickerLauncher.launch(intent)
        } catch (_: Exception) {
            showFallbackDirectory = true
        }
    }

    val availableBrands = remember(catalogTags, products) {
        (catalogTags.filter { it.kind == "BRAND" }.map { it.name } + products.map { it.brand })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }
    var selectedBrand by remember { mutableStateOf<String?>(null) }
    var brandExpanded by remember { mutableStateOf(false) }

    val brandFilteredProducts = remember(products, selectedBrand) {
        if (selectedBrand == null) products
        else products.filter { it.brand.trim().equals(selectedBrand, ignoreCase = true) }
    }

    var selectedProduct by remember(products) { mutableStateOf(products.firstOrNull()) }
    var prodExpanded by remember { mutableStateOf(false) }
    var qtyStr by remember { mutableStateOf("2") }

    LaunchedEffect(brandFilteredProducts) {
        if (selectedProduct == null || brandFilteredProducts.none { it.id == selectedProduct?.id }) {
            selectedProduct = brandFilteredProducts.firstOrNull()
        }
    }

    val items = remember(existing) {
        mutableStateListOf<LineItemDto>().apply {
            if (existing != null) {
                addAll(LineItemDto.fromJson(existing.itemsJson))
            }
        }
    }

    val addOrIncrementProduct: (ProductEntity, Double) -> Unit = { p, qty ->
        if (qty > 0.0) {
            val existingIdx = items.indexOfFirst { it.productId == p.id }
            if (existingIdx >= 0) {
                val cur = items[existingIdx]
                val newQty = cur.quantity + qty
                items[existingIdx] = cur.copy(
                    quantity = newQty,
                    total = newQty * cur.rate
                )
            } else {
                items.add(
                    LineItemDto(
                        productId = p.id,
                        productName = p.name,
                        unit = p.stockUnit.ifBlank { "পিস" },
                        rate = p.sellingPrice,
                        quantity = qty,
                        total = qty * p.sellingPrice
                    )
                )
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "নতুন অর্ডার তৈরি" else "অর্ডার সম্পাদনা (${BengaliFormat.toBengaliDigits(existing.orderNo)})") },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 500.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ExposedDropdownMenuBox(
                            expanded = custExpanded,
                            onExpandedChange = { custExpanded = !custExpanded },
                            modifier = Modifier.weight(1f)
                        ) {
                            OutlinedTextField(
                                value = selectedCustomer?.name ?: "কাস্টম / নতুন কাস্টমার",
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("কাস্টমার") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = custExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = custExpanded, onDismissRequest = { custExpanded = false }) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            "ফোন বুক থেকে যোগ করুন",
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.Contacts,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    onClick = {
                                        custExpanded = false
                                        launchPhoneBook()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("কাস্টম নাম লিখুন") },
                                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                    onClick = {
                                        selectedCustomer = null
                                        custExpanded = false
                                    }
                                )
                                customers.forEach { c ->
                                    DropdownMenuItem(
                                        text = { Text("${c.name} (${BengaliFormat.toEnglishDigits(c.phone)})") },
                                        onClick = {
                                            selectedCustomer = c
                                            phoneBookNote = null
                                            if (c.address.isNotBlank()) deliveryAddress = c.address
                                            custExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        FilledTonalIconButton(
                            onClick = launchPhoneBook,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("order_phonebook_btn")
                        ) {
                            Icon(
                                Icons.Outlined.Contacts,
                                contentDescription = "ফোন বুক থেকে কাস্টমার যোগ"
                            )
                        }

                        if (onAddCustomer != null) {
                            FilledTonalIconButton(
                                onClick = { showAddCustomerModal = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("order_add_customer_btn")
                            ) {
                                Icon(
                                    Icons.Filled.PersonAdd,
                                    contentDescription = "নতুন কাস্টমার যোগ"
                                )
                            }
                        }
                    }
                    if (phoneBookNote != null) {
                        Text(
                            text = phoneBookNote!!,
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.success,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
                if (selectedCustomer == null) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = launchPhoneBook,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Outlined.Contacts, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("ফোন বুক থেকে নিন", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = { showFallbackDirectory = true },
                                modifier = Modifier.weight(0.85f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Outlined.ContactPage, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("ডিরেক্টরি", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it },
                            label = { Text("কাস্টমারের নাম *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = customPhone,
                            onValueChange = { customPhone = it },
                            label = { Text("ফোন নম্বর") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (existing == null) {
                        item {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { saveNewCustomerToList = !saveNewCustomerToList }
                            ) {
                                Checkbox(
                                    checked = saveNewCustomerToList,
                                    onCheckedChange = { saveNewCustomerToList = it }
                                )
                                Text(
                                    "কাস্টমার তালিকায় স্থায়ীভাবে সেভ করুন",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = deliveryAddress,
                        onValueChange = { deliveryAddress = it },
                        label = { Text("ডেলিভারি ঠিকানা") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    Text("ডেলিভারি তারিখ ও সময়", style = MaterialTheme.typography.labelMedium)
                    DateTimePickerRow(timestamp = deliveryDateMillis, onTimestampChange = { deliveryDateMillis = it })
                }
                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                    Text("ব্র্যান্ড ও পণ্য যুক্ত করুন", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))

                    // Brand selector dropdown
                    ExposedDropdownMenuBox(
                        expanded = brandExpanded,
                        onExpandedChange = { brandExpanded = !brandExpanded }
                    ) {
                        val brandCountText = if (selectedBrand == null) {
                            "সব ব্র্যান্ড (${BengaliFormat.toBengaliDigits(products.size)}টি পণ্য)"
                        } else {
                            "$selectedBrand (${BengaliFormat.toBengaliDigits(brandFilteredProducts.size)}টি পণ্য)"
                        }
                        OutlinedTextField(
                            value = brandCountText,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("ব্র্যান্ড নির্বাচন করুন") },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.Sell,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = brandExpanded) },
                            modifier = Modifier
                                .menuAnchor()
                                .fillMaxWidth()
                                .testTag("order_brand_selector")
                        )
                        ExposedDropdownMenu(
                            expanded = brandExpanded,
                            onDismissRequest = { brandExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("সব ব্র্যান্ড (${BengaliFormat.toBengaliDigits(products.size)}টি পণ্য)") },
                                onClick = {
                                    selectedBrand = null
                                    brandExpanded = false
                                }
                            )
                            availableBrands.forEach { br ->
                                val count = products.count { it.brand.trim().equals(br, ignoreCase = true) }
                                DropdownMenuItem(
                                    text = { Text("$br (${BengaliFormat.toBengaliDigits(count)}টি পণ্য)") },
                                    onClick = {
                                        selectedBrand = br
                                        brandExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // When a specific Brand is selected, display all products of ONLY that brand right here for quick order placement
                if (selectedBrand != null) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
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
                                    "${selectedBrand}-এর পণ্যসমূহ (${BengaliFormat.toBengaliDigits(brandFilteredProducts.size)}টি)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                TextButton(
                                    onClick = { selectedBrand = null },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text("সব দেখুন", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }

                    if (brandFilteredProducts.isEmpty()) {
                        item {
                            Text(
                                "\"$selectedBrand\" ব্র্যান্ডে এখনো কোনো পণ্য যোগ করা হয়নি",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.mutedText,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    } else {
                        items(brandFilteredProducts, key = { "brand_prod_${it.id}" }) { prod ->
                            val orderedQty = items.filter { it.productId == prod.id }.sumOf { it.quantity }
                            val isSelected = selectedProduct?.id == prod.id
                            Surface(
                                onClick = { selectedProduct = prod },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected || orderedQty > 0.0) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected || orderedQty > 0.0) MaterialTheme.colorScheme.primary else ext.cardBorder
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            prod.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "${BengaliFormat.formatTaka(prod.sellingPrice)} • স্টক: ${BengaliFormat.formatNumber(prod.stock)} ${prod.stockUnit}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.mutedText
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    if (orderedQty > 0.0) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                "${BengaliFormat.formatNumber(orderedQty)} ${prod.stockUnit}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            selectedProduct = prod
                                            val q = BengaliFormat.parseAmount(qtyStr).let { if (it > 0.0) it else 1.0 }
                                            addOrIncrementProduct(prod, q)
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(34.dp)
                                    ) {
                                        Text("+ যোগ", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    ExposedDropdownMenuBox(
                        expanded = prodExpanded,
                        onExpandedChange = { prodExpanded = !prodExpanded }
                    ) {
                        OutlinedTextField(
                            value = selectedProduct?.name ?: "পণ্য বাছাই করুন",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(if (selectedBrand != null) "$selectedBrand-এর পণ্য" else "পণ্য") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = prodExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = prodExpanded, onDismissRequest = { prodExpanded = false }) {
                            brandFilteredProducts.forEach { p ->
                                DropdownMenuItem(
                                    text = { Text("${p.name} (${BengaliFormat.formatTaka(p.sellingPrice)})") },
                                    onClick = {
                                        selectedProduct = p
                                        prodExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = qtyStr,
                            onValueChange = { qtyStr = it },
                            label = { Text("পরিমাণ") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = {
                                val p = selectedProduct ?: return@FilledTonalButton
                                val q = BengaliFormat.parseAmount(qtyStr)
                                addOrIncrementProduct(p, q)
                            },
                            enabled = selectedProduct != null && BengaliFormat.parseAmount(qtyStr) > 0.0
                        ) { Text("যোগ") }
                    }
                }

                if (items.isNotEmpty()) {
                    item {
                        HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("অর্ডারের পণ্য তালিকা", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            Text(
                                "মোট: ${BengaliFormat.formatTaka(items.sumOf { it.total })}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                items(items.size) { idx ->
                    val it = items[idx]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${it.productName} (${BengaliFormat.formatNumber(it.quantity)} ${it.unit})",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Text(BengaliFormat.formatTaka(it.total), style = MaterialTheme.typography.labelMedium)
                        IconButton(
                            onClick = { items.removeAt(idx) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = "বাদ দিন", tint = ext.danger, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                item {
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
                    if (items.isNotEmpty()) {
                        onSave(
                            selectedCustomer,
                            customName,
                            customPhone,
                            deliveryAddress,
                            deliveryDateMillis,
                            items.toList(),
                            notes,
                            selectedCustomer == null && saveNewCustomerToList && existing == null
                        )
                    }
                },
                enabled = items.isNotEmpty() && (selectedCustomer != null || customName.isNotBlank())
            ) { Text(if (existing == null) "অর্ডার সংরক্ষণ" else "আপডেট সংরক্ষণ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বাতিল") }
        }
    )

    if (showAddCustomerModal && onAddCustomer != null) {
        AddCustomerModal(
            existingCustomers = customers,
            onDismiss = { showAddCustomerModal = false },
            onSave = { name, phone, address, opening ->
                onAddCustomer(name, phone, address, opening) { newId ->
                    pendingNewCustomerId = newId
                }
                showAddCustomerModal = false
            }
        )
    }

    if (showFallbackDirectory) {
        AlertDialog(
            onDismissRequest = { showFallbackDirectory = false },
            title = { Text("কন্টাক্ট ডিরেক্টরি", style = MaterialTheme.typography.titleMedium) },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(ContactHelper.fallbackDirectory) { item ->
                        DragonCard(
                            onClick = {
                                selectedCustomer = null
                                customName = item.name
                                customPhone = BengaliFormat.toEnglishDigits(item.phone)
                                if (deliveryAddress.isBlank()) deliveryAddress = item.address
                                saveNewCustomerToList = true
                                phoneBookNote = "ডিরেক্টরি থেকে তথ্য যোগ হয়েছে"
                                showFallbackDirectory = false
                            }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(item.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${BengaliFormat.toEnglishDigits(item.phone)} • ${item.address}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFallbackDirectory = false }) { Text("বন্ধ করুন") }
            }
        )
    }
}

@Composable
fun DeliveredOrdersScreen(
    orders: List<OrderEntity>,
    customers: List<CustomerEntity>,
    products: List<ProductEntity>,
    catalogTags: List<CatalogTagEntity> = emptyList(),
    onBack: () -> Unit,
    onUpdateOrder: (
        existing: OrderEntity,
        customer: CustomerEntity?,
        customerName: String,
        customerPhone: String,
        deliveryAddress: String,
        deliveryDateMillis: Long,
        items: List<LineItemDto>,
        notes: String
    ) -> Unit,
    onDeleteOrder: (OrderEntity) -> Unit
) {
    val ext = LocalDragonColors.current
    val deliveredListState = rememberPersistentLazyListState("orders_delivered")
    val delivered = remember(orders) { orders.filter { it.status == "DELIVERED" } }
    var detailOrderId by remember { mutableStateOf<Long?>(null) }
    var editingOrder by remember { mutableStateOf<OrderEntity?>(null) }
    var orderToDelete by remember { mutableStateOf<OrderEntity?>(null) }

    val detailOrder = remember(orders, detailOrderId) {
        detailOrderId?.let { id -> orders.firstOrNull { it.id == id } }
    }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = "ডেলিভারি সফল",
                subtitle = "মোট ${BengaliFormat.toBengaliDigits(delivered.size)}টি সফল ডেলিভারি",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        if (delivered.isEmpty()) {
            EmptyStateView(
                icon = Icons.Outlined.LocalShipping,
                title = "এখনো কোনো সফল ডেলিভারি নেই",
                subtitle = "পেন্ডিং অর্ডার থেকে ডেলিভারি সফল করুন",
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            LazyColumn(
                state = deliveredListState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(delivered, key = { _, o -> o.id }) { idx, ord ->
                    var menuExpanded by remember { mutableStateOf(false) }
                    val cardNode: @Composable () -> Unit = {
                    DragonCard(onClick = { detailOrderId = ord.id }) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(shape = RoundedCornerShape(6.dp), color = ext.successBg) {
                                    Text(
                                        "${BengaliFormat.toBengaliDigits(ord.orderNo)} • ডেলিভারি সফল",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ext.success,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(BengaliFormat.formatTaka(ord.totalAmount), style = MaterialTheme.typography.titleMedium)
                                    Box {
                                        IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(34.dp)) {
                                            Icon(Icons.Filled.MoreVert, contentDescription = "অর্ডার অপশন")
                                        }
                                        DropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("অর্ডার এডিট করুন") },
                                                leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    editingOrder = ord
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("অর্ডার ডিলিট করুন", color = ext.danger) },
                                                leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = ext.danger) },
                                                onClick = {
                                                    menuExpanded = false
                                                    orderToDelete = ord
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            Text(ord.customerName, style = MaterialTheme.typography.titleSmall)
                            Text(ord.itemsSummary, style = MaterialTheme.typography.bodySmall)
                            if (ord.deliveryAddress.isNotBlank()) {
                                Text("ঠিকানা: ${ord.deliveryAddress}", style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                            }
                            Text(
                                "সম্পন্ন সময়: ${BengaliFormat.formatDateTime(ord.deliveredAt ?: ord.createdAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.success
                            )
                        }
                    }
                    }
                    if (idx < 6) {
                        SmoothReveal(index = idx) { cardNode() }
                    } else {
                        cardNode()
                    }
                }
            }
        }
    }

    if (detailOrder != null) {
        OrderDetailDialog(
            order = detailOrder,
            onDismiss = { detailOrderId = null },
            onEdit = { editingOrder = detailOrder },
            onDelete = { orderToDelete = detailOrder }
        )
    }

    if (editingOrder != null) {
        val target = editingOrder!!
        OrderEditorDialog(
            existing = target,
            customers = customers,
            products = products,
            catalogTags = catalogTags,
            onDismiss = { editingOrder = null },
            onSave = { cust, name, phone, addr, date, items, notes, _ ->
                onUpdateOrder(target, cust, name, phone, addr, date, items, notes)
                editingOrder = null
            }
        )
    }

    if (orderToDelete != null) {
        val target = orderToDelete!!
        AlertDialog(
            onDismissRequest = { orderToDelete = null },
            title = { Text("অর্ডার ডিলিট করবেন?") },
            text = { Text("${BengaliFormat.toBengaliDigits(target.orderNo)} স্থায়ীভাবে মুছে ফেলতে চান?") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteOrder(target)
                        if (detailOrderId == target.id) detailOrderId = null
                        orderToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger)
                ) { Text("হ্যাঁ, ডিলিট করুন") }
            },
            dismissButton = {
                TextButton(onClick = { orderToDelete = null }) { Text("বাতিল") }
            }
        )
    }
}

private data class MonthlyProductTotal(
    val productName: String,
    val unit: String,
    val totalQty: Double,
    val totalAmount: Double
)

private data class MonthlyCustomerSummary(
    val customerKey: String,
    val customerName: String,
    val customerPhone: String,
    val orders: List<OrderEntity>,
    val totalOrders: Int,
    val totalItemQty: Double,
    val unitTotals: Map<String, Double>,
    val productTotals: List<MonthlyProductTotal>,
    val totalAmount: Double,
    val lastDeliveredAt: Long
)

private fun normalizeOrderPhone(raw: String): String {
    val digits = BengaliFormat.toEnglishDigits(raw).filter { it.isDigit() }
    return if (digits.length >= 10) digits.takeLast(10) else digits
}

private fun formatUnitQtySummary(unitTotals: Map<String, Double>, fallbackTotalQty: Double): String {
    if (unitTotals.isEmpty()) {
        return "${BengaliFormat.formatNumber(fallbackTotalQty)} টি"
    }
    return unitTotals.entries
        .sortedByDescending { it.value }
        .joinToString(", ") { (unit, qty) ->
            val u = unit.ifBlank { "টি" }
            "${BengaliFormat.formatNumber(qty)} $u"
        }
}

@Composable
fun MonthlyOrdersScreen(
    orders: List<OrderEntity>,
    customers: List<CustomerEntity>,
    settings: ShopSettings,
    onBack: () -> Unit,
    onDeleteOrders: (List<OrderEntity>) -> Unit
) {
    val ext = LocalDragonColors.current

    val deliveredOrders = remember(orders) {
        orders.filter { it.status == "DELIVERED" }
    }

    val availableMonths = remember(deliveredOrders) {
        deliveredOrders.map { ord ->
            val cal = Calendar.getInstance().apply { timeInMillis = ord.deliveredAt ?: ord.createdAt }
            cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH)
        }.distinct().sortedByDescending { (y, m) -> y * 100 + m }
    }

    var selectedYearMonth by remember(availableMonths) {
        mutableStateOf(availableMonths.firstOrNull())
    }
    LaunchedEffect(availableMonths) {
        if (selectedYearMonth == null || selectedYearMonth !in availableMonths) {
            selectedYearMonth = availableMonths.firstOrNull()
        }
    }

    var searchQuery by remember { mutableStateOf("") }
    var activeReportCustomerKey by remember { mutableStateOf<String?>(null) }

    val customersById = remember(customers) { customers.associateBy { it.id } }
    val customersByPhone = remember(customers) {
        customers.mapNotNull { c ->
            val p = normalizeOrderPhone(c.phone)
            if (p.isNotBlank()) p to c else null
        }.toMap()
    }
    val customersByName = remember(customers) {
        customers.associateBy { it.name.trim().lowercase() }
    }

    val monthDeliveredOrders = remember(deliveredOrders, selectedYearMonth) {
        val ym = selectedYearMonth ?: return@remember emptyList()
        deliveredOrders.filter { ord ->
            val cal = Calendar.getInstance().apply { timeInMillis = ord.deliveredAt ?: ord.createdAt }
            cal.get(Calendar.YEAR) == ym.first && cal.get(Calendar.MONTH) == ym.second
        }
    }

    val monthPendingCount = remember(orders, selectedYearMonth) {
        val ym = selectedYearMonth ?: return@remember 0
        orders.count { ord ->
            if (ord.status != "PENDING") return@count false
            val cal = Calendar.getInstance().apply { timeInMillis = ord.createdAt }
            cal.get(Calendar.YEAR) == ym.first && cal.get(Calendar.MONTH) == ym.second
        }
    }

    val customerSummaries = remember(monthDeliveredOrders, customersById, customersByPhone, customersByName) {
        val grouped = monthDeliveredOrders.groupBy { ord ->
            val phoneNorm = normalizeOrderPhone(ord.customerPhone)
            val nameNorm = ord.customerName.trim().lowercase()
            val matched = ord.customerId?.let { customersById[it] }
                ?: phoneNorm.takeIf { it.isNotBlank() }?.let { customersByPhone[it] }
                ?: nameNorm.takeIf { it.isNotBlank() }?.let { customersByName[it] }

            when {
                matched != null -> "cust_${matched.id}"
                ord.customerId != null -> "cid_${ord.customerId}"
                phoneNorm.isNotBlank() -> "phone_$phoneNorm"
                else -> "name_$nameNorm"
            }
        }

        grouped.map { (key, custOrders) ->
            val sortedOrders = custOrders.sortedByDescending { it.deliveredAt ?: it.createdAt }
            val latest = sortedOrders.first()
            val matched = latest.customerId?.let { customersById[it] }
                ?: normalizeOrderPhone(latest.customerPhone).takeIf { it.isNotBlank() }?.let { customersByPhone[it] }
                ?: latest.customerName.trim().lowercase().takeIf { it.isNotBlank() }?.let { customersByName[it] }

            val displayName = matched?.name?.takeIf { it.isNotBlank() } ?: latest.customerName.ifBlank { "সাধারণ কাস্টমার" }
            val displayPhone = BengaliFormat.toEnglishDigits(
                matched?.phone?.takeIf { it.isNotBlank() } ?: latest.customerPhone
            )

            val allItems = sortedOrders.flatMap { LineItemDto.fromJson(it.itemsJson) }
            val unitMap = linkedMapOf<String, Double>()
            val productMap = linkedMapOf<Pair<String, String>, Pair<Double, Double>>()

            for (item in allItems) {
                val u = item.unit.trim().ifBlank { "টি" }
                unitMap[u] = (unitMap[u] ?: 0.0) + item.quantity
                val pKey = item.productName.trim() to u
                val prev = productMap[pKey] ?: (0.0 to 0.0)
                productMap[pKey] = (prev.first + item.quantity) to (prev.second + item.total)
            }

            val productTotals = productMap.map { (pKey, totals) ->
                MonthlyProductTotal(
                    productName = pKey.first,
                    unit = pKey.second,
                    totalQty = totals.first,
                    totalAmount = totals.second
                )
            }.sortedByDescending { it.totalQty }

            MonthlyCustomerSummary(
                customerKey = key,
                customerName = displayName,
                customerPhone = displayPhone,
                orders = sortedOrders,
                totalOrders = sortedOrders.size,
                totalItemQty = allItems.sumOf { it.quantity },
                unitTotals = unitMap,
                productTotals = productTotals,
                totalAmount = sortedOrders.sumOf { it.totalAmount },
                lastDeliveredAt = sortedOrders.maxOf { it.deliveredAt ?: it.createdAt }
            )
        }.sortedWith(compareByDescending<MonthlyCustomerSummary> { it.totalAmount }.thenByDescending { it.lastDeliveredAt })
    }

    val filteredSummaries = remember(customerSummaries, searchQuery) {
        val q = searchQuery.trim().lowercase()
        val qEn = BengaliFormat.toEnglishDigits(q)
        if (q.isEmpty()) {
            customerSummaries
        } else {
            customerSummaries.filter { s ->
                s.customerName.lowercase().contains(q) ||
                    BengaliFormat.toEnglishDigits(s.customerPhone).lowercase().contains(qEn)
            }
        }
    }

    val monthTotalAmount = remember(customerSummaries) { customerSummaries.sumOf { it.totalAmount } }
    val monthTotalOrders = remember(customerSummaries) { customerSummaries.sumOf { it.totalOrders } }
    val monthUnitTotals = remember(customerSummaries) {
        val map = linkedMapOf<String, Double>()
        customerSummaries.forEach { s ->
            s.unitTotals.forEach { (u, q) ->
                map[u] = (map[u] ?: 0.0) + q
            }
        }
        map
    }
    val monthTotalItemQty = remember(customerSummaries) { customerSummaries.sumOf { it.totalItemQty } }
    val activeReportCustomer = remember(customerSummaries, activeReportCustomerKey) {
        customerSummaries.firstOrNull { it.customerKey == activeReportCustomerKey }
    }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = "মাসিক অর্ডার রিপোর্ট",
                subtitle = "ডেলিভারি সম্পন্ন কাস্টমারভিত্তিক মাসিক হিসাব",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        if (availableMonths.isEmpty()) {
            val totalPending = orders.count { it.status == "PENDING" }
            val subMsg = if (totalPending > 0) {
                "বর্তমানে ${BengaliFormat.toBengaliDigits(totalPending)}টি অর্ডার পেন্ডিং আছে। ডেলিভারি সম্পন্ন করলে কাস্টমারভিত্তিক মাসিক হিসাবে অটো যোগ হবে।"
            } else {
                "অর্ডার সেকশন থেকে অর্ডার প্লেস ও ডেলিভারি সম্পন্ন হলে কাস্টমারভিত্তিক মাসিক হিসাব এখানে অটো যুক্ত হবে।"
            }
            EmptyStateView(
                icon = Icons.Outlined.CalendarMonth,
                title = "কোনো ডেলিভারি সম্পন্ন মাসিক অর্ডার নেই",
                subtitle = subMsg,
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            val activeYm = selectedYearMonth ?: availableMonths.first()
            val monthLabel = BengaliFormat.formatMonthYear(activeYm.first, activeYm.second)
            val monthlyOrdersListState = rememberPersistentLazyListState("monthly_orders_${activeYm.first}_${activeYm.second}")

            LazyColumn(
                state = monthlyOrdersListState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "month_chips") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(availableMonths, key = { "${it.first}-${it.second}" }) { ym ->
                            val isSelected = ym == activeYm
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedYearMonth = ym },
                                label = {
                                    Text(
                                        BengaliFormat.formatMonthYear(ym.first, ym.second),
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                leadingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            Icons.Default.CalendarMonth,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                modifier = Modifier.testTag("monthly_orders_month_chip_${ym.first}_${ym.second}")
                            )
                        }
                    }
                }

                item(key = "month_overview") {
                    SmoothReveal(index = 0) {
                        DragonCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            monthLabel,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            "${BengaliFormat.toBengaliDigits(customerSummaries.size)} জন কাস্টমার • ডেলিভারি সম্পন্ন",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = ext.mutedText
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            "মোট ডেলিভারি বিল",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.mutedText
                                        )
                                        Text(
                                            BengaliFormat.formatTaka(monthTotalAmount),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = ext.success
                                        )
                                    }
                                }
                                HorizontalDivider(color = ext.cardBorder)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "সম্পন্ন অর্ডার: ${BengaliFormat.toBengaliDigits(monthTotalOrders)}টি",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        "মোট পণ্য: ${formatUnitQtySummary(monthUnitTotals, monthTotalItemQty)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (monthPendingCount > 0) {
                                        Text(
                                            "পেন্ডিং: ${BengaliFormat.toBengaliDigits(monthPendingCount)}টি",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ext.warning
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (customerSummaries.size > 3) {
                    item(key = "customer_search") {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("কাস্টমারের নাম বা ফোন দিয়ে খুঁজুন...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "পরিষ্কার করুন")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("monthly_orders_search_input")
                        )
                    }
                }

                itemsIndexed(filteredSummaries, key = { _, s -> s.customerKey }) { idx, summary ->
                    val cardNode: @Composable () -> Unit = {
                        DragonCard(
                            onClick = { activeReportCustomerKey = summary.customerKey },
                            modifier = Modifier.testTag("monthly_customer_card_${summary.customerKey}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = summary.customerName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = BengaliFormat.formatTaka(summary.totalAmount),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = ext.success
                                        )
                                    }

                                    if (summary.customerPhone.isNotBlank()) {
                                        Text(
                                            text = summary.customerPhone,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ext.mutedText
                                        )
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = "অর্ডার: ${BengaliFormat.toBengaliDigits(summary.totalOrders)}টি",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                        Surface(
                                            color = ext.success.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = "রিসিভ: ${formatUnitQtySummary(summary.unitTotals, summary.totalItemQty)}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = ext.success,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    if (summary.productTotals.isNotEmpty()) {
                                        val topProducts = summary.productTotals.take(3).joinToString(", ") { p ->
                                            "${p.productName} (${BengaliFormat.formatNumber(p.totalQty)} ${p.unit})"
                                        } + if (summary.productTotals.size > 3) " +আরও ${BengaliFormat.toBengaliDigits(summary.productTotals.size - 3)}" else ""
                                        Text(
                                            text = "পণ্য: $topProducts",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ext.mutedText,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "সর্বশেষ ডেলিভারি: ${BengaliFormat.formatCompactDateTime(summary.lastDeliveredAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.mutedText
                                    )
                                }

                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    FilledTonalIconButton(
                                        onClick = { activeReportCustomerKey = summary.customerKey },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("monthly_customer_report_btn_${summary.customerKey}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Assessment,
                                            contentDescription = "${summary.customerName} এর মাসিক রিপোর্ট দেখুন",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = "রিপোর্ট",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                    if (idx < 6) {
                        SmoothReveal(index = idx + 1) { cardNode() }
                    } else {
                        cardNode()
                    }
                }
            }
        }
    }

    if (activeReportCustomer != null && selectedYearMonth != null) {
        val ym = selectedYearMonth!!
        MonthlyCustomerReportDialog(
            summary = activeReportCustomer,
            monthLabel = BengaliFormat.formatMonthYear(ym.first, ym.second),
            settings = settings,
            onDismiss = { activeReportCustomerKey = null },
            onDeleteOrders = onDeleteOrders
        )
    }
}

@Composable
private fun MonthlyCustomerReportDialog(
    summary: MonthlyCustomerSummary,
    monthLabel: String,
    settings: ShopSettings,
    onDismiss: () -> Unit,
    onDeleteOrders: (List<OrderEntity>) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val qtyLabel = remember(summary) {
        formatUnitQtySummary(summary.unitTotals, summary.totalItemQty)
    }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val pdfSaverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            val ok = PrintHelper.writeMonthlyCustomerOrderPdf(
                context = context,
                outputUri = uri,
                shopName = settings.shopName,
                shopPhone = settings.shopPhone,
                shopAddress = settings.shopAddress,
                monthLabel = monthLabel,
                customerName = summary.customerName,
                customerPhone = summary.customerPhone,
                totalOrders = summary.totalOrders,
                totalQuantityLabel = qtyLabel,
                totalAmount = summary.totalAmount,
                productTotals = summary.productTotals.map {
                    Triple(
                        it.productName,
                        "${BengaliFormat.formatNumber(it.totalQty)} ${it.unit}",
                        it.totalAmount
                    )
                },
                orders = summary.orders
            )
            scope.launch {
                snackbarHostState.showSnackbar(
                    if (ok) "পিডিএফ সফলভাবে সংরক্ষণ হয়েছে!" else "পিডিএফ তৈরি করা যায়নি"
                )
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                DragonSubTopBar(
                    title = summary.customerName,
                    subtitle = "$monthLabel • মাসিক অর্ডার রিপোর্ট",
                    onBack = onDismiss,
                    actions = {
                        Box {
                            IconButton(
                                onClick = { showOverflowMenu = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("monthly_report_more_menu_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "আরও অপশন",
                                    tint = Color.White
                                )
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("শেয়ার করুন") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Share, contentDescription = null)
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        val text = PrintHelper.buildMonthlyCustomerReportText(
                                            shopName = settings.shopName,
                                            shopPhone = settings.shopPhone,
                                            monthLabel = monthLabel,
                                            customerName = summary.customerName,
                                            customerPhone = summary.customerPhone,
                                            totalOrders = summary.totalOrders,
                                            totalQuantityLabel = qtyLabel,
                                            totalAmount = summary.totalAmount,
                                            orders = summary.orders
                                        )
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, text)
                                        }
                                        context.startActivity(Intent.createChooser(sendIntent, "রিপোর্ট শেয়ার করুন"))
                                    },
                                    modifier = Modifier.testTag("monthly_report_menu_share")
                                )
                                DropdownMenuItem(
                                    text = { Text("প্রিন্ট করুন") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Print, contentDescription = null)
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        PrintHelper.printMonthlyCustomerOrderReport(
                                            context = context,
                                            shopName = settings.shopName,
                                            shopPhone = settings.shopPhone,
                                            shopAddress = settings.shopAddress,
                                            monthLabel = monthLabel,
                                            customerName = summary.customerName,
                                            customerPhone = summary.customerPhone,
                                            totalOrders = summary.totalOrders,
                                            totalQuantityLabel = qtyLabel,
                                            totalAmount = summary.totalAmount,
                                            productTotals = summary.productTotals.map {
                                                Triple(
                                                    it.productName,
                                                    "${BengaliFormat.formatNumber(it.totalQty)} ${it.unit}",
                                                    it.totalAmount
                                                )
                                            },
                                            orders = summary.orders
                                        )
                                    },
                                    modifier = Modifier.testTag("monthly_report_menu_print")
                                )
                                DropdownMenuItem(
                                    text = { Text("পিডিএফ করুন") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.PictureAsPdf, contentDescription = null)
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        val safeName = summary.customerName
                                            .trim()
                                            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
                                            .ifBlank { "Report" }
                                        val safeMonth = monthLabel.replace(" ", "_")
                                        pdfSaverLauncher.launch("${safeName}_$safeMonth.pdf")
                                    },
                                    modifier = Modifier.testTag("monthly_report_menu_pdf")
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            "ডিলিট করুন",
                                            color = ext.danger,
                                            fontWeight = FontWeight.SemiBold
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
                                        showOverflowMenu = false
                                        showDeleteConfirm = true
                                    },
                                    modifier = Modifier.testTag("monthly_report_menu_delete")
                                )
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "report_summary") {
                    DragonCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.36f)) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        summary.customerName,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (summary.customerPhone.isNotBlank()) {
                                        Text(
                                            "ফোন: ${summary.customerPhone}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ext.mutedText
                                        )
                                    }
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        monthLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            HorizontalDivider(color = ext.cardBorder)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, ext.cardBorder)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text("মোট অর্ডার", style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                                        Text(
                                            "${BengaliFormat.toBengaliDigits(summary.totalOrders)}টি",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Surface(
                                    modifier = Modifier.weight(1.25f),
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, ext.cardBorder)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text("পণ্য রিসিভ", style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                                        Text(
                                            qtyLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Surface(
                                    modifier = Modifier.weight(1.1f),
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, ext.cardBorder)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text("মোট বিল", style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                                        Text(
                                            BengaliFormat.formatTaka(summary.totalAmount),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = ext.success
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (summary.productTotals.isNotEmpty()) {
                    item(key = "product_breakdown") {
                        DragonCard {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "এই মাসে মোট রিসিভকৃত পণ্যের হিসাব",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                HorizontalDivider(color = ext.cardBorder)
                                summary.productTotals.forEachIndexed { i, item ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "${BengaliFormat.toBengaliDigits(i + 1)}. ${item.productName}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            "${BengaliFormat.formatNumber(item.totalQty)} ${item.unit}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            BengaliFormat.formatTaka(item.totalAmount),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = ext.success
                                        )
                                    }
                                    if (i < summary.productTotals.lastIndex) {
                                        HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.5f))
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "orders_header") {
                    Text(
                        "কবে কবে অর্ডার ও ডেলিভারি হয়েছে (${BengaliFormat.toBengaliDigits(summary.orders.size)}টি)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                itemsIndexed(summary.orders, key = { _, ord -> ord.id }) { idx, ord ->
                    val lineItems = remember(ord.itemsJson) { LineItemDto.fromJson(ord.itemsJson) }
                    val orderUnitMap = remember(lineItems) {
                        val map = linkedMapOf<String, Double>()
                        lineItems.forEach { it ->
                            val u = it.unit.trim().ifBlank { "টি" }
                            map[u] = (map[u] ?: 0.0) + it.quantity
                        }
                        map
                    }
                    val orderQtySum = remember(lineItems) { lineItems.sumOf { it.quantity } }

                    DragonCard {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = "#${BengaliFormat.toBengaliDigits(idx + 1)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        text = BengaliFormat.toBengaliDigits(ord.orderNo),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = BengaliFormat.formatTaka(ord.totalAmount),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = ext.success
                                )
                            }

                            Surface(
                                color = ext.subtleSurface,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        "অর্ডার তারিখ: ${BengaliFormat.formatDateTime(ord.createdAt)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        "ডেলিভারি সম্পন্ন: ${BengaliFormat.formatDateTime(ord.deliveredAt ?: ord.createdAt)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ext.success
                                    )
                                }
                            }

                            if (lineItems.isNotEmpty()) {
                                lineItems.forEach { item ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "• ${item.productName}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "${BengaliFormat.formatNumber(item.quantity)} ${item.unit} × ${BengaliFormat.formatTaka(item.rate)} = ${BengaliFormat.formatTaka(item.total)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ext.mutedText
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "এই অর্ডারে মোট পণ্য: ${formatUnitQtySummary(orderUnitMap, orderQtySum)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            } else if (ord.itemsSummary.isNotBlank()) {
                                Text(
                                    ord.itemsSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText
                                )
                            }

                            if (ord.notes.isNotBlank()) {
                                Text(
                                    "নোট: ${ord.notes}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.mutedText
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text("মাসিক অর্ডার ডিলিট করবেন?") },
                text = {
                    Text(
                        "${summary.customerName}-এর $monthLabel মাসের সকল (${BengaliFormat.toBengaliDigits(summary.orders.size)}টি) ডেলিভারি অর্ডার স্থায়ীভাবে মুছে ফেলতে চান?"
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onDeleteOrders(summary.orders)
                            showDeleteConfirm = false
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ext.danger),
                        modifier = Modifier.testTag("monthly_report_delete_confirm_btn")
                    ) {
                        Text("হ্যাঁ, ডিলিট করুন")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) {
                        Text("বাতিল")
                    }
                }
            )
        }
    }
}

