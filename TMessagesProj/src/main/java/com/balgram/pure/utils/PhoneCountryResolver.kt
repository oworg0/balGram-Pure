package com.balgram.pure.utils

import com.balgram.pure.i18n.BalgramLocale

/**
 * Pure local calling-code lookup table (zero network requests).
 * Resolves a phone number string to a localized country name and flag emoji.
 */
object PhoneCountryResolver {

    data class CountryInfo(
        val nameRu: String,
        val nameEn: String,
        val flagEmoji: String
    ) {
        fun displayText(): String = "${BalgramLocale.tr(nameRu, nameEn)} $flagEmoji"
    }

    // Ordered by prefix lookup via longest-match (4 -> 3 -> 2 -> 1 digits)
    private val PREFIX_MAP: Map<String, CountryInfo> = hashMapOf(
        // Special Telegram / Fragment
        "888" to CountryInfo("Анонимный номер (Fragment)", "Anonymous Number (Fragment)", "\uD83C\uDF10"),

        // 4-digit NANP / specific prefixes
        "1242" to CountryInfo("Багамы", "Bahamas", "\uD83C\uDDE7\uD83C\uDDF8"),
        "1246" to CountryInfo("Барбадос", "Barbados", "\uD83C\uDDE7\uD83C\uDDE7"),
        "1268" to CountryInfo("Антигуа и Барбуда", "Antigua and Barbuda", "\uD83C\uDDE6\uD83C\uDDEC"),
        "1441" to CountryInfo("Бермуды", "Bermuda", "\uD83C\uDDE7\uD83C\uDDF2"),
        "1473" to CountryInfo("Гренада", "Grenada", "\uD83C\uDDEC\uD83C\uDDE9"),
        "1787" to CountryInfo("Пуэрто-Рико", "Puerto Rico", "\uD83C\uDDF5\uD83C\uDDF7"),
        "1809" to CountryInfo("Доминикана", "Dominican Republic", "\uD83C\uDDE9\uD83C\uDDF4"),
        "1829" to CountryInfo("Доминикана", "Dominican Republic", "\uD83C\uDDE9\uD83C\uDDF4"),
        "1849" to CountryInfo("Доминикана", "Dominican Republic", "\uD83C\uDDE9\uD83C\uDDF4"),
        "1868" to CountryInfo("Тринидад и Тобаго", "Trinidad and Tobago", "\uD83C\uDDF9\uD83C\uDDF9"),
        "1876" to CountryInfo("Ямайка", "Jamaica", "\uD83C\uDDEF\uD83C\uDDF2"),
        "1939" to CountryInfo("Пуэрто-Рико", "Puerto Rico", "\uD83C\uDDF5\uD83C\uDDF7"),

        // 3-digit calling codes
        "212" to CountryInfo("Марокко", "Morocco", "\uD83C\uDDF2\uD83C\uDDE6"),
        "213" to CountryInfo("Алжир", "Algeria", "\uD83C\uDDE9\uD83C\uDDFF"),
        "216" to CountryInfo("Тунис", "Tunisia", "\uD83C\uDDF9\uD83C\uDDF3"),
        "218" to CountryInfo("Ливия", "Libya", "\uD83C\uDDF1\uD83C\uDDFE"),
        "220" to CountryInfo("Гамбия", "Gambia", "\uD83C\uDDEC\uD83C\uDDF2"),
        "221" to CountryInfo("Сенегал", "Senegal", "\uD83C\uDDF8\uD83C\uDDF3"),
        "233" to CountryInfo("Гана", "Ghana", "\uD83C\uDDEC\uD83C\uDDED"),
        "234" to CountryInfo("Нигерия", "Nigeria", "\uD83C\uDDF3\uD83C\uDDEC"),
        "237" to CountryInfo("Камерун", "Cameroon", "\uD83C\uDDE8\uD83C\uDDF2"),
        "251" to CountryInfo("Эфиопия", "Ethiopia", "\uD83C\uDDEA\uD83C\uDDF9"),
        "254" to CountryInfo("Кения", "Kenya", "\uD83C\uDDF0\uD83C\uDDEA"),
        "255" to CountryInfo("Танзания", "Tanzania", "\uD83C\uDDF9\uD83C\uDDFF"),
        "256" to CountryInfo("Уганда", "Uganda", "\uD83C\uDDFA\uD83C\uDDEC"),
        "350" to CountryInfo("Гибралтар", "Gibraltar", "\uD83C\uDDEC\uD83C\uDDEE"),
        "351" to CountryInfo("Португалия", "Portugal", "\uD83C\uDDF5\uD83C\uDDF9"),
        "352" to CountryInfo("Люксембург", "Luxembourg", "\uD83C\uDDF1\uD83C\uDDFA"),
        "353" to CountryInfo("Ирландия", "Ireland", "\uD83C\uDDEE\uD83C\uDDEA"),
        "354" to CountryInfo("Исландия", "Iceland", "\uD83C\uDDEE\uD83C\uDDF8"),
        "355" to CountryInfo("Албания", "Albania", "\uD83C\uDDE6\uD83C\uDDF1"),
        "356" to CountryInfo("Мальта", "Malta", "\uD83C\uDDF2\uD83C\uDDF9"),
        "357" to CountryInfo("Кипр", "Cyprus", "\uD83C\uDDE8\uD83C\uDDFE"),
        "358" to CountryInfo("Финляндия", "Finland", "\uD83C\uDDEB\uD83C\uDDEE"),
        "359" to CountryInfo("Болгария", "Bulgaria", "\uD83C\uDDE7\uD83C\uDDEC"),
        "370" to CountryInfo("Литва", "Lithuania", "\uD83C\uDDF1\uD83C\uDDF9"),
        "371" to CountryInfo("Латвия", "Latvia", "\uD83C\uDDF1\uD83C\uDDFB"),
        "372" to CountryInfo("Эстония", "Estonia", "\uD83C\uDDEA\uD83C\uDDEA"),
        "373" to CountryInfo("Молдова", "Moldova", "\uD83C\uDDF2\uD83C\uDDE9"),
        "374" to CountryInfo("Армения", "Armenia", "\uD83C\uDDE6\uD83C\uDDF2"),
        "375" to CountryInfo("Беларусь", "Belarus", "\uD83C\uDDE7\uD83C\uDDFE"),
        "376" to CountryInfo("Андорра", "Andorra", "\uD83C\uDDE6\uD83C\uDDE9"),
        "377" to CountryInfo("Монако", "Monaco", "\uD83C\uDDF2\uD83C\uDDE8"),
        "378" to CountryInfo("Сан-Марино", "San Marino", "\uD83C\uDDF8\uD83C\uDDF2"),
        "380" to CountryInfo("Украина", "Ukraine", "\uD83C\uDDFA\uD83C\uDDE6"),
        "381" to CountryInfo("Сербия", "Serbia", "\uD83C\uDDF7\uD83C\uDDF8"),
        "382" to CountryInfo("Черногория", "Montenegro", "\uD83C\uDDF2\uD83C\uDDEA"),
        "383" to CountryInfo("Косово", "Kosovo", "\uD83C\uDDFD\uD83C\uDDF0"),
        "385" to CountryInfo("Хорватия", "Croatia", "\uD83C\uDDED\uD83C\uDDF7"),
        "386" to CountryInfo("Словения", "Slovenia", "\uD83C\uDDF8\uD83C\uDDEE"),
        "387" to CountryInfo("Босния и Герцеговина", "Bosnia and Herzegovina", "\uD83C\uDDE7\uD83C\uDDE6"),
        "389" to CountryInfo("Северная Македония", "North Macedonia", "\uD83C\uDDF2\uD83C\uDDF0"),
        "420" to CountryInfo("Чехия", "Czechia", "\uD83C\uDDE8\uD83C\uDDFF"),
        "421" to CountryInfo("Словакия", "Slovakia", "\uD83C\uDDF8\uD83C\uDDF0"),
        "423" to CountryInfo("Лихтенштейн", "Liechtenstein", "\uD83C\uDDF1\uD83C\uDDEE"),
        "501" to CountryInfo("Белиз", "Belize", "\uD83C\uDDE7\uD83C\uDDFF"),
        "502" to CountryInfo("Гватемала", "Guatemala", "\uD83C\uDDEC\uD83C\uDDF9"),
        "503" to CountryInfo("Сальвадор", "El Salvador", "\uD83C\uDDF8\uD83C\uDDFB"),
        "504" to CountryInfo("Гондурас", "Honduras", "\uD83C\uDDED\uD83C\uDDF3"),
        "505" to CountryInfo("Никарагуа", "Nicaragua", "\uD83C\uDDF3\uD83C\uDDEE"),
        "506" to CountryInfo("Коста-Рика", "Costa Rica", "\uD83C\uDDE8\uD83C\uDDF7"),
        "507" to CountryInfo("Панама", "Panama", "\uD83C\uDDF5\uD83C\uDDE6"),
        "591" to CountryInfo("Боливия", "Bolivia", "\uD83C\uDDE7\uD83C\uDDF4"),
        "593" to CountryInfo("Эквадор", "Ecuador", "\uD83C\uDDEA\uD83C\uDDE8"),
        "595" to CountryInfo("Парагвай", "Paraguay", "\uD83C\uDDF5\uD83C\uDDFE"),
        "598" to CountryInfo("Уругвай", "Uruguay", "\uD83C\uDDFA\uD83C\uDDFE"),
        "852" to CountryInfo("Гонконг", "Hong Kong", "\uD83C\uDDED\uD83C\uDDF0"),
        "853" to CountryInfo("Макао", "Macau", "\uD83C\uDDF2\uD83C\uDDF4"),
        "855" to CountryInfo("Камбоджа", "Cambodia", "\uD83C\uDDF0\uD83C\uDDED"),
        "856" to CountryInfo("Лаос", "Laos", "\uD83C\uDDF1\uD83C\uDDE6"),
        "880" to CountryInfo("Бангладеш", "Bangladesh", "\uD83C\uDDE7\uD83C\uDDE9"),
        "886" to CountryInfo("Тайвань", "Taiwan", "\uD83C\uDDF9\uD83C\uDDFC"),
        "960" to CountryInfo("Мальдивы", "Maldives", "\uD83C\uDDF2\uD83C\uDDFB"),
        "961" to CountryInfo("Ливан", "Lebanon", "\uD83C\uDDF1\uD83C\uDDE7"),
        "962" to CountryInfo("Иордания", "Jordan", "\uD83C\uDDEF\uD83C\uDDF4"),
        "963" to CountryInfo("Сирия", "Syria", "\uD83C\uDDF8\uD83C\uDDFE"),
        "964" to CountryInfo("Ирак", "Iraq", "\uD83C\uDDEE\uD83C\uDDF6"),
        "965" to CountryInfo("Кувейт", "Kuwait", "\uD83C\uDDF0\uD83C\uDDFC"),
        "966" to CountryInfo("Саудовская Аравия", "Saudi Arabia", "\uD83C\uDDF8\uD83C\uDDE6"),
        "967" to CountryInfo("Йемен", "Yemen", "\uD83C\uDDFE\uD83C\uDDEA"),
        "968" to CountryInfo("Оман", "Oman", "\uD83C\uDDF4\uD83C\uDDF2"),
        "970" to CountryInfo("Палестина", "Palestine", "\uD83C\uDDF5\uD83C\uDDF8"),
        "971" to CountryInfo("ОАЭ", "UAE", "\uD83C\uDDE6\uD83C\uDDEA"),
        "972" to CountryInfo("Израиль", "Israel", "\uD83C\uDDEE\uD83C\uDDF1"),
        "973" to CountryInfo("Бахрейн", "Bahrain", "\uD83C\uDDE7\uD83C\uDDED"),
        "974" to CountryInfo("Катар", "Qatar", "\uD83C\uDDF6\uD83C\uDDE6"),
        "976" to CountryInfo("Монголия", "Mongolia", "\uD83C\uDDF2\uD83C\uDDF3"),
        "977" to CountryInfo("Непал", "Nepal", "\uD83C\uDDF3\uD83C\uDDF5"),
        "992" to CountryInfo("Таджикистан", "Tajikistan", "\uD83C\uDDF9\uD83C\uDDEF"),
        "993" to CountryInfo("Туркменистан", "Turkmenistan", "\uD83C\uDDF9\uD83C\uDDF2"),
        "994" to CountryInfo("Азербайджан", "Azerbaijan", "\uD83C\uDDE6\uD83C\uDDFF"),
        "995" to CountryInfo("Грузия", "Georgia", "\uD83C\uDDEC\uD83C\uDDEA"),
        "996" to CountryInfo("Кыргызстан", "Kyrgyzstan", "\uD83C\uDDF0\uD83C\uDDEC"),
        "998" to CountryInfo("Узбекистан", "Uzbekistan", "\uD83C\uDDFA\uD83C\uDDFF"),

        // 2-digit calling codes (and Kazakhstan under +76 / +77)
        "76" to CountryInfo("Казахстан", "Kazakhstan", "\uD83C\uDDF0\uD83C\uDDFF"),
        "77" to CountryInfo("Казахстан", "Kazakhstan", "\uD83C\uDDF0\uD83C\uDDFF"),
        "20" to CountryInfo("Египет", "Egypt", "\uD83C\uDDEA\uD83C\uDDEC"),
        "27" to CountryInfo("ЮАР", "South Africa", "\uD83C\uDDFF\uD83C\uDDE6"),
        "30" to CountryInfo("Греция", "Greece", "\uD83C\uDDEC\uD83C\uDDF7"),
        "31" to CountryInfo("Нидерланды", "Netherlands", "\uD83C\uDDF3\uD83C\uDDF1"),
        "32" to CountryInfo("Бельгия", "Belgium", "\uD83C\uDDE7\uD83C\uDDEA"),
        "33" to CountryInfo("Франция", "France", "\uD83C\uDDEB\uD83C\uDDF7"),
        "34" to CountryInfo("Испания", "Spain", "\uD83C\uDDEA\uD83C\uDDF8"),
        "36" to CountryInfo("Венгрия", "Hungary", "\uD83C\uDDED\uD83C\uDDFA"),
        "39" to CountryInfo("Италия", "Italy", "\uD83C\uDDEE\uD83C\uDDF9"),
        "40" to CountryInfo("Румыния", "Romania", "\uD83C\uDDF7\uD83C\uDDF4"),
        "41" to CountryInfo("Швейцария", "Switzerland", "\uD83C\uDDE8\uD83C\uDDED"),
        "43" to CountryInfo("Австрия", "Austria", "\uD83C\uDDE6\uD83C\uDDF9"),
        "44" to CountryInfo("Великобритания", "United Kingdom", "\uD83C\uDDEC\uD83C\uDDE7"),
        "45" to CountryInfo("Дания", "Denmark", "\uD83C\uDDE9\uD83C\uDDF0"),
        "46" to CountryInfo("Швеция", "Sweden", "\uD83C\uDDF8\uD83C\uDDEA"),
        "47" to CountryInfo("Норвегия", "Norway", "\uD83C\uDDF3\uD83C\uDDF4"),
        "48" to CountryInfo("Польша", "Poland", "\uD83C\uDDF5\uD83C\uDDF1"),
        "49" to CountryInfo("Германия", "Germany", "\uD83C\uDDE9\uD83C\uDDEA"),
        "51" to CountryInfo("Перу", "Peru", "\uD83C\uDDF5\uD83C\uDDEA"),
        "52" to CountryInfo("Мексика", "Mexico", "\uD83C\uDDF2\uD83C\uDDFD"),
        "53" to CountryInfo("Куба", "Cuba", "\uD83C\uDDE8\uD83C\uDDFA"),
        "54" to CountryInfo("Аргентина", "Argentina", "\uD83C\uDDE6\uD83C\uDDF7"),
        "55" to CountryInfo("Бразилия", "Brazil", "\uD83C\uDDE7\uD83C\uDDF7"),
        "56" to CountryInfo("Чили", "Chile", "\uD83C\uDDE8\uD83C\uDDF1"),
        "57" to CountryInfo("Колумбия", "Colombia", "\uD83C\uDDE8\uD83C\uDDF4"),
        "58" to CountryInfo("Венесуэла", "Venezuela", "\uD83C\uDDFB\uD83C\uDDEA"),
        "60" to CountryInfo("Малайзия", "Malaysia", "\uD83C\uDDF2\uD83C\uDDFE"),
        "61" to CountryInfo("Австралия", "Australia", "\uD83C\uDDE6\uD83C\uDDFA"),
        "62" to CountryInfo("Индонезия", "Indonesia", "\uD83C\uDDEE\uD83C\uDDE9"),
        "63" to CountryInfo("Филиппины", "Philippines", "\uD83C\uDDF5\uD83C\uDDED"),
        "64" to CountryInfo("Новая Зеландия", "New Zealand", "\uD83C\uDDF3\uD83C\uDDFF"),
        "65" to CountryInfo("Сингапур", "Singapore", "\uD83C\uDDF8\uD83C\uDDEC"),
        "66" to CountryInfo("Таиланд", "Thailand", "\uD83C\uDDF9\uD83C\uDDED"),
        "81" to CountryInfo("Япония", "Japan", "\uD83C\uDDEF\uD83C\uDDF5"),
        "82" to CountryInfo("Южная Корея", "South Korea", "\uD83C\uDDF0\uD83C\uDDF7"),
        "84" to CountryInfo("Вьетнам", "Vietnam", "\uD83C\uDDFB\uD83C\uDDF3"),
        "86" to CountryInfo("Китай", "China", "\uD83C\uDDE8\uD83C\uDDF3"),
        "90" to CountryInfo("Турция", "Turkey", "\uD83C\uDDF9\uD83C\uDDF7"),
        "91" to CountryInfo("Индия", "India", "\uD83C\uDDEE\uD83C\uDDF3"),
        "92" to CountryInfo("Пакистан", "Pakistan", "\uD83C\uDDF5\uD83C\uDDF0"),
        "93" to CountryInfo("Афганистан", "Afghanistan", "\uD83C\uDDE6\uD83C\uDDEB"),
        "94" to CountryInfo("Шри-Ланка", "Sri Lanka", "\uD83C\uDDF1\uD83C\uDDF0"),
        "95" to CountryInfo("Мьянма", "Myanmar", "\uD83C\uDDF2\uD83C\uDDF2"),
        "98" to CountryInfo("Иран", "Iran", "\uD83C\uDDEE\uD83C\uDDF7"),

        // 1-digit calling codes
        "1" to CountryInfo("США / Канада", "USA / Canada", "\uD83C\uDDFA\uD83C\uDDF8"),
        "7" to CountryInfo("Россия", "Russia", "\uD83C\uDDF7\uD83C\uDDFA")
    )

    @JvmStatic
    fun resolve(rawPhone: String?): CountryInfo? {
        if (rawPhone.isNullOrBlank()) return null
        val digits = StringBuilder(rawPhone.length)
        for (c in rawPhone) {
            if (c.isDigit()) {
                digits.append(c)
                if (digits.length >= 6) break
            }
        }
        if (digits.isEmpty()) return null
        val d = digits.toString()
        val maxLen = minOf(4, d.length)
        for (len in maxLen downTo 1) {
            PREFIX_MAP[d.substring(0, len)]?.let { return it }
        }
        return null
    }

    @JvmStatic
    fun formatCountrySuffix(rawPhone: String?): String? = resolve(rawPhone)?.displayText()

    @JvmStatic
    fun appendToLabel(label: String, rawPhone: String?): String {
        val country = resolve(rawPhone) ?: return label
        return "$label · ${country.displayText()}"
    }

    @JvmStatic
    fun appendCountryIfFound(phoneDisplay: CharSequence?): CharSequence? {
        if (phoneDisplay.isNullOrBlank()) return phoneDisplay
        val text = phoneDisplay.toString()
        val country = resolve(text) ?: return phoneDisplay
        return "$text\n${country.displayText()}"
    }
}
