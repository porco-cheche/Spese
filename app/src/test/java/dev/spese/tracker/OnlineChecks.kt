package dev.spese.tracker

fun onlineChecks() {
    var count = 0
    fun verify(condition: Boolean, label: String) { check(condition) { label }; count++ }
    val samples = listOf(
        Triple("1,7 EUR, per: TRENITALIA - PT WL", "TRENITALIA PT WL", 170L) to "Trasporti",
        Triple("5,19 EUR, per: UNICOOP FIRENZE", "UNICOOP FIRENZE", 519L) to "Spesa",
        Triple("6,9 EUR, per: WWW.AMAZON.IT", "WWW AMAZON IT", 690L) to "Shopping",
        Triple("16,88 EUR, per: DELIVEROO", "DELIVEROO", 1688L) to "Ristoranti"
    )
    samples.forEach { (sample, category) ->
        val (text, merchant, amount) = sample
        val sms = "Nome Banca - SMS Gratuito: Autorizzato utilizzo Carta ***XXXX Importo: $text. Info: XXXXXXXXX"
        val parsed = SmsParser.parse(sms)
        verify(parsed?.merchant == merchant, "merchant $merchant: $parsed")
        verify(parsed?.cents == amount, "amount $merchant")
        verify(OfflineCategories.classify(merchant).category == category, "category $merchant")
    }
    val base = "Autorizzato utilizzo Carta ***XXXX Importo: 5,00 EUR, per: "
    fun structured(field: String): Boolean { val sms = "$base$field. Info: 123456789"; return OnlineRules.structuredMerchant(sms, SmsParser.parse(sms)?.merchant ?: "") }
    verify(structured("ACME MARKET"), "merchant eligible")
    listOf("ACME 1234", "ACME IBAN", "ACME SALDO", "ACME CARTA", "WWW.EXAMPLE.IT", "ACME@MAIL.IT", "ACME 1", "ACME: RIFERIMENTO", "PAYPAL", "SCONOSCIUTO").forEach { verify(!structured(it), "blocked $it") }
    verify(!OnlineRules.structuredMerchant("Pagamento EUR 5,00 presso ACME MARKET", "ACME MARKET"), "unbounded field")
    verify(!OnlineRules.structuredMerchant(base + "ACME MARKET", "ACME MARKET"), "missing Info")
    verify(!OnlineRules.structuredMerchant(base + "ACME MARKET. Info: X", "OTHER NAME"), "mismatch")
    verify(SmsParser.parse("Non autorizzato utilizzo Carta Importo: 5 EUR, per: ACME. Info: X") == null, "declined")
    verify(SmsParser.parse("Pagamento negato 5 EUR presso ACME") == null, "declined 2")
    verify(SmsParser.parse("Pagamento Importo: -5 EUR, saldo 200 EUR") == null, "invalid explicit amount")
    verify(SmsParser.parse(base + "ACME. Info: codice 1234")?.merchant == "ACME", "ignore trailer")
    verify(SmsParser.parse(base + "ACME. Info: saldo 1234 EUR")?.cents == 500L, "ignore balance")
    val restaurant = OnlineRules.Candidate("Acme", "Ristoranti")
    verify(OnlineRules.choose("ACME", listOf(restaurant)) == "Ristoranti", "exact")
    verify(OnlineRules.choose("ACME", listOf(restaurant, OnlineRules.Candidate("Acme", "Casa"))) == null, "ambiguous")
    verify(OnlineRules.choose("ACME", listOf(restaurant, OnlineRules.Candidate("Acme", null))) == null, "unclassified homonym")
    verify(OnlineRules.choose("ACME", listOf(OnlineRules.Candidate("ACME SOUTH", "Casa"))) == null, "partial")
    verify(OnlineRules.choose("ACME", emptyList()) == null, "empty")
    verify(OnlineRules.wikiCategory("Italian supermarket chain") == "Spesa", "wiki supermarket")
    verify(OnlineRules.wikiCategory("catena di ristoranti italiana") == "Ristoranti", "wiki restaurant")
    verify(OnlineRules.wikiCategory("restaurant and supermarket") == null, "wiki ambiguous")
    verify(OnlineRules.wikiCategory("Italian company") == null, "wiki generic")
    verify(OnlineRules.googleCategory("supermarket") == "Spesa", "places type")
    verify(OnlineRules.googleCategory("establishment") == null, "places generic")
    println("OK: $count checks (SMS, privacy, simulated online matches)")
}
