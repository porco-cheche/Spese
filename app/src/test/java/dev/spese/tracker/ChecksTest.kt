package dev.spese.tracker

import org.junit.Test

/** Esegue i controlli JVM del progetto (parser SMS, privacy, categorie e portafoglio). */
class ChecksTest {
    @Test
    fun allChecks() {
        parserChecks() // include categoryChecks() e walletChecks()
        securityChecks()
        dataIntegrityChecks()
        paginationChecks()
    }
}
