package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import android.util.Base64
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

object ImageUtils {

    fun createTempCameraImageUri(context: Context): Uri {
        val cacheDir = File(context.cacheDir, "camera_photos").apply {
            if (!exists()) mkdirs()
        }
        val tempFile = File(cacheDir, "cam_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            tempFile
        )
    }

    suspend fun compressAndSaveReceiptImage(context: Context, sourceUri: Uri): String? =
        withContext(Dispatchers.IO) {
            try {
                val resolver = context.contentResolver
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(sourceUri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }

                val maxDim = 1024
                var inSampleSize = 1
                val srcW = boundsOpts.outWidth
                val srcH = boundsOpts.outHeight
                if (srcW > maxDim || srcH > maxDim) {
                    val halfW = srcW / 2
                    val halfH = srcH / 2
                    while ((halfW / inSampleSize) >= maxDim && (halfH / inSampleSize) >= maxDim) {
                        inSampleSize *= 2
                    }
                }

                val decodeOpts = BitmapFactory.Options().apply {
                    this.inSampleSize = inSampleSize
                }
                val decoded = resolver.openInputStream(sourceUri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: return@withContext null

                val scale = max(decoded.width, decoded.height).let {
                    if (it > maxDim) maxDim.toFloat() / it.toFloat() else 1f
                }
                val finalBitmap = if (scale < 1f) {
                    val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                    val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                        if (it != decoded) decoded.recycle()
                    }
                } else {
                    decoded
                }

                val receiptsDir = File(context.filesDir, "receipts").apply {
                    if (!exists()) mkdirs()
                }
                val outFile = File(receiptsDir, "receipt_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outFile).use { fos ->
                    finalBitmap.compress(Bitmap.CompressFormat.JPEG, 72, fos)
                }
                finalBitmap.recycle()
                outFile.absolutePath
            } catch (_: Exception) {
                null
            }
        }

    suspend fun compressAndSaveThemeImage(context: Context, sourceUri: Uri): String? =
        withContext(Dispatchers.IO) {
            try {
                val resolver = context.contentResolver
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(sourceUri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }

                val maxDim = 1280
                var inSampleSize = 1
                val srcW = boundsOpts.outWidth
                val srcH = boundsOpts.outHeight
                if (srcW > maxDim || srcH > maxDim) {
                    val halfW = srcW / 2
                    val halfH = srcH / 2
                    while ((halfW / inSampleSize) >= maxDim && (halfH / inSampleSize) >= maxDim) {
                        inSampleSize *= 2
                    }
                }

                val decodeOpts = BitmapFactory.Options().apply {
                    this.inSampleSize = inSampleSize
                }
                val decoded = resolver.openInputStream(sourceUri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: return@withContext null

                val scale = max(decoded.width, decoded.height).let {
                    if (it > maxDim) maxDim.toFloat() / it.toFloat() else 1f
                }
                val finalBitmap = if (scale < 1f) {
                    val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                    val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                        if (it != decoded) decoded.recycle()
                    }
                } else {
                    decoded
                }

                val themesDir = File(context.filesDir, "themes").apply {
                    if (!exists()) mkdirs()
                }
                themesDir.listFiles()?.forEach { old -> old.delete() }
                val outFile = File(themesDir, "theme_bg_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outFile).use { fos ->
                    finalBitmap.compress(Bitmap.CompressFormat.JPEG, 82, fos)
                }
                finalBitmap.recycle()
                outFile.absolutePath
            } catch (_: Exception) {
                null
            }
        }

    suspend fun compressAndSaveProductImage(context: Context, sourceUri: Uri): String? =
        withContext(Dispatchers.IO) {
            try {
                val resolver = context.contentResolver
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(sourceUri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }

                val maxDim = 800
                var inSampleSize = 1
                val srcW = boundsOpts.outWidth
                val srcH = boundsOpts.outHeight
                if (srcW > maxDim || srcH > maxDim) {
                    val halfW = srcW / 2
                    val halfH = srcH / 2
                    while ((halfW / inSampleSize) >= maxDim && (halfH / inSampleSize) >= maxDim) {
                        inSampleSize *= 2
                    }
                }

                val decodeOpts = BitmapFactory.Options().apply {
                    this.inSampleSize = inSampleSize
                }
                val decoded = resolver.openInputStream(sourceUri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: return@withContext null

                val scale = max(decoded.width, decoded.height).let {
                    if (it > maxDim) maxDim.toFloat() / it.toFloat() else 1f
                }
                val finalBitmap = if (scale < 1f) {
                    val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                    val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                        if (it != decoded) decoded.recycle()
                    }
                } else {
                    decoded
                }

                val productsDir = File(context.filesDir, "products").apply {
                    if (!exists()) mkdirs()
                }
                val outFile = File(productsDir, "prod_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outFile).use { fos ->
                    finalBitmap.compress(Bitmap.CompressFormat.JPEG, 78, fos)
                }
                finalBitmap.recycle()
                outFile.absolutePath
            } catch (_: Exception) {
                null
            }
        }

    suspend fun encodeProductPhotoToBase64(filePath: String): String =
        withContext(Dispatchers.IO) {
            try {
                if (filePath.isBlank()) return@withContext ""
                val file = File(filePath)
                if (!file.exists()) return@withContext ""

                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, boundsOpts)

                val maxDim = 320
                var inSampleSize = 1
                val srcW = boundsOpts.outWidth
                val srcH = boundsOpts.outHeight
                if (srcW > maxDim || srcH > maxDim) {
                    val halfW = srcW / 2
                    val halfH = srcH / 2
                    while ((halfW / inSampleSize) >= maxDim && (halfH / inSampleSize) >= maxDim) {
                        inSampleSize *= 2
                    }
                }

                val decodeOpts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
                val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
                    ?: return@withContext ""

                val scale = max(decoded.width, decoded.height).let {
                    if (it > maxDim) maxDim.toFloat() / it.toFloat() else 1f
                }
                val thumb = if (scale < 1f) {
                    val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                    val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                        if (it != decoded) decoded.recycle()
                    }
                } else {
                    decoded
                }

                var encoded = ""
                for (quality in intArrayOf(65, 50, 38, 28)) {
                    val baos = ByteArrayOutputStream()
                    thumb.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                    val candidate = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                    if (candidate.length <= 120_000) {
                        encoded = candidate
                        break
                    }
                }
                thumb.recycle()
                encoded
            } catch (_: Exception) {
                ""
            }
        }

    suspend fun restoreProductPhotoFromBase64(
        context: Context,
        productId: Long,
        base64Data: String
    ): String = restoreImageFromBase64(
        context = context,
        subdir = "products",
        fileName = "prod_cloud_${productId}.jpg",
        base64Data = base64Data
    )

    suspend fun encodeReceiptPhotoToBase64(filePath: String): String =
        encodeFileToBase64(filePath = filePath, maxDim = 480, maxLength = 120_000)

    suspend fun restoreReceiptPhotoFromBase64(
        context: Context,
        entryId: Long,
        base64Data: String
    ): String = restoreImageFromBase64(
        context = context,
        subdir = "receipts",
        fileName = "receipt_cloud_${entryId}.jpg",
        base64Data = base64Data
    )

    suspend fun encodeThemePhotoToBase64(filePath: String): String =
        encodeFileToBase64(filePath = filePath, maxDim = 640, maxLength = 120_000)

    suspend fun restoreThemePhotoFromBase64(
        context: Context,
        base64Data: String
    ): String = restoreImageFromBase64(
        context = context,
        subdir = "themes",
        fileName = "theme_bg_cloud.jpg",
        base64Data = base64Data
    )

    private suspend fun encodeFileToBase64(
        filePath: String,
        maxDim: Int,
        maxLength: Int
    ): String = withContext(Dispatchers.IO) {
        try {
            if (filePath.isBlank()) return@withContext ""
            val file = File(filePath)
            if (!file.exists()) return@withContext ""

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, boundsOpts)

            var inSampleSize = 1
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            if (srcW > maxDim || srcH > maxDim) {
                val halfW = srcW / 2
                val halfH = srcH / 2
                while ((halfW / inSampleSize) >= maxDim && (halfH / inSampleSize) >= maxDim) {
                    inSampleSize *= 2
                }
            }

            val decodeOpts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
                ?: return@withContext ""

            val scale = max(decoded.width, decoded.height).let {
                if (it > maxDim) maxDim.toFloat() / it.toFloat() else 1f
            }
            val thumb = if (scale < 1f) {
                val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it != decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            var encoded = ""
            for (quality in intArrayOf(65, 50, 38, 28, 20)) {
                val baos = ByteArrayOutputStream()
                thumb.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                val candidate = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                if (candidate.length <= maxLength) {
                    encoded = candidate
                    break
                }
            }
            thumb.recycle()
            encoded
        } catch (_: Exception) {
            ""
        }
    }

    private suspend fun restoreImageFromBase64(
        context: Context,
        subdir: String,
        fileName: String,
        base64Data: String
    ): String = withContext(Dispatchers.IO) {
        try {
            if (base64Data.isBlank()) return@withContext ""
            val bytes = Base64.decode(base64Data, Base64.DEFAULT)
            if (bytes.isEmpty()) return@withContext ""
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: return@withContext ""
            bitmap.recycle()

            val dir = File(context.filesDir, subdir).apply {
                if (!exists()) mkdirs()
            }
            val outFile = File(dir, fileName)
            FileOutputStream(outFile).use { fos ->
                fos.write(bytes)
            }
            outFile.absolutePath
        } catch (_: Exception) {
            ""
        }
    }

    data class ExtractedThemeColors(
        val primaryHex: String,
        val secondaryHex: String,
        val accentHex: String,
        val bgHex: String
    )

    suspend fun extractThemePaletteFromImage(imagePath: String): ExtractedThemeColors? =
        withContext(Dispatchers.IO) {
            try {
                val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                val bmp = BitmapFactory.decodeFile(imagePath, opts) ?: return@withContext null
                val scaled = Bitmap.createScaledBitmap(bmp, 24, 24, true)
                if (scaled != bmp) bmp.recycle()

                val buckets = mutableMapOf<Int, MutableList<Int>>()
                val hsl = FloatArray(3)
                for (y in 0 until scaled.height) {
                    for (x in 0 until scaled.width) {
                        val pixel = scaled.getPixel(x, y)
                        android.graphics.Color.colorToHSV(pixel, hsl)
                        val sat = hsl[1]
                        val valLum = hsl[2]
                        if (valLum < 0.12f || valLum > 0.96f) continue
                        val hueBucket = ((hsl[0] / 24f).toInt()).coerceIn(0, 14)
                        val scoreWeight = if (sat > 0.25f) 2 else 1
                        repeat(scoreWeight) {
                            buckets.getOrPut(hueBucket) { mutableListOf() }.add(pixel)
                        }
                    }
                }
                scaled.recycle()

                val sortedBuckets = buckets.values.sortedByDescending { it.size }
                val primaryColor = sortedBuckets.getOrNull(0)?.let { avgColor(it) }
                    ?: android.graphics.Color.parseColor("#1565C0")
                val secondaryColor = sortedBuckets.getOrNull(1)?.let { avgColor(it) }
                    ?: shiftHueOrBrightness(primaryColor, hueDelta = 24f, satFactor = 0.95f, valFactor = 1.12f)
                val accentColor = shiftHueOrBrightness(primaryColor, hueDelta = -12f, satFactor = 1.08f, valFactor = 0.72f)
                val bgColor = makePastelTint(primaryColor)

                ExtractedThemeColors(
                    primaryHex = toHex(clampVibrant(primaryColor)),
                    secondaryHex = toHex(clampVibrant(secondaryColor)),
                    accentHex = toHex(clampDeep(accentColor)),
                    bgHex = toHex(bgColor)
                )
            } catch (_: Exception) {
                null
            }
        }

    private fun avgColor(pixels: List<Int>): Int {
        var r = 0L
        var g = 0L
        var b = 0L
        for (p in pixels) {
            r += android.graphics.Color.red(p)
            g += android.graphics.Color.green(p)
            b += android.graphics.Color.blue(p)
        }
        val n = pixels.size.coerceAtLeast(1)
        return android.graphics.Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }

    private fun shiftHueOrBrightness(color: Int, hueDelta: Float, satFactor: Float, valFactor: Float): Int {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color, hsv)
        hsv[0] = ((hsv[0] + hueDelta) % 360f + 360f) % 360f
        hsv[1] = (hsv[1] * satFactor).coerceIn(0.32f, 0.92f)
        hsv[2] = (hsv[2] * valFactor).coerceIn(0.28f, 0.88f)
        return android.graphics.Color.HSVToColor(hsv)
    }

    private fun clampVibrant(color: Int): Int {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color, hsv)
        hsv[1] = hsv[1].coerceIn(0.45f, 0.88f)
        hsv[2] = hsv[2].coerceIn(0.42f, 0.80f)
        return android.graphics.Color.HSVToColor(hsv)
    }

    private fun clampDeep(color: Int): Int {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color, hsv)
        hsv[1] = hsv[1].coerceIn(0.50f, 0.92f)
        hsv[2] = hsv[2].coerceIn(0.30f, 0.62f)
        return android.graphics.Color.HSVToColor(hsv)
    }

    private fun makePastelTint(color: Int): Int {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color, hsv)
        hsv[1] = 0.08f
        hsv[2] = 0.97f
        return android.graphics.Color.HSVToColor(hsv)
    }

    private fun toHex(color: Int): String = String.format("#%06X", 0xFFFFFF and color)
}

data class FallbackContact(
    val name: String,
    val phone: String,
    val address: String
)

data class PickedContactInfo(
    val name: String,
    val phone: String,
    val companyOrAddress: String = ""
)

object ContactHelper {
    val fallbackDirectory = listOf(
        FallbackContact("আরিফুর রহমান", "01711-234567", "মিরপুর-১০, ঢাকা"),
        FallbackContact("সাদিয়া আফরিন", "01819-876543", "ধানমন্ডি, ঢাকা"),
        FallbackContact("মাহমুদুল হাসান", "01912-345678", "উত্তরা সেক্টর-৭, ঢাকা"),
        FallbackContact("তানভীর আহমেদ", "01675-998877", "চকবাজার, চট্টগ্রাম"),
        FallbackContact("নুসরাত জাহান", "01552-443322", "জিন্দাবাজার, সিলেট"),
        FallbackContact("কামরুল ইসলাম", "01744-556677", "সাহেববাজার, রাজশাহী"),
        FallbackContact("ফারহানা ইয়াসমিন", "01822-112233", "শিববাড়ি, খুলনা"),
        FallbackContact("জহিরুল হক", "01311-778899", "সদর রোড, বরিশাল")
    )

    fun extractContactFromUri(context: Context, contactUri: Uri): Pair<String, String>? {
        val rich = extractRichContactFromUri(context, contactUri) ?: return null
        return rich.name to rich.phone
    }

    fun extractRichContactFromUri(context: Context, contactUri: Uri): PickedContactInfo? {
        return try {
            val resolver = context.contentResolver
            var name = ""
            var phone = ""
            var contactId = -1L

            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID
            )
            resolver.query(contactUri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                    if (nameIdx >= 0) name = cursor.getString(nameIdx).orEmpty()
                    if (numIdx >= 0) phone = cursor.getString(numIdx).orEmpty()
                    if (idIdx >= 0) contactId = cursor.getLong(idIdx)
                }
            }
            if (name.isBlank() && phone.isBlank()) {
                resolver.query(contactUri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                        if (nameIdx >= 0) name = cursor.getString(nameIdx).orEmpty()
                        val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                        if (numIdx >= 0) phone = cursor.getString(numIdx).orEmpty()
                        val cidIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                        val rawIdIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
                        if (cidIdx >= 0) {
                            contactId = cursor.getLong(cidIdx)
                        } else if (rawIdIdx >= 0) {
                            contactId = cursor.getLong(rawIdIdx)
                        }
                    }
                }
            }

            var companyOrAddress = ""
            if (contactId > 0L) {
                // 1. Prefer Organization.COMPANY (user's phonebook company name -> address)
                try {
                    resolver.query(
                        ContactsContract.Data.CONTENT_URI,
                        arrayOf(
                            ContactsContract.CommonDataKinds.Organization.COMPANY,
                            ContactsContract.CommonDataKinds.Organization.DEPARTMENT,
                            ContactsContract.CommonDataKinds.Organization.TITLE
                        ),
                        "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                        arrayOf(contactId.toString(), ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE),
                        null
                    )?.use { orgCursor ->
                        while (orgCursor.moveToNext()) {
                            val cIdx = orgCursor.getColumnIndex(ContactsContract.CommonDataKinds.Organization.COMPANY)
                            val dIdx = orgCursor.getColumnIndex(ContactsContract.CommonDataKinds.Organization.DEPARTMENT)
                            val tIdx = orgCursor.getColumnIndex(ContactsContract.CommonDataKinds.Organization.TITLE)
                            val comp = if (cIdx >= 0) orgCursor.getString(cIdx).orEmpty().trim() else ""
                            val dept = if (dIdx >= 0) orgCursor.getString(dIdx).orEmpty().trim() else ""
                            val title = if (tIdx >= 0) orgCursor.getString(tIdx).orEmpty().trim() else ""
                            val candidate = comp.ifBlank { dept.ifBlank { title } }
                            if (candidate.isNotBlank()) {
                                companyOrAddress = candidate
                                break
                            }
                        }
                    }
                } catch (_: SecurityException) {
                } catch (_: Exception) {
                }

                // 2. Fallback to postal address if no company name stored
                if (companyOrAddress.isBlank()) {
                    try {
                        resolver.query(
                            ContactsContract.Data.CONTENT_URI,
                            arrayOf(ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS),
                            "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                            arrayOf(contactId.toString(), ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE),
                            null
                        )?.use { addrCursor ->
                            if (addrCursor.moveToFirst()) {
                                val aIdx = addrCursor.getColumnIndex(
                                    ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS
                                )
                                if (aIdx >= 0) {
                                    companyOrAddress = addrCursor.getString(aIdx).orEmpty()
                                        .replace('\n', ',')
                                        .trim()
                                }
                            }
                        }
                    } catch (_: SecurityException) {
                    } catch (_: Exception) {
                    }
                }
            }

            val cleanPhone = BengaliFormat.toEnglishDigits(phone).replace(Regex("[^0-9+]"), "").trim()
            val finalPhone = if (cleanPhone.isNotBlank()) cleanPhone else BengaliFormat.toEnglishDigits(phone).trim()
            if (name.isBlank() && finalPhone.isBlank()) {
                null
            } else {
                PickedContactInfo(
                    name = name.trim(),
                    phone = finalPhone,
                    companyOrAddress = companyOrAddress.trim()
                )
            }
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }
}
