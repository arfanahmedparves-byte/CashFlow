package com.example.util

/**
 * Lightweight, zero-dependency Bengali ↔ English phonetic search helper.
 * Lets users type "Karim" to find "করিম", "Satata" to find "সততা",
 * "০১৭" to find "017", and vice versa — with zero background cost.
 */
object SmartSearch {

    fun normalizeDigits(input: String): String = BengaliFormat.toEnglishDigits(input)

    fun matches(query: String, vararg fields: String?): Boolean {
        val rawQ = query.trim()
        if (rawQ.isEmpty()) return true

        val qLower = rawQ.lowercase()
        val qDigits = normalizeDigits(qLower)
        val qPhonetic = toPhonetic(rawQ)
        val qSkeleton = toSkeleton(qPhonetic)

        for (field in fields) {
            if (field.isNullOrBlank()) continue
            val fLower = field.lowercase()
            // 1. Direct & digit-normalized substring match
            if (fLower.contains(qLower) || normalizeDigits(fLower).contains(qDigits)) {
                return true
            }
            // 2. Phonetic match (handles Bangla <-> English names like Karim <-> করিম)
            if (qPhonetic.length >= 2) {
                val fPhonetic = toPhonetic(field)
                if (fPhonetic.contains(qPhonetic)) return true
                // 3. Consonant-skeleton match (handles Korim/Karim, Rahim/Rohim, Satata/Sotota)
                if (qSkeleton.length >= 2) {
                    val fSkeleton = toSkeleton(fPhonetic)
                    if (fSkeleton.contains(qSkeleton)) return true
                }
            }
        }
        return false
    }

    /**
     * Converts Bengali or English text into a simplified lowercase ASCII phonetic string.
     */
    fun toPhonetic(input: String): String {
        val normalized = normalizeDigits(input).lowercase()
        val sb = StringBuilder(normalized.length * 2)
        var i = 0
        while (i < normalized.length) {
            val c = normalized[i]
            val mapped = bnCharToLatin(c)
            if (mapped != null) {
                sb.append(mapped)
            } else if (c.isLetterOrDigit() || c.isWhitespace()) {
                sb.append(c)
            } else {
                sb.append(' ')
            }
            i++
        }
        return canonicalizeLatin(sb.toString())
    }

    /**
     * Reduces vowels (keeping only word-initial vowels) and collapses double letters
     * so vowel variations like "karim"/"korim", "bedding"/"beding", "satata"/"sotota" match.
     */
    fun toSkeleton(phonetic: String): String {
        val words = phonetic.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return ""
        return words.joinToString(" ") { word ->
            val sb = StringBuilder(word.length)
            word.forEachIndexed { idx, ch ->
                val isVowel = ch == 'a' || ch == 'e' || ch == 'i' || ch == 'o' || ch == 'u'
                if (idx == 0 || !isVowel) {
                    if (sb.isEmpty() || sb[sb.length - 1] != ch) {
                        sb.append(ch)
                    }
                }
            }
            sb.toString()
        }
    }

    private fun canonicalizeLatin(raw: String): String {
        val s = raw
            .replace("ph", "f")
            .replace("bh", "b")
            .replace("dh", "d")
            .replace("th", "t")
            .replace("kh", "k")
            .replace("gh", "g")
            .replace("jh", "j")
            .replace("chh", "c")
            .replace("ch", "c")
            .replace("sh", "s")
            .replace("ee", "i")
            .replace("oo", "u")
            .replace("ou", "o")
            .replace("au", "o")
            .replace("v", "b")
            .replace("w", "o")
            .replace("z", "j")
            .replace("q", "k")
            .replace("x", "ks")
            .replace("y", "i")
        // Collapse consecutive duplicate letters and extra spaces
        val sb = StringBuilder(s.length)
        for (ch in s) {
            if (ch.isWhitespace()) {
                if (sb.isNotEmpty() && sb[sb.length - 1] != ' ') sb.append(' ')
            } else if (sb.isEmpty() || sb[sb.length - 1] != ch) {
                sb.append(ch)
            }
        }
        return sb.toString().trim()
    }

    private fun bnCharToLatin(c: Char): String? = when (c) {
        // Independent vowels
        'অ' -> "o"
        'আ' -> "a"
        'ই', 'ঈ' -> "i"
        'উ', 'ঊ' -> "u"
        'ঋ' -> "ri"
        'এ', 'ঐ' -> "e"
        'ও', 'ঔ' -> "o"
        // Dependent vowel signs (matras)
        'া' -> "a"
        'ি', 'ী' -> "i"
        'ু', 'ূ' -> "u"
        'ৃ' -> "ri"
        'ে', 'ৈ' -> "e"
        'ো', 'ৌ' -> "o"
        '্' -> "" // hasanta
        // Consonants
        'ক', 'খ' -> "k"
        'গ', 'ঘ' -> "g"
        'ঙ', 'ং' -> "ng"
        'চ', 'ছ' -> "c"
        'জ', 'ঝ', 'য' -> "j"
        'ঞ' -> "n"
        'ট', 'ঠ', 'ত', 'থ', 'ৎ' -> "t"
        'ড', 'ঢ', 'দ', 'ধ', 'ড়', 'ঢ়' -> "d"
        'ণ', 'ন' -> "n"
        'প' -> "p"
        'ফ' -> "f"
        'ব' -> "b"
        'ভ' -> "b"
        'ম' -> "m"
        'র' -> "r"
        'ল' -> "l"
        'শ', 'ষ', 'স' -> "s"
        'হ' -> "h"
        'য়' -> "y"
        'ঁ' -> ""
        'ঃ' -> "h"
        else -> null
    }
}
