package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

object BengaliFormat {
    private val banglaDigits = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')

    private val banglaMonths = arrayOf(
        "জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন",
        "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর"
    )

    private val banglaMonthsShort = arrayOf(
        "জানু", "ফেব্রু", "মার্চ", "এপ্রি", "মে", "জুন",
        "জুলা", "আগ", "সেপ্টে", "অক্টো", "নভে", "ডিসে"
    )

    private val banglaWeekDaysShort = arrayOf("রবি", "সোম", "মঙ্গল", "বুধ", "বৃহঃ", "শুক্র", "শনি")

    fun toBengaliDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '0'..'9') {
                sb.append(banglaDigits[ch - '0'])
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun toBengaliDigits(number: Int): String = toBengaliDigits(number.toString())

    fun toBengaliDigits(number: Long): String = toBengaliDigits(number.toString())

    fun toEnglishDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val idx = banglaDigits.indexOf(ch)
            if (idx >= 0) {
                sb.append(('0' + idx))
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun parseAmount(input: String): Double {
        val cleaned = toEnglishDigits(input)
            .replace(",", "")
            .replace("৳", "")
            .trim()
        return cleaned.toDoubleOrNull() ?: 0.0
    }

    fun formatNumber(value: Double): String {
        val absVal = abs(value)
        val roundedTwo = (absVal * 100.0).roundToLong() / 100.0
        val whole = roundedTwo.toLong()
        val frac = ((roundedTwo - whole) * 100.0).roundToLong().toInt()
        val formattedWhole = formatSouthAsianGrouping(whole)
        val base = if (frac == 0) {
            formattedWhole
        } else {
            val fracStr = frac.toString().padStart(2, '0').trimEnd('0')
            "$formattedWhole.$fracStr"
        }
        val sign = if (value < -0.005) "-" else ""
        return toBengaliDigits("$sign$base")
    }

    fun formatTaka(value: Double, showPlus: Boolean = false): String {
        val prefix = when {
            value < -0.005 -> "-৳ "
            showPlus && value > 0.005 -> "+৳ "
            else -> "৳ "
        }
        return prefix + formatNumber(abs(value))
    }

    private fun formatSouthAsianGrouping(number: Long): String {
        val s = number.toString()
        if (s.length <= 3) return s
        val lastThree = s.takeLast(3)
        val remaining = s.dropLast(3)
        val sb = StringBuilder()
        var i = remaining.length
        var count = 0
        while (i > 0) {
            i--
            sb.append(remaining[i])
            count++
            if (count == 2 && i > 0) {
                sb.append(',')
                count = 0
            }
        }
        return sb.reverse().toString() + "," + lastThree
    }

    fun formatDate(millis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val day = toBengaliDigits(cal.get(Calendar.DAY_OF_MONTH))
        val month = banglaMonths[cal.get(Calendar.MONTH)]
        val year = toBengaliDigits(cal.get(Calendar.YEAR))
        return "$day $month $year"
    }

    fun formatShortDate(millis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val day = toBengaliDigits(cal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0'))
        val month = toBengaliDigits((cal.get(Calendar.MONTH) + 1).toString().padStart(2, '0'))
        val year = toBengaliDigits(cal.get(Calendar.YEAR).toString().takeLast(2))
        return "$day/$month/$year"
    }

    fun formatTime(millis: Long): String {
        val fmt = SimpleDateFormat("hh:mm a", Locale.ENGLISH)
        val raw = fmt.format(Date(millis))
        return toBengaliDigits(raw)
    }

    fun formatDateTime(millis: Long): String {
        return "${formatDate(millis)}, ${formatTime(millis)}"
    }

    fun formatCompactDate(millis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val day = toBengaliDigits(cal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0'))
        val month = banglaMonthsShort[cal.get(Calendar.MONTH)]
        val year = toBengaliDigits(cal.get(Calendar.YEAR))
        return "$day $month, $year"
    }

    fun formatCompactDateTime(millis: Long): String {
        return "${formatCompactDate(millis)}, ${formatTime(millis)}"
    }

    fun formatMonthYear(year: Int, monthZeroIndexed: Int): String {
        val safeMonth = monthZeroIndexed.coerceIn(0, 11)
        return "${banglaMonths[safeMonth]} ${toBengaliDigits(year)}"
    }

    fun monthNamesShort(): List<String> = banglaWeekDaysShort.toList()

    fun dateKey(year: Int, monthZeroIndexed: Int, day: Int): String {
        val m = (monthZeroIndexed + 1).toString().padStart(2, '0')
        val d = day.toString().padStart(2, '0')
        return "$year-$m-$d"
    }

    fun todayDateKey(): String {
        val cal = Calendar.getInstance()
        return dateKey(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    private val banglaWords0To99 = arrayOf(
        "শূন্য", "এক", "দুই", "তিন", "চার", "পাঁচ", "ছয়", "সাত", "আট", "নয়",
        "দশ", "এগারো", "বারো", "তেরো", "চৌদ্দ", "পনেরো", "ষোলো", "সতেরো", "আঠারো", "উনিশ",
        "বিশ", "একুশ", "বাইশ", "তেইশ", "চব্বিশ", "পঁচিশ", "ছাব্বিশ", "সাতাশ", "আটাশ", "ঊনত্রিশ",
        "ত্রিশ", "একত্রিশ", "বত্রিশ", "তেত্রিশ", "চৌত্রিশ", "পঁয়ত্রিশ", "ছত্রিশ", "সাঁইত্রিশ", "আটত্রিশ", "ঊনচল্লিশ",
        "চল্লিশ", "একচল্লিশ", "বিয়াল্লিশ", "তেতাল্লিশ", "চুয়াল্লিশ", "পঁয়তাল্লিশ", "ছেচল্লিশ", "সাতচল্লিশ", "আটচল্লিশ", "ঊনপঞ্চাশ",
        "পঞ্চাশ", "একান্ন", "বায়ান্ন", "তিপ্পান্ন", "চুয়ান্ন", "পঞ্চান্ন", "ছাপ্পান্ন", "সাতান্ন", "আটান্ন", "ঊনষাট",
        "ষাট", "একষট্টি", "বাষট্টি", "তেষট্টি", "চৌষট্টি", "পঁয়ষট্টি", "ছেষট্টি", "সাতষট্টি", "আটষট্টি", "ঊনসত্তর",
        "সত্তর", "একাত্তর", "বাহাত্তর", "তিয়াত্তর", "চুয়াত্তর", "পঁচাত্তর", "ছিয়াত্তর", "সাতাত্তর", "আটাত্তর", "ঊনআশি",
        "আশি", "একাশি", "বিরাশি", "তিরাশি", "চুরাশি", "পঁচাশি", "ছিয়াশি", "সাতাশি", "আটাশি", "ঊননব্বই",
        "নব্বই", "একানব্বই", "বিরানব্বই", "তিরানব্বই", "চুরানব্বই", "পঁচানব্বই", "ছিয়ানব্বই", "সাতানব্বই", "আটানব্বই", "নিরানব্বই"
    )

    private fun integerToBengaliWords(n: Long): String {
        if (n <= 0L) return banglaWords0To99[0]
        if (n < 100L) return banglaWords0To99[n.toInt()]

        val parts = mutableListOf<String>()
        val crores = n / 10_000_000L
        var rem = n % 10_000_000L
        if (crores > 0L) {
            parts.add("${integerToBengaliWords(crores)} কোটি")
        }
        val lakhs = (rem / 100_000L).toInt()
        rem %= 100_000L
        if (lakhs > 0) {
            parts.add("${banglaWords0To99[lakhs]} লক্ষ")
        }
        val thousands = (rem / 1_000L).toInt()
        rem %= 1_000L
        if (thousands > 0) {
            parts.add("${banglaWords0To99[thousands]} হাজার")
        }
        val hundreds = (rem / 100L).toInt()
        val lastTwo = (rem % 100L).toInt()
        if (hundreds > 0) {
            parts.add("${banglaWords0To99[hundreds]} শত")
        }
        if (lastTwo > 0) {
            parts.add(banglaWords0To99[lastTwo])
        }
        return parts.joinToString(" ")
    }

    fun amountInWordsBn(amount: Double): String {
        if (amount.isNaN() || amount.isInfinite()) return "শূন্য টাকা মাত্র"
        val isNegative = amount < -0.005
        val totalPoisha = (abs(amount) * 100.0).roundToLong()
        if (totalPoisha == 0L) return "শূন্য টাকা মাত্র"

        val taka = totalPoisha / 100L
        val poisha = (totalPoisha % 100L).toInt()

        val sb = StringBuilder()
        if (isNegative) sb.append("ঋণাত্মক ")
        if (taka > 0L) {
            sb.append(integerToBengaliWords(taka)).append(" টাকা")
        }
        if (poisha > 0) {
            if (taka > 0L) sb.append(" ")
            sb.append(banglaWords0To99[poisha]).append(" পয়সা")
        }
        sb.append(" মাত্র")
        return sb.toString()
    }
}
