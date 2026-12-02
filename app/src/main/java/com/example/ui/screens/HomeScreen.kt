package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.CustomerEntity
import com.example.data.local.ShopSettings
import com.example.ui.components.DragonCard
import com.example.ui.components.SmoothReveal
import com.example.ui.navigation.Routes
import com.example.ui.theme.LocalDragonColors
import com.example.ui.viewmodel.DashboardSummary
import com.example.util.BengaliFormat
import com.example.util.LocalAppStrings
import java.io.File

private data class ModuleTile(
    val title: String,
    val icon: ImageVector,
    val route: String,
    val tint: Color
)

@Composable
fun HomeScreen(
    settings: ShopSettings,
    summary: DashboardSummary,
    customers: List<CustomerEntity>,
    searchQuery: String,
    isSyncing: Boolean,
    onSearchChange: (String) -> Unit,
    onOpenDrawer: () -> Unit,
    onSyncClick: () -> Unit,
    onNotificationsClick: () -> Unit,
    onQuickEntryClick: () -> Unit,
    onNavigate: (String) -> Unit,
    onOpenCustomerLedger: (Long) -> Unit
) {
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current
    val context = LocalContext.current

    val filteredCustomers = remember(customers, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) customers
        else customers.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.phone.contains(q, ignoreCase = true) ||
                BengaliFormat.toBengaliDigits(it.phone).contains(q)
        }
    }

    val modules = remember(s) {
        listOf(
            ModuleTile(s.modCustomers, Icons.Filled.People, Routes.CUSTOMERS, Color(0xFFC44D66)),
            ModuleTile(s.modSuppliers, Icons.Filled.Store, Routes.SUPPLIERS, Color(0xFF9333EA)),
            ModuleTile(s.modProducts, Icons.Filled.Inventory2, Routes.PRODUCTS, Color(0xFF0D9488)),
            ModuleTile(s.modSales, Icons.Filled.PointOfSale, Routes.POS_SALE, Color(0xFF16A34A)),
            ModuleTile(s.modOrders, Icons.Filled.ShoppingBag, Routes.ORDERS, Color(0xFFD97706)),
            ModuleTile(s.modPurchase, Icons.Filled.AddShoppingCart, Routes.PURCHASE, Color(0xFF2563EB)),
            ModuleTile(s.modAdvance, Icons.Filled.MonetizationOn, Routes.STAFF_ADVANCE, Color(0xFFDC2626)),
            ModuleTile(s.modCatalog, Icons.Filled.Category, Routes.CATALOG, Color(0xFF7C3AED)),
            ModuleTile(s.modDelivered, Icons.Filled.CheckCircle, Routes.DELIVERED_ORDERS, Color(0xFF059669)),
            ModuleTile(s.modMonthlyOrders, Icons.Filled.CalendarMonth, Routes.MONTHLY_ORDERS, Color(0xFFDB2777)),
            ModuleTile(s.modStaff, Icons.Filled.Badge, Routes.STAFF, Color(0xFF4F46E5)),
            ModuleTile(s.modStatement, Icons.Filled.Assessment, Routes.CASHBOX, Color(0xFF0284C7)),
            ModuleTile(s.modDueCollection, Icons.Filled.Payments, Routes.HISAB_PAY, Color(0xFFCA8A04)),
            ModuleTile(s.modPrinter, Icons.Filled.Print, Routes.printer(), Color(0xFF475569)),
            ModuleTile(s.modCalculator, Icons.Filled.Calculate, Routes.CALCULATOR, Color(0xFFA93750)),
            ModuleTile(s.modAiAgent, Icons.Filled.AutoAwesome, Routes.AI_AGENT, Color(0xFF7C3AED))
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // 1. Top Header + Summary Strip
        item {
            val headerShape = RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(headerShape)
            ) {
                if (ext.hasHeaderPhoto && !ext.themePhotoPath.isNullOrBlank()) {
                    AsyncImage(
                        model = File(ext.themePhotoPath),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                }
                val gradAlpha = if (ext.hasHeaderPhoto) 0.72f else 1f
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    ext.headerGradientStart.copy(alpha = gradAlpha),
                                    ext.headerGradientMid.copy(alpha = gradAlpha),
                                    ext.headerGradientEnd.copy(alpha = gradAlpha)
                                )
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onOpenDrawer,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("menu_button")
                    ) {
                        Icon(Icons.Filled.Menu, contentDescription = "মেনু", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(
                            text = settings.shopName,
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${s.homeSubtitlePrefix} • ${s.syncLabel} ${BengaliFormat.formatTime(settings.lastSyncMillis)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = { onNavigate(Routes.THEME_SETTINGS) },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("home_theme_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Palette,
                            contentDescription = s.themeCustomize,
                            tint = Color.White
                        )
                    }
                    SyncHeaderIconButton(
                        isSyncing = isSyncing,
                        onClick = onSyncClick
                    )
                    BadgedBox(
                        badge = {
                            if (summary.unreadNotificationsCount > 0) {
                                Badge(containerColor = Color(0xFFFFD166), contentColor = Color(0xFF3D1721)) {
                                    Text(BengaliFormat.toBengaliDigits(summary.unreadNotificationsCount))
                                }
                            }
                        }
                    ) {
                        IconButton(
                            onClick = onNotificationsClick,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("notification_button")
                        ) {
                            Icon(Icons.Filled.Notifications, contentDescription = "Notifications", tint = Color.White)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                SmoothReveal(index = 0) {
                    Column {
                        Text(
                            text = s.overviewTitle,
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        Spacer(Modifier.height(8.dp))

                        // 4-Column Summary Strip
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                    SummaryMiniCard(
                        label = s.customerLabel,
                        value = listOf(BengaliFormat.toBengaliDigits(summary.customerCount), s.personSuffix)
                            .filter { it.isNotBlank() }.joinToString(" "),
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMiniCard(
                        label = s.creditSales,
                        value = BengaliFormat.formatTaka(summary.totalCreditSales),
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMiniCard(
                        label = s.cashSales,
                        value = BengaliFormat.formatTaka(summary.totalCashSales),
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMiniCard(
                        label = s.collectionLabel,
                        value = BengaliFormat.formatTaka(summary.totalCollections),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(10.dp))

                // 2-Column Live Payable / Receivable Cards
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                        color = Color.White.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFFFFD6A5).copy(alpha = 0.25f),
                                modifier = Modifier.size(32.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Filled.ArrowUpward,
                                        contentDescription = null,
                                        tint = Color(0xFFFFE0B2),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(s.totalPayable, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
                                Text(
                                    BengaliFormat.formatTaka(summary.totalPayable),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                        color = Color.White.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFFB9FBC0).copy(alpha = 0.25f),
                                modifier = Modifier.size(32.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Filled.ArrowDownward,
                                        contentDescription = null,
                                        tint = Color(0xFFD8F3DC),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(s.totalReceivable, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
                                Text(
                                    BengaliFormat.formatTaka(summary.totalReceivable),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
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

        // 2. 3 Quick Action Buttons
        item {
            SmoothReveal(index = 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onNavigate(Routes.POS_SALE) },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("quick_sale_btn"),
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Filled.PointOfSale, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.saleBtn, maxLines = 1)
                }
                FilledTonalButton(
                    onClick = { onNavigate(Routes.PURCHASE) },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("quick_purchase_btn"),
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Filled.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.purchaseBtn, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onQuickEntryClick,
                    modifier = Modifier.weight(1.15f).height(48.dp).testTag("quick_entry_btn"),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(s.quickEntryBtn, maxLines = 1)
                }
            }
            }
        }

        // 3. 16-Module 4-Column Icon Grid
        item {
            SmoothReveal(index = 2) {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(
                    text = s.businessModulesTitle,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
                DragonCard {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        modules.chunked(4).forEachIndexed { rowIdx, rowItems ->
                            SmoothReveal(index = 2 + rowIdx) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    rowItems.forEach { tile ->
                                        ModuleGridItem(
                                            tile = tile,
                                            modifier = Modifier.weight(1f),
                                            onClick = { onNavigate(tile.route) }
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

        // 4. Customer Search Bar + Quick Ledger / Call List
        item {
            SmoothReveal(index = 3) {
            Column(modifier = Modifier.padding(horizontal = 16.dp).padding(top = 18.dp, bottom = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(s.customerLedgerAndCall, style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { onNavigate(Routes.CUSTOMERS) }) {
                        Text("${s.seeAll} (${BengaliFormat.toBengaliDigits(customers.size)})")
                    }
                }
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text(s.searchCustomerPlaceholder) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Filled.Clear, contentDescription = s.clear)
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_customer_search")
                )
            }
            }
        }

        if (filteredCustomers.isEmpty()) {
            item {
                SmoothReveal(index = 4) {
                DragonCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(s.noCustomerFound, color = ext.mutedText)
                    }
                }
                }
            }
        } else {
            itemsIndexed(filteredCustomers.take(8), key = { _, c -> c.id }) { idx, customer ->
                SmoothReveal(index = (idx + 4).coerceAtMost(9)) {
                DragonCard(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    onClick = { onOpenCustomerLedger(customer.id) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = customer.name.take(1),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                customer.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                BengaliFormat.toEnglishDigits(customer.phone),
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.mutedText
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            val bal = customer.currentBalance
                            val (label, color) = when {
                                bal > 0.005 -> "${s.dueLabel} ${BengaliFormat.formatTaka(bal)}" to ext.danger
                                bal < -0.005 -> "${s.advanceLabel} ${BengaliFormat.formatTaka(-bal)}" to ext.success
                                else -> s.paidLabel to ext.success
                            }
                            Text(label, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(4.dp))
                        IconButton(
                            onClick = {
                                val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${customer.phone}"))
                                context.startActivity(dialIntent)
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                Icons.Filled.Call,
                                contentDescription = "কল করুন",
                                tint = ext.success,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        FilledTonalIconButton(
                            onClick = { onOpenCustomerLedger(customer.id) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                Icons.Outlined.MenuBook,
                                contentDescription = "খাতা খুলুন",
                                modifier = Modifier.size(18.dp)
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
private fun SummaryMiniCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = 0.18f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.88f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ModuleGridItem(
    tile: ModuleTile,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = tile.tint.copy(alpha = 0.13f),
            modifier = Modifier.size(46.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = tile.icon,
                    contentDescription = tile.title,
                    tint = tile.tint,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = tile.title,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 13.sp
        )
    }
}

@Composable
private fun SyncHeaderIconButton(
    isSyncing: Boolean,
    onClick: () -> Unit
) {
    val angle = if (isSyncing) {
        val infiniteTransition = rememberInfiniteTransition(label = "sync_spin")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "sync_angle"
        ).value
    } else {
        0f
    }
    IconButton(
        onClick = onClick,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("sync_button")
    ) {
        Icon(
            imageVector = Icons.Filled.Sync,
            contentDescription = "সিঙ্ক / রিফ্রেশ",
            tint = Color.White,
            modifier = if (isSyncing) Modifier.rotate(angle) else Modifier
        )
    }
}
