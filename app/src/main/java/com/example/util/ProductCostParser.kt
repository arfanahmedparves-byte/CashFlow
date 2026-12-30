package com.example.util

/**
 * Shared parser for product detailed descriptions and line-by-line production cost notes.
 * Supports:
 * - 3-column material cost lines: "কাপড় | ২ গজ | ১২০ টাকা" (name | quantity | price)
 * - Legacy 2-column lines: "কাপড়: ১২০ টাকা" / "মজুরি: ৳40" / "প্যাকিং = 15 tk"
 * While skipping dimensions, ranges, weights, codes, phone numbers, or narrative notes
 * on legacy 2-column lines (e.g. "ওজন: ২৯০-৩০০ গ্রাম", "সাইজ: ১৪×১৪", "ফোন: ০১৭...").
 */
object ProductCostParser {
    sealed interface Line {
        data class KeyValue(
            val label: String,
            val value: String,
            val costAmount: Double?,
            val quantity: String = ""
        ) : Line

        data class Note(val text: String) : Line
    }

    data class Summary(
        val lines: List<Line>,
        val totalCost: Double,
        val costLineCount: Int
    ) {
        val hasAutoCost: Boolean get() = costLineCount > 0 && totalCost > 0.005
    }

    private val separators = charArrayOf(':', '=', '—', '–')

    private val numericCostRegex = Regex(
        """^(?:৳\s*)?([0-9]+(?:\.[0-9]{1,2})?)\s*(?:টাকা|৳|tk\.?|taka|/-)?$""",
        RegexOption.IGNORE_CASE
    )

    private val nonCostLabelKeywords = listOf(
        "ফোন", "নাম্বার", "নম্বর", "মোবাইল", "phone", "mobile", "tel",
        "কোড", "বারকোড", "code", "barcode", "sku",
        "মডেল", "সাল", "তারিখ", "ব্যাচ", "model", "year", "date", "batch",
        "সাইজ", "size", "ওজন", "weight", "পিস", "qty", "পরিমাণ", "সংখ্যা", "মেয়াদ"
    )

    fun formatMaterialLine(label: String, quantity: String, amount: Double): String {
        val cleanLabel = label.replace("|", "/").replace("\n", " ").trim().ifBlank { "অন্যান্য খরচ" }
        val cleanQty = quantity.replace("|", "/").replace("\n", " ").trim()
        val formattedAmt = BengaliFormat.formatNumber(amount)
        return if (cleanQty.isNotEmpty()) {
            "$cleanLabel | $cleanQty | $formattedAmt টাকা"
        } else {
            "$cleanLabel: $formattedAmt টাকা"
        }
    }

    fun parse(raw: String): Summary {
        if (raw.isBlank()) return Summary(emptyList(), 0.0, 0)
        val parsed = mutableListOf<Line>()
        var total = 0.0
        var costCount = 0

        raw.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { line ->
                // 1) Explicit 3-column material cost format: "নাম | পরিমাণ | টাকা"
                if (line.contains('|')) {
                    val parts = line.split('|').map { it.trim() }
                    if (parts.size == 3) {
                        val label = parts[0].trimStart('•', '-', '*').trim()
                        val rawQty = parts[1]
                        val qty = if (rawQty == "—" || rawQty == "-") "" else rawQty
                        val value = parts[2]
                        val cost = parseCostAmount(label, value, skipKeywordFilter = true)
                        if (label.isNotEmpty() && cost != null) {
                            total += cost
                            costCount++
                            parsed.add(
                                Line.KeyValue(
                                    label = label,
                                    value = value,
                                    costAmount = cost,
                                    quantity = qty
                                )
                            )
                            return@forEach
                        }
                    }
                }

                // 2) Legacy 2-column format: "নাম: টাকা"
                val sepIdx = line.indexOfAny(separators)
                if (sepIdx in 1 until line.lastIndex) {
                    val label = line.substring(0, sepIdx).trim().trimStart('•', '-', '*').trim()
                    val value = line.substring(sepIdx + 1).trim()
                    if (label.isNotEmpty() && value.isNotEmpty()) {
                        val cost = parseCostAmount(label, value, skipKeywordFilter = false)
                        if (cost != null) {
                            total += cost
                            costCount++
                        }
                        parsed.add(Line.KeyValue(label = label, value = value, costAmount = cost))
                    } else {
                        parsed.add(Line.Note(line))
                    }
                } else {
                    parsed.add(Line.Note(line.trimStart('•', ' ').ifBlank { line }))
                }
            }

        return Summary(lines = parsed, totalCost = total, costLineCount = costCount)
    }

    private fun parseCostAmount(
        label: String,
        value: String,
        skipKeywordFilter: Boolean
    ): Double? {
        if (!skipKeywordFilter) {
            val lowerLabel = label.lowercase()
            if (nonCostLabelKeywords.any { lowerLabel.contains(it) }) return null
        }

        val normalized = BengaliFormat.toEnglishDigits(value)
            .replace(",", "")
            .trim()
        val match = numericCostRegex.matchEntire(normalized) ?: return null
        val num = match.groupValues.getOrNull(1)?.toDoubleOrNull() ?: return null
        if (num <= 0.0 || num > 10_000_000.0) return null
        return num
    }
}
