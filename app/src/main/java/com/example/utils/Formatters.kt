package com.example.utils

import java.security.MessageDigest
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    private val numberFormat = DecimalFormat("#,##0.##", DecimalFormatSymbols(Locale.US))

    fun formatAmount(amount: Double, currencySymbol: String = ""): String {
        val formatted = numberFormat.format(amount)
        return if (currencySymbol.isNotBlank()) "$formatted $currencySymbol" else formatted
    }

    fun formatDate(millis: Long?, isArabic: Boolean = true): String {
        if (millis == null || millis <= 0L) return "—"
        val locale = if (isArabic) Locale.forLanguageTag("ar") else Locale.US
        return SimpleDateFormat("yyyy/MM/dd", locale).format(Date(millis))
    }

    fun formatDateTime(millis: Long?, isArabic: Boolean = true): String {
        if (millis == null || millis <= 0L) return "—"
        val locale = if (isArabic) Locale.forLanguageTag("ar") else Locale.US
        return SimpleDateFormat("yyyy/MM/dd HH:mm", locale).format(Date(millis))
    }

    fun normalizeArabicDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                '٬' -> {}
                '٫' -> sb.append('.')
                else -> sb.append(ch)
            }
        }
        return sb.toString().trim()
    }

    fun parseAmount(input: String): Double? {
        var s = normalizeArabicDigits(input)
            .replace("\u00A0", " ")
            .trim()
        if (s.isBlank()) return null

        val isParenNeg = s.startsWith("(") && s.endsWith(")")
        if (isParenNeg) s = s.substring(1, s.length - 1).trim()
        val isTrailingNeg = s.endsWith("-") && !s.startsWith("-")
        if (isTrailingNeg) s = s.dropLast(1).trim()

        // Strip common currency symbols and Arabic/English currency labels
        s = s.replace(Regex("""(?i)\b(sar|yer|usd|aed|egp|omr|kwd|bhd|qar|jod|lyd|sdg)\b"""), "")
            .replace("ر.س", "")
            .replace("ر.ي", "")
            .replace("د.إ", "")
            .replace("ج.م", "")
            .replace("ريال سعودي", "")
            .replace("ريال يمني", "")
            .replace("ريال", "")
            .replace("دولار", "")
            .replace("$", "")
            .replace("€", "")
            .replace("£", "")
            .replace(" ", "")
            .trim()

        if (s.isBlank()) return null

        // Handle commas: European decimal comma (e.g. "125,50") vs thousands separator ("1,250.50")
        s = if (s.contains(',') && !s.contains('.')) {
            val parts = s.split(',')
            if (parts.size == 2 && parts[1].length in 1..2 && parts[1].all { it.isDigit() }) {
                "${parts[0]}.${parts[1]}"
            } else {
                s.replace(",", "")
            }
        } else {
            s.replace(",", "")
        }

        val parsed = s.toDoubleOrNull() ?: return null
        return if ((isParenNeg || isTrailingNeg) && parsed > 0) -parsed else parsed
    }

    fun normalizePhone(raw: String): String {
        val normalized = normalizeArabicDigits(raw)
        val sb = StringBuilder()
        for ((idx, ch) in normalized.withIndex()) {
            if (ch.isDigit() || (ch == '+' && idx == 0)) {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun isValidPhone(raw: String): Boolean {
        val digitsOnly = normalizePhone(raw).filter { it.isDigit() }
        return digitsOnly.length in 7..15
    }

    fun parseFlexibleDate(raw: String): Long? {
        val clean = normalizeArabicDigits(raw).replace(",", "").trim()
        if (clean.isBlank()) return null
        clean.toDoubleOrNull()?.let { d ->
            val num = d.toLong()
            return when {
                num > 100_000_000_000L -> num
                num > 1_000_000_000L -> num * 1000L
                // Excel serial day number (1955..2119)
                num in 20_000L..80_000L -> ((d - 25569.0) * 86_400_000.0).toLong()
                else -> null
            }
        }
        val normalizedIso = clean
            .replace('T', ' ')
            .replace(Regex("""(\.\d+)?(Z|[+-]\d{2}:?\d{2})$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val patterns = listOf(
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy/MM/dd HH:mm:ss",
            "yyyy/MM/dd HH:mm",
            "dd-MM-yyyy HH:mm:ss",
            "dd-MM-yyyy HH:mm",
            "dd/MM/yyyy HH:mm:ss",
            "dd/MM/yyyy HH:mm",
            "MM/dd/yyyy HH:mm",
            "dd-MM-yy HH:mm",
            "dd/MM/yy HH:mm",
            "dd MMM yyyy HH:mm:ss",
            "dd MMM yyyy HH:mm",
            "d MMM yyyy HH:mm",
            "MMM dd yyyy HH:mm",
            "MMM d yyyy HH:mm",
            "yyyy-MM-dd",
            "yyyy/MM/dd",
            "yyyy.MM.dd",
            "dd-MM-yyyy",
            "dd/MM/yyyy",
            "dd.MM.yyyy",
            "MM/dd/yyyy",
            "dd-MM-yy",
            "dd/MM/yy",
            "dd MMM yyyy",
            "d MMM yyyy",
            "MMM dd yyyy",
            "MMM d yyyy",
            "dd MMMM yyyy",
            "MMMM d yyyy"
        )
        for (p in patterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.US).apply { isLenient = false }
                val parsed = sdf.parse(normalizedIso)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun sha256Hex(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
