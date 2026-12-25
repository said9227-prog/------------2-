package com.example.data.local

import com.example.util.TextNormalizer

data class CountryOption(
    val nameAr: String,
    val nameEn: String,
    val flag: String
)

object OriginCountries {
    val list: List<CountryOption> = listOf(
        CountryOption("اليمن", "Yemen", "🇾🇪"),
        CountryOption("الهند", "India", "🇮🇳"),
        CountryOption("ألمانيا", "Germany", "🇩🇪"),
        CountryOption("الصين", "China", "🇨🇳"),
        CountryOption("تركيا", "Turkey", "🇹🇷"),
        CountryOption("مصر", "Egypt", "🇪🇬"),
        CountryOption("فرنسا", "France", "🇫🇷"),
        CountryOption("الأردن", "Jordan", "🇯🇴"),
        CountryOption("السعودية", "Saudi Arabia", "🇸🇦"),
        CountryOption("الإمارات", "UAE", "🇦🇪"),
        CountryOption("سوريا", "Syria", "🇸🇾"),
        CountryOption("لبنان", "Lebanon", "🇱🇧"),
        CountryOption("العراق", "Iraq", "🇮🇶"),
        CountryOption("الكويت", "Kuwait", "🇰🇼"),
        CountryOption("عُمان", "Oman", "🇴🇲"),
        CountryOption("تونس", "Tunisia", "🇹🇳"),
        CountryOption("الجزائر", "Algeria", "🇩🇿"),
        CountryOption("المغرب", "Morocco", "🇲🇦"),
        CountryOption("سويسرا", "Switzerland", "🇨🇭"),
        CountryOption("المملكة المتحدة", "United Kingdom", "🇬🇧"),
        CountryOption("الولايات المتحدة", "United States", "🇺🇸"),
        CountryOption("إيطاليا", "Italy", "🇮🇹"),
        CountryOption("إسبانيا", "Spain", "🇪🇸"),
        CountryOption("بلجيكا", "Belgium", "🇧🇪"),
        CountryOption("هولندا", "Netherlands", "🇳🇱"),
        CountryOption("النمسا", "Austria", "🇦🇹"),
        CountryOption("أيرلندا", "Ireland", "🇮🇪"),
        CountryOption("السويد", "Sweden", "🇸🇪"),
        CountryOption("الدنمارك", "Denmark", "🇩🇰"),
        CountryOption("اليابان", "Japan", "🇯🇵"),
        CountryOption("كوريا الجنوبية", "South Korea", "🇰🇷"),
        CountryOption("باكستان", "Pakistan", "🇵🇰"),
        CountryOption("إندونيسيا", "Indonesia", "🇮🇩"),
        CountryOption("ماليزيا", "Malaysia", "🇲🇾"),
        CountryOption("روسيا", "Russia", "🇷🇺"),
        CountryOption("كندا", "Canada", "🇨🇦"),
        CountryOption("البرازيل", "Brazil", "🇧🇷"),
        CountryOption("بولندا", "Poland", "🇵🇱"),
        CountryOption("اليونان", "Greece", "🇬🇷"),
        CountryOption("البرتغال", "Portugal", "🇵🇹"),
        CountryOption("قبرص", "Cyprus", "🇨🇾"),
        CountryOption("أستراليا", "Australia", "🇦🇺"),
        CountryOption("سنغافورة", "Singapore", "🇸🇬"),
        CountryOption("إيران", "Iran", "🇮🇷"),
        CountryOption("المجر", "Hungary", "🇭🇺"),
        CountryOption("رومانيا", "Romania", "🇷🇴"),
        CountryOption("التشيك", "Czechia", "🇨🇿"),
        CountryOption("فنلندا", "Finland", "🇫🇮"),
        CountryOption("النرويج", "Norway", "🇳🇴"),
        CountryOption("تايلاند", "Thailand", "🇹🇭"),
        CountryOption("فيتنام", "Vietnam", "🇻🇳")
    )

    fun search(query: String): List<CountryOption> {
        val norm = TextNormalizer.normalize(query)
        if (norm.isEmpty()) return list
        return list.filter {
            TextNormalizer.normalize(it.nameAr).contains(norm) ||
                TextNormalizer.normalize(it.nameEn).contains(norm)
        }
    }

    fun flagFor(countryName: String): String {
        val norm = TextNormalizer.normalize(countryName)
        if (norm.isEmpty()) return ""
        return list.firstOrNull {
            TextNormalizer.normalize(it.nameAr) == norm ||
                TextNormalizer.normalize(it.nameEn) == norm
        }?.flag.orEmpty()
    }
}
