package com.example.ui.screens

import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import java.io.File
import com.example.data.local.CatalogTagEntity
import com.example.data.local.LineItemDto
import com.example.data.local.ProductEntity
import com.example.data.local.PurchaseEntity
import com.example.data.local.SaleEntity
import com.example.ui.components.DragonSubTopBar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SmoothReveal
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import kotlin.math.abs
import kotlin.math.roundToLong

private data class StockHistoryRow(
    val key: String,
    val timestamp: Long,
    val label: String,
    val delta: Double,
    val stockAfter: Double,
    val isSale: Boolean
)

private fun formatDetailEditableNumber(value: Double): String {
    if (value == 0.0) return "0"
    val rounded = (value * 100.0).roundToLong() / 100.0
    val whole = rounded.toLong()
    return if (rounded == whole.toDouble()) whole.toString() else rounded.toString()
}

@Composable
fun ProductDetailScreen(
    product: ProductEntity?,
    products: List<ProductEntity>,
    catalogTags: List<CatalogTagEntity>,
    purchases: List<PurchaseEntity>,
    sales: List<SaleEntity>,
    onBack: () -> Unit,
    onSaveProduct: (ProductEntity) -> Unit,
    onDeleteProduct: (ProductEntity) -> Unit,
    onRecordPurchase: (productId: Long, quantity: Double, unitCost: Double, supplierName: String, note: String) -> Unit,
    onAddCatalogTag: (kind: String, name: String) -> Unit,
    onDeleteCatalogTag: (id: Long) -> Unit
) {
    val ext = LocalDragonColors.current
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showManageStockDialog by remember { mutableStateOf(false) }

    val historyRows = remember(product, purchases, sales) {
        if (product == null) return@remember emptyList()

        data class RawEvent(
            val key: String,
            val timestamp: Long,
            val label: String,
            val delta: Double,
            val isSale: Boolean
        )

        val events = mutableListOf<RawEvent>()

        purchases.filter { it.productId == product.id }.forEach { pu ->
            val desc = pu.note.trim().ifBlank {
                if (pu.supplierName.isNotBlank()) "নতুন পাওয়া (${pu.supplierName})" else "নতুন পাওয়া"
            }
            events.add(
                RawEvent(
                    key = "pu_${pu.id}",
                    timestamp = pu.timestamp,
                    label = desc,
                    delta = pu.quantity,
                    isSale = false
                )
            )
        }

        sales.forEach { sale ->
            val matchedQty = LineItemDto.fromJson(sale.itemsJson)
                .filter { it.productId == product.id }
                .sumOf { it.quantity }
            if (matchedQty > 0.005) {
                events.add(
                    RawEvent(
                        key = "sale_${sale.id}",
                        timestamp = sale.timestamp,
                        label = "বিক্রয় (${sale.invoiceNo})",
                        delta = -matchedQty,
                        isSale = true
                    )
                )
            }
        }

        val sortedDesc = events.sortedByDescending { it.timestamp }
        val rows = mutableListOf<StockHistoryRow>()
        var running = product.stock
        for (ev in sortedDesc) {
            rows.add(
                StockHistoryRow(
                    key = ev.key,
                    timestamp = ev.timestamp,
                    label = ev.label,
                    delta = ev.delta,
                    stockAfter = running,
                    isSale = ev.isSale
                )
            )
            running -= ev.delta
        }

        if (rows.isEmpty() || abs(running) > 0.005) {
            val initialQty = if (rows.isEmpty()) product.stock else running
            rows.add(
                StockHistoryRow(
                    key = "initial_${product.id}",
                    timestamp = product.updatedAt,
                    label = if (initialQty >= 0.0) "নতুন পাওয়া" else "স্টক সমন্বয়",
                    delta = initialQty,
                    stockAfter = initialQty,
                    isSale = initialQty < 0.0
                )
            )
        }
        rows
    }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = "পণ্য বিবরণ",
                onBack = onBack,
                actions = {
                    if (product != null) {
                        IconButton(
                            onClick = { showEditDialog = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("product_detail_edit_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "পণ্য এডিট করুন",
                                tint = Color.White
                            )
                        }
                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("product_detail_delete_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "পণ্য ডিলিট করুন",
                                tint = Color.White
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (product != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 6.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Button(
                            onClick = { showManageStockDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("manage_stock_btn")
                        ) {
                            Text(
                                text = "স্টক ম্যানেজ করুন",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (product == null) {
            EmptyStateView(
                icon = Icons.Outlined.Inventory2,
                title = "পণ্য পাওয়া যায়নি",
                subtitle = "পণ্যটি হয়তো মুছে ফেলা হয়েছে",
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
            // Product Summary Card matching Screenshot 6
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.cardBorder),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val headerTitle = if (product.details.isNotBlank()) {
                        "${product.name} (${product.details})"
                    } else {
                        product.name
                    }
                    val detailPhotoModel: Any? = remember(product.photoPath, product.photoData) {
                        when {
                            product.photoPath.isNotBlank() && File(product.photoPath).exists() -> File(product.photoPath)
                            product.photoData.isNotBlank() -> runCatching {
                                Base64.decode(product.photoData, Base64.DEFAULT)
                            }.getOrNull()
                            else -> null
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (detailPhotoModel != null) {
                            AsyncImage(
                                model = detailPhotoModel,
                                contentDescription = product.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        }
                        Text(
                            text = headerTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (product.category.isNotBlank() || product.brand.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (product.category.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = ext.subtleSurface,
                                    border = BorderStroke(1.dp, ext.cardBorder)
                                ) {
                                    Text(
                                        text = product.category,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ext.mutedText,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            if (product.brand.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = ext.subtleSurface,
                                    border = BorderStroke(1.dp, ext.cardBorder)
                                ) {
                                    Text(
                                        text = product.brand,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ext.mutedText,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ক্রয় মূল্য",
                                style = MaterialTheme.typography.labelMedium,
                                color = ext.mutedText
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = BengaliFormat.formatTaka(product.purchasePrice),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "বিক্রয় মূল্য",
                                style = MaterialTheme.typography.labelMedium,
                                color = ext.mutedText
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = BengaliFormat.formatTaka(product.sellingPrice),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                text = "বর্তমান স্টক",
                                style = MaterialTheme.typography.labelMedium,
                                color = ext.mutedText
                            )
                            Spacer(Modifier.height(2.dp))
                            val stockColor = if (product.stock <= 8.0) ext.danger else ext.success
                            Text(
                                text = BengaliFormat.formatNumber(product.stock),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = stockColor,
                                textAlign = TextAlign.End
                            )
                            Text(
                                text = product.stockUnit,
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.mutedText
                            )
                        }
                    }
                }
            }
            }

            // Stock History Table Header: তারিখ | পরিমাণ | স্টক
            Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "তারিখ",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ext.mutedText,
                        modifier = Modifier.weight(1.45f)
                    )
                    Text(
                        text = "পরিমাণ",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ext.mutedText,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(0.77f).padding(end = 6.dp)
                    )
                    Text(
                        text = "স্টক",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ext.mutedText,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(0.78f)
                    )
                }
            }
            HorizontalDivider(color = ext.cardBorder)

            // Stock History Rows
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                items(historyRows, key = { it.key }) { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1.45f)
                                .padding(vertical = 10.dp, horizontal = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = BengaliFormat.formatCompactDateTime(row.timestamp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = row.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (row.isSale) ext.danger else ext.success,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        VerticalDivider(color = ext.cardBorder)

                        Column(
                            modifier = Modifier
                                .weight(0.77f)
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            val qtyStr = if (row.isSale) {
                                "-${BengaliFormat.formatNumber(abs(row.delta))}"
                            } else {
                                BengaliFormat.formatNumber(abs(row.delta))
                            }
                            Text(
                                text = qtyStr,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (row.isSale) ext.danger else ext.success,
                                textAlign = TextAlign.End
                            )
                            Text(
                                text = product.stockUnit,
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.mutedText
                            )
                        }

                        VerticalDivider(color = ext.cardBorder)

                        Column(
                            modifier = Modifier
                                .weight(0.78f)
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                text = BengaliFormat.formatNumber(row.stockAfter),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.End
                            )
                            Text(
                                text = product.stockUnit,
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.mutedText
                            )
                        }
                    }
                    HorizontalDivider(color = ext.cardBorder)
                }
            }
        }
    }

    if (showManageStockDialog && product != null) {
        ManageProductStockDialog(
            product = product,
            onDismiss = { showManageStockDialog = false },
            onAddStock = { qty, cost, note ->
                onRecordPurchase(product.id, qty, cost, "", note)
                showManageStockDialog = false
            },
            onDirectUpdate = { updated ->
                onSaveProduct(updated)
                showManageStockDialog = false
            }
        )
    }

    if (showEditDialog && product != null) {
        ProductEditorDialog(
            existing = product,
            catalogTags = catalogTags,
            products = products,
            defaultCategory = product.category.ifBlank { null },
            defaultBrand = product.brand.ifBlank { null },
            onAddCatalogTag = onAddCatalogTag,
            onDeleteCatalogTag = onDeleteCatalogTag,
            onDismiss = { showEditDialog = false },
            onSave = { saved ->
                onSaveProduct(saved)
                showEditDialog = false
            }
        )
    }

    if (showDeleteConfirm && product != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("পণ্য মুছে ফেলবেন?") },
            text = { Text("\"${product.name}\" স্থায়ীভাবে মুছে ফেলা হবে।") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteProduct(product)
                        onBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger),
                    modifier = Modifier.testTag("confirm_delete_product_btn")
                ) { Text("হ্যাঁ, মুছুন") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("বাতিল") }
            }
        )
    }
}

@Composable
private fun ManageProductStockDialog(
    product: ProductEntity,
    onDismiss: () -> Unit,
    onAddStock: (qty: Double, unitCost: Double, note: String) -> Unit,
    onDirectUpdate: (ProductEntity) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var addQtyStr by remember { mutableStateOf("") }
    var addCostStr by remember { mutableStateOf(formatDetailEditableNumber(product.purchasePrice)) }
    var addNote by remember { mutableStateOf("নতুন পাওয়া") }

    var directPurchaseStr by remember { mutableStateOf(formatDetailEditableNumber(product.purchasePrice)) }
    var directSellingStr by remember { mutableStateOf(formatDetailEditableNumber(product.sellingPrice)) }
    var directStockStr by remember { mutableStateOf(formatDetailEditableNumber(product.stock)) }
    var directDetails by remember { mutableStateOf(product.details) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("স্টক ম্যানেজ করুন") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("স্টক যোগ করুন") }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("সরাসরি আপডেট") }
                    )
                }

                if (selectedTab == 0) {
                    OutlinedTextField(
                        value = addQtyStr,
                        onValueChange = { addQtyStr = it },
                        label = { Text("যোগ করার পরিমাণ (${product.stockUnit}) *") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().testTag("manage_add_qty_input")
                    )
                    OutlinedTextField(
                        value = addCostStr,
                        onValueChange = { addCostStr = it },
                        label = { Text("ক্রয় মূল্য (৳)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = addNote,
                        onValueChange = { addNote = it },
                        label = { Text("বিবরণ / নোট") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = directStockStr,
                        onValueChange = { directStockStr = it },
                        label = { Text("বর্তমান স্টক (${product.stockUnit})") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().testTag("manage_direct_stock_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = directPurchaseStr,
                            onValueChange = { directPurchaseStr = it },
                            label = { Text("ক্রয় মূল্য (৳)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = directSellingStr,
                            onValueChange = { directSellingStr = it },
                            label = { Text("বিক্রয় মূল্য (৳)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = directDetails,
                        onValueChange = { directDetails = it },
                        label = { Text("পণ্যের বিবরণ") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            if (selectedTab == 0) {
                val qty = BengaliFormat.parseAmount(addQtyStr)
                Button(
                    onClick = {
                        onAddStock(
                            qty,
                            BengaliFormat.parseAmount(addCostStr),
                            addNote.trim().ifBlank { "নতুন পাওয়া" }
                        )
                    },
                    enabled = qty > 0.0,
                    modifier = Modifier.testTag("confirm_manage_stock_btn")
                ) { Text("স্টক যোগ করুন") }
            } else {
                Button(
                    onClick = {
                        onDirectUpdate(
                            product.copy(
                                purchasePrice = BengaliFormat.parseAmount(directPurchaseStr),
                                sellingPrice = BengaliFormat.parseAmount(directSellingStr),
                                stock = BengaliFormat.parseAmount(directStockStr),
                                details = directDetails.trim()
                            )
                        )
                    },
                    modifier = Modifier.testTag("confirm_manage_stock_btn")
                ) { Text("আপডেট করুন") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বাতিল") }
        }
    )
}
