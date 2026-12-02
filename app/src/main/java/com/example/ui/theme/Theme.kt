package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.example.data.local.ShopSettings
import com.example.data.local.ThemeDefaults
import com.example.util.BanglaStrings
import com.example.util.BengaliFormat
import com.example.util.EnglishStrings
import com.example.util.LocalAppStrings
import java.io.File

@Immutable
data class DragonExtendedColors(
    val isDark: Boolean,
    val headerGradientStart: Color,
    val headerGradientMid: Color,
    val headerGradientEnd: Color,
    val cardBorder: Color,
    val success: Color,
    val successBg: Color,
    val warning: Color,
    val warningBg: Color,
    val danger: Color,
    val dangerBg: Color,
    val info: Color,
    val infoBg: Color,
    val mutedText: Color,
    val subtleSurface: Color,
    val solidBackground: Color = PastelBg,
    val themePhotoPath: String? = null,
    val themePhotoOpacity: Float = ThemeDefaults.PHOTO_OPACITY,
    val themePhotoTarget: String = ThemeDefaults.PHOTO_TARGET,
    val hasHeaderPhoto: Boolean = false,
    val hasBackgroundPhoto: Boolean = false
)

val LocalDragonColors = staticCompositionLocalOf {
    DragonExtendedColors(
        isDark = false,
        headerGradientStart = RoseLight,
        headerGradientMid = RosePrimary,
        headerGradientEnd = RoseDeep,
        cardBorder = PastelBorder,
        success = EmeraldSuccess,
        successBg = EmeraldSuccessBg,
        warning = AmberWarning,
        warningBg = AmberWarningBg,
        danger = CrimsonDanger,
        dangerBg = CrimsonDangerBg,
        info = IndigoInfo,
        infoBg = IndigoInfoBg,
        mutedText = InkMuted,
        subtleSurface = PastelSurfaceVariant
    )
}

val DragonShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

fun parseHexColor(hex: String, fallback: Color): Color {
    return try {
        val normalized = if (hex.startsWith("#")) hex else "#$hex"
        Color(android.graphics.Color.parseColor(normalized))
    } catch (_: Exception) {
        fallback
    }
}

fun Color.toHexString(): String {
    val r = (red * 255f).toInt().coerceIn(0, 255)
    val g = (green * 255f).toInt().coerceIn(0, 255)
    val b = (blue * 255f).toInt().coerceIn(0, 255)
    return String.format("#%02X%02X%02X", r, g, b)
}

private fun contrastingInk(bg: Color): Color =
    if (bg.luminance() > 0.52f) Color(0xFF1A161A) else Color.White

@Composable
fun DragonEnterpriseTheme(
    settings: ShopSettings,
    content: @Composable () -> Unit
) {
    DragonEnterpriseTheme(
        darkTheme = settings.isDarkMode,
        themePrimaryHex = settings.themePrimaryHex,
        themeSecondaryHex = settings.themeSecondaryHex,
        themeAccentHex = settings.themeAccentHex,
        themeBgHex = settings.themeBgHex,
        themePhotoPath = settings.themePhotoPath,
        themePhotoOpacity = settings.themePhotoOpacity,
        themePhotoTarget = settings.themePhotoTarget,
        appLanguage = settings.appLanguage,
        content = content
    )
}

@Composable
fun DragonEnterpriseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themePrimaryHex: String = ThemeDefaults.PRIMARY_HEX,
    themeSecondaryHex: String = ThemeDefaults.SECONDARY_HEX,
    themeAccentHex: String = ThemeDefaults.ACCENT_HEX,
    themeBgHex: String = ThemeDefaults.BG_HEX,
    themePhotoPath: String? = null,
    themePhotoOpacity: Float = ThemeDefaults.PHOTO_OPACITY,
    themePhotoTarget: String = ThemeDefaults.PHOTO_TARGET,
    appLanguage: String = "bn",
    content: @Composable () -> Unit
) {
    val isEn = appLanguage == "en"
    BengaliFormat.isEnglish = isEn
    val strings = if (isEn) EnglishStrings else BanglaStrings

    val validPhotoPath = rememberValidPhotoPath(themePhotoPath)
    val hasBgPhoto = validPhotoPath != null && (themePhotoTarget == "BOTH" || themePhotoTarget == "BACKGROUND")
    val hasHeaderPhoto = validPhotoPath != null && (themePhotoTarget == "BOTH" || themePhotoTarget == "HEADER")
    val safeOpacity = themePhotoOpacity.coerceIn(0.05f, 0.90f)

    val (colorScheme, extendedColors) = remember(
        darkTheme,
        themePrimaryHex,
        themeSecondaryHex,
        themeAccentHex,
        themeBgHex,
        validPhotoPath,
        safeOpacity,
        themePhotoTarget
    ) {
    val rawPrimary = parseHexColor(themePrimaryHex, RosePrimary)
    val rawSecondary = parseHexColor(themeSecondaryHex, RoseMedium)
    val rawAccent = parseHexColor(themeAccentHex, RoseDeep)
    val rawLightBg = parseHexColor(themeBgHex, PastelBg)
    if (darkTheme) {
        val primary = lerp(rawPrimary, Color.White, 0.28f)
        val secondary = lerp(rawSecondary, Color.White, 0.24f)
        val tertiary = lerp(rawAccent, Color.White, 0.16f)

        val solidBg = lerp(Color(0xFF131116), rawPrimary, 0.08f)
        val solidSurface = lerp(Color(0xFF1E1A22), rawPrimary, 0.11f)
        val surfaceVariant = lerp(Color(0xFF2B2430), rawPrimary, 0.16f)
        val borderColor = lerp(Color(0xFF3E3544), rawPrimary, 0.22f)
        val darkInk = lerp(Color(0xFFF6F2F6), rawLightBg, 0.15f)
        val darkMuted = lerp(Color(0xFFB5A9B8), rawPrimary, 0.18f)

        val effectiveBg = if (hasBgPhoto) solidBg.copy(alpha = (1f - safeOpacity).coerceIn(0.16f, 0.90f)) else solidBg
        val effectiveSurface = if (hasBgPhoto) solidSurface.copy(alpha = 0.88f) else solidSurface

        val scheme = darkColorScheme(
            primary = primary,
            onPrimary = contrastingInk(primary),
            primaryContainer = surfaceVariant,
            onPrimaryContainer = darkInk,
            secondary = secondary,
            onSecondary = contrastingInk(secondary),
            secondaryContainer = lerp(surfaceVariant, secondary, 0.28f),
            onSecondaryContainer = darkInk,
            tertiary = tertiary,
            onTertiary = contrastingInk(tertiary),
            background = effectiveBg,
            onBackground = darkInk,
            surface = effectiveSurface,
            onSurface = darkInk,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = darkMuted,
            outline = borderColor,
            error = Color(0xFFFCA5A5),
            onError = Color(0xFF450A0A)
        )
        val ext = DragonExtendedColors(
            isDark = true,
            headerGradientStart = lerp(rawSecondary, Color.Black, 0.34f),
            headerGradientMid = lerp(rawPrimary, Color.Black, 0.44f),
            headerGradientEnd = lerp(rawAccent, Color.Black, 0.60f),
            cardBorder = borderColor,
            success = Color(0xFF4ADE80),
            successBg = EmeraldDarkBg,
            warning = Color(0xFFFBBF24),
            warningBg = AmberDarkBg,
            danger = Color(0xFFF87171),
            dangerBg = CrimsonDarkBg,
            info = Color(0xFF818CF8),
            infoBg = IndigoDarkBg,
            mutedText = darkMuted,
            subtleSurface = solidSurface,
            solidBackground = solidBg,
            themePhotoPath = validPhotoPath,
            themePhotoOpacity = safeOpacity,
            themePhotoTarget = themePhotoTarget,
            hasHeaderPhoto = hasHeaderPhoto,
            hasBackgroundPhoto = hasBgPhoto
        )
        scheme to ext
    } else {
        val solidBg = rawLightBg
        val solidSurface = lerp(Color.White, rawLightBg, 0.32f)
        val surfaceVariant = lerp(rawLightBg, rawPrimary, 0.12f)
        val borderColor = lerp(rawLightBg, rawPrimary, 0.24f)
        val inkColor = lerp(Color(0xFF1E171D), rawAccent, 0.18f)
        val mutedColor = lerp(Color(0xFF5D535B), rawAccent, 0.20f)
        val primaryContainer = lerp(Color.White, rawPrimary, 0.15f)
        val onPrimaryContainer = lerp(rawAccent, Color.Black, 0.32f)
        val secondaryContainer = lerp(Color.White, rawSecondary, 0.20f)

        val effectiveBg = if (hasBgPhoto) solidBg.copy(alpha = (1f - safeOpacity).coerceIn(0.14f, 0.90f)) else solidBg
        val effectiveSurface = if (hasBgPhoto) solidSurface.copy(alpha = 0.89f) else solidSurface

        val scheme = lightColorScheme(
            primary = rawPrimary,
            onPrimary = contrastingInk(rawPrimary),
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = rawSecondary,
            onSecondary = contrastingInk(rawSecondary),
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onPrimaryContainer,
            tertiary = rawAccent,
            onTertiary = contrastingInk(rawAccent),
            background = effectiveBg,
            onBackground = inkColor,
            surface = effectiveSurface,
            onSurface = inkColor,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = mutedColor,
            outline = borderColor,
            error = CrimsonDanger,
            onError = Color.White
        )
        val ext = DragonExtendedColors(
            isDark = false,
            headerGradientStart = rawSecondary,
            headerGradientMid = rawPrimary,
            headerGradientEnd = rawAccent,
            cardBorder = borderColor,
            success = EmeraldSuccess,
            successBg = EmeraldSuccessBg,
            warning = AmberWarning,
            warningBg = AmberWarningBg,
            danger = CrimsonDanger,
            dangerBg = CrimsonDangerBg,
            info = IndigoInfo,
            infoBg = IndigoInfoBg,
            mutedText = mutedColor,
            subtleSurface = surfaceVariant,
            solidBackground = solidBg,
            themePhotoPath = validPhotoPath,
            themePhotoOpacity = safeOpacity,
            themePhotoTarget = themePhotoTarget,
            hasHeaderPhoto = hasHeaderPhoto,
            hasBackgroundPhoto = hasBgPhoto
        )
        scheme to ext
    }
    }

    CompositionLocalProvider(
        LocalDragonColors provides extendedColors,
        LocalAppStrings provides strings
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DragonTypography,
            shapes = DragonShapes,
            content = content
        )
    }
}

@Composable
private fun rememberValidPhotoPath(path: String?): String? {
    return remember(path) {
        if (path.isNullOrBlank()) null
        else {
            val file = File(path)
            if (file.exists() && file.length() > 0L) path else null
        }
    }
}
