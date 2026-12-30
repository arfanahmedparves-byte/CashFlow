package com.example.ui.screens

import android.util.Base64
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.CatalogTagEntity
import com.example.data.local.ProductEntity
import com.example.data.local.PurchaseEntity
import com.example.data.local.SaleEntity
import com.example.ui.components.DragonSubTopBar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SmoothReveal
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import com.example.util.ProductCostParser
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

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
    var detailsAnimKey by remember(product?.id, product?.details) { mutableIntStateOf(0) }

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

        val unitLabel = product.stockUnit.ifBlank { "পিস" }
        val costSummary = remember(product.details) {
            ProductCostParser.parse(product.details)
        }
        val parsedDetails = costSummary.lines
        val materialCostItems = remember(parsedDetails) {
            parsedDetails.filterIsInstance<ProductCostParser.Line.KeyValue>()
                .filter { it.costAmount != null }
        }
        val otherDetailLines = remember(parsedDetails) {
            parsedDetails.filterNot { it is ProductCostParser.Line.KeyValue && it.costAmount != null }
        }
        val notedTotalCost = costSummary.totalCost
        val hasNotedCost = costSummary.hasAutoCost
        val displayPurchasePrice = if (hasNotedCost) notedTotalCost else product.purchasePrice
        val profitPerUnit = product.sellingPrice - displayPurchasePrice
        val profitPercent = if (displayPurchasePrice > 0.005) {
            ((profitPerUnit / displayPurchasePrice) * 100.0).roundToInt()
        } else null

        val detailPhotoModel: Any? = remember(product.photoPath, product.photoData) {
            when {
                product.photoPath.isNotBlank() && File(product.photoPath).exists() -> File(product.photoPath)
                product.photoData.isNotBlank() -> runCatching {
                    Base64.decode(product.photoData, Base64.DEFAULT)
                }.getOrNull()
                else -> null
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Smart Hero Card: Photo, Name, Badges & Purchase/Selling Price
            item(key = "hero_card") {
                SmoothReveal(index = 0) {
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
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = ext.subtleSurface,
                                    border = BorderStroke(1.dp, ext.cardBorder),
                                    modifier = Modifier.size(68.dp)
                                ) {
                                    if (detailPhotoModel != null) {
                                        AsyncImage(
                                            model = detailPhotoModel,
                                            contentDescription = product.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Outlined.Inventory2,
                                                contentDescription = product.name,
                                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                                modifier = Modifier.size(30.dp)
                                            )
                                        }
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = product.name,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (product.category.isNotBlank()) {
                                            DetailPillBadge(
                                                text = product.category,
                                                bg = ext.subtleSurface,
                                                fg = MaterialTheme.colorScheme.onSurface,
                                                border = ext.cardBorder
                                            )
                                        }
                                        if (product.brand.isNotBlank()) {
                                            DetailPillBadge(
                                                text = product.brand,
                                                bg = ext.subtleSurface,
                                                fg = ext.mutedText,
                                                border = ext.cardBorder
                                            )
                                        }
                                    }
                                }
                            }

                            // Unlimited Availability Strip
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ext.successBg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("product_unlimited_badge")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AllInclusive,
                                        contentDescription = "আনলিমিটেড স্টক",
                                        tint = ext.success,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "আনলিমিটেড স্টক • সর্বদা বিক্রির জন্য উপলব্ধ",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ext.success
                                    )
                                }
                            }

                            // Crisp 2-column Price Comparison: Purchase vs Selling
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = ext.subtleSurface,
                                    border = BorderStroke(1.dp, ext.cardBorder),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.ShoppingCart,
                                                contentDescription = null,
                                                tint = ext.mutedText,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = "ক্রয়মূল্য",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = ext.mutedText
                                            )
                                        }
                                        Text(
                                            text = BengaliFormat.formatTaka(displayPurchasePrice),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (hasNotedCost) "কস্ট নোট থেকে অটো" else "প্রতি $unitLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (hasNotedCost) MaterialTheme.colorScheme.primary else ext.mutedText
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Sell,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = "বিক্রয়মূল্য",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Text(
                                            text = BengaliFormat.formatTaka(product.sellingPrice),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "প্রতি $unitLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                                        )
                                    }
                                }
                            }

                            // Profit & Wholesale strip
                            if (displayPurchasePrice > 0.005 || product.wholesalePrice > 0.005) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (displayPurchasePrice > 0.005) {
                                        val isPositive = profitPerUnit >= 0.0
                                        val label = if (isPositive) "প্রতি $unitLabel লাভ:" else "প্রতি $unitLabel লোকসান:"
                                        val pctText = if (profitPercent != null) " (${BengaliFormat.toBengaliDigits(profitPercent)}%)" else ""
                                        Text(
                                            text = "$label ${BengaliFormat.formatTaka(abs(profitPerUnit))}$pctText",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isPositive) ext.success else ext.danger
                                        )
                                    }
                                    if (product.wholesalePrice > 0.005) {
                                        Text(
                                            text = "পাইকারি: ${BengaliFormat.formatTaka(product.wholesalePrice)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = ext.mutedText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Animated Detailed Description & Production Cost Breakdown Card
            item(key = "details_card") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.cardBorder),
                    shadowElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_details_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Outlined.ReceiptLong,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = "পণ্যের বিবরণ ও উৎপাদন খরচ",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (parsedDetails.isNotEmpty()) {
                                        val countLabel = if (materialCostItems.isNotEmpty()) {
                                            "${BengaliFormat.toBengaliDigits(materialCostItems.size)}টি ম্যাটেরিয়ালস" +
                                                if (otherDetailLines.isNotEmpty()) " • ${BengaliFormat.toBengaliDigits(otherDetailLines.size)}টি নোট" else ""
                                        } else {
                                            "মোট ${BengaliFormat.toBengaliDigits(parsedDetails.size)} লাইন নোট"
                                        }
                                        Text(
                                            text = countLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.mutedText
                                        )
                                    }
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (parsedDetails.isNotEmpty()) {
                                    IconButton(
                                        onClick = { detailsAnimKey++ },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("product_details_replay_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Replay,
                                            contentDescription = "এনিমেশন আবার দেখুন",
                                            tint = ext.mutedText,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = { showEditDialog = true },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("product_edit_details_btn")
                                ) {
                                    Text(
                                        text = if (parsedDetails.isEmpty()) "যোগ করুন" else "এডিট",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = ext.cardBorder)

                        if (parsedDetails.isEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ext.subtleSurface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.EditNote,
                                        contentDescription = null,
                                        tint = ext.mutedText,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Text(
                                        text = "এখনো বিস্তারিত বিবরণ বা উৎপাদন খরচ লেখা হয়নি",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = "ওপরে \"যোগ করুন\" বাটনে চাপ দিয়ে আইটেম নাম, পরিমাণ ও মূল্য দিন — এখানে প্রতি লাইনে ধারাবাহিকভাবে দেখাবে।",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.mutedText,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            key(product.id, product.details, detailsAnimKey) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (materialCostItems.isNotEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(1.dp, ext.cardBorder),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("product_material_table")
                                        ) {
                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                // Sequential 3-column header: ম্যাটেরিয়ালস নাম | পরিমাণ | টাকা
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "ম্যাটেরিয়ালস নাম",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.weight(1.35f)
                                                    )
                                                    Text(
                                                        text = "পরিমাণ",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        textAlign = TextAlign.Center,
                                                        modifier = Modifier.weight(0.85f)
                                                    )
                                                    Text(
                                                        text = "টাকা",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        textAlign = TextAlign.End,
                                                        modifier = Modifier.weight(0.8f)
                                                    )
                                                }
                                                HorizontalDivider(color = ext.cardBorder)

                                                materialCostItems.forEachIndexed { idx, item ->
                                                    if (idx > 0) {
                                                        HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.65f))
                                                    }
                                                    AnimatedMaterialCostRow(
                                                        item = item,
                                                        index = idx
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (hasNotedCost) {
                                        val estNet = product.sellingPrice - notedTotalCost
                                        val summaryDelay = ((materialCostItems.size * 110) + 100).coerceAtMost(1650)
                                        AnimatedRevealContainer(delayMs = summaryDelay) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                                border = BorderStroke(
                                                    1.dp,
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("product_noted_cost_summary")
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "মোট উৎপাদন খরচ",
                                                            style = MaterialTheme.typography.labelLarge,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                        Text(
                                                            text = BengaliFormat.formatTaka(notedTotalCost),
                                                            style = MaterialTheme.typography.titleMedium,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                    }
                                                    if (product.sellingPrice > 0.005) {
                                                        val positive = estNet >= 0.0
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                text = if (positive) "বিক্রয়মূল্য থেকে আনুমানিক লাভ" else "বিক্রয়মূল্য থেকে আনুমানিক ঘাটতি",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = ext.mutedText
                                                            )
                                                            Text(
                                                                text = BengaliFormat.formatTaka(abs(estNet)),
                                                                style = MaterialTheme.typography.labelLarge,
                                                                fontWeight = FontWeight.Bold,
                                                                color = if (positive) ext.success else ext.danger
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (otherDetailLines.isNotEmpty()) {
                                        val baseIndex = materialCostItems.size + if (hasNotedCost) 1 else 0
                                        otherDetailLines.forEachIndexed { idx, line ->
                                            AnimatedDetailLineRow(
                                                line = line,
                                                index = baseIndex + idx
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
private fun AnimatedRevealContainer(
    delayMs: Int,
    content: @Composable () -> Unit
) {
    val alphaAnim = remember { Animatable(0f) }
    val offsetYAnim = remember { Animatable(24f) }
    val scaleAnim = remember { Animatable(0.97f) }

    LaunchedEffect(Unit) {
        if (delayMs > 0) delay(delayMs.toLong())
        launch {
            alphaAnim.animateTo(1f, tween(durationMillis = 460, easing = FastOutSlowInEasing))
        }
        launch {
            offsetYAnim.animateTo(0f, tween(durationMillis = 460, easing = FastOutSlowInEasing))
        }
        launch {
            scaleAnim.animateTo(1f, tween(durationMillis = 460, easing = FastOutSlowInEasing))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = alphaAnim.value
                translationY = offsetYAnim.value
                scaleX = scaleAnim.value
                scaleY = scaleAnim.value
            }
    ) {
        content()
    }
}

@Composable
private fun AnimatedMaterialCostRow(
    item: ProductCostParser.Line.KeyValue,
    index: Int
) {
    val ext = LocalDragonColors.current
    val staggerMs = (index * 110).coerceAtMost(1540)
    val rowBg = if (index % 2 == 1) ext.subtleSurface.copy(alpha = 0.45f) else Color.Transparent

    AnimatedRevealContainer(delayMs = staggerMs) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(rowBg)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${BengaliFormat.toBengaliDigits(index + 1)}. ${item.label}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1.35f)
                    .padding(end = 6.dp)
            )
            Text(
                text = item.quantity.ifBlank { "—" },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = if (item.quantity.isBlank()) ext.mutedText else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(0.85f)
                    .padding(horizontal = 4.dp)
            )
            Text(
                text = item.costAmount?.let { BengaliFormat.formatTaka(it) } ?: item.value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(0.8f)
            )
        }
    }
}

@Composable
private fun AnimatedDetailLineRow(
    line: ProductCostParser.Line,
    index: Int
) {
    val ext = LocalDragonColors.current
    val staggerMs = (index * 120).coerceAtMost(1560)

    AnimatedRevealContainer(delayMs = staggerMs) {
        when (line) {
            is ProductCostParser.Line.KeyValue -> {
                val isCost = line.costAmount != null
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ext.subtleSurface.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, ext.cardBorder.copy(alpha = 0.75f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isCost) MaterialTheme.colorScheme.primary
                                        else ext.mutedText.copy(alpha = 0.6f)
                                    )
                            )
                            Text(
                                text = line.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        if (isCost) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            ) {
                                Text(
                                    text = line.value,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        } else {
                            Text(
                                text = line.value,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.End
                            )
                        }
                    }
                }
            }

            is ProductCostParser.Line.Note -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                    )
                    Text(
                        text = line.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailPillBadge(
    text: String,
    bg: Color,
    fg: Color,
    border: Color
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        border = BorderStroke(1.dp, border)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}
