package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.graphics.luminance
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
import com.example.ui.viewmodel.BackupBadgeState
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
    backupBadgeState: BackupBadgeState = BackupBadgeState.HIDDEN,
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

    var customerFilter by remember { mutableStateOf(0) } // 0=All, 1=Due Only, 2=Highest Due

    val filteredCustomers = remember(customers, searchQuery, customerFilter) {
        val q = searchQuery.trim()
        val searched = if (q.isEmpty()) customers
        else customers.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.phone.contains(q, ignoreCase = true) ||
                BengaliFormat.toBengaliDigits(it.phone).contains(q)
        }
        when (customerFilter) {
            1 -> searched.filter { it.currentBalance > 0.005 }
            2 -> searched.filter { it.currentBalance > 0.005 }.sortedByDescending { it.currentBalance }
            else -> searched
        }
    }

    val modules = remember(s, settings.customModuleOrder) {
        val base = listOf(
            ModuleTile(s.modCustomers, Icons.Filled.People, Routes.CUSTOMERS, Color(0xFFC44D66)),
            ModuleTile(s.modSuppliers, Icons.Filled.Store, Routes.SUPPLIERS, Color(0xFF9333EA)),
            ModuleTile(s.modProducts, Icons.Filled.Inventory2, Routes.PRODUCTS, Color(0xFF0D9488)),
            ModuleTile(s.modSales, Icons.Filled.PointOfSale, Routes.POS_SALE, Color(0xFF16A34A)),
            ModuleTile(s.modOrders, Icons.Filled.ShoppingBag, Routes.ORDERS, Color(0xFFD97706)),
            ModuleTile(s.modPurchase, Icons.Filled.AddShoppingCart, Routes.PURCHASE, Color(0xFF2563EB)),
            ModuleTile(s.modNotes, Icons.Filled.EditNote, Routes.BUSINESS_NOTES, Color(0xFF0EA5E9)),
            ModuleTile(s.modCatalog, Icons.Filled.Category, Routes.CATALOG, Color(0xFF7C3AED)),
            ModuleTile(s.modDelivered, Icons.Filled.CheckCircle, Routes.DELIVERED_ORDERS, Color(0xFF059669)),
            ModuleTile(s.modMonthlyOrders, Icons.Filled.CalendarMonth, Routes.MONTHLY_ORDERS, Color(0xFFDB2777)),
            ModuleTile(s.modStaff, Icons.Filled.Badge, Routes.STAFF, Color(0xFF4F46E5)),
            ModuleTile(s.modStatement, Icons.Filled.Storefront, Routes.MARKET_SCHEDULE, Color(0xFF0284C7)),
            ModuleTile(s.modDueCollection, Icons.Filled.Payments, Routes.HISAB_PAY, Color(0xFFCA8A04)),
            ModuleTile(s.modPrinter, Icons.Filled.Print, Routes.printer(), Color(0xFF475569)),
            ModuleTile(s.modCalculator, Icons.Filled.Calculate, Routes.CALCULATOR, Color(0xFFA93750)),
            ModuleTile(s.modAiAgent, Icons.Filled.AutoAwesome, Routes.AI_AGENT, Color(0xFF7C3AED))
        )
        if (settings.customModuleOrder.isEmpty()) base
        else {
            val rank = settings.customModuleOrder.withIndex().associate { it.value to it.index }
            base.sortedBy { rank[it.route] ?: Int.MAX_VALUE }
        }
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = s.businessModulesTitle,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)
                    )
                    BackupStatusBox(
                        state = backupBadgeState,
                        offlineText = s.backupNotDone,
                        syncingText = s.backupSyncing,
                        successText = s.backupSuccess
                    )
                }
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

        // 3.5. Smart Business Tools Entry Banner
        item {
            SmoothReveal(index = 3) {
                DragonCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 14.dp)
                        .testTag("home_smart_tools_card"),
                    onClick = { onNavigate(Routes.SMART_HUB) },
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = "স্মার্ট বিজনেস টুলস",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "স্মার্ট বিজনেস টুলস",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "ভয়েস এন্ট্রি, AI রসিদ, রিপোর্ট ও ৩০ দিনের রিসাইকেল বিন",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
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

@Composable
private fun BackupStatusBox(
    state: BackupBadgeState,
    offlineText: String,
    syncingText: String,
    successText: String
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var lastVisibleState by remember { mutableStateOf(state) }
    if (state != BackupBadgeState.HIDDEN) {
        lastVisibleState = state
    }

    AnimatedVisibility(
        visible = state != BackupBadgeState.HIDDEN,
        enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.92f, animationSpec = tween(220)),
        exit = fadeOut(tween(280)) + scaleOut(targetScale = 0.92f, animationSpec = tween(280))
    ) {
        AnimatedContent(
            targetState = lastVisibleState,
            transitionSpec = {
                (fadeIn(tween(200)) + scaleIn(initialScale = 0.95f, animationSpec = tween(200)))
                    .togetherWith(fadeOut(tween(150)))
            },
            label = "backup_status_content"
        ) { displayState ->
            val bgColor: Color
            val borderColor: Color
            val contentColor: Color
            val label: String

            when (displayState) {
                BackupBadgeState.OFFLINE -> {
                    bgColor = if (isDark) Color(0xFF451A1F) else Color(0xFFFEE2E2)
                    borderColor = if (isDark) Color(0xFFF87171).copy(alpha = 0.55f) else Color(0xFFDC2626).copy(alpha = 0.45f)
                    contentColor = if (isDark) Color(0xFFFECACA) else Color(0xFF991B1B)
                    label = offlineText
                }
                BackupBadgeState.SYNCING -> {
                    bgColor = MaterialTheme.colorScheme.primaryContainer
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    label = syncingText
                }
                BackupBadgeState.SUCCESS,
                BackupBadgeState.HIDDEN -> {
                    bgColor = if (isDark) Color(0xFF15803D) else Color(0xFF16A34A)
                    borderColor = if (isDark) Color(0xFF4ADE80).copy(alpha = 0.55f) else Color(0xFF15803D)
                    contentColor = Color.White
                    label = successText
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = bgColor,
                border = BorderStroke(0.9.dp, borderColor),
                shadowElevation = if (displayState == BackupBadgeState.SUCCESS) 2.dp else 1.dp,
                modifier = Modifier.testTag("backup_status_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    when (displayState) {
                        BackupBadgeState.OFFLINE -> Icon(
                            imageVector = Icons.Filled.CloudOff,
                            contentDescription = offlineText,
                            tint = contentColor,
                            modifier = Modifier.size(13.dp)
                        )
                        BackupBadgeState.SYNCING -> CircularProgressIndicator(
                            modifier = Modifier.size(11.dp),
                            strokeWidth = 1.6.dp,
                            color = contentColor
                        )
                        BackupBadgeState.SUCCESS,
                        BackupBadgeState.HIDDEN -> Icon(
                            imageVector = Icons.Filled.CloudDone,
                            contentDescription = successText,
                            tint = contentColor,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 14.sp
                        ),
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmartBusinessInsightsCard(
    summary: DashboardSummary,
    onOpenProducts: () -> Unit,
    onOpenOrders: () -> Unit,
    onOpenTopDueCustomer: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    DragonCard(modifier = modifier.testTag("smart_insights_card")) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Insights,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = s.smartInsightsTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDark) 0.35f else 0.55f),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text(
                            text = s.todaySalesLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = BengaliFormat.formatTaka(summary.todaySalesTotal),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ext.success.copy(alpha = if (isDark) 0.16f else 0.10f),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text(
                            text = s.todayCollectionLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = BengaliFormat.formatTaka(summary.todayCollectionTotal),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = ext.success,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            val hasAlerts = summary.lowStockCount > 0 ||
                summary.pendingOrdersCount > 0 ||
                (summary.topDueCustomerId != null && summary.topDueCustomerAmount > 0.005)

            if (hasAlerts) {
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (summary.lowStockCount > 0) {
                        AssistChip(
                            onClick = onOpenProducts,
                            label = {
                                Text(
                                    "${s.lowStockAlertLabel}: ${BengaliFormat.toBengaliDigits(summary.lowStockCount)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.WarningAmber,
                                    contentDescription = null,
                                    tint = Color(0xFFD97706),
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("smart_alert_low_stock")
                        )
                    }
                    if (summary.pendingOrdersCount > 0) {
                        AssistChip(
                            onClick = onOpenOrders,
                            label = {
                                Text(
                                    "${s.pendingOrdersAlertLabel}: ${BengaliFormat.toBengaliDigits(summary.pendingOrdersCount)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.LocalShipping,
                                    contentDescription = null,
                                    tint = Color(0xFF4F46E5),
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("smart_alert_pending_orders")
                        )
                    }
                    val topId = summary.topDueCustomerId
                    if (topId != null && summary.topDueCustomerAmount > 0.005) {
                        AssistChip(
                            onClick = { onOpenTopDueCustomer(topId) },
                            label = {
                                Text(
                                    "${s.topDueLabel}: ${summary.topDueCustomerName.take(12)} (${BengaliFormat.formatTaka(summary.topDueCustomerAmount)})",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.AccountBalanceWallet,
                                    contentDescription = null,
                                    tint = ext.danger,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("smart_alert_top_due")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSpeedChip(
    label: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = tint.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}




