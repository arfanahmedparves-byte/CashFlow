package com.example.util

import com.example.data.local.CustomerEntity
import com.example.data.local.LedgerType

data class ParsedVoiceEntry(
    val rawText: String,
    val matchedCustomer: CustomerEntity?,
    val guessedName: String,
    val amount: Double,
    val ledgerType: LedgerType,
    val note: String
)

object VoiceCommandParser {

    private val paymentKeywords = listOf(
        "জমা", "আদায়", "পেমেন্ট", "দিয়েছে", "পরিশোধ", "পেয়েছি", "পাওয়া", "cash", "paid", "payment", "received", "joma", "aday"
    )
    private val dueSaleKeywords = listOf(
        "বাকি", "বিক্রি", "বিক্রয়", "খরচ", "নিয়েছে", "দিতে হবে", "sale", "due", "baki", "bikri"
    )
    private val amountRegex = Regex("""(\d+(?:\.\d{1,2})?)""")

    fun parse(rawSpoken: String, customers: List<CustomerEntity>): ParsedVoiceEntry {
        val normalized = BengaliFormat.toEnglishDigits(rawSpoken.trim())
        val lower = normalized.lowercase()

        val amount = amountRegex.findAll(normalized)
            .mapNotNull { it.value.toDoubleOrNull() }
            .firstOrNull { it > 0.0 } ?: 0.0

        val isPayment = paymentKeywords.any { lower.contains(it.lowercase()) }
        val isDueSale = dueSaleKeywords.any { lower.contains(it.lowercase()) }

        val type = when {
            isPayment && !isDueSale -> LedgerType.PAYMENT
            isDueSale -> LedgerType.SALE
            else -> LedgerType.PAYMENT
        }

        val matchedCustomer = customers.firstOrNull { c ->
            val cname = c.name.trim().lowercase()
            cname.isNotBlank() && (lower.contains(cname) || cname.split(" ").any { part -> part.length >= 3 && lower.contains(part) })
        }

        val guessedName = matchedCustomer?.name ?: normalized
            .replace(amountRegex, "")
            .replace("টাকা", "")
            .replace("taka", "", ignoreCase = true)
            .replace("tk", "", ignoreCase = true)
            .trim()
            .split(" ")
            .take(2)
            .joinToString(" ")
            .ifBlank { "" }

        return ParsedVoiceEntry(
            rawText = rawSpoken.trim(),
            matchedCustomer = matchedCustomer,
            guessedName = guessedName,
            amount = amount,
            ledgerType = type,
            note = "ভয়েস এন্ট্রি: ${rawSpoken.trim()}"
        )
    }
}
