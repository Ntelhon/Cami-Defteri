package com.camidefteri.app.data

import java.util.Locale

object Districts {
    /** Istanbul districts on the Asian side (Adalar / Princes' Islands counted as Asian). */
    private val asian = setOf(
        "Adalar", "Ataşehir", "Beykoz", "Çekmeköy", "Kadıköy", "Kartal", "Maltepe",
        "Pendik", "Sancaktepe", "Sultanbeyli", "Şile", "Tuzla", "Ümraniye", "Üsküdar",
    )

    fun sideOf(district: String?): String? = when {
        district == null -> null
        district in asian -> "AS"
        else -> "EU"
    }

    private val trLocale = Locale.forLanguageTag("tr")

    /** Lowercases with Turkish rules, strips diacritics and everything that is not a letter. */
    fun normalize(s: String): String {
        val lower = s.lowercase(trLocale)
        val sb = StringBuilder(lower.length)
        for (c in lower) {
            val m = when (c) {
                'ı' -> 'i'; 'ş' -> 's'; 'ğ' -> 'g'; 'ü' -> 'u'; 'ö' -> 'o'; 'ç' -> 'c'
                'â' -> 'a'; 'î' -> 'i'; 'û' -> 'u'
                else -> c
            }
            if (m in 'a'..'z') sb.append(m)
        }
        return sb.toString()
    }
}
