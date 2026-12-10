package dev.spese.tracker

// No network. A match is only a suggestion; never silently delete a payment.
fun duplicateFields(manualAmount: Long, smsAmount: Long, manualMerchant: String, smsMerchant: String, manualTime: Long, smsTime: Long): Boolean {
    val a = normalizeMerchant(manualMerchant)
    val b = normalizeMerchant(smsMerchant)
    return manualAmount > 0 && manualAmount == smsAmount && OfflineCategories.canLearn(a) && a == b &&
        manualTime in (smsTime - 86_400_000L)..(smsTime + 86_400_000L)
}
fun walletBalance(start: Long, cashEntries: List<Pair<Long, Long>>, expenses: List<Pair<Long, Long>>): Long? =
    if (start <= 0) null else cashEntries.filter { it.first >= start }.sumOf { it.second } - expenses.filter { it.first >= start }.sumOf { it.second }
