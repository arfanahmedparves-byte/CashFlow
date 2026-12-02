package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.AppNotificationEntity
import com.example.data.local.CustomerEntity
import com.example.data.local.ShopSettings
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import com.example.util.ContactHelper
import com.example.util.ImageUtils
import com.example.util.LocalAppStrings
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar

@Composable
fun DragonSubTopBar(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val ext = LocalDragonColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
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
        Box(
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
                .padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "ফিরে যান",
                    tint = Color.White
                )
            }
            SmoothReveal(index = 0, modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            actions()
        }
        }
    }
}

@Composable
fun DragonCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = LocalDragonColors.current
    val cardModifier = if (onClick != null) {
        modifier.clickable(onClick = onClick)
    } else {
        modifier
    }
    Surface(
        modifier = cardModifier,
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(1.dp, ext.cardBorder),
        tonalElevation = 1.dp
    ) {
        Column(content = content)
    }
}

@Composable
fun SmoothReveal(
    index: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val alpha = remember { Animatable(0f) }
    val offsetY = remember { Animatable(22f) }

    LaunchedEffect(Unit) {
        val delayMs = index.coerceIn(0, 8) * 65L
        if (delayMs > 0L) {
            kotlinx.coroutines.delay(delayMs)
        }
        launch {
            alpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
            )
        }
        launch {
            offsetY.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 520, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
            )
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha.value
            this.translationY = offsetY.value
        }
    ) {
        content()
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val ext = LocalDragonColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = ext.subtleSurface,
            modifier = Modifier.size(68.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = ext.mutedText
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateTimePickerRow(
    timestamp: Long,
    onTimestampChange: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalDragonColors.current
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = { showDatePicker = true },
            modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
            shape = MaterialTheme.shapes.small,
            border = BorderStroke(1.dp, ext.cardBorder)
        ) {
            Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(BengaliFormat.formatDate(timestamp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedButton(
            onClick = { showTimePicker = true },
            modifier = Modifier.weight(0.75f).minimumInteractiveComponentSize(),
            shape = MaterialTheme.shapes.small,
            border = BorderStroke(1.dp, ext.cardBorder)
        ) {
            Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(BengaliFormat.formatTime(timestamp), maxLines = 1)
        }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = timestamp)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val selected = state.selectedDateMillis
                    if (selected != null) {
                        val oldCal = Calendar.getInstance().apply { timeInMillis = timestamp }
                        val newCal = Calendar.getInstance().apply {
                            timeInMillis = selected
                            set(Calendar.HOUR_OF_DAY, oldCal.get(Calendar.HOUR_OF_DAY))
                            set(Calendar.MINUTE, oldCal.get(Calendar.MINUTE))
                        }
                        onTimestampChange(newCal.timeInMillis)
                    }
                    showDatePicker = false
                }) { Text("ঠিক আছে") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("বাতিল") }
            }
        ) {
            DatePicker(state = state)
        }
    }

    if (showTimePicker) {
        val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
        val timeState = rememberTimePickerState(
            initialHour = cal.get(Calendar.HOUR_OF_DAY),
            initialMinute = cal.get(Calendar.MINUTE)
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val updated = Calendar.getInstance().apply {
                        timeInMillis = timestamp
                        set(Calendar.HOUR_OF_DAY, timeState.hour)
                        set(Calendar.MINUTE, timeState.minute)
                    }
                    onTimestampChange(updated.timeInMillis)
                    showTimePicker = false
                }) { Text("ঠিক আছে") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("বাতিল") }
            },
            text = { TimePicker(state = timeState) }
        )
    }
}

@Composable
fun AddCustomerModal(
    existingCustomer: CustomerEntity? = null,
    onDismiss: () -> Unit,
    onSave: (name: String, phone: String, address: String, openingBalance: Double) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current
    var name by remember { mutableStateOf(existingCustomer?.name ?: "") }
    var phone by remember { mutableStateOf(existingCustomer?.phone ?: "") }
    var address by remember { mutableStateOf(existingCustomer?.address ?: "") }
    var openingStr by remember { mutableStateOf("") }
    var showFallbackDirectory by remember { mutableStateOf(false) }
    var contactNote by remember { mutableStateOf<String?>(null) }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (uri != null) {
            val extracted = ContactHelper.extractContactFromUri(context, uri)
            if (extracted != null) {
                if (extracted.first.isNotBlank()) name = extracted.first
                if (extracted.second.isNotBlank()) phone = extracted.second
                contactNote = "ফোন কন্টাক্ট থেকে তথ্য পূরণ করা হয়েছে"
            } else {
                showFallbackDirectory = true
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (existingCustomer == null) "নতুন পার্টি / কাস্টমার" else "কাস্টমার সম্পাদনা",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (existingCustomer == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(
                                    Intent.ACTION_PICK,
                                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI
                                )
                                try {
                                    contactPickerLauncher.launch(intent)
                                } catch (_: Exception) {
                                    showFallbackDirectory = true
                                }
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Outlined.Contacts, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("ফোন বুক থেকে", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = { showFallbackDirectory = true },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Outlined.ContactPage, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("ডিরেক্টরি", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                    if (contactNote != null) {
                        Text(
                            text = contactNote!!,
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.success
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("কাস্টমারের নাম *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("customer_name_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("মোবাইল নম্বর *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth().testTag("customer_phone_input")
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("ঠিকানা") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (existingCustomer == null) {
                    OutlinedTextField(
                        value = openingStr,
                        onValueChange = { openingStr = it },
                        label = { Text("পূর্বের বকেয়া জের (৳) - ঐচ্ছিক") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && phone.isNotBlank()) {
                        onSave(name, phone, address, BengaliFormat.parseAmount(openingStr))
                    }
                },
                enabled = name.isNotBlank() && phone.isNotBlank(),
                modifier = Modifier.testTag("save_customer_button")
            ) {
                Text("সংরক্ষণ করুন")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বাতিল") }
        }
    )

    if (showFallbackDirectory) {
        AlertDialog(
            onDismissRequest = { showFallbackDirectory = false },
            title = { Text("ফলব্যাক কন্টাক্ট ডিরেক্টরি", style = MaterialTheme.typography.titleMedium) },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(ContactHelper.fallbackDirectory) { item ->
                        DragonCard(
                            onClick = {
                                name = item.name
                                phone = item.phone
                                address = item.address
                                contactNote = "ডিরেক্টরি থেকে অটো-ফিল করা হয়েছে"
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickEntryBottomSheet(
    onDismiss: () -> Unit,
    onNewCustomer: () -> Unit,
    onNewSale: () -> Unit,
    onDueCollection: () -> Unit,
    onNewOrder: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SmoothReveal(index = 0) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("দ্রুত এন্ট্রি মেনু", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "এক ট্যাপে সরাসরি যেকোনো নতুন হিসাব বা অর্ডার শুরু করুন",
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalDragonColors.current.mutedText
                    )
                }
            }
            SmoothReveal(index = 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickEntryTile(
                        title = "নতুন কাস্টমার",
                        icon = Icons.Filled.PersonAdd,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onDismiss()
                            onNewCustomer()
                        }
                    )
                    QuickEntryTile(
                        title = "নতুন বিক্রয়",
                        icon = Icons.Filled.PointOfSale,
                        tint = LocalDragonColors.current.success,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onDismiss()
                            onNewSale()
                        }
                    )
                }
            }
            SmoothReveal(index = 2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickEntryTile(
                        title = "বাকি আদায়",
                        icon = Icons.Filled.Payments,
                        tint = LocalDragonColors.current.warning,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onDismiss()
                            onDueCollection()
                        }
                    )
                    QuickEntryTile(
                        title = "নতুন অর্ডার",
                        icon = Icons.Filled.LocalShipping,
                        tint = LocalDragonColors.current.info,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onDismiss()
                            onNewOrder()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickEntryTile(
    title: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    DragonCard(
        modifier = modifier.minimumInteractiveComponentSize(),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = tint.copy(alpha = 0.14f),
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = title, tint = tint)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsSheet(
    notifications: List<AppNotificationEntity>,
    onMarkAllRead: () -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalDragonColors.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("নোটিফিকেশন", style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = onMarkAllRead) {
                    Text("সব পঠিত করুন")
                }
            }
            Spacer(Modifier.height(8.dp))
            if (notifications.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Outlined.NotificationsNone,
                    title = "কোনো নোটিফিকেশন নেই",
                    subtitle = "নতুন অর্ডার, স্টক বা বকেয়া সতর্কতা এখানে দেখা যাবে"
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(notifications, key = { it.id }) { n ->
                        val tint = when (n.type) {
                            "STOCK" -> ext.danger
                            "ORDER" -> ext.info
                            "DUE" -> ext.warning
                            else -> MaterialTheme.colorScheme.primary
                        }
                        DragonCard(
                            containerColor = if (n.isRead) MaterialTheme.colorScheme.surface else ext.subtleSurface
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = tint.copy(alpha = 0.15f),
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = when (n.type) {
                                                "STOCK" -> Icons.Filled.WarningAmber
                                                "ORDER" -> Icons.Filled.LocalShipping
                                                "DUE" -> Icons.Filled.Payments
                                                else -> Icons.Filled.Notifications
                                            },
                                            contentDescription = null,
                                            tint = tint,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(n.title, style = MaterialTheme.typography.titleSmall)
                                    Text(n.message, style = MaterialTheme.typography.bodySmall)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        BengaliFormat.formatDateTime(n.timestamp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.mutedText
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

@Composable
fun ZoomableImageDialog(
    imagePath: String,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 4.5f)
                        offset = if (scale > 1f) {
                            Offset(offset.x + pan.x, offset.y + pan.y)
                        } else {
                            Offset.Zero
                        }
                    }
                }
        ) {
            AsyncImage(
                model = File(imagePath),
                contentDescription = "সংযুক্ত রসিদ ছবি",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
            ) {
                Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন", tint = Color.White)
            }
            Text(
                text = "জুম করতে পিঞ্চ করুন",
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp)
            )
        }
    }
}

@Composable
fun DragonDrawerContent(
    settings: ShopSettings,
    userEmail: String,
    userDisplayName: String,
    onToggleDarkMode: () -> Unit,
    onSetLanguage: (String) -> Unit,
    onUpdateShopProfile: (String, String, String) -> Unit,
    onSyncNow: () -> Unit,
    onNavigate: (String) -> Unit,
    onSignOut: () -> Unit,
    onCloseDrawer: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var showShopEditor by remember { mutableStateOf(false) }

    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surface
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (ext.hasHeaderPhoto && !ext.themePhotoPath.isNullOrBlank()) {
                AsyncImage(
                    model = File(ext.themePhotoPath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            }
            val gradAlpha = if (ext.hasHeaderPhoto) 0.72f else 1f
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                ext.headerGradientStart.copy(alpha = gradAlpha),
                                ext.headerGradientMid.copy(alpha = gradAlpha),
                                ext.headerGradientEnd.copy(alpha = gradAlpha)
                            )
                        )
                    )
                    .statusBarsPadding()
                    .padding(20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(id = R.drawable.app_icon_logo),
                        contentDescription = "CashFlow Logo",
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        settings.shopName,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (userEmail.isNotBlank()) {
                        Text(
                            text = userEmail,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.92f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (userDisplayName.isNotBlank()) {
                        Text(
                            text = userDisplayName,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.92f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (settings.shopPhone.isNotBlank()) {
                        Text(
                            BengaliFormat.toEnglishDigits(settings.shopPhone),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                    Text(
                        "${s.cloudSyncLabel}: ${BengaliFormat.formatTime(settings.lastSyncMillis)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                }
            }
        }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
        ) {
            Spacer(Modifier.height(10.dp))

            NavigationDrawerItem(
                label = { Text(s.darkMode) },
                selected = false,
                onClick = onToggleDarkMode,
                icon = {
                    Icon(
                        if (settings.isDarkMode) Icons.Filled.DarkMode else Icons.Outlined.LightMode,
                        contentDescription = null
                    )
                },
                badge = {
                    Switch(
                        checked = settings.isDarkMode,
                        onCheckedChange = { onToggleDarkMode() }
                    )
                },
                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
            )

            NavigationDrawerItem(
                label = { Text(s.languageMenu) },
                selected = false,
                onClick = {
                    onSetLanguage(if (settings.appLanguage == "en") "bn" else "en")
                },
                icon = {
                    Icon(Icons.Outlined.Language, contentDescription = null)
                },
                badge = {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ext.subtleSurface,
                        border = BorderStroke(1.dp, ext.cardBorder)
                    ) {
                        Row(modifier = Modifier.padding(2.dp)) {
                            val isEn = settings.appLanguage == "en"
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (!isEn) MaterialTheme.colorScheme.primary else Color.Transparent,
                                modifier = Modifier
                                    .clickable { onSetLanguage("bn") }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .testTag("lang_bn_btn")
                            ) {
                                Text(
                                    text = "বাংলা",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (!isEn) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isEn) MaterialTheme.colorScheme.primary else Color.Transparent,
                                modifier = Modifier
                                    .clickable { onSetLanguage("en") }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .testTag("lang_en_btn")
                            ) {
                                Text(
                                    text = "EN",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isEn) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                },
                modifier = Modifier
                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                    .testTag("language_drawer_item")
            )

            NavigationDrawerItem(
                label = { Text(s.themeCustomize) },
                selected = false,
                onClick = {
                    onCloseDrawer()
                    onNavigate("theme_settings")
                },
                icon = { Icon(Icons.Outlined.Palette, contentDescription = null) },
                modifier = Modifier
                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                    .testTag("theme_customizer_drawer_item")
            )

            NavigationDrawerItem(
                label = { Text(s.shopProfileEdit) },
                selected = false,
                onClick = { showShopEditor = true },
                icon = { Icon(Icons.Outlined.Storefront, contentDescription = null) },
                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
            )

            NavigationDrawerItem(
                label = { Text(s.quickCloudSync) },
                selected = false,
                onClick = {
                    onSyncNow()
                    onCloseDrawer()
                },
                icon = { Icon(Icons.Outlined.Sync, contentDescription = null) },
                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
            )

            NavigationDrawerItem(
                label = { Text(s.invoicePrinter) },
                selected = false,
                onClick = {
                    onCloseDrawer()
                    onNavigate("printer?saleId=-1")
                },
                icon = { Icon(Icons.Outlined.Print, contentDescription = null) },
                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp, horizontal = 16.dp))

            NavigationDrawerItem(
                label = { Text(s.signOut, fontWeight = FontWeight.Medium) },
                selected = false,
                onClick = { showSignOutConfirm = true },
                icon = { Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null) },
                modifier = Modifier
                    .padding(NavigationDrawerItemDefaults.ItemPadding)
                    .testTag("sign_out_button")
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp, horizontal = 16.dp))

            Text(
                text = s.supportContact,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = ext.mutedText,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ext.subtleSurface,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("drawer_developer_info")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Person,
                        contentDescription = s.developerLabel,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = s.developerLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.mutedText
                        )
                        Text(
                            text = s.developerName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ext.subtleSurface,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clickable {
                        val waIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/8801677425884"))
                        try {
                            context.startActivity(waIntent)
                        } catch (_: Exception) {
                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+8801677425884")))
                        }
                    }
                    .testTag("drawer_support_whatsapp")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Chat,
                        contentDescription = s.whatsappSupport,
                        tint = Color(0xFF16A34A),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = s.whatsappSupport,
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.mutedText
                        )
                        Text(
                            text = "+880 1677 425884",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ext.subtleSurface,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clickable {
                        val mailIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:mmparveshossain@gmail.com"))
                        try {
                            context.startActivity(mailIntent)
                        } catch (_: Exception) {}
                    }
                    .testTag("drawer_support_email")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Email,
                        contentDescription = "ইমেইল সাপোর্ট",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "সাপোর্ট ইমেইল",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.mutedText
                        )
                        Text(
                            text = "mmparveshossain@gmail.com",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("drawer_dedication")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Favorite,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = s.dedicationText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = { Text("সাইন আউট করবেন?") },
            text = {
                Text("আপনার সকল হিসাব ${userEmail.ifBlank { "Google একাউন্টে" }} ক্লাউডে নিরাপদে সংরক্ষিত থাকবে। পরে যেকোনো ফোনে এই একাউন্ট দিয়ে লগইন করলেই সব তথ্য ফিরে পাবেন।")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutConfirm = false
                        onCloseDrawer()
                        onSignOut()
                    }
                ) { Text("সাইন আউট") }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) { Text("বাতিল") }
            }
        )
    }

    if (showShopEditor) {
        var name by remember { mutableStateOf(settings.shopName) }
        var phone by remember { mutableStateOf(settings.shopPhone) }
        var address by remember { mutableStateOf(settings.shopAddress) }
        AlertDialog(
            onDismissRequest = { showShopEditor = false },
            title = { Text("দোকানের তথ্য") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("ব্যবসার নাম") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("ফোন নম্বর") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text("ঠিকানা") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateShopProfile(name, phone, address)
                    showShopEditor = false
                }) { Text("সংরক্ষণ") }
            },
            dismissButton = {
                TextButton(onClick = { showShopEditor = false }) { Text("বাতিল") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoSourceBottomSheet(
    onDismiss: () -> Unit,
    onCompressPhoto: suspend (Uri) -> String?,
    onPhotoAttached: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    onCompressingChange: (Boolean) -> Unit = {},
    title: String = "পণ্যের ছবি যোগ করুন",
    subtitle: String = "ছবি তুলতে এখানে চাপ দিন (ঐচ্ছিক)"
) {
    val context = LocalContext.current
    val ext = LocalDragonColors.current
    val scope = rememberCoroutineScope()
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    fun handlePickedUri(uri: Uri) {
        scope.launch {
            onCompressingChange(true)
            val compressed = onCompressPhoto(uri)
            onCompressingChange(false)
            if (compressed != null) {
                onPhotoAttached(compressed)
                onShowMessage("ছবি কম্প্রেস ও সংযুক্ত হয়েছে")
                onDismiss()
            } else {
                onShowMessage("ছবি সংযুক্ত করা যায়নি")
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            handlePickedUri(uri)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            handlePickedUri(uri)
        } else {
            pendingCameraUri = null
        }
    }

    fun launchCameraCapture() {
        try {
            val uri = ImageUtils.createTempCameraImageUri(context)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } catch (_: Exception) {
            onShowMessage("ক্যামেরা চালু করা যায়নি")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            onShowMessage("ছবি তোলার জন্য ক্যামেরা অনুমতি প্রয়োজন")
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = null,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.mutedText
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = ext.subtleSurface,
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier
                        .size(38.dp)
                        .clickable { onDismiss() }
                        .testTag("photo_sheet_close_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "বন্ধ করুন",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(2.dp))

            // Option 1: Direct Camera
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val hasPerm = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPerm) {
                            launchCameraCapture()
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    }
                    .testTag("photo_source_camera_btn")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ext.dangerBg,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.PhotoCamera,
                                contentDescription = "সরাসরি ক্যামেরা",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "সরাসরি ক্যামেরা দিয়ে ছবি তুলুন",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "ক্যামেরা দিয়ে পণ্যের ছবি তুলতে ট্যাপ করুন",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.mutedText
                        )
                    }
                }
            }

            // Option 2: Mobile Gallery (Android Photo Picker)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                    .testTag("photo_source_gallery_btn")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ext.successBg,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.PhotoLibrary,
                                contentDescription = "মোবাইল গ্যালারি",
                                tint = ext.success,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "মোবাইল গ্যালারি থেকে নির্বাচন করুন",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "ফোন থেকে সংরক্ষিত ছবি নির্বাচন করুন",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.mutedText
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
        }
    }
}

