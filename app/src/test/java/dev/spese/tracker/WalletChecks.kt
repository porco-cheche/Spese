package dev.spese.tracker

fun walletChecks() {
    var count = 0
    fun verify(ok: Boolean) { check(ok); count++ }
    verify(walletBalance(0, emptyList(), emptyList()) == null)
    verify(walletBalance(100, listOf(100L to 10000L), emptyList()) == 10000L)
    verify(walletBalance(100, listOf(100L to 10000L, 200L to 5000L), listOf(300L to 1300L)) == 13700L)
    verify(walletBalance(100, listOf(100L to 10000L), listOf(99L to 200L, 100L to 300L)) == 9700L)
    verify(walletBalance(100, listOf(100L to 10000L, 200L to -500L), listOf(300L to 15000L)) == -5500L)
    verify(walletBalance(100, listOf(100L to 0L), emptyList()) == 0L)
    verify(walletBalance(100, listOf(100L to 10000L), listOf(200L to 1300L)) == 8700L)
    verify(walletBalance(100, listOf(100L to 10000L), listOf(200L to 2300L)) == 7700L)
    verify(walletBalance(100, listOf(100L to 10000L), emptyList()) == 10000L)
    verify(duplicateFields(100,100,"AMAZON","Amazon",0,1))
    verify(!duplicateFields(100,101,"AMAZON","Amazon",0,1))
    verify(!duplicateFields(100,100,"AMAZON","COOP",0,1))
    verify(!duplicateFields(100,100,"SCONOSCIUTO","SCONOSCIUTO",0,1))
    verify(!duplicateFields(100,100,"AMAZON","Amazon",0,86400001))
    verify(duplicateFields(100,100,"AMAZON","Amazon",0,86400000))
    verify(!duplicateFields(0,0,"AMAZON","Amazon",0,1))
    verify(SmsParser.parse("Prelievo EUR 50 presso BANCOMAT") == null)
    verify(SmsParser.parse("Pagamento EUR 50 presso ESSELUNGA")?.cents == 5000L)
    verify(csvCell("=NOTA") == "\"'=NOTA\"")
    println("OK: $count wallet, duplicate, withdrawal and note checks")
}
