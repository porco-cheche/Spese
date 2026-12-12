package dev.spese.tracker

fun categoryChecks() {
    val cases = listOf(
        "ESSELUNGA PISTOIA" to "Spesa", "COOP" to "Spesa", "ALDI" to "Spesa", "MD DISCOUNT" to "Spesa",
        "PAM" to "Spesa", "panificio del centro" to "Spesa", "pane e latte" to "Spesa",
        "caffè" to "Ristoranti", "SUMUP * BAR ROMA" to "Ristoranti", "MCDONALD'S" to "Ristoranti",
        "PIZZERIA NAPOLI" to "Ristoranti", "Deliveroo" to "Ristoranti", "CENA" to "Ristoranti",
        "Q8" to "Trasporti", "TRENITALIA" to "Trasporti", "ENI" to "Trasporti", "Autolinee Toscane" to "Trasporti",
        "EASYPARK" to "Trasporti", "RYANAIR" to "Trasporti", "biglietto treno" to "Trasporti",
        "ENI PLENITUDE" to "Casa", "COOP VOCE" to "Casa", "A2A" to "Casa", "ILIAD" to "Casa", "AFFITTO" to "Casa",
        "FARMACIA COMUNALE" to "Salute", "dentista" to "Salute", "OTTICA" to "Salute",
        "PAYPAL * NETFLIX" to "Svago", "Amazon Prime Video" to "Svago", "THE SPACE CINEMA" to "Svago",
        "SPOTIFY" to "Svago", "PLAYSTATION" to "Svago", "STEAM GAMES" to "Svago",
        "AMZN MKTPLACE" to "Shopping", "H&M" to "Shopping", "Thomann" to "Shopping", "MEDIA WORLD" to "Shopping",
        "PAYPAL" to "Altro", "SUM UP" to "Altro", "APPLE.COM/BILL" to "Altro", "SCONOSCIUTO" to "Altro",
        "CONTANTI" to "Altro", "" to "Altro", "XYZ SRL" to "Altro", "BARILLA" to "Altro", "GENIUS" to "Altro",
        "FARMACIA COOP" to "Altro", "RISTORANTE CONAD" to "Altro", "PAMELA" to "Altro", "SPAM" to "Altro",
        "UBERTO" to "Altro", "ATM" to "Altro"
    )
    cases.forEach { (merchant, expected) ->
        val result = OfflineCategories.classify(normalizeMerchant(merchant))
        check(result.category == expected) { "$merchant: ${result.category}, expected $expected" }
    }
    check(OfflineCategories.classify("ESSELUNGA", "Casa") == OfflineCategories.Result("Casa", OfflineCategories.Source.LEARNED))
    check(OfflineCategories.classify("XYZ SRL", "Svago").source == OfflineCategories.Source.LEARNED)
    check(OfflineCategories.classify("COOP", "Altro").source == OfflineCategories.Source.LEARNED)
    check(OfflineCategories.classify("ESSELUNGA", "invalid").category == "Spesa")
    check(OfflineCategories.classify("PAYPAL", "Shopping").source == OfflineCategories.Source.UNKNOWN)
    check(!OfflineCategories.canLearn("CONTANTI"))
    check(!OfflineCategories.canLearn("APPLE PAY"))
    check(OfflineCategories.canLearn("PAYPAL NETFLIX"))
    check(OfflineCategories.classify("ESSELUNGA").source == OfflineCategories.Source.LOCAL)
    check(OfflineCategories.classify("XYZ SRL").source == OfflineCategories.Source.UNKNOWN)
    check(SmsParser.parse("Pagamento EUR 25,00 presso Q8")?.merchant == "Q8")
    check(SmsParser.parse("Pagamento EUR 15,00 presso A2A")?.merchant == "A2A")
    println("OK: ${cases.size + 12} category checks; ${OfflineCategories.ruleCount} rules in the dictionary")
}
