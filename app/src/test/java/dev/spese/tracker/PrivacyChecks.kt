package dev.spese.tracker

fun parserChecks() {
    val cases = mapOf("12,50" to 1250L, "12.50" to 1250L, "1.234,56" to 123456L, "1.250" to 125000L, "0" to 0L, "1000000" to 100000000L)
    cases.forEach { (text, cents) -> check(SmsParser.toCents(text) == cents) { text } }
    listOf("-12", "1e4", "1,234", "12,3456", "1000001", "999999999999999999999999", "1.2.3", "").forEach { check(SmsParser.toCents(it) == null) { it } }
    check(SmsParser.parse("Pagamento EUR 12,50 presso ESSELUNGA") == SmsParser.Parsed(1250L, "ESSELUNGA"))
    check(SmsParser.parse("Pagamento di 12,50 EUR presso ESSELUNGA")?.cents == 1250L)
    check(SmsParser.parse("Pagamento EUR 12,345 presso ESSELUNGA") == null)
    check(SmsParser.parse("Pagamento EUR 12,50. presso ESSELUNGA")?.cents == 1250L)
    check(SmsParser.parse("Codice OTP pagamento EUR 12,50") == null)
    check(SmsParser.parse("Rimborso EUR 12,50") == null)
    check(smsKey("BANK", "text", 1) == smsKey("bank", "text", 1))
    check(smsKey("BANK", "text", 1) != smsKey("BANK", "text", 2))
    check(smsKey("BANK", "text", 1) != smsKey("BANK", "other", 1))
    check(smsKey("BANK", "text", 1).matches(Regex("v2:[0-9a-f]{64}")))
    check(csvCell("=1+1") == "\"'=1+1\"")
    check(csvCell("  +1") == "\"'  +1\"")
    check(csvCell("a\"b") == "\"a\"\"b\"")
    check(csvCell("ESSELUNGA") == "\"ESSELUNGA\"")
    categoryChecks()
    onlineChecks()
    walletChecks()
    println("OK: 28 JVM checks (amounts, parser, deduplication, CSV)")
}
