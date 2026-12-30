package com.example.util

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.math.floor

/**
 * Pure-Kotlin helper for:
 * 1. Capturing the current GPS location using Android LocationManager (foreground-only, no extra SDK).
 * 2. Encoding latitude/longitude into a standard Google Open Location Code (Plus Code).
 * 3. Formatting/parsing direction-ready Google Maps URLs synced to Firestore.
 * 4. Launching turn-by-turn Google Maps directions directly to the saved shop coordinates.
 */
object LocationCodeHelper {

    private const val OLC_ALPHABET = "23456789CFGHJMPQRVWX"
    private const val SEPARATOR = '+'
    private const val SEPARATOR_POSITION = 8
    private const val LAT_MAX = 90.0
    private const val LNG_MAX = 180.0
    private const val CODE_LENGTH = 10

    private val COORD_QUERY_REGEX = Regex(
        """(?:query=|destination=|q=|@)(-?\d{1,2}\.\d+),\s*(-?\d{1,3}\.\d+)"""
    )
    private val RAW_COORDS_REGEX = Regex(
        """^\s*(-?\d{1,2}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)\s*$"""
    )

    data class CapturedLocation(
        val latitude: Double,
        val longitude: Double,
        val plusCode: String,
        val mapsUrl: String,
        val accuracyMeters: Float
    )

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    /**
     * Standard Open Location Code (Google Plus Code) 10-character encoder.
     * Example output: "7M82QH9X+V4"
     */
    fun encodePlusCode(latitude: Double, longitude: Double): String {
        var lat = latitude.coerceIn(-LAT_MAX, LAT_MAX)
        if (lat == LAT_MAX) lat -= 0.000125
        var lng = longitude
        while (lng < -LNG_MAX) lng += 360.0
        while (lng >= LNG_MAX) lng -= 360.0

        var adjustedLat = lat + LAT_MAX
        var adjustedLng = lng + LNG_MAX

        val code = StringBuilder()
        var latDigitVal = 20.0
        var lngDigitVal = 20.0

        var i = 0
        while (i < CODE_LENGTH) {
            if (i == SEPARATOR_POSITION) {
                code.append(SEPARATOR)
            }
            val latDigit = floor(adjustedLat / latDigitVal).toInt().coerceIn(0, 19)
            val lngDigit = floor(adjustedLng / lngDigitVal).toInt().coerceIn(0, 19)
            adjustedLat -= latDigit * latDigitVal
            adjustedLng -= lngDigit * lngDigitVal

            code.append(OLC_ALPHABET[latDigit])
            code.append(OLC_ALPHABET[lngDigit])

            latDigitVal /= 20.0
            lngDigitVal /= 20.0
            i += 2
        }
        return code.toString()
    }

    fun formatMapsUrl(latitude: Double, longitude: Double): String {
        return String.format(
            Locale.US,
            "https://www.google.com/maps/search/?api=1&query=%.6f,%.6f",
            latitude,
            longitude
        )
    }

    fun extractCoords(locationUrl: String): Pair<Double, Double>? {
        val raw = locationUrl.trim()
        if (raw.isEmpty()) return null
        val match = COORD_QUERY_REGEX.find(raw) ?: RAW_COORDS_REGEX.find(raw) ?: return null
        val lat = match.groupValues[1].toDoubleOrNull() ?: return null
        val lng = match.groupValues[2].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
        return lat to lng
    }

    fun displayCodeBadge(locationUrl: String): String? {
        val coords = extractCoords(locationUrl) ?: return null
        val plus = encodePlusCode(coords.first, coords.second)
        return String.format(Locale.US, "%s  (%.5f, %.5f)", plus, coords.first, coords.second)
    }

    fun buildShareText(
        name: String,
        phone: String,
        address: String,
        locationUrl: String
    ): String = buildString {
        if (name.isNotBlank()) append("দোকান: ${name.trim()}\n")
        if (phone.isNotBlank()) append("ফোন: ${BengaliFormat.toEnglishDigits(phone.trim())}\n")
        if (address.isNotBlank()) append("ঠিকানা: ${address.trim()}\n")
        val coords = extractCoords(locationUrl)
        if (coords != null) {
            append("ম্যাপ কোড: ${encodePlusCode(coords.first, coords.second)}\n")
        }
        val cleanUrl = locationUrl.trim()
        if (cleanUrl.isNotBlank()) {
            append("লোকেশন লিংক: $cleanUrl")
        }
    }.trim()

    fun copyLocationToClipboard(
        context: Context,
        name: String,
        phone: String,
        address: String,
        locationUrl: String
    ): Boolean {
        val text = buildShareText(name, phone, address, locationUrl)
        if (text.isBlank()) return false
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Shop Location", text))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareLocation(
        context: Context,
        name: String,
        phone: String,
        address: String,
        locationUrl: String,
        onError: (String) -> Unit
    ) {
        val text = buildShareText(name, phone, address, locationUrl)
        if (text.isBlank()) {
            onError("শেয়ার করার মতো লোকেশন তথ্য নেই")
            return
        }
        try {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(shareIntent, "লোকেশন শেয়ার করুন"))
        } catch (_: Exception) {
            onError("শেয়ার অ্যাপ খোলা যায়নি")
        }
    }

    fun openDirections(
        context: Context,
        locationUrl: String,
        address: String = "",
        marketArea: String = "",
        onError: (String) -> Unit
    ) {
        val coords = extractCoords(locationUrl)
        if (coords != null) {
            val navUri = Uri.parse(
                String.format(Locale.US, "google.navigation:q=%.6f,%.6f", coords.first, coords.second)
            )
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, navUri))
                return
            } catch (_: Exception) {
                val webDirUri = Uri.parse(
                    String.format(
                        Locale.US,
                        "https://www.google.com/maps/dir/?api=1&destination=%.6f,%.6f",
                        coords.first,
                        coords.second
                    )
                )
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, webDirUri))
                    return
                } catch (_: Exception) {
                    // Fall through to generic handling below
                }
            }
        }

        val raw = locationUrl.trim()
        val fallbackUri = when {
            raw.isNotEmpty() && (
                raw.startsWith("http://", ignoreCase = true) ||
                    raw.startsWith("https://", ignoreCase = true) ||
                    raw.startsWith("geo:", ignoreCase = true)
                ) -> Uri.parse(raw)
            raw.isNotEmpty() && (
                raw.startsWith("maps.app.goo.gl", ignoreCase = true) ||
                    raw.startsWith("goo.gl/", ignoreCase = true) ||
                    raw.startsWith("maps.google.", ignoreCase = true) ||
                    raw.startsWith("www.google.", ignoreCase = true) ||
                    raw.startsWith("google.com/maps", ignoreCase = true)
                ) -> Uri.parse("https://$raw")
            raw.isNotEmpty() -> Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${Uri.encode(raw)}")
            else -> {
                val query = listOf(address.trim(), marketArea.trim())
                    .filter { it.isNotBlank() }
                    .joinToString(", ")
                if (query.isBlank()) {
                    onError("ম্যাপ লিংক বা ঠিকানা দেওয়া নেই")
                    return
                }
                Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${Uri.encode(query)}")
            }
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, fallbackUri))
        } catch (_: Exception) {
            onError("ম্যাপ অ্যাপ খোলা যায়নি")
        }
    }

    /**
     * Fetches a single fresh foreground GPS/Network location fix and returns a CapturedLocation.
     * Falls back cleanly to a recent last-known location if GPS times out.
     */
    @Suppress("MissingPermission")
    fun fetchCurrentLocation(
        context: Context,
        onResult: (CapturedLocation) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!hasLocationPermission(context)) {
            onError("লোকেশন অনুমতি দিন")
            return
        }

        val lm = context.applicationContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm == null) {
            onError("এই ফোনে লোকেশন সেবা পাওয়া যায়নি")
            return
        }

        val gpsEnabled = try { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) } catch (_: Exception) { false }
        val networkEnabled = try { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) } catch (_: Exception) { false }
        if (!gpsEnabled && !networkEnabled) {
            onError("ফোনের লোকেশন (GPS) চালু করে আবার চেষ্টা করুন")
            return
        }

        val bestLastKnown: Location? = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        ).mapNotNull { provider ->
            try { lm.getLastKnownLocation(provider) } catch (_: Exception) { null }
        }.maxByOrNull { it.time }

        fun emitLocation(loc: Location) {
            val plusCode = encodePlusCode(loc.latitude, loc.longitude)
            val url = formatMapsUrl(loc.latitude, loc.longitude)
            onResult(
                CapturedLocation(
                    latitude = loc.latitude,
                    longitude = loc.longitude,
                    plusCode = plusCode,
                    mapsUrl = url,
                    accuracyMeters = loc.accuracy
                )
            )
        }

        // If we have a fresh & accurate fix (< 60 seconds old, < 60m accuracy), use immediately to save GPS battery
        if (bestLastKnown != null &&
            (System.currentTimeMillis() - bestLastKnown.time) < 60_000L &&
            bestLastKnown.accuracy in 0.1f..60f
        ) {
            emitLocation(bestLastKnown)
            return
        }

        val handler = Handler(Looper.getMainLooper())
        var completed = false
        val primaryProvider = if (gpsEnabled) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val cancelSignal = CancellationSignal()
            val timeoutRunnable = Runnable {
                if (!completed) {
                    completed = true
                    cancelSignal.cancel()
                    if (bestLastKnown != null) {
                        emitLocation(bestLastKnown)
                    } else {
                        onError("লোকেশন পাওয়া যায়নি। খোলা জায়গায় দাঁড়িয়ে আবার চেষ্টা করুন")
                    }
                }
            }
            handler.postDelayed(timeoutRunnable, 9_000L)
            try {
                lm.getCurrentLocation(
                    primaryProvider,
                    cancelSignal,
                    ContextCompat.getMainExecutor(context)
                ) { location ->
                    if (completed) return@getCurrentLocation
                    completed = true
                    handler.removeCallbacks(timeoutRunnable)
                    if (location != null) {
                        emitLocation(location)
                    } else if (bestLastKnown != null) {
                        emitLocation(bestLastKnown)
                    } else {
                        onError("লোকেশন নির্ণয় করা যায়নি, আবার চেষ্টা করুন")
                    }
                }
            } catch (_: Exception) {
                if (!completed) {
                    completed = true
                    handler.removeCallbacks(timeoutRunnable)
                    if (bestLastKnown != null) emitLocation(bestLastKnown)
                    else onError("লোকেশন নিতে সমস্যা হয়েছে")
                }
            }
        } else {
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (completed) return
                    completed = true
                    handler.removeCallbacksAndMessages(null)
                    try { lm.removeUpdates(this) } catch (_: Exception) {}
                    emitLocation(location)
                }

                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }
            handler.postDelayed({
                if (!completed) {
                    completed = true
                    try { lm.removeUpdates(listener) } catch (_: Exception) {}
                    if (bestLastKnown != null) emitLocation(bestLastKnown)
                    else onError("লোকেশন পাওয়া যায়নি। খোলা জায়গায় দাঁড়িয়ে আবার চেষ্টা করুন")
                }
            }, 9_000L)
            try {
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(primaryProvider, listener, Looper.getMainLooper())
            } catch (_: Exception) {
                if (!completed) {
                    completed = true
                    handler.removeCallbacksAndMessages(null)
                    if (bestLastKnown != null) emitLocation(bestLastKnown)
                    else onError("লোকেশন নিতে সমস্যা হয়েছে")
                }
            }
        }
    }
}
