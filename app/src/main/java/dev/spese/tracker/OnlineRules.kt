package dev.spese.tracker

import java.util.Locale

/** Pure local safeguards. Never pass the full SMS or a manual note to a provider. */
object OnlineRules {
    private val forbidden = Regex("""\b(?:IBAN|CARTA|CARD|SALDO|PIN|OTP|CVV|CVC|PASSWORD|CODICE|ACCOUNT|CONTO|TEL|INFO|EUR|EURO|RIFERIMENTO|BONIFICO)\b""")
    fun queryFor(merchant: String): String? {
        val q = merchant.trim()
        if (q.length !in 3..80 || q != normalizeMerchant(q) || !OfflineCategories.canLearn(q)) return null
        if (q.count { it.isLetter() } < 3 || q.any { it.isDigit() } || forbidden.containsMatchIn(q)) return null
        if (q.startsWith("WWW ") || q.contains(" COM ") || q.contains(" IT ")) return null
        if (q.split(' ').size > 8) return null
        return q
    }
    fun structuredMerchant(body: String, merchant: String): Boolean {
        val field = Regex("""\bper\s*:\s*(.{1,100}?)\s*[.;,]?\s*\binfo\s*:""", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1) ?: return false
        // Only the specific bank template with an explicit end marker is opted in automatically.
        if (!Regex("""\bimporto\s*:""", RegexOption.IGNORE_CASE).containsMatchIn(body)) return false
        if (!Regex("""[\p{L} '’&.\-]+""").matches(field.trim())) return false
        return queryFor(merchant) != null && normalizeMerchant(field) == merchant
    }
    data class Candidate(val name: String, val category: String?)
    fun choose(query: String, candidates: List<Candidate>): String? {
        val matches = candidates.filter { normalizeMerchant(it.name) == query }
        if (matches.isEmpty() || matches.any { it.category == null }) return null
        return matches.mapNotNull { it.category }.distinct().singleOrNull()?.takeIf { it in OfflineCategories.categories && it != "Altro" }
    }
    fun wikiCategory(description: String): String? {
        val text = " " + normalizeMerchant(description).lowercase(Locale.ROOT) + " "
        val terms = mapOf(
            "Spesa" to listOf("supermarket", "supermercato", "supermercati", "grocery store", "grocery retailer", "food retailer"),
            "Ristoranti" to listOf("restaurant", "ristorante", "restaurant chain", "fast food", "coffeehouse", "food delivery", "catena di ristoranti"),
            "Trasporti" to listOf("railway company", "railway operator", "compagnia ferroviaria", "azienda ferroviaria", "airline", "compagnia aerea", "bus company", "car rental", "fuel retailer"),
            "Casa" to listOf("electric utility", "electricity supplier", "telecommunications company", "telecommunications operator", "operatore telefonico", "azienda di telecomunicazioni", "furniture retailer"),
            "Salute" to listOf("pharmacy", "farmacia", "hospital", "ospedale", "pharmacy chain"),
            "Svago" to listOf("museum", "museo", "cinema chain", "music streaming", "video streaming", "video game company", "theatre", "teatro"),
            "Shopping" to listOf("clothing retailer", "fashion retailer", "electronics retailer", "online retailer", "department store", "e commerce company", "catena di abbigliamento"))
        return terms.filterValues { words -> words.any { text.contains(" $it ") } }.keys.singleOrNull()
    }
    fun googleCategory(type: String): String? = when (type) {
        "supermarket", "grocery_store", "food_store", "butcher_shop", "bakery" -> "Spesa"
        "restaurant", "cafe", "coffee_shop", "bar", "pizza_restaurant", "fast_food_restaurant", "meal_takeaway", "meal_delivery" -> "Ristoranti"
        "train_station", "transit_station", "bus_station", "gas_station", "parking", "airport", "car_rental" -> "Trasporti"
        "furniture_store", "home_improvement_store", "hardware_store", "electrician", "plumber" -> "Casa"
        "pharmacy", "hospital", "doctor", "dentist", "physiotherapist" -> "Salute"
        "museum", "movie_theater", "performing_arts_theater", "gym", "concert_hall", "amusement_park" -> "Svago"
        "clothing_store", "electronics_store", "shoe_store", "department_store", "shopping_mall", "sporting_goods_store" -> "Shopping"
        else -> null
    }
}
