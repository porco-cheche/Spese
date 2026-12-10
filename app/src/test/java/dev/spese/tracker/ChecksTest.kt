package dev.spese.tracker

import org.junit.Test

/** Esegue i controlli JVM del progetto (parser SMS, privacy, categorie, portafoglio, ricerca online simulata). */
class ChecksTest {
    @Test
    fun allChecks() {
        parserChecks() // include categoryChecks(), onlineChecks() e walletChecks()
        securityChecks()
    }
}
