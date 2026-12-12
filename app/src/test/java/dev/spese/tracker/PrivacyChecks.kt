package dev.spese.tracker

fun parserChecks() {
    var count = 0
    fun verify(condition: Boolean, label: String) {
        check(condition) { label }
        count++
    }

    val cases = mapOf(
        "12,50" to 1250L,
        "12.50" to 1250L,
        "1.234,56" to 123456L,
        "1 234,56" to 123456L,
        "1.250" to 125000L,
        "1 250" to 125000L,
        "0" to 0L,
        "1000000" to 100000000L
    )
    cases.forEach { (text, cents) -> verify(SmsParser.toCents(text) == cents, "toCents $text") }
    listOf("-12", "1e4", "1,234", "12,3456", "12 34", "1000001", "999999999999999999999999", "1.2.3", "")
        .forEach { verify(SmsParser.toCents(it) == null, "invalid amount $it") }

    // Established Italian formats.
    verify(SmsParser.parse("Pagamento EUR 12,50 presso ESSELUNGA") == SmsParser.Parsed(1250L, "ESSELUNGA"), "EUR before amount")
    verify(SmsParser.parse("Pagamento di 12,50 EUR presso ESSELUNGA")?.cents == 1250L, "EUR after amount")
    verify(SmsParser.parse("Pagamento EUR 12,345 presso ESSELUNGA") == null, "three decimal digits rejected")
    verify(SmsParser.parse("Pagamento EUR 12,50. presso ESSELUNGA")?.cents == 1250L, "sentence punctuation")
    verify(SmsParser.parse("Codice OTP pagamento EUR 12,50") == null, "OTP rejected")
    verify(SmsParser.parse("Rimborso EUR 12,50") == null, "refund rejected")

    // Regression corpus for SMS parser edge cases.
    verify(
        SmsParser.parse("Pagamento Importo: EUR 12,50, per: ACME. Info: 123") == SmsParser.Parsed(1250L, "ACME"),
        "explicit Importo with EUR before amount"
    )
    verify(
        SmsParser.parse("Autorizzato utilizzo Carta ***XXXX Importo: 12,50 EUR, per: ACME. Info: 123") == SmsParser.Parsed(1250L, "ACME"),
        "explicit Importo with EUR after amount"
    )
    verify(SmsParser.parse("Pagamento Importo: -5 EUR, saldo 200 EUR") == null, "negative explicit amount rejected")
    verify(
        SmsParser.parse("Utilizzo carta, saldo EUR 500,00, pagamento EUR 12,50 presso ACME") == SmsParser.Parsed(1250L, "ACME"),
        "balance before payment is not the payment amount"
    )
    verify(
        SmsParser.parse("Pagamento EUR 12,50 presso ACME. Saldo EUR 500,00") == SmsParser.Parsed(1250L, "ACME"),
        "balance after payment is ignored"
    )
    verify(
        SmsParser.parse("Pagamento 1 234,56 EUR presso ACME") == SmsParser.Parsed(123456L, "ACME"),
        "space thousands separator, EUR after"
    )
    verify(
        SmsParser.parse("Pagamento EUR 1 234,56 presso ACME") == SmsParser.Parsed(123456L, "ACME"),
        "space thousands separator, EUR before"
    )
    verify(SmsParser.parse("Prelevamento EUR 50 presso BANCOMAT") == null, "prelevamento is not an expense")
    verify(SmsParser.parse("Prelievo EUR 50 presso BANCOMAT") == null, "prelievo is not an expense")
    verify(SmsParser.parse("Prelevato EUR 50 presso BANCOMAT") == null, "prelevato is not an expense")
    verify(
        SmsParser.parse("Pagamento presso ESSELUNGA EUR 12,50") == SmsParser.Parsed(1250L, "ESSELUNGA"),
        "merchant before amount"
    )
    verify(
        SmsParser.parse("Pagamento presso ESSELUNGA, importo EUR 12,50") == SmsParser.Parsed(1250L, "ESSELUNGA"),
        "merchant before explicit amount"
    )
    verify(
        SmsParser.parse("Pagamento EUR 12,50 per ACME") == SmsParser.Parsed(1250L, "ACME"),
        "per without colon"
    )
    verify(
        SmsParser.parse("Addebito EUR 12,50 a favore di ACME") == SmsParser.Parsed(1250L, "ACME"),
        "a favore di merchant"
    )
    verify(SmsParser.parse("Non autorizzato utilizzo Carta Importo: 5 EUR, per: ACME. Info: X") == null, "declined card use")
    verify(SmsParser.parse("Pagamento negato 5 EUR presso ACME") == null, "declined payment")
    verify(
        SmsParser.parse("Autorizzato utilizzo Carta ***XXXX Importo: 5,00 EUR, per: ACME. Info: saldo 1234 EUR")?.cents == 500L,
        "Info trailer balance ignored"
    )

    // Samples previously kept with the removed online-lookup checks; they still
    // cover real SMS shapes and offline categorization.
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
        verify(parsed?.merchant == merchant, "sample merchant $merchant: $parsed")
        verify(parsed?.cents == amount, "sample amount $merchant")
        verify(OfflineCategories.classify(merchant).category == category, "sample category $merchant")
    }

    verify(smsKey("BANK", "text", 1) == smsKey("bank", "text", 1), "smsKey sender case")
    verify(smsKey("BANK", "text", 1) != smsKey("BANK", "text", 2), "smsKey timestamp")
    verify(smsKey("BANK", "text", 1) != smsKey("BANK", "other", 1), "smsKey body")
    verify(smsKey("BANK", "text", 1).matches(Regex("v2:[0-9a-f]{64}")), "smsKey format")
    verify(csvCell("=1+1") == "\"'=1+1\"", "CSV formula")
    verify(csvCell("  +1") == "\"'  +1\"", "CSV leading spaces")
    verify(csvCell("a\"b") == "\"a\"\"b\"", "CSV quote")
    verify(csvCell("ESSELUNGA") == "\"ESSELUNGA\"", "CSV plain")

    categoryChecks()
    walletChecks()
    println("OK: $count JVM checks (amounts, parser, deduplication, CSV)")
}
