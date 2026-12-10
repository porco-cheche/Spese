package dev.spese.tracker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.room.withTransaction

object Categorizer {
    val categories = OfflineCategories.categories
    fun normalize(s: String): String = normalizeMerchant(s)

    suspend fun suggestion(merchant: String, dao: ExpenseDao): OfflineCategories.Result {
        val key = normalize(merchant)
        val learned = if (OfflineCategories.canLearn(key)) dao.ruleFor(key) else null
        if (learned != null && dao.customCategory(learned) != null) return OfflineCategories.Result(learned, OfflineCategories.Source.LEARNED)
        return OfflineCategories.classify(key, learned)
    }

    suspend fun categorize(merchant: String, dao: ExpenseDao): String = suggestion(merchant, dao).category
}

object Ingest {
    data class ImportResult(val added: Int, val recovered: Int)
    private enum class Change { ADDED, RECOVERED, NONE }
    /** Returns true if the SMS was a new expense and it was saved. */
    suspend fun handle(ctx: Context, sender: String, body: String, ts: Long, sentAt: Long = ts): Boolean {
        return process(ctx, sender, body, ts, sentAt, true) == Change.ADDED
    }

    private suspend fun process(ctx: Context, sender: String, body: String, ts: Long, sentAt: Long, addNew: Boolean): Change {
        val senders = Prefs.senders(ctx)
        if (sender.isBlank() || senders.none { sender.trim().equals(it, ignoreCase = true) }) return Change.NONE
        val parsed = SmsParser.parse(body) ?: return Change.NONE
        val db = (ctx.applicationContext as SpeseApp).db
        val dao = db.dao()
        val key = smsKey(sender, body, sentAt.takeIf { it > 0 } ?: ts)
        val legacyKey = sender + "|" + body.hashCode()
        // Only a bounded, explicitly delimited merchant field may be searched online.
        val eligible = OnlineRules.structuredMerchant(body, parsed.merchant)
        return db.withTransaction {
            val exact = dao.bySms(key)
            val legacy = if (exact == null) dao.legacyRows(legacyKey, ts - 300_000L, ts + 300_000L) else emptyList()
            if (legacy.size > 1) return@withTransaction Change.NONE
            val existing = exact ?: legacy.singleOrNull()
            val suggestion = Categorizer.suggestion(parsed.merchant, dao)
            val category = if (eligible && suggestion.source == OfflineCategories.Source.UNKNOWN)
                dao.priorCategories(parsed.merchant).singleOrNull()?.takeIf { it in Categorizer.categories } ?: suggestion.category
            else suggestion.category
            if (existing != null) {
                if (existing.currency != "EUR" || existing.manualEdited || existing.amountCents != parsed.cents || existing.isCash) return@withTransaction Change.NONE
                // Never overwrite a renamed merchant or a manually protected category.
                if (existing.merchant == "SCONOSCIUTO" && parsed.merchant != "SCONOSCIUTO") {
                    return@withTransaction if (dao.recover(existing.id, parsed.merchant, category, eligible, parsed.cents) > 0) Change.RECOVERED else Change.NONE
                }
                if (eligible && exact != null && existing.merchant == parsed.merchant) {
                    dao.enableLookup(existing.id, parsed.merchant)
                    if (category != "Altro" && !existing.categoryLocked) dao.applyOnline(parsed.merchant, category)
                }
                return@withTransaction Change.NONE
            }
            if (!addNew) return@withTransaction Change.NONE
            val result = dao.insert(Expense(amountCents = parsed.cents, merchant = parsed.merchant, category = category,
                isCash = false, timestamp = ts, smsKey = key, lookupEligible = eligible))
            if (result != -1L) Change.ADDED else Change.NONE
        }
    }

    /** Imports the last 90 days of SMS already on the phone. */
    suspend fun importInbox(ctx: Context, reanalyze: Boolean = false): ImportResult {
        val allowed = Prefs.senders(ctx)
        if (allowed.isEmpty()) return ImportResult(0, 0)
        val since = if (reanalyze) 0L else System.currentTimeMillis() - 90L * 24 * 3600 * 1000
        var n = 0
        var recovered = 0
        ctx.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI, arrayOf("address", "body", "date", "date_sent"),
            "date > ? AND (" + allowed.joinToString(" OR ") { "address = ? COLLATE NOCASE" } + ")",
            (listOf(since.toString()) + allowed).toTypedArray(), "date ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                when (process(ctx, c.getString(0) ?: "", c.getString(1) ?: "", c.getLong(2), c.getLong(3), !reanalyze)) {
                    Change.ADDED -> n++
                    Change.RECOVERED -> recovered++
                    Change.NONE -> Unit
                }
            }
        }
        return ImportResult(n, recovered)
    }
}

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (Prefs.senders(context).isEmpty() || EncryptedStorage.legacyPresent(context)) return
        val msgs = try { Telephony.Sms.Intents.getMessagesFromIntent(intent) } catch (_: RuntimeException) { return }
        val first = msgs.firstOrNull() ?: return
        val sender = first.originatingAddress ?: return
        val body = msgs.joinToString("") { it.messageBody ?: "" }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as SpeseApp
                val state = withTimeoutOrNull(5_000) { app.storage.first { it != StorageState.LOADING } }
                if (state == StorageState.READY) Ingest.handle(app, sender, body, System.currentTimeMillis(), first.timestampMillis)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { /* Nessun contenuto SMS nei log. */ } finally {
                pending.finish()
            }
        }
    }
}
