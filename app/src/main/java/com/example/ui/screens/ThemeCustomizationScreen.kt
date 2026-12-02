package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.ShopSettings
import com.example.data.local.ThemeDefaults
import com.example.ui.components.DragonCard
import com.example.ui.components.DragonSubTopBar
import com.example.ui.components.PhotoSourceBottomSheet
import com.example.ui.components.SmoothReveal
import com.example.ui.theme.LocalDragonColors
import com.example.ui.theme.parseHexColor
import com.example.ui.theme.toHexString
import com.example.util.BengaliFormat
import com.example.util.ImageUtils
import com.example.util.LocalAppStrings
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

private data class ThemePresetCombo(
    val name: String,
    val primaryHex: String,
    val secondaryHex: String,
    val accentHex: String,
    val bgHex: String
)

private enum class ColorSlot(val label: String) {
    PRIMARY("প্রাইমারি"),
    SECONDARY("সেকেন্ডারি"),
    ACCENT("অ্যাকসেন্ট"),
    BACKGROUND("ব্যাকগ্রাউন্ড")
}

private val PRESET_COMBOS = listOf(
    ThemePresetCombo("রোজ পিংক", "#C44D66", "#D8647C", "#A93750", "#F5EFF1"),
    ThemePresetCombo("বিজনেস ব্লু", "#1565C0", "#1E88E5", "#0D47A1", "#EFF6FF"),
    ThemePresetCombo("এমারেল্ড গ্রিন", "#0D9488", "#10B981", "#065F46", "#ECFDF5"),
    ThemePresetCombo("রয়্যাল ইন্ডিগো", "#4F46E5", "#7C3AED", "#312E81", "#EEF2FF"),
    ThemePresetCombo("সানসেট অরেঞ্জ", "#EA580C", "#F59E0B", "#9A3412", "#FFF7ED"),
    ThemePresetCombo("ক্রিমসন রুবি", "#BE123C", "#F43F5E", "#881337", "#FFF1F2"),
    ThemePresetCombo("মিডনাইট টিল", "#0F766E", "#0284C7", "#134E4A", "#F0FDFA"),
    ThemePresetCombo("গোল্ডেন অ্যাম্বার", "#B45309", "#D97706", "#78350F", "#FFFBEB")
)

private val FOREGROUND_SWATCHES = listOf(
    "#C44D66", "#D8647C", "#E11D48", "#BE123C",
    "#1565C0", "#0284C7", "#0EA5E9", "#2563EB",
    "#4F46E5", "#7C3AED", "#9333EA", "#6D28D9",
    "#0D9488", "#059669", "#16A34A", "#15803D",
    "#EA580C", "#D97706", "#B45309", "#334155"
)

private val BACKGROUND_SWATCHES = listOf(
    "#F5EFF1", "#FFF6F8", "#EFF6FF", "#F0F9FF",
    "#ECFDF5", "#F0FDFA", "#EEF2FF", "#F5F3FF",
    "#FFF7ED", "#FFFBEB", "#F8FAFC", "#FAF5FF"
)

@Composable
fun ThemeCustomizationScreen(
    settings: ShopSettings,
    onBack: () -> Unit,
    onToggleDarkMode: () -> Unit,
    onUpdateColors: (primaryHex: String, secondaryHex: String, accentHex: String, bgHex: String, showToast: Boolean) -> Unit,
    onUpdatePhotoConfig: (photoPath: String?, opacity: Float, target: String, showToast: Boolean) -> Unit,
    onResetDefault: () -> Unit,
    onCompressThemePhoto: suspend (Uri) -> String?,
    onShowMessage: (String) -> Unit
) {
    val ext = LocalDragonColors.current
    val str = LocalAppStrings.current
    val scope = rememberCoroutineScope()

    var selectedSlot by remember { mutableStateOf(ColorSlot.PRIMARY) }
    var showPhotoSheet by remember { mutableStateOf(false) }
    var isExtractingPalette by remember { mutableStateOf(false) }

    val primaryColor = remember(settings.themePrimaryHex) {
        parseHexColor(settings.themePrimaryHex, Color(0xFFC44D66))
    }
    val secondaryColor = remember(settings.themeSecondaryHex) {
        parseHexColor(settings.themeSecondaryHex, Color(0xFFD8647C))
    }
    val accentColor = remember(settings.themeAccentHex) {
        parseHexColor(settings.themeAccentHex, Color(0xFFA93750))
    }
    val bgColor = remember(settings.themeBgHex) {
        parseHexColor(settings.themeBgHex, Color(0xFFF5EFF1))
    }

    val activeSlotHex = when (selectedSlot) {
        ColorSlot.PRIMARY -> settings.themePrimaryHex
        ColorSlot.SECONDARY -> settings.themeSecondaryHex
        ColorSlot.ACCENT -> settings.themeAccentHex
        ColorSlot.BACKGROUND -> settings.themeBgHex
    }
    val activeSlotColor = when (selectedSlot) {
        ColorSlot.PRIMARY -> primaryColor
        ColorSlot.SECONDARY -> secondaryColor
        ColorSlot.ACCENT -> accentColor
        ColorSlot.BACKGROUND -> bgColor
    }

    fun updateSingleSlot(slot: ColorSlot, hex: String) {
        val p = if (slot == ColorSlot.PRIMARY) hex else settings.themePrimaryHex
        val s = if (slot == ColorSlot.SECONDARY) hex else settings.themeSecondaryHex
        val a = if (slot == ColorSlot.ACCENT) hex else settings.themeAccentHex
        val b = if (slot == ColorSlot.BACKGROUND) hex else settings.themeBgHex
        onUpdateColors(p, s, a, b, false)
    }

    val hasValidPhoto = remember(settings.themePhotoPath) {
        val path = settings.themePhotoPath
        !path.isNullOrBlank() && File(path).exists()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        DragonSubTopBar(
            title = str.themeCustomize,
            subtitle = if (str.isEn) "Create your own theme with colors & photos" else "রঙ ও ছবি দিয়ে নিজের থিম তৈরি করুন",
            onBack = onBack,
            actions = {
                TextButton(
                    onClick = onResetDefault,
                    colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                    modifier = Modifier.testTag("reset_theme_button")
                ) {
                    Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (str.isEn) "Default" else "ডিফল্ট")
                }
            }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Live Theme Preview Card
            item {
                SmoothReveal(index = 0) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 620.dp)
                ) {
                    Text(
                        text = "লাইভ প্রিভিউ",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    ThemeLivePreviewCard(
                        settings = settings,
                        primaryColor = primaryColor,
                        secondaryColor = secondaryColor,
                        accentColor = accentColor,
                        bgColor = bgColor,
                        hasValidPhoto = hasValidPhoto
                    )
                }
                }
            }

            // 2. Dark / Light Mode Toggle
            item {
                SmoothReveal(index = 1) {
                DragonCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleDarkMode() }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (settings.isDarkMode) Icons.Filled.DarkMode else Icons.Filled.LightMode,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (settings.isDarkMode) "ডার্ক মোড চালু আছে" else "লাইট মোড চালু আছে",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "রাতের বেলা চোখে আরামের জন্য ডার্ক মোড চালু বা বন্ধ করুন",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.mutedText
                            )
                        }
                        Switch(
                            checked = settings.isDarkMode,
                            onCheckedChange = { onToggleDarkMode() },
                            modifier = Modifier.testTag("theme_dark_mode_switch")
                        )
                    }
                }
                }
            }

            // 3. Photo Theme Builder
            item {
                SmoothReveal(index = 2) {
                DragonCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Filled.Wallpaper,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "ছবি দিয়ে থিম তৈরি করুন",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "নিজের দোকানের ছবি, ডিজাইন বা যেকোনো পছন্দের ছবি থিমে যোগ করুন",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText
                                )
                            }
                        }

                        if (hasValidPhoto) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                            ) {
                                AsyncImage(
                                    model = File(settings.themePhotoPath!!),
                                    contentDescription = "নির্বাচিত থিম ছবি",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Surface(
                                    color = Color.Black.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(8.dp)
                                        .clickable {
                                            onUpdatePhotoConfig(
                                                null,
                                                settings.themePhotoOpacity,
                                                settings.themePhotoTarget,
                                                true
                                            )
                                        }
                                        .testTag("remove_theme_photo_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Filled.DeleteOutline,
                                            contentDescription = "ছবি সরান",
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("ছবি সরান", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showPhotoSheet = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("change_theme_photo_button")
                                ) {
                                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("ছবি পাল্টান", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                FilledTonalButton(
                                    onClick = {
                                        val path = settings.themePhotoPath ?: return@FilledTonalButton
                                        scope.launch {
                                            isExtractingPalette = true
                                            val extracted = ImageUtils.extractThemePaletteFromImage(path)
                                            isExtractingPalette = false
                                            if (extracted != null) {
                                                onUpdateColors(
                                                    extracted.primaryHex,
                                                    extracted.secondaryHex,
                                                    extracted.accentHex,
                                                    extracted.bgHex,
                                                    false
                                                )
                                                onShowMessage("ছবির রঙের সাথে ম্যাচ করে থিম তৈরি হয়েছে!")
                                            } else {
                                                onShowMessage("ছবি থেকে রঙ বের করা যায়নি")
                                            }
                                        }
                                    },
                                    enabled = !isExtractingPalette,
                                    modifier = Modifier
                                        .weight(1.25f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("auto_match_photo_colors_button")
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (isExtractingPalette) "ম্যাচ হচ্ছে..." else "ছবি থেকে রঙ নিন",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            // Photo visibility / opacity slider
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "ছবির দৃশ্যমানতা",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        "${BengaliFormat.toBengaliDigits((settings.themePhotoOpacity * 100).roundToInt())}%",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Slider(
                                    value = settings.themePhotoOpacity,
                                    onValueChange = { newAlpha ->
                                        onUpdatePhotoConfig(
                                            settings.themePhotoPath,
                                            newAlpha,
                                            settings.themePhotoTarget,
                                            false
                                        )
                                    },
                                    valueRange = 0.10f..0.85f,
                                    modifier = Modifier.testTag("theme_photo_opacity_slider")
                                )
                            }

                            // Photo target selector
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "ছবি কোথায় দেখাবে?",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        "BOTH" to "সব জায়গায়",
                                        "BACKGROUND" to "ব্যাকগ্রাউন্ড",
                                        "HEADER" to "শুধু হেডার"
                                    ).forEach { (key, label) ->
                                        FilterChip(
                                            selected = settings.themePhotoTarget == key,
                                            onClick = {
                                                onUpdatePhotoConfig(
                                                    settings.themePhotoPath,
                                                    settings.themePhotoOpacity,
                                                    key,
                                                    false
                                                )
                                            },
                                            label = { Text(label, maxLines = 1) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        } else {
                            Button(
                                onClick = { showPhotoSheet = true },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("add_theme_photo_button")
                            ) {
                                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("গ্যালারি বা ক্যামেরা থেকে ছবি যোগ করুন")
                            }
                        }
                    }
                }
                }
            }

            // 4. Ready-Made Color Combinations
            item {
                SmoothReveal(index = 3) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "রেডিমেড কালার কম্বিনেশন",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(PRESET_COMBOS) { preset ->
                            val isSelected = settings.themePrimaryHex.equals(preset.primaryHex, ignoreCase = true) &&
                                settings.themeSecondaryHex.equals(preset.secondaryHex, ignoreCase = true) &&
                                settings.themeAccentHex.equals(preset.accentHex, ignoreCase = true)
                            PresetComboChip(
                                preset = preset,
                                selected = isSelected,
                                onClick = {
                                    onUpdateColors(
                                        preset.primaryHex,
                                        preset.secondaryHex,
                                        preset.accentHex,
                                        preset.bgHex,
                                        true
                                    )
                                }
                            )
                        }
                    }
                }
                }
            }

            // 5. Custom Color Combiner
            item {
                SmoothReveal(index = 4) {
                DragonCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Filled.Palette,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = "বিভিন্ন রঙ মিশিয়ে থিম বানান",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "প্রাইমারি, সেকেন্ডারি, অ্যাকসেন্ট ও ব্যাকগ্রাউন্ড আলাদাভাবে বেছে নিন",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText
                                )
                            }
                        }

                        // Role Tabs
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ColorSlot.entries.forEach { slot ->
                                val slotColor = when (slot) {
                                    ColorSlot.PRIMARY -> primaryColor
                                    ColorSlot.SECONDARY -> secondaryColor
                                    ColorSlot.ACCENT -> accentColor
                                    ColorSlot.BACKGROUND -> bgColor
                                }
                                val isSelected = selectedSlot == slot
                                Surface(
                                    onClick = { selectedSlot = slot },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else ext.subtleSurface,
                                    border = BorderStroke(
                                        width = if (isSelected) 1.6.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else ext.cardBorder
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(slotColor)
                                                .border(1.dp, Color.Black.copy(alpha = 0.18f), CircleShape)
                                        )
                                        Text(
                                            text = slot.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        // Swatches for selected slot
                        val swatches = if (selectedSlot == ColorSlot.BACKGROUND) BACKGROUND_SWATCHES else FOREGROUND_SWATCHES
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            swatches.chunked(5).forEach { rowHexes ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rowHexes.forEach { hex ->
                                        val swatchColor = parseHexColor(hex, Color.Gray)
                                        val selected = activeSlotHex.equals(hex, ignoreCase = true)
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .clip(CircleShape)
                                                .background(swatchColor)
                                                .border(
                                                    width = if (selected) 3.dp else 1.dp,
                                                    color = if (selected) MaterialTheme.colorScheme.onSurface else ext.cardBorder,
                                                    shape = CircleShape
                                                )
                                                .clickable { updateSingleSlot(selectedSlot, hex) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (selected) {
                                                Icon(
                                                    Icons.Filled.Check,
                                                    contentDescription = "নির্বাচিত",
                                                    tint = if (swatchColor.luminance() > 0.55f) Color.Black else Color.White,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                    repeat(5 - rowHexes.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = ext.cardBorder)

                        // Fine RGB Color Mixer for exact custom shades
                        Text(
                            text = "নিখুঁত রঙ মিক্সার (${selectedSlot.label} • $activeSlotHex)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )

                        var rVal by remember(selectedSlot, activeSlotColor) { mutableFloatStateOf(activeSlotColor.red * 255f) }
                        var gVal by remember(selectedSlot, activeSlotColor) { mutableFloatStateOf(activeSlotColor.green * 255f) }
                        var bVal by remember(selectedSlot, activeSlotColor) { mutableFloatStateOf(activeSlotColor.blue * 255f) }

                        RgbChannelSlider(
                            label = "লাল (R)",
                            value = rVal,
                            trackColor = Color(0xFFEF4444),
                            onValueChange = {
                                rVal = it
                                val mixed = Color(rVal / 255f, gVal / 255f, bVal / 255f)
                                updateSingleSlot(selectedSlot, mixed.toHexString())
                            }
                        )
                        RgbChannelSlider(
                            label = "সবুজ (G)",
                            value = gVal,
                            trackColor = Color(0xFF22C55E),
                            onValueChange = {
                                gVal = it
                                val mixed = Color(rVal / 255f, gVal / 255f, bVal / 255f)
                                updateSingleSlot(selectedSlot, mixed.toHexString())
                            }
                        )
                        RgbChannelSlider(
                            label = "নীল (B)",
                            value = bVal,
                            trackColor = Color(0xFF3B82F6),
                            onValueChange = {
                                bVal = it
                                val mixed = Color(rVal / 255f, gVal / 255f, bVal / 255f)
                                updateSingleSlot(selectedSlot, mixed.toHexString())
                            }
                        )
                    }
                }
                }
            }

            // 6. Save & Apply Confirmation Button
            item {
                SmoothReveal(index = 5) {
                Button(
                    onClick = {
                        onUpdateColors(
                            settings.themePrimaryHex,
                            settings.themeSecondaryHex,
                            settings.themeAccentHex,
                            settings.themeBgHex,
                            true
                        )
                        onBack()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("save_theme_button")
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (str.isEn) "Save & Apply Theme" else "থিম সংরক্ষণ ও প্রয়োগ করুন",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                }
            }
        }
    }

    if (showPhotoSheet) {
        PhotoSourceBottomSheet(
            title = "থিমে ছবি যোগ করুন",
            subtitle = "ব্যাকগ্রাউন্ড বা হেডারের জন্য গ্যালারি থেকে ছবি বাছাই করুন বা ক্যামেরায় তুলুন",
            onDismiss = { showPhotoSheet = false },
            onCompressPhoto = onCompressThemePhoto,
            onPhotoAttached = { savedPath ->
                onUpdatePhotoConfig(
                    savedPath,
                    settings.themePhotoOpacity.coerceIn(0.15f, 0.85f),
                    settings.themePhotoTarget,
                    true
                )
            },
            onShowMessage = onShowMessage
        )
    }
}

@Composable
private fun ThemeLivePreviewCard(
    settings: ShopSettings,
    primaryColor: Color,
    secondaryColor: Color,
    accentColor: Color,
    bgColor: Color,
    hasValidPhoto: Boolean
) {
    val ext = LocalDragonColors.current
    val previewBg = if (settings.isDarkMode) ext.solidBackground else bgColor

    Surface(
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.2.dp, ext.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(previewBg)
        ) {
            if (hasValidPhoto && (settings.themePhotoTarget == "BOTH" || settings.themePhotoTarget == "BACKGROUND")) {
                AsyncImage(
                    model = File(settings.themePhotoPath!!),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(settings.themePhotoOpacity)
                )
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp))
                ) {
                    if (hasValidPhoto && (settings.themePhotoTarget == "BOTH" || settings.themePhotoTarget == "HEADER")) {
                        AsyncImage(
                            model = File(settings.themePhotoPath!!),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                    }
                    val headerAlpha = if (hasValidPhoto && (settings.themePhotoTarget == "BOTH" || settings.themePhotoTarget == "HEADER")) 0.72f else 1f
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        secondaryColor.copy(alpha = headerAlpha),
                                        primaryColor.copy(alpha = headerAlpha),
                                        accentColor.copy(alpha = headerAlpha)
                                    )
                                )
                            )
                            .padding(14.dp)
                    ) {
                        Text(
                            text = settings.shopName,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "থিম প্রিভিউ • কাস্টম কালার ও ছবি",
                            color = Color.White.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("নমুনা কার্ড", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("৳ ১২,৫০০", style = MaterialTheme.typography.bodySmall, color = primaryColor, fontWeight = FontWeight.Bold)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = primaryColor
                    ) {
                        Text(
                            text = "বাটন",
                            color = if (primaryColor.luminance() > 0.55f) Color.Black else Color.White,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetComboChip(
    preset: ThemePresetCombo,
    selected: Boolean,
    onClick: () -> Unit
) {
    val ext = LocalDragonColors.current
    val c1 = parseHexColor(preset.primaryHex, Color.Gray)
    val c2 = parseHexColor(preset.secondaryHex, Color.LightGray)
    val c3 = parseHexColor(preset.accentHex, Color.DarkGray)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) c1 else ext.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .width(108.dp)
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                listOf(c1, c2, c3).forEach { color ->
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(color)
                            .border(1.5.dp, Color.White, CircleShape)
                    )
                }
            }
            Text(
                text = preset.name,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RgbChannelSlider(
    label: String,
    value: Float,
    trackColor: Color,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.width(62.dp)
        )
        Slider(
            value = value.coerceIn(0f, 255f),
            onValueChange = onValueChange,
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(
                thumbColor = trackColor,
                activeTrackColor = trackColor
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = BengaliFormat.toBengaliDigits(value.roundToInt()),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.width(34.dp)
        )
    }
}
