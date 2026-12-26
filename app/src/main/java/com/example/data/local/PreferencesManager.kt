package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "dragon_prefs")

object ThemeDefaults {
    const val APP_NAME = "CashFlow"
    const val PRIMARY_HEX = "#C44D66"
    const val SECONDARY_HEX = "#D8647C"
    const val ACCENT_HEX = "#A93750"
    const val BG_HEX = "#F5EFF1"
    const val PHOTO_OPACITY = 0.30f
    const val PHOTO_TARGET = "BOTH"
}

data class ShopSettings(
    val isDarkMode: Boolean = false,
    val demoSeeded: Boolean = false,
    val zeroStateApplied: Boolean = false,
    val lastSyncMillis: Long = System.currentTimeMillis(),
    val shopName: String = ThemeDefaults.APP_NAME,
    val shopPhone: String = "",
    val shopAddress: String = "",
    val themePrimaryHex: String = ThemeDefaults.PRIMARY_HEX,
    val themeSecondaryHex: String = ThemeDefaults.SECONDARY_HEX,
    val themeAccentHex: String = ThemeDefaults.ACCENT_HEX,
    val themeBgHex: String = ThemeDefaults.BG_HEX,
    val themePhotoPath: String? = null,
    val themePhotoOpacity: Float = ThemeDefaults.PHOTO_OPACITY,
    val themePhotoTarget: String = ThemeDefaults.PHOTO_TARGET,
    val appLanguage: String = "bn",
    val appLockEnabled: Boolean = false,
    val appLockPinHash: String = "",
    val appLockBiometricEnabled: Boolean = false,
    val reminderNotificationsEnabled: Boolean = false,
    val pinnedProductIds: Set<Long> = emptySet(),
    val customModuleOrder: List<String> = emptyList()
)

class PreferencesManager(private val context: Context) {

    private object Keys {
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val DEMO_SEEDED = booleanPreferencesKey("demo_seeded")
        val ZERO_STATE_V1 = booleanPreferencesKey("zero_state_v1")
        val LAST_SYNC = longPreferencesKey("last_sync")
        val SHOP_NAME = stringPreferencesKey("shop_name")
        val SHOP_PHONE = stringPreferencesKey("shop_phone")
        val SHOP_ADDRESS = stringPreferencesKey("shop_address")
        val LAST_USER_UID = stringPreferencesKey("last_user_uid")
        val INITIAL_RESTORE_DONE_UID = stringPreferencesKey("initial_restore_done_uid")
        val THEME_PRIMARY_HEX = stringPreferencesKey("theme_primary_hex")
        val THEME_SECONDARY_HEX = stringPreferencesKey("theme_secondary_hex")
        val THEME_ACCENT_HEX = stringPreferencesKey("theme_accent_hex")
        val THEME_BG_HEX = stringPreferencesKey("theme_bg_hex")
        val THEME_PHOTO_PATH = stringPreferencesKey("theme_photo_path")
        val THEME_PHOTO_OPACITY = floatPreferencesKey("theme_photo_opacity")
        val THEME_PHOTO_TARGET = stringPreferencesKey("theme_photo_target")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val AUTO_ATTENDANCE_CLEARED_KEYS = stringPreferencesKey("auto_attendance_cleared_keys")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val APP_LOCK_PIN_HASH = stringPreferencesKey("app_lock_pin_hash")
        val APP_LOCK_BIOMETRIC = booleanPreferencesKey("app_lock_biometric")
        val REMINDERS_ENABLED = booleanPreferencesKey("reminders_enabled")
        val PINNED_PRODUCT_IDS = stringPreferencesKey("pinned_product_ids")
        val CUSTOM_MODULE_ORDER = stringPreferencesKey("custom_module_order")
        val LAST_MARKET_REMINDER_DATE = stringPreferencesKey("last_market_reminder_date")
    }

    val settingsFlow: Flow<ShopSettings> = context.dataStore.data.map { prefs ->
        ShopSettings(
            isDarkMode = prefs[Keys.DARK_MODE] ?: false,
            demoSeeded = prefs[Keys.DEMO_SEEDED] ?: false,
            zeroStateApplied = prefs[Keys.ZERO_STATE_V1] ?: false,
            lastSyncMillis = prefs[Keys.LAST_SYNC] ?: System.currentTimeMillis(),
            shopName = prefs[Keys.SHOP_NAME] ?: ThemeDefaults.APP_NAME,
            shopPhone = prefs[Keys.SHOP_PHONE] ?: "",
            shopAddress = prefs[Keys.SHOP_ADDRESS] ?: "",
            themePrimaryHex = prefs[Keys.THEME_PRIMARY_HEX] ?: ThemeDefaults.PRIMARY_HEX,
            themeSecondaryHex = prefs[Keys.THEME_SECONDARY_HEX] ?: ThemeDefaults.SECONDARY_HEX,
            themeAccentHex = prefs[Keys.THEME_ACCENT_HEX] ?: ThemeDefaults.ACCENT_HEX,
            themeBgHex = prefs[Keys.THEME_BG_HEX] ?: ThemeDefaults.BG_HEX,
            themePhotoPath = prefs[Keys.THEME_PHOTO_PATH]?.takeIf { it.isNotBlank() },
            themePhotoOpacity = (prefs[Keys.THEME_PHOTO_OPACITY] ?: ThemeDefaults.PHOTO_OPACITY).coerceIn(0.05f, 0.90f),
            themePhotoTarget = prefs[Keys.THEME_PHOTO_TARGET] ?: ThemeDefaults.PHOTO_TARGET,
            appLanguage = prefs[Keys.APP_LANGUAGE] ?: "bn",
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            appLockPinHash = prefs[Keys.APP_LOCK_PIN_HASH] ?: "",
            appLockBiometricEnabled = prefs[Keys.APP_LOCK_BIOMETRIC] ?: false,
            reminderNotificationsEnabled = prefs[Keys.REMINDERS_ENABLED] ?: false,
            pinnedProductIds = (prefs[Keys.PINNED_PRODUCT_IDS] ?: "")
                .split(",")
                .mapNotNull { it.trim().toLongOrNull() }
                .toSet(),
            customModuleOrder = (prefs[Keys.CUSTOM_MODULE_ORDER] ?: "")
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        )
    }

    suspend fun getCurrentSettings(): ShopSettings = settingsFlow.first()

    suspend fun setAppLanguage(lang: String) {
        val normalized = if (lang == "en") "en" else "bn"
        context.dataStore.edit { it[Keys.APP_LANGUAGE] = normalized }
    }

    suspend fun getAutoAttendanceClearedKeys(): Set<String> {
        val raw = context.dataStore.data.first()[Keys.AUTO_ATTENDANCE_CLEARED_KEYS] ?: ""
        if (raw.isBlank()) return emptySet()
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    suspend fun markAutoAttendanceCleared(keysToAdd: Collection<String>) {
        if (keysToAdd.isEmpty()) return
        context.dataStore.edit { prefs ->
            val existing = (prefs[Keys.AUTO_ATTENDANCE_CLEARED_KEYS] ?: "")
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val merged = (existing + keysToAdd).distinct().takeLast(200)
            prefs[Keys.AUTO_ATTENDANCE_CLEARED_KEYS] = merged.joinToString(",")
        }
    }

    suspend fun unmarkAutoAttendanceCleared(keysToRemove: Collection<String>) {
        if (keysToRemove.isEmpty()) return
        val removeSet = keysToRemove.toSet()
        context.dataStore.edit { prefs ->
            val remaining = (prefs[Keys.AUTO_ATTENDANCE_CLEARED_KEYS] ?: "")
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() && it !in removeSet }
            prefs[Keys.AUTO_ATTENDANCE_CLEARED_KEYS] = remaining.joinToString(",")
        }
    }

    suspend fun clearAutoAttendanceClearedKeys() {
        context.dataStore.edit { it.remove(Keys.AUTO_ATTENDANCE_CLEARED_KEYS) }
    }

    suspend fun getLastUserUid(): String? = context.dataStore.data.first()[Keys.LAST_USER_UID]

    suspend fun setLastUserUid(uid: String?) {
        context.dataStore.edit {
            if (uid.isNullOrBlank()) {
                it.remove(Keys.LAST_USER_UID)
            } else {
                it[Keys.LAST_USER_UID] = uid
            }
        }
    }

    suspend fun getInitialRestoreDoneUid(): String? =
        context.dataStore.data.first()[Keys.INITIAL_RESTORE_DONE_UID]

    suspend fun setInitialRestoreDoneUid(uid: String?) {
        context.dataStore.edit {
            if (uid.isNullOrBlank()) {
                it.remove(Keys.INITIAL_RESTORE_DONE_UID)
            } else {
                it[Keys.INITIAL_RESTORE_DONE_UID] = uid
            }
        }
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_MODE] = enabled }
    }

    suspend fun setDemoSeeded(seeded: Boolean) {
        context.dataStore.edit { it[Keys.DEMO_SEEDED] = seeded }
    }

    suspend fun isDemoSeeded(): Boolean {
        return context.dataStore.data.first()[Keys.DEMO_SEEDED] ?: false
    }

    suspend fun isZeroStateApplied(): Boolean {
        return context.dataStore.data.first()[Keys.ZERO_STATE_V1] ?: false
    }

    suspend fun setZeroStateApplied(applied: Boolean) {
        context.dataStore.edit {
            it[Keys.ZERO_STATE_V1] = applied
            if (applied) {
                it[Keys.DEMO_SEEDED] = false
                if (it[Keys.SHOP_PHONE] == "01711-009988") it.remove(Keys.SHOP_PHONE)
                if (it[Keys.SHOP_ADDRESS] == "নিউ মার্কেট সিটি কমপ্লেক্স, ঢাকা") it.remove(Keys.SHOP_ADDRESS)
            }
        }
    }

    suspend fun updateLastSync(millis: Long = System.currentTimeMillis()) {
        context.dataStore.edit { it[Keys.LAST_SYNC] = millis }
    }

    suspend fun updateShopProfile(name: String, phone: String, address: String) {
        context.dataStore.edit {
            it[Keys.SHOP_NAME] = name.ifBlank { ThemeDefaults.APP_NAME }
            it[Keys.SHOP_PHONE] = phone
            it[Keys.SHOP_ADDRESS] = address
        }
    }

    suspend fun updateThemeColors(
        primaryHex: String,
        secondaryHex: String,
        accentHex: String,
        bgHex: String
    ) {
        context.dataStore.edit {
            it[Keys.THEME_PRIMARY_HEX] = primaryHex
            it[Keys.THEME_SECONDARY_HEX] = secondaryHex
            it[Keys.THEME_ACCENT_HEX] = accentHex
            it[Keys.THEME_BG_HEX] = bgHex
        }
    }

    suspend fun updateThemePhotoConfig(
        photoPath: String?,
        opacity: Float,
        target: String
    ) {
        context.dataStore.edit {
            if (photoPath.isNullOrBlank()) {
                it.remove(Keys.THEME_PHOTO_PATH)
            } else {
                it[Keys.THEME_PHOTO_PATH] = photoPath
            }
            it[Keys.THEME_PHOTO_OPACITY] = opacity.coerceIn(0.05f, 0.90f)
            it[Keys.THEME_PHOTO_TARGET] = target
        }
    }

    suspend fun updateThemeCloudConfig(
        primaryHex: String,
        secondaryHex: String,
        accentHex: String,
        bgHex: String,
        photoOpacity: Float,
        photoTarget: String
    ) {
        context.dataStore.edit {
            it[Keys.THEME_PRIMARY_HEX] = primaryHex
            it[Keys.THEME_SECONDARY_HEX] = secondaryHex
            it[Keys.THEME_ACCENT_HEX] = accentHex
            it[Keys.THEME_BG_HEX] = bgHex
            it[Keys.THEME_PHOTO_OPACITY] = photoOpacity.coerceIn(0.05f, 0.90f)
            it[Keys.THEME_PHOTO_TARGET] = photoTarget
        }
    }

    suspend fun resetThemeToDefault() {
        context.dataStore.edit {
            it[Keys.DARK_MODE] = false
            it[Keys.THEME_PRIMARY_HEX] = ThemeDefaults.PRIMARY_HEX
            it[Keys.THEME_SECONDARY_HEX] = ThemeDefaults.SECONDARY_HEX
            it[Keys.THEME_ACCENT_HEX] = ThemeDefaults.ACCENT_HEX
            it[Keys.THEME_BG_HEX] = ThemeDefaults.BG_HEX
            it.remove(Keys.THEME_PHOTO_PATH)
            it[Keys.THEME_PHOTO_OPACITY] = ThemeDefaults.PHOTO_OPACITY
            it[Keys.THEME_PHOTO_TARGET] = ThemeDefaults.PHOTO_TARGET
        }
    }

    suspend fun setAppLock(enabled: Boolean, pinHash: String, biometricEnabled: Boolean) {
        context.dataStore.edit {
            it[Keys.APP_LOCK_ENABLED] = enabled
            it[Keys.APP_LOCK_PIN_HASH] = pinHash
            it[Keys.APP_LOCK_BIOMETRIC] = biometricEnabled
        }
    }

    suspend fun setReminderNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.REMINDERS_ENABLED] = enabled
        }
    }

    suspend fun togglePinnedProduct(productId: Long) {
        context.dataStore.edit { prefs ->
            val current = (prefs[Keys.PINNED_PRODUCT_IDS] ?: "")
                .split(",")
                .mapNotNull { it.trim().toLongOrNull() }
                .toMutableSet()
            if (!current.add(productId)) {
                current.remove(productId)
            }
            prefs[Keys.PINNED_PRODUCT_IDS] = current.joinToString(",")
        }
    }

    suspend fun setCustomModuleOrder(routes: List<String>) {
        context.dataStore.edit {
            it[Keys.CUSTOM_MODULE_ORDER] = routes.distinct().joinToString(",")
        }
    }

    suspend fun applyAllCloudSettings(
        shopName: String,
        shopPhone: String,
        shopAddress: String,
        darkMode: Boolean,
        primaryHex: String,
        secondaryHex: String,
        accentHex: String,
        bgHex: String,
        photoOpacity: Float,
        photoTarget: String,
        appLanguage: String?,
        appLockEnabled: Boolean?,
        appLockPinHash: String?,
        appLockBiometricEnabled: Boolean?,
        reminderNotificationsEnabled: Boolean?,
        pinnedProductIdsCsv: String?,
        customModuleOrderCsv: String?,
        restoredThemePhotoPath: String?
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SHOP_NAME] = shopName.ifBlank { ThemeDefaults.APP_NAME }
            prefs[Keys.SHOP_PHONE] = shopPhone
            prefs[Keys.SHOP_ADDRESS] = shopAddress
            prefs[Keys.DARK_MODE] = darkMode
            prefs[Keys.THEME_PRIMARY_HEX] = primaryHex
            prefs[Keys.THEME_SECONDARY_HEX] = secondaryHex
            prefs[Keys.THEME_ACCENT_HEX] = accentHex
            prefs[Keys.THEME_BG_HEX] = bgHex
            prefs[Keys.THEME_PHOTO_OPACITY] = photoOpacity.coerceIn(0.05f, 0.90f)
            prefs[Keys.THEME_PHOTO_TARGET] = photoTarget
            if (appLanguage != null) {
                prefs[Keys.APP_LANGUAGE] = if (appLanguage == "en") "en" else "bn"
            }
            if (appLockEnabled != null) prefs[Keys.APP_LOCK_ENABLED] = appLockEnabled
            if (appLockPinHash != null) prefs[Keys.APP_LOCK_PIN_HASH] = appLockPinHash
            if (appLockBiometricEnabled != null) prefs[Keys.APP_LOCK_BIOMETRIC] = appLockBiometricEnabled
            if (reminderNotificationsEnabled != null) prefs[Keys.REMINDERS_ENABLED] = reminderNotificationsEnabled
            if (pinnedProductIdsCsv != null) prefs[Keys.PINNED_PRODUCT_IDS] = pinnedProductIdsCsv
            if (customModuleOrderCsv != null) prefs[Keys.CUSTOM_MODULE_ORDER] = customModuleOrderCsv
            if (!restoredThemePhotoPath.isNullOrBlank()) {
                prefs[Keys.THEME_PHOTO_PATH] = restoredThemePhotoPath
            }
        }
    }

    suspend fun getLastMarketReminderDate(): String {
        return context.dataStore.data.first()[Keys.LAST_MARKET_REMINDER_DATE] ?: ""
    }

    suspend fun setLastMarketReminderDate(dateKey: String) {
        context.dataStore.edit {
            it[Keys.LAST_MARKET_REMINDER_DATE] = dateKey
        }
    }
}
