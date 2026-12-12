package dev.spese.tracker

import java.time.LocalDate
import java.time.YearMonth

fun dataIntegrityChecks() {
    // Recurring generation planning: catch-up months, month-end clamping, nothing early.
    check(recurringMonthsDue("2026-11", 15, LocalDate.of(2026, 12, 12)) == emptyList<YearMonth>())
    check(recurringMonthsDue("2026-09", 15, LocalDate.of(2026, 12, 12)) ==
        listOf(YearMonth.of(2026, 10), YearMonth.of(2026, 11)))
    check(recurringMonthsDue("2028-01", 31, LocalDate.of(2028, 2, 29)) == listOf(YearMonth.of(2028, 2)))
    check(recurringMonthsDue("2028-01", 31, LocalDate.of(2028, 2, 28)) == emptyList<YearMonth>())

    // Legacy migration ids are deterministic (crash-safe re-run) and identical
    // subscriptions still get distinct ids through the occurrence index.
    val first = legacyRecurringId("NETFLIX", 1299, "Svago", false, "EUR", 5, "2026-11", 0)
    check(first == legacyRecurringId("NETFLIX", 1299, "Svago", false, "EUR", 5, "2026-11", 0))
    check(first != legacyRecurringId("NETFLIX", 1299, "Svago", false, "EUR", 5, "2026-11", 1))
    check(first > 0)

    // Backup v3 round-trip keeps recurring templates, generations, limits, tombstones and settings.
    val snapshot = BackupData.Snapshot(
        expenses = listOf(Expense(id = 7, amountCents = 1299, merchant = "NETFLIX", category = "Svago", isCash = false, timestamp = 1_700_000_000_000, smsKey = "v2:abc")),
        cash = emptyList(),
        rules = emptyList(),
        categories = emptyList(),
        budgets = mapOf("EUR" to 50_000L),
        recurring = listOf(
            RecurringExpense(id = 42, merchant = "NETFLIX", amountCents = 1299, category = "Svago", isCash = false, currency = "EUR", dayOfMonth = 5, lastYearMonth = "2026-11"),
            RecurringExpense(id = 43, merchant = "NETFLIX", amountCents = 1299, category = "Svago", isCash = false, currency = "EUR", dayOfMonth = 5, lastYearMonth = "2026-11")
        ),
        generations = listOf(RecurringGeneration(recurringId = 42, yearMonth = "2026-11", expenseId = 7)),
        limits = listOf(CategoryLimit(currency = "EUR", category = "Svago", limitCents = 5_000)),
        tombstones = listOf(SmsTombstone(smsKey = "v2:deleted", deletedAt = 1_700_000_100_000)),
        settings = BackupData.Settings(
            senders = listOf("BancaEsempio", "+390000000000"),
            selectedCurrency = "EUR",
            theme = "Dark",
            dynamicColor = false,
            secureScreen = true,
            hideWidgetAmounts = true,
            hideWidgetMerchants = false,
            reminders = true
        ),
        hasSettings = true
    )
    val decoded = BackupData.decode(BackupData.encode(snapshot))
    check(decoded == snapshot) { "backup v3 round-trip" }

    // Version 1 and 2 backups still decode, with empty new collections and
    // default settings (restoring them clears preference residue).
    val v1 = """{"version":1,"expenses":[],"wallet":[],"rules":[],"categories":[],"budgets":{}}"""
    val old = BackupData.decode(v1.toByteArray(Charsets.UTF_8))
    check(old.recurring.isEmpty() && old.generations.isEmpty() && old.limits.isEmpty() && old.tombstones.isEmpty())
    check(!old.hasSettings && old.settings == BackupData.Settings())
    val v2 = """{"version":2,"expenses":[],"wallet":[],"rules":[],"categories":[],"budgets":{},"recurring":[],"generations":[],"limits":[],"tombstones":[]}"""
    val old2 = BackupData.decode(v2.toByteArray(Charsets.UTF_8))
    check(!old2.hasSettings && old2.settings == BackupData.Settings())

    // Invalid v3 settings are rejected: blank/duplicate/comma senders, bad
    // currency and unknown theme values.
    fun v3With(settings: String) =
        """{"version":3,"expenses":[],"wallet":[],"rules":[],"categories":[],"budgets":{},"recurring":[],"generations":[],"limits":[],"tombstones":[],"settings":$settings}"""
    val validSettings = """{"senders":["Banca"],"selectedCurrency":"EUR","theme":"System","dynamicColor":true,"secureScreen":true,"hideWidgetAmounts":true,"hideWidgetMerchants":true,"reminders":false}"""
    check(BackupData.decode(v3With(validSettings).toByteArray(Charsets.UTF_8)).settings.senders == listOf("Banca"))
    check(runCatching { BackupData.decode(v3With(validSettings.replace("\"Banca\"", "\" \"")).toByteArray(Charsets.UTF_8)) }.isFailure)
    check(runCatching { BackupData.decode(v3With(validSettings.replace("[\"Banca\"]", "[\"Banca\",\"banca\"]")).toByteArray(Charsets.UTF_8)) }.isFailure)
    check(runCatching { BackupData.decode(v3With(validSettings.replace("Banca", "Ban,ca")).toByteArray(Charsets.UTF_8)) }.isFailure)
    check(runCatching { BackupData.decode(v3With(validSettings.replace("\"EUR\"", "\"EU\"")).toByteArray(Charsets.UTF_8)) }.isFailure)
    check(runCatching { BackupData.decode(v3With(validSettings.replace("\"System\"", "\"Neon\"")).toByteArray(Charsets.UTF_8)) }.isFailure)
    check(runCatching { BackupData.decode(v3With(validSettings.replace("true", "\"yes\"")).toByteArray(Charsets.UTF_8)) }.isFailure)

    // Biometric gate: legacy callback-only opt-ins and missing/invalidated
    // keys need reactivation (PIN fallback); only a bound, present key on a
    // device with strong biometrics may unlock.
    check(biometricGateDecision(true, true, true, true, true) == BiometricGate.READY)
    check(biometricGateDecision(true, true, false, false, true) == BiometricGate.NEEDS_REACTIVATION)
    check(biometricGateDecision(true, true, true, false, true) == BiometricGate.NEEDS_REACTIVATION)
    check(biometricGateDecision(true, true, true, true, false) == BiometricGate.UNAVAILABLE)
    check(biometricGateDecision(true, false, false, false, true) == BiometricGate.DISABLED)
    check(biometricGateDecision(false, true, true, true, true) == BiometricGate.DISABLED)

    // A tombstone for an expense that is also in the backup is contradictory and rejected.
    val contradictory = snapshot.copy(tombstones = listOf(SmsTombstone("v2:abc", 1)))
    check(runCatching { BackupData.decode(BackupData.encode(contradictory)) }.isFailure)

    println("OK: data integrity checks (recurring planning, legacy ids, backup v1/v2/v3, biometric gate)")
}
