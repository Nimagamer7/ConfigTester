package com.example.core

object CountryUtils {

    private val persianNames = mapOf(
        "IR" to "ایران",
        "DE" to "آلمان",
        "NL" to "هلند",
        "US" to "آمریکا",
        "GB" to "انگلستان",
        "UK" to "انگلستان",
        "FR" to "فرانسه",
        "FI" to "فنلاند",
        "SE" to "سوئد",
        "TR" to "ترکیه",
        "CA" to "کانادا",
        "SG" to "سنگاپور",
        "JP" to "ژاپن",
        "CH" to "سوئیس",
        "AT" to "اتریش",
        "PL" to "لهستان",
        "RU" to "روسیه",
        "AE" to "امارات",
        "IT" to "ایتالیا",
        "ES" to "اسپانیا",
        "AU" to "استرالیا",
        "BR" to "برزیل",
        "IN" to "هند",
        "HK" to "هنگ‌کنگ",
        "NO" to "نروژ",
        "DK" to "دانمارک",
        "BE" to "بلژیک",
        "RO" to "رومانی",
        "CZ" to "چک",
        "IE" to "ایرلند",
        "KR" to "کره جنوبی",
        "TW" to "تایوان",
        "UA" to "اوکراین",
        "BG" to "بلغارستان",
        "HU" to "مجارستان",
        "LU" to "لوکزامبورگ",
        "PT" to "پرتغال",
        "GR" to "یونان",
        "AM" to "ارمنستان",
        "GE" to "گرجستان",
        "AZ" to "آذربایجان",
        "BH" to "بحرین",
        "QA" to "قطر",
        "OM" to "عمان",
        "KW" to "کویت",
        "SA" to "عربستان",
        "IQ" to "عراق",
        "LV" to "لتونی",
        "LT" to "لیتوانی",
        "EE" to "استونی",
        "SK" to "اسلواکی",
        "SI" to "اسلوونی",
        "HR" to "کرواسی",
        "RS" to "صربستان",
        "MD" to "مولداوی",
        "IS" to "ایسلند",
        "CY" to "قبرس",
        "MT" to "مالت",
        "AL" to "آلبانی",
        "MX" to "مکزیک",
        "AR" to "آرژانتین",
        "CL" to "شیلی",
        "CO" to "کلمبیا",
        "ZA" to "آفریقای جنوبی",
        "EG" to "مصر",
        "MY" to "مالزی",
        "TH" to "تایلند",
        "VN" to "ویتنام",
        "ID" to "اندونزی",
        "PH" to "فیلیپین",
        "CN" to "چین",
        "KZ" to "قزاقستان",
        "UZ" to "ازبکستان",
        "NZ" to "نیوزیلند"
    )

    fun toPersianName(countryCode: String?, fallbackEnglish: String?): String {
        val code = countryCode?.trim()?.uppercase()
        if (!code.isNullOrEmpty()) {
            persianNames[code]?.let { return it }
        }
        return fallbackEnglish?.takeIf { it.isNotBlank() } ?: "نامشخص"
    }

    fun toFlagEmoji(countryCode: String?): String {
        val code = countryCode?.trim()?.uppercase() ?: return "🌐"
        if (code.length != 2 || !code[0].isLetter() || !code[1].isLetter()) return "🌐"
        val first = Character.codePointAt(code, 0) - 0x41 + 0x1F1E6
        val second = Character.codePointAt(code, 1) - 0x41 + 0x1F1E6
        return String(Character.toChars(first)) + String(Character.toChars(second))
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "۰ B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1024 && index < units.lastIndex) {
            value /= 1024.0
            index++
        }
        return if (index == 0) {
            "${bytes} ${units[index]}"
        } else {
            String.format(java.util.Locale.US, "%.2f %s", value, units[index])
        }
    }

    fun formatRemainingTime(expireEpochSeconds: Long): String {
        if (expireEpochSeconds <= 0L) return "نامحدود"
        val nowSeconds = System.currentTimeMillis() / 1000L
        val diff = expireEpochSeconds - nowSeconds
        if (diff <= 0) return "منقضی شده"
        val days = diff / 86400L
        val hours = (diff % 86400L) / 3600L
        return when {
            days > 0 -> "$days روز باقی‌مانده"
            hours > 0 -> "$hours ساعت باقی‌مانده"
            else -> "کمتر از یک ساعت"
        }
    }
}
