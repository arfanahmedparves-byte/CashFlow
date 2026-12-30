package com.example.ui.screens

import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.local.CatalogTagEntity
import com.example.data.local.ProductEntity
import com.example.data.local.PurchaseEntity
import com.example.data.local.SupplierEntity
import com.example.ui.components.DragonCard
import com.example.ui.components.DragonSubTopBar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.rememberPersistentLazyListState
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import com.example.util.ImageUtils
import com.example.util.LocalAppStrings
import com.example.util.ProductCostParser
import com.example.util.SmartSearch
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToLong

private fun formatEditableNumber(value: Double): String {
    if (value == 0.0) return ""
    val rounded = (value * 100.0).roundToLong() / 100.0
    val whole = rounded.toLong()
    return if (rounded == whole.toDouble()) whole.toString() else rounded.toString()
}

@Composable
fun ProductsScreen(
    products: List<ProductEntity>,
    catalogTags: List<CatalogTagEntity>,
    onBack: () -> Unit,
    onOpenProductDetail: (Long) -> Unit,
    onSaveProduct: (ProductEntity) -> Unit,
    onDeleteProduct: (ProductEntity) -> Unit,
    onAddCatalogTag: (kind: String, name: String) -> Unit,
    onDeleteCatalogTag: (id: Long) -> Unit
) {
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current
    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedBrand by rememberSaveable { mutableStateOf<String?>(null) }
    val productsListState = rememberPersistentLazyListState(
        key = "products_${selectedCategory ?: "ALL"}_${selectedBrand ?: "ALL"}_${if (query.isBlank()) "base" else "search"}"
    )
    var showEditor by remember { mutableStateOf(false) }
    var managerInitialTab by remember { mutableStateOf<Int?>(null) } // 0=CATEGORY, 1=BRAND, 2=UNIT

    val availableCategories = remember(catalogTags, products) {
        (catalogTags.filter { it.kind == "CATEGORY" }.map { it.name } + products.map { it.category })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }
    val availableBrands = remember(catalogTags, products) {
        (catalogTags.filter { it.kind == "BRAND" }.map { it.name } + products.map { it.brand })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }

    LaunchedEffect(availableCategories) {
        if (selectedCategory != null && selectedCategory !in availableCategories) {
            selectedCategory = null
        }
    }
    LaunchedEffect(availableBrands) {
        if (selectedBrand != null && selectedBrand !in availableBrands) {
            selectedBrand = null
        }
    }

    val filtered = remember(products, query, selectedCategory, selectedBrand) {
        val q = query.trim()
        products.filter { p ->
            val matchesQuery = SmartSearch.matches(q, p.name, p.brand, p.category, p.details, p.barcode)
            val matchesCat = selectedCategory == null || p.category == selectedCategory
            val matchesBrand = selectedBrand == null || p.brand == selectedBrand
            matchesQuery && matchesCat && matchesBrand
        }
    }

    val uncategorizedLabel = if (s.isEn) "Uncategorized" else "ক্যাটাগরিবিহীন"
    val groupedByCategory = remember(filtered, uncategorizedLabel) {
        filtered
            .groupBy { it.category.trim().ifBlank { uncategorizedLabel } }
            .toList()
            .sortedBy { (cat, _) -> if (cat == uncategorizedLabel) "\uFFFF" else cat }
    }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = s.productsTitle,
                subtitle = if (s.isEn) {
                    "Total ${products.size} products"
                } else {
                    "মোট ${BengaliFormat.toBengaliDigits(products.size)}টি পণ্য"
                },
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = { managerInitialTab = 0 },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("manage_tags_top_btn")
                    ) {
                        Icon(
                            Icons.Outlined.Category,
                            contentDescription = s.addDeleteCategory,
                            tint = Color.White
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showEditor = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(s.newProduct) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                modifier = Modifier.testTag("add_product_fab")
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(s.searchProductsHint) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Clear, contentDescription = s.clear)
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )

                // Quick Category & Brand Management Bar (Add / Delete)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { managerInitialTab = 0 },
                        modifier = Modifier.weight(1f).height(40.dp).testTag("manage_categories_btn"),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Outlined.Category, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "${s.categoryLabel} (${BengaliFormat.toBengaliDigits(availableCategories.size)})",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalButton(
                        onClick = { managerInitialTab = 1 },
                        modifier = Modifier.weight(1f).height(40.dp).testTag("manage_brands_btn"),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Outlined.Sell, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "${s.brandLabel} (${BengaliFormat.toBengaliDigits(availableBrands.size)})",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Category Filter Chips
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text(s.allCategories) }
                    )
                }
                items(availableCategories) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                        label = { Text(cat) }
                    )
                }
                item {
                    AssistChip(
                        onClick = { managerInitialTab = 0 },
                        leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(s.addDeleteCategory) }
                    )
                }
            }

            // Brand Filter Chips
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedBrand == null,
                        onClick = { selectedBrand = null },
                        label = { Text(s.allBrands) }
                    )
                }
                items(availableBrands) { br ->
                    FilterChip(
                        selected = selectedBrand == br,
                        onClick = { selectedBrand = if (selectedBrand == br) null else br },
                        label = { Text(br) }
                    )
                }
                item {
                    AssistChip(
                        onClick = { managerInitialTab = 1 },
                        leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(s.addDeleteBrand) }
                    )
                }
            }

            if (selectedCategory != null || selectedBrand != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val activeParts = buildList {
                            if (selectedCategory != null) add("${s.categoryLabel}: $selectedCategory")
                            if (selectedBrand != null) add("${s.brandLabel}: $selectedBrand")
                        }.joinToString(" • ")
                        Text(
                            text = "$activeParts (${BengaliFormat.toBengaliDigits(filtered.size)})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        TextButton(
                            onClick = {
                                selectedCategory = null
                                selectedBrand = null
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text(s.seeAll)
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Outlined.Inventory2,
                    title = s.noProductFound,
                    subtitle = if (products.isEmpty()) {
                        if (s.isEn) "Tap \"${s.newProduct}\" below to add your first product"
                        else "প্রথমে ক্যাটাগরি ও ব্র্যান্ড যোগ করুন বা নিচের \"নতুন পণ্য\" বাটনে চাপ দিন"
                    } else {
                        if (s.isEn) "No products match the selected filter"
                        else "নির্বাচিত ক্যাটাগরি/ব্র্যান্ডে কোনো পণ্য নেই"
                    }
                )
            } else {
                LazyColumn(
                    state = productsListState,
                    contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    groupedByCategory.forEach { (catTitle, catProducts) ->
                        item(key = "header_$catTitle") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp)
                                    .padding(top = 6.dp, bottom = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Outlined.Category,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        catTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    if (s.isEn) "${catProducts.size} items"
                                    else "${BengaliFormat.toBengaliDigits(catProducts.size)}টি পণ্য",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.mutedText
                                )
                            }
                        }

                        val productRows = catProducts.chunked(4)
                        itemsIndexed(
                            items = productRows,
                            key = { rowIdx, row -> "${catTitle}_row_${rowIdx}_${row.first().id}" }
                        ) { _, rowProducts ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowProducts.forEach { p ->
                                    ProductItemCard(
                                        product = p,
                                        onClick = { onOpenProductDetail(p.id) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                }
                                repeat(4 - rowProducts.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        ProductEditorDialog(
            existing = null,
            catalogTags = catalogTags,
            products = products,
            defaultCategory = selectedCategory,
            defaultBrand = selectedBrand,
            onAddCatalogTag = onAddCatalogTag,
            onDeleteCatalogTag = onDeleteCatalogTag,
            onDismiss = { showEditor = false },
            onSave = { saved ->
                onSaveProduct(saved)
                if (selectedCategory != null && saved.category != selectedCategory) {
                    selectedCategory = saved.category.ifBlank { null }
                }
                if (selectedBrand != null && saved.brand != selectedBrand) {
                    selectedBrand = saved.brand.ifBlank { null }
                }
                showEditor = false
            }
        )
    }

    if (managerInitialTab != null) {
        CategoryBrandManagerDialog(
            initialTab = managerInitialTab!!,
            catalogTags = catalogTags,
            products = products,
            onAddTag = onAddCatalogTag,
            onDeleteTag = onDeleteCatalogTag,
            onDismiss = { managerInitialTab = null }
        )
    }
}

@Composable
private fun ProductItemCard(
    product: ProductEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalDragonColors.current
    val photoModel: Any? = remember(product.photoPath, product.photoData) {
        when {
            product.photoPath.isNotBlank() && File(product.photoPath).exists() -> File(product.photoPath)
            product.photoData.isNotBlank() -> runCatching {
                Base64.decode(product.photoData, Base64.DEFAULT)
            }.getOrNull()
            else -> null
        }
    }

    DragonCard(
        onClick = onClick,
        modifier = modifier.testTag("product_item_card_${product.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(ext.subtleSurface),
                contentAlignment = Alignment.Center
            ) {
                if (photoModel != null) {
                    AsyncImage(
                        model = photoModel,
                        contentDescription = product.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Inventory2,
                        contentDescription = product.name,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = product.name,
                    fontSize = 11.5.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = product.brand.ifBlank { "সাধারণ" },
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    color = ext.mutedText,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text(
                text = BengaliFormat.formatTaka(product.sellingPrice),
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 3.dp)
            )
        }
    }
}

@Composable
private fun CategoryBrandManagerDialog(
    initialTab: Int,
    catalogTags: List<CatalogTagEntity>,
    products: List<ProductEntity>,
    onAddTag: (kind: String, name: String) -> Unit,
    onDeleteTag: (id: Long) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalDragonColors.current
    var selectedTab by remember { mutableIntStateOf(initialTab) }
    var newName by remember { mutableStateOf("") }
    var pendingDeleteTag by remember { mutableStateOf<Pair<CatalogTagEntity, Int>?>(null) }

    val kind = when (selectedTab) {
        0 -> "CATEGORY"
        1 -> "BRAND"
        else -> "UNIT"
    }
    val kindLabel = when (selectedTab) {
        0 -> "ক্যাটাগরি"
        1 -> "ব্র্যান্ড"
        else -> "স্টক ইউনিট"
    }

    val tagsForTab = remember(catalogTags, kind) {
        catalogTags.filter { it.kind == kind }.sortedBy { it.name }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ক্যাটাগরি ও ব্র্যান্ড ম্যানেজ") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("ক্যাটাগরি") })
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("ব্র্যান্ড") })
                    Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("ইউনিট") })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("নতুন $kindLabel নাম") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("manager_tag_input")
                    )
                    Button(
                        onClick = {
                            val trimmed = newName.trim()
                            if (trimmed.isNotEmpty()) {
                                onAddTag(kind, trimmed)
                                newName = ""
                            }
                        },
                        enabled = newName.isNotBlank(),
                        modifier = Modifier.height(52.dp).testTag("manager_add_tag_btn")
                    ) { Text("যোগ") }
                }

                if (tagsForTab.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ext.subtleSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "এখনো কোনো $kindLabel যোগ করা হয়নি। উপরে নাম লিখে \"যোগ\" চাপুন।",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.mutedText,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(tagsForTab, key = { it.id }) { tag ->
                            val usedCount = products.count { p ->
                                when (kind) {
                                    "CATEGORY" -> p.category == tag.name
                                    "BRAND" -> p.brand == tag.name
                                    else -> p.stockUnit == tag.name
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, ext.cardBorder)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(tag.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${BengaliFormat.toBengaliDigits(usedCount)}টি পণ্যে ব্যবহৃত",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.mutedText
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (usedCount > 0) {
                                                pendingDeleteTag = tag to usedCount
                                            } else {
                                                onDeleteTag(tag.id)
                                            }
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = "${tag.name} ডিলিট",
                                            tint = ext.danger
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
            TextButton(onClick = onDismiss) { Text("সম্পন্ন") }
        }
    )

    if (pendingDeleteTag != null) {
        val (tag, count) = pendingDeleteTag!!
        AlertDialog(
            onDismissRequest = { pendingDeleteTag = null },
            title = { Text("\"${tag.name}\" মুছে ফেলবেন?") },
            text = {
                Text("এই $kindLabel ${BengaliFormat.toBengaliDigits(count)}টি পণ্যে যুক্ত আছে। মুছে ফেললে ওই পণ্যগুলো থেকে এটি সরে যাবে।")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteTag(tag.id)
                        pendingDeleteTag = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger)
                ) { Text("হ্যাঁ, মুছুন") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTag = null }) { Text("না") }
            }
        )
    }
}

private data class MaterialCostRow(
    val uid: Long,
    val name: String = "",
    val quantity: String = "",
    val amount: String = ""
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProductEditorDialog(
    existing: ProductEntity?,
    catalogTags: List<CatalogTagEntity>,
    products: List<ProductEntity>,
    defaultCategory: String?,
    defaultBrand: String?,
    onAddCatalogTag: (kind: String, name: String) -> Unit,
    onDeleteCatalogTag: (id: Long) -> Unit,
    onDismiss: () -> Unit,
    onSave: (ProductEntity) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current
    val categoryTags = remember(catalogTags) { catalogTags.filter { it.kind == "CATEGORY" } }
    val brandTags = remember(catalogTags) { catalogTags.filter { it.kind == "BRAND" } }
    val unitTags = remember(catalogTags) { catalogTags.filter { it.kind == "UNIT" } }

    val categories = remember(categoryTags, products) {
        (categoryTags.map { it.name } + products.map { it.category })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }
    val brands = remember(brandTags, products) {
        (brandTags.map { it.name } + products.map { it.brand })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }
    val units = remember(unitTags, products) {
        (unitTags.map { it.name } + products.map { it.stockUnit } + listOf("পিস", "কেজি", "লিটার", "বক্স"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    var name by remember { mutableStateOf(existing?.name ?: "") }
    var category by remember { mutableStateOf(existing?.category ?: defaultCategory ?: categories.firstOrNull() ?: "") }
    var brand by remember { mutableStateOf(existing?.brand ?: defaultBrand ?: brands.firstOrNull() ?: "") }
    var stockUnit by remember { mutableStateOf(existing?.stockUnit ?: units.firstOrNull() ?: "পিস") }
    var purchaseStr by remember { mutableStateOf(existing?.let { formatEditableNumber(it.purchasePrice) } ?: "") }
    var sellingStr by remember { mutableStateOf(existing?.let { formatEditableNumber(it.sellingPrice) } ?: "") }
    var stockStr by remember { mutableStateOf(existing?.let { formatEditableNumber(it.stock) } ?: "") }
    var details by remember { mutableStateOf(existing?.details ?: "") }
    var photoPath by remember { mutableStateOf(existing?.photoPath ?: "") }
    var photoData by remember { mutableStateOf(existing?.photoData ?: "") }
    var isSavingPhoto by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            isSavingPhoto = true
            scope.launch {
                val saved = ImageUtils.compressAndSaveProductImage(context, uri)
                if (!saved.isNullOrBlank()) {
                    photoPath = saved
                    photoData = ""
                }
                isSavingPhoto = false
            }
        }
    }

    val initialParsed = remember {
        ProductCostParser.parse(existing?.details.orEmpty())
    }
    var nextCostRowUid by remember { mutableLongStateOf(1L) }
    val costRows = remember {
        mutableStateListOf<MaterialCostRow>().apply {
            var uid = 1L
            initialParsed.lines.forEach { line ->
                if (line is ProductCostParser.Line.KeyValue && line.costAmount != null) {
                    add(
                        MaterialCostRow(
                            uid = uid++,
                            name = line.label,
                            quantity = line.quantity,
                            amount = formatEditableNumber(line.costAmount)
                        )
                    )
                }
            }
            if (isEmpty() && existing == null) {
                add(MaterialCostRow(uid = uid++))
            }
            nextCostRowUid = uid
        }
    }
    var extraDetails by remember {
        val remaining = initialParsed.lines.mapNotNull { line ->
            when (line) {
                is ProductCostParser.Line.KeyValue -> if (line.costAmount == null) "${line.label}: ${line.value}" else null
                is ProductCostParser.Line.Note -> line.text
            }
        }.joinToString("\n")
        mutableStateOf(remaining)
    }

    var catExpanded by remember { mutableStateOf(false) }
    var brandExpanded by remember { mutableStateOf(false) }
    var unitExpanded by remember { mutableStateOf(false) }
    var newTagKind by remember { mutableStateOf<String?>(null) }
    var newTagInput by remember { mutableStateOf("") }

    val validCostItems = costRows.mapNotNull { row ->
        val lbl = row.name.trim()
        val qty = row.quantity.trim()
        val amt = BengaliFormat.parseAmount(row.amount)
        if (amt > 0.005) Triple(lbl.ifBlank { "অন্যান্য খরচ" }, qty, amt) else null
    }
    val costLineCount = validCostItems.size
    val totalCostSum = validCostItems.sumOf { it.third }
    val hasAutoCost = costLineCount > 0 && totalCostSum > 0.005

    LaunchedEffect(costLineCount, totalCostSum) {
        if (hasAutoCost) {
            purchaseStr = formatEditableNumber(totalCostSum)
        }
    }

    val purchaseVal = BengaliFormat.parseAmount(purchaseStr)
    val sellingVal = BengaliFormat.parseAmount(sellingStr)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 540.dp)
                .heightIn(max = 660.dp)
                .imePadding()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (existing == null) s.addNewProductTitle else s.editProductTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = s.close)
                    }
                }
                HorizontalDivider(color = ext.cardBorder)

                // Scrollable Form Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val previewModel: Any? = remember(photoPath, photoData) {
                        when {
                            photoPath.isNotBlank() && File(photoPath).exists() -> File(photoPath)
                            photoData.isNotBlank() -> runCatching {
                                Base64.decode(photoData, Base64.DEFAULT)
                            }.getOrNull()
                            else -> null
                        }
                    }
                    val hasAnyPhoto = previewModel != null || photoPath.isNotBlank()
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ext.subtleSurface,
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surface),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSavingPhoto) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                } else if (previewModel != null) {
                                    AsyncImage(
                                        model = previewModel,
                                        contentDescription = s.addPhotoLabel,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        Icons.Outlined.AddPhotoAlternate,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (hasAnyPhoto) {
                                        if (s.isEn) "Product photo attached" else "পণ্যের ছবি যুক্ত হয়েছে"
                                    } else {
                                        if (s.isEn) "Product Photo (Optional)" else "পণ্যের ছবি (ঐচ্ছিক)"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilledTonalButton(
                                        onClick = {
                                            photoPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .height(36.dp)
                                            .testTag("pick_product_photo_btn")
                                    ) {
                                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            if (hasAnyPhoto) s.changePhotoLabel else s.addPhotoLabel,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                    if (hasAnyPhoto) {
                                        IconButton(
                                            onClick = {
                                                photoPath = ""
                                                photoData = ""
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.DeleteOutline,
                                                contentDescription = s.delete,
                                                tint = ext.danger,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(s.productNameReq) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("product_name_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ExposedDropdownMenuBox(
                            expanded = catExpanded,
                            onExpandedChange = { catExpanded = !catExpanded },
                            modifier = Modifier.weight(1f)
                        ) {
                            OutlinedTextField(
                                value = category,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(s.categoryLabel) },
                                placeholder = { Text(if (s.isEn) "Select/add category" else "ক্যাটাগরি সিলেক্ট/যোগ করুন") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = catExpanded,
                                onDismissRequest = { catExpanded = false }
                            ) {
                                categories.forEach { cat ->
                                    val tagObj = categoryTags.firstOrNull { it.name == cat }
                                    DropdownMenuItem(
                                        text = { Text(cat) },
                                        trailingIcon = if (tagObj != null) {
                                            {
                                                IconButton(
                                                    onClick = {
                                                        onDeleteCatalogTag(tagObj.id)
                                                        if (category == cat) category = ""
                                                    },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.DeleteOutline,
                                                        contentDescription = "$cat ${s.delete}",
                                                        tint = ext.danger,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        } else null,
                                        onClick = {
                                            category = cat
                                            catExpanded = false
                                        }
                                    )
                                }
                                if (category.isNotBlank()) {
                                    DropdownMenuItem(
                                        text = { Text(if (s.isEn) "None" else "ক্যাটাগরি ছাড়া রাখুন", color = ext.mutedText) },
                                        onClick = {
                                            category = ""
                                            catExpanded = false
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (s.isEn) "+ Add New Category" else "+ নতুন ক্যাটাগরি যোগ করুন",
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    onClick = {
                                        catExpanded = false
                                        newTagKind = "CATEGORY"
                                        newTagInput = ""
                                    }
                                )
                            }
                        }
                        FilledTonalIconButton(
                            onClick = {
                                newTagKind = "CATEGORY"
                                newTagInput = ""
                            }
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = s.add)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ExposedDropdownMenuBox(
                            expanded = brandExpanded,
                            onExpandedChange = { brandExpanded = !brandExpanded },
                            modifier = Modifier.weight(1f)
                        ) {
                            OutlinedTextField(
                                value = brand,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(s.brandLabel) },
                                placeholder = { Text(if (s.isEn) "Select/add brand" else "ব্র্যান্ড সিলেক্ট/যোগ করুন") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = brandExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = brandExpanded,
                                onDismissRequest = { brandExpanded = false }
                            ) {
                                brands.forEach { br ->
                                    val tagObj = brandTags.firstOrNull { it.name == br }
                                    DropdownMenuItem(
                                        text = { Text(br) },
                                        trailingIcon = if (tagObj != null) {
                                            {
                                                IconButton(
                                                    onClick = {
                                                        onDeleteCatalogTag(tagObj.id)
                                                        if (brand == br) brand = ""
                                                    },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.DeleteOutline,
                                                        contentDescription = "$br ${s.delete}",
                                                        tint = ext.danger,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        } else null,
                                        onClick = {
                                            brand = br
                                            brandExpanded = false
                                        }
                                    )
                                }
                                if (brand.isNotBlank()) {
                                    DropdownMenuItem(
                                        text = { Text(if (s.isEn) "None" else "ব্র্যান্ড ছাড়া রাখুন", color = ext.mutedText) },
                                        onClick = {
                                            brand = ""
                                            brandExpanded = false
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (s.isEn) "+ Add New Brand" else "+ নতুন ব্র্যান্ড যোগ করুন",
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    onClick = {
                                        brandExpanded = false
                                        newTagKind = "BRAND"
                                        newTagInput = ""
                                    }
                                )
                            }
                        }
                        FilledTonalIconButton(
                            onClick = {
                                newTagKind = "BRAND"
                                newTagInput = ""
                            }
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = s.add)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ExposedDropdownMenuBox(
                            expanded = unitExpanded,
                            onExpandedChange = { unitExpanded = !unitExpanded },
                            modifier = Modifier.weight(1f)
                        ) {
                            OutlinedTextField(
                                value = stockUnit,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(s.stockUnitLabel) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = unitExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = unitExpanded,
                                onDismissRequest = { unitExpanded = false }
                            ) {
                                units.forEach { u ->
                                    DropdownMenuItem(
                                        text = { Text(u) },
                                        onClick = {
                                            stockUnit = u
                                            unitExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                        FilledTonalIconButton(
                            onClick = {
                                newTagKind = "UNIT"
                                newTagInput = ""
                            }
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = s.add)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = purchaseStr,
                            onValueChange = { purchaseStr = it },
                            label = {
                                Text(
                                    if (hasAutoCost) {
                                        if (s.isEn) "Purchase (Auto)" else "ক্রয়মূল্য (অটো)"
                                    } else s.purchasePriceLabel
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).testTag("product_purchase_price_input")
                        )
                        OutlinedTextField(
                            value = sellingStr,
                            onValueChange = { sellingStr = it },
                            label = { Text(s.sellingPriceLabel) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).testTag("product_selling_price_input")
                        )
                    }
                    if (hasAutoCost) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("product_auto_cost_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Calculate,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (s.isEn) {
                                            "Auto-summed from $costLineCount material items"
                                        } else {
                                            "${BengaliFormat.toBengaliDigits(costLineCount)}টি আইটেম যোগ হয়ে অটো ক্রয়মূল্য"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = BengaliFormat.formatTaka(totalCostSum),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    if (purchaseVal > 0.0 && sellingVal > 0.0) {
                        val profit = sellingVal - purchaseVal
                        Text(
                            text = if (profit >= 0) {
                                if (s.isEn) "Profit per $stockUnit: ${BengaliFormat.formatTaka(profit)}"
                                else "প্রতি $stockUnit সম্ভাব্য লাভ: ${BengaliFormat.formatTaka(profit)}"
                            } else {
                                if (s.isEn) "Loss per $stockUnit: ${BengaliFormat.formatTaka(-profit)}"
                                else "প্রতি $stockUnit লোকসান: ${BengaliFormat.formatTaka(-profit)}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (profit >= 0) ext.success else ext.danger
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ext.successBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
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
                                text = if (s.isEn) "Stock: Unlimited (always available)"
                                else "স্টক অবস্থা: আনলিমিটেড (সর্বদা বিক্রির জন্য উপলব্ধ)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = ext.success
                            )
                        }
                    }

                    // 3-Box Production Cost Entries (Item Name + Quantity + Price) -> auto-saved into details & purchasePrice
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ext.subtleSurface.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("product_cost_boxes_section")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ReceiptLong,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (s.isEn) "Materials & Cost (3 Boxes)"
                                        else "উপাদান ও উৎপাদন খরচ (৩ বক্স)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (hasAutoCost) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primary
                                    ) {
                                        Text(
                                            text = BengaliFormat.formatTaka(totalCostSum),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }

                            costRows.forEachIndexed { idx, row ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, ext.cardBorder.copy(alpha = 0.85f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("cost_row_card_${row.uid}")
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                                modifier = Modifier.size(width = 24.dp, height = 24.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = BengaliFormat.toBengaliDigits(idx + 1),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                            OutlinedTextField(
                                                value = row.name,
                                                onValueChange = { newName ->
                                                    costRows[idx] = row.copy(name = newName)
                                                },
                                                label = { Text(if (s.isEn) "Item Name" else "আইটেম নাম") },
                                                singleLine = true,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("cost_row_label_${row.uid}")
                                            )
                                            IconButton(
                                                onClick = { costRows.removeAt(idx) },
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("cost_row_remove_${row.uid}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Close,
                                                    contentDescription = if (s.isEn) "Remove item" else "আইটেম বাদ দিন",
                                                    tint = ext.danger,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(end = 6.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            OutlinedTextField(
                                                value = row.quantity,
                                                onValueChange = { newQty ->
                                                    costRows[idx] = row.copy(quantity = newQty)
                                                },
                                                label = { Text(if (s.isEn) "Quantity" else "পরিমাণ") },
                                                placeholder = {
                                                    Text(if (s.isEn) "e.g. 2 pcs" else "যেমন: ২ গজ / পিস")
                                                },
                                                singleLine = true,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("cost_row_qty_${row.uid}")
                                            )
                                            OutlinedTextField(
                                                value = row.amount,
                                                onValueChange = { newAmt ->
                                                    costRows[idx] = row.copy(amount = newAmt)
                                                },
                                                label = { Text(if (s.isEn) "Price (৳)" else "মূল্য (৳)") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("cost_row_amount_${row.uid}")
                                            )
                                        }
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    costRows.add(MaterialCostRow(uid = nextCostRowUid++))
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("add_cost_row_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (s.isEn) "Add New Item" else "নতুন আইটেম যোগ করুন",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }

                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val quickLabels = if (s.isEn) {
                                    listOf("Material", "Labor", "Packing", "Transport", "Other")
                                } else {
                                    listOf("উপাদান", "মজুরি", "প্যাকিং", "পরিবহন", "অন্যান্য")
                                }
                                items(quickLabels) { lbl ->
                                    AssistChip(
                                        onClick = {
                                            costRows.add(MaterialCostRow(uid = nextCostRowUid++, name = lbl))
                                        },
                                        label = {
                                            Text(
                                                text = "+ $lbl",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    )
                                }
                            }

                            Text(
                                text = if (s.isEn) "Prices auto-sum to Purchase Price. After saving, each item shows on 1 line in Product Details."
                                else "প্রতিটি আইটেমের মূল্য অটো যোগ হয়ে ক্রয়মূল্য হবে এবং সেভ করলে বিবরণে ১ লাইনে নাম • পরিমাণ • টাকা ধারাবাহিকভাবে দেখাবে।",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.mutedText
                            )
                        }
                    }

                    OutlinedTextField(
                        value = extraDetails,
                        onValueChange = { if (it.length <= 2000) extraDetails = it },
                        label = {
                            Text(
                                if (s.isEn) "Extra Description / Notes (Optional)"
                                else "অতিরিক্ত বিবরণ / নোট (ঐচ্ছিক)"
                            )
                        },
                        placeholder = {
                            Text(
                                if (s.isEn) "Size, weight, quality or other notes..."
                                else "সাইজ, ওজন, মান বা অন্য কোনো তথ্য..."
                            )
                        },
                        singleLine = false,
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("product_details_input")
                    )
                }

                // Pinned Footer (Always Visible Even With Keyboard Open)
                HorizontalDivider(color = ext.cardBorder)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.height(48.dp)
                    ) { Text(s.cancel) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (name.isNotBlank()) {
                                val combinedDetails = buildList {
                                    validCostItems.forEach { (lbl, qty, amt) ->
                                        add(ProductCostParser.formatMaterialLine(lbl, qty, amt))
                                    }
                                    val extraTrim = extraDetails.trim()
                                    if (extraTrim.isNotEmpty()) {
                                        add(extraTrim)
                                    }
                                }.joinToString("\n").take(10000)

                                onSave(
                                    ProductEntity(
                                        id = existing?.id ?: 0L,
                                        name = name.trim(),
                                        category = category.trim(),
                                        brand = brand.trim(),
                                        stockUnit = stockUnit.ifBlank { "পিস" },
                                        purchasePrice = purchaseVal,
                                        sellingPrice = sellingVal,
                                        stock = existing?.stock ?: 0.0,
                                        details = combinedDetails,
                                        photoPath = photoPath,
                                        photoData = photoData,
                                        wholesalePrice = existing?.wholesalePrice ?: 0.0,
                                        barcode = existing?.barcode ?: ""
                                    )
                                )
                            }
                        },
                        enabled = name.isNotBlank() && !isSavingPhoto,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("save_product_btn")
                    ) { Text(s.save) }
                }
            }
        }
    }

    if (newTagKind != null) {
        val label = when (newTagKind) {
            "CATEGORY" -> "নতুন ক্যাটাগরি"
            "BRAND" -> "নতুন ব্র্যান্ড"
            else -> "নতুন স্টক ইউনিট"
        }
        AlertDialog(
            onDismissRequest = { newTagKind = null },
            title = { Text("$label যোগ করুন") },
            text = {
                OutlinedTextField(
                    value = newTagInput,
                    onValueChange = { newTagInput = it },
                    label = { Text("$label নাম *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newTagInput.trim()
                        if (trimmed.isNotEmpty()) {
                            onAddCatalogTag(newTagKind!!, trimmed)
                            when (newTagKind) {
                                "CATEGORY" -> category = trimmed
                                "BRAND" -> brand = trimmed
                                else -> stockUnit = trimmed
                            }
                            newTagKind = null
                        }
                    },
                    enabled = newTagInput.isNotBlank()
                ) { Text("যোগ করুন") }
            },
            dismissButton = {
                TextButton(onClick = { newTagKind = null }) { Text("বাতিল") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseScreen(
    products: List<ProductEntity>,
    suppliers: List<SupplierEntity>,
    purchases: List<PurchaseEntity>,
    onBack: () -> Unit,
    onRecordPurchase: (
        productId: Long,
        quantity: Double,
        unitCost: Double,
        supplierName: String,
        note: String
    ) -> Unit
) {
    val ext = LocalDragonColors.current
    var selectedProduct by remember(products) { mutableStateOf(products.firstOrNull()) }
    var productExpanded by remember { mutableStateOf(false) }
    var qtyStr by remember { mutableStateOf("10") }
    var costStr by remember(selectedProduct) { mutableStateOf(selectedProduct?.purchasePrice?.toString() ?: "") }
    var supplierName by remember { mutableStateOf(suppliers.firstOrNull()?.name ?: "") }
    var note by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = "পণ্য ক্রয় ও স্টক ইন",
                subtitle = "স্টক বৃদ্ধি ও ক্রয় দর আপডেট",
                onBack = onBack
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
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("নতুন ক্রয় এন্ট্রি", style = MaterialTheme.typography.titleMedium)

                        ExposedDropdownMenuBox(
                            expanded = productExpanded,
                            onExpandedChange = { productExpanded = !productExpanded }
                        ) {
                            OutlinedTextField(
                                value = selectedProduct?.let { "${it.name} (${it.stockUnit})" } ?: "পণ্য নির্বাচন করুন",
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("পণ্য") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = productExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = productExpanded,
                                onDismissRequest = { productExpanded = false }
                            ) {
                                products.forEach { p ->
                                    DropdownMenuItem(
                                        text = { Text("${p.name} • ${p.stockUnit}") },
                                        onClick = {
                                            selectedProduct = p
                                            costStr = p.purchasePrice.toString()
                                            productExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = qtyStr,
                                onValueChange = { qtyStr = it },
                                label = { Text("পরিমাণ (${selectedProduct?.stockUnit ?: "পিস"})") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = costStr,
                                onValueChange = { costStr = it },
                                label = { Text("নতুন ক্রয় দর (৳)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        val q = BengaliFormat.parseAmount(qtyStr)
                        val c = BengaliFormat.parseAmount(costStr)
                        Text(
                            "মোট ক্রয় মূল্য: ${BengaliFormat.formatTaka(q * c)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )

                        OutlinedTextField(
                            value = supplierName,
                            onValueChange = { supplierName = it },
                            label = { Text("সাপ্লায়ারের নাম (ঐচ্ছিক)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            label = { Text("নোট / ইনভয়েস নং") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = {
                                val prod = selectedProduct ?: return@Button
                                val qty = BengaliFormat.parseAmount(qtyStr)
                                val cost = BengaliFormat.parseAmount(costStr)
                                if (qty > 0.0) {
                                    onRecordPurchase(prod.id, qty, cost, supplierName, note)
                                    note = ""
                                }
                            },
                            enabled = selectedProduct != null && BengaliFormat.parseAmount(qtyStr) > 0.0,
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Filled.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("ক্রয় সম্পন্ন ও স্টক যোগ করুন")
                        }
                    }
                }
            }

            item {
                Text("সাম্প্রতিক ক্রয়ের তালিকা", style = MaterialTheme.typography.titleMedium)
            }

            if (purchases.isEmpty()) {
                item {
                    EmptyStateView(
                        icon = Icons.Outlined.ShoppingCart,
                        title = "কোনো ক্রয় ইতিহাস নেই",
                        subtitle = "উপর থেকে নতুন ক্রয় এন্ট্রি করুন"
                    )
                }
            } else {
                itemsIndexed(purchases, key = { _, pu -> pu.id }) { _, pu ->
                    DragonCard {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pu.productName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${pu.supplierName.ifBlank { "সরাসরি ক্রয়" }} • ${BengaliFormat.formatDateTime(pu.timestamp)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.mutedText
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "+${BengaliFormat.formatNumber(pu.quantity)} × ${BengaliFormat.formatTaka(pu.unitCost)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.success
                                )
                                Text(
                                    BengaliFormat.formatTaka(pu.totalCost),
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CatalogScreen(
    products: List<ProductEntity>,
    catalogTags: List<CatalogTagEntity>,
    onBack: () -> Unit,
    onAddTag: (kind: String, name: String) -> Unit,
    onDeleteTag: (id: Long) -> Unit
) {
    val ext = LocalDragonColors.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0=ব্র্যান্ড, 1=ক্যাটাগরি, 2=স্টক ইউনিট
    val catalogListState = rememberPersistentLazyListState("catalog_tab_$selectedTab")
    var newTagName by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<Pair<CatalogTagEntity, Int>?>(null) }

    val kind = when (selectedTab) {
        0 -> "BRAND"
        1 -> "CATEGORY"
        else -> "UNIT"
    }
    val kindLabel = when (selectedTab) {
        0 -> "ব্র্যান্ড"
        1 -> "ক্যাটাগরি"
        else -> "স্টক ইউনিট"
    }

    val grouped = remember(products, catalogTags, selectedTab) {
        val tagNames = catalogTags.filter { it.kind == kind }.map { it.name }.filter { it.isNotBlank() }.toMutableSet()
        products.forEach { p ->
            val v = when (selectedTab) {
                0 -> p.brand.trim()
                1 -> p.category.trim()
                else -> p.stockUnit.trim()
            }
            if (v.isNotBlank()) tagNames.add(v)
        }
        tagNames.sorted().map { name ->
            val matching = products.filter { p ->
                when (selectedTab) {
                    0 -> p.brand == name
                    1 -> p.category == name
                    else -> p.stockUnit == name
                }
            }
            val tagEntity = catalogTags.firstOrNull { it.kind == kind && it.name == name }
            Triple(name, matching, tagEntity)
        }
    }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = "ব্র্যান্ড, ক্যাটাগরি ও ইউনিট",
                subtitle = "গ্রুপ অনুযায়ী স্টক ও পণ্যের তালিকা",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("ব্র্যান্ড") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("ক্যাটাগরি") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("স্টক ইউনিট") })
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newTagName,
                    onValueChange = { newTagName = it },
                    label = { Text("নতুন $kindLabel নাম") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (newTagName.isNotBlank()) {
                            onAddTag(kind, newTagName)
                            newTagName = ""
                        }
                    },
                    enabled = newTagName.isNotBlank(),
                    modifier = Modifier.height(52.dp)
                ) { Text("যোগ") }
            }

            if (grouped.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Outlined.Category,
                    title = "কোনো $kindLabel যুক্ত নেই",
                    subtitle = "উপরের বক্সে নাম লিখে \"$kindLabel\" যোগ করুন"
                )
            } else {
                LazyColumn(
                    state = catalogListState,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(grouped, key = { _, g -> g.first }) { _, (tagName, list, tagEntity) ->
                        DragonCard {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(tagName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            "${BengaliFormat.toBengaliDigits(list.size)}টি পণ্য",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    if (tagEntity != null) {
                                        IconButton(
                                            onClick = {
                                                if (list.isNotEmpty()) {
                                                    pendingDelete = tagEntity to list.size
                                                } else {
                                                    onDeleteTag(tagEntity.id)
                                                }
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                Icons.Outlined.DeleteOutline,
                                                contentDescription = "$tagName ডিলিট",
                                                tint = ext.danger
                                            )
                                        }
                                    }
                                }
                                if (list.isNotEmpty()) {
                                    list.forEach { p ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("• ${p.name}", style = MaterialTheme.typography.bodySmall)
                                            Text(
                                                "${BengaliFormat.formatTaka(p.sellingPrice)} / ${p.stockUnit}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = ext.mutedText
                                            )
                                        }
                                    }
                                } else {
                                    Text("এখনো কোনো পণ্য যুক্ত হয়নি", style = MaterialTheme.typography.bodySmall, color = ext.mutedText)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (pendingDelete != null) {
        val (tag, count) = pendingDelete!!
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("\"${tag.name}\" মুছে ফেলবেন?") },
            text = {
                Text("এই $kindLabel ${BengaliFormat.toBengaliDigits(count)}টি পণ্যে যুক্ত আছে। মুছে ফেললে ওই পণ্যগুলো থেকে এটি সরে যাবে।")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteTag(tag.id)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger)
                ) { Text("হ্যাঁ, মুছুন") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("না") }
            }
        )
    }
}
