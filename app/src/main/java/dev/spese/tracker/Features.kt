package dev.spese.tracker

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import androidx.room.withTransaction
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import java.time.*

/** Months that still have to be generated for a template, oldest first. */
fun recurringMonthsDue(lastYearMonth: String, dayOfMonth: Int, today: LocalDate): List<YearMonth> {
    val result = mutableListOf<YearMonth>()
    var month = YearMonth.parse(lastYearMonth).plusMonths(1)
    while (true) {
        val date = month.atDay(minOf(dayOfMonth.coerceIn(1, 31), month.lengthOfMonth()))
        if (date > today) break
        result += month
        month = month.plusMonths(1)
    }
    return result
}

/**
 * Deterministic id for a legacy SharedPreferences template. Re-running the
 * migration after a crash (Room committed, preference removal did not)
 * targets the same row instead of creating a duplicate. The occurrence index
 * keeps two identical legacy subscriptions distinct.
 */
fun legacyRecurringId(merchant: String, cents: Long, category: String, cash: Boolean, currency: String, day: Int, last: String, occurrence: Int): Long {
    val material = listOf(merchant, cents.toString(), category, cash.toString(), currency, day.toString(), last, occurrence.toString()).joinToString("\u0000")
    val digest = java.security.MessageDigest.getInstance("SHA-256").digest(material.toByteArray(Charsets.UTF_8))
    var value = 0L
    for (i in 0 until 8) value = (value shl 8) or (digest[i].toLong() and 0xff)
    // Keep ids positive and away from the small ids Room assigns to new rows.
    return (value and Long.MAX_VALUE) or (1L shl 62)
}

object Extra {
    private val lock = Mutex()
    private fun sp(c: Context) = c.getSharedPreferences("extra", Context.MODE_PRIVATE)

    /**
     * Moves legacy recurring templates and category limits from
     * SharedPreferences into Room. Idempotent: deterministic recurring ids and
     * the (currency, category) primary key make a second run a no-op. Legacy
     * keys are removed only after the Room transaction succeeds; malformed
     * legacy data is left untouched for a later retry instead of being lost.
     */
    suspend fun migrateLegacy(c: Context, dao: ExpenseDao) = lock.withLock {
        val prefs = sp(c)
        val raw = prefs.getString("recurring", null)
        val limitKeys = prefs.all.keys.filter { it.startsWith("cat_") }
        if (raw == null && limitKeys.isEmpty()) return@withLock
        val recurring = mutableListOf<RecurringExpense>()
        if (raw != null) {
            val array = runCatching { JSONArray(raw) }.getOrNull() ?: return@withLock
            val seen = mutableMapOf<String, Int>()
            for (i in 0 until array.length()) {
                val item = runCatching {
                    val o = array.getJSONObject(i)
                    val merchant = o.getString("m"); val cents = o.getLong("a"); val category = o.getString("c")
                    val cash = o.getBoolean("x"); val currency = o.getString("u"); val day = o.getInt("d"); val last = o.getString("l")
                    require(merchant.isNotBlank() && merchant.length <= 100 && cents in 1..100_000_000 && category.isNotBlank() && category.length <= 30)
                    require(LedgerCurrency.valid(currency) && day in 1..31)
                    YearMonth.parse(last)
                    val identity = listOf(merchant, cents, category, cash, currency, day, last).joinToString("\u0000")
                    val occurrence = seen.getOrDefault(identity, 0); seen[identity] = occurrence + 1
                    RecurringExpense(legacyRecurringId(merchant, cents, category, cash, currency, day, last, occurrence), merchant, cents, category, cash, currency, day, last)
                }.getOrNull() ?: return@withLock
                recurring += item
            }
        }
        val limits = mutableListOf<CategoryLimit>()
        for (key in limitKeys) {
            val rest = key.removePrefix("cat_")
            val currency = rest.substringBefore('_', "")
            val category = rest.substringAfter('_', "")
            val value = prefs.all[key] as? Long ?: return@withLock
            if (!LedgerCurrency.valid(currency) || category.isBlank() || category.length > 30 || value !in 0..100_000_000) return@withLock
            if (value > 0) limits += CategoryLimit(currency, category, value)
        }
        val db = (c.applicationContext as SpeseApp).db
        db.withTransaction {
            for (item in recurring) {
                val existing = dao.recurringById(item.id)
                if (existing == null) dao.insertRecurring(item)
                else if (existing != item) dao.insertRecurring(item.copy(id = 0))
            }
            for (limit in limits) dao.saveLimit(limit)
        }
        val editor = prefs.edit()
        if (raw != null) editor.remove("recurring")
        limitKeys.forEach { editor.remove(it) }
        editor.commit()
        Unit
    }

    suspend fun add(dao: ExpenseDao, e: Expense): Long {
        val date = Instant.ofEpochMilli(e.timestamp).atZone(ZoneId.systemDefault()).toLocalDate()
        // Never back-fill old months. Every creation is a new template, so two
        // subscriptions with the same merchant and amount can coexist.
        val last = maxOf(YearMonth.from(date), YearMonth.now().minusMonths(1))
        return dao.insertRecurring(RecurringExpense(merchant = e.merchant, amountCents = e.amountCents, category = e.category, isCash = e.isCash, currency = e.currency, dayOfMonth = date.dayOfMonth, lastYearMonth = last.toString()))
    }

    suspend fun runRecurring(dao: ExpenseDao) = lock.withLock {
        val today = LocalDate.now()
        for (item in dao.recurringSnapshot()) {
            for (month in recurringMonthsDue(item.lastYearMonth, item.dayOfMonth, today)) {
                val date = month.atDay(minOf(item.dayOfMonth, month.lengthOfMonth()))
                val category = if (item.category in Categorizer.categories || dao.customCategory(item.category) != null) item.category else "Altro"
                val ts = minOf(date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), System.currentTimeMillis())
                try {
                    dao.generateRecurring(item, month.toString(), Expense(amountCents = item.amountCents, merchant = item.merchant, category = category, isCash = item.isCash, timestamp = ts, categoryLocked = true, currency = item.currency))
                } catch (_: RecurringAlreadyGenerated) {
                    // The marker already exists; the expense insert was rolled back.
                }
            }
        }
    }
}

@Composable
fun PlanDialog(dao: ExpenseDao, categories: List<String>, spent: Map<String, Long>, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val items by remember { dao.recurring() }.collectAsState(initial = emptyList())
    val limits by remember { dao.categoryLimits() }.collectAsState(initial = emptyList())
    AlertDialog(onDismissRequest = onClose, title = { Text(stringResource(R.string.plan_title)) }, confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.ui_close_bbfa77)) } }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.recurring_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.recurring_help), style = MaterialTheme.typography.bodySmall)
            items.filter { it.currency == LedgerCurrency.selected }.forEach { r ->
                Row { Text("${localizedMerchant(r.merchant)} · ${r.amountCents.money()} · ${r.dayOfMonth}", Modifier.weight(1f))
                    TextButton(onClick = { scope.launch(Dispatchers.IO) { dao.deleteRecurring(r) } }) { Text(stringResource(R.string.ui_remove_e96390)) } }
            }
            Text(stringResource(R.string.limits_title), style = MaterialTheme.typography.titleMedium)
            categories.forEach { c ->
                val saved = limits.firstOrNull { it.currency == LedgerCurrency.selected && it.category == c }?.limitCents ?: 0L
                var value by remember(c, LedgerCurrency.selected) { mutableStateOf("") }
                LaunchedEffect(saved) { if (saved > 0 && value.isBlank()) value = java.math.BigDecimal.valueOf(saved, 2).toPlainString() }
                OutlinedTextField(value, { value = it.take(12); val v = if (value.isBlank()) 0L else SmsParser.toCents(value); if (v != null) scope.launch(Dispatchers.IO) {
                    if (v > 0) dao.saveLimit(CategoryLimit(LedgerCurrency.selected, c, v)) else dao.deleteLimit(LedgerCurrency.selected, c)
                } },
                    label = { Text("${localizedCategory(c)} · ${(spent[c] ?: 0L).money()}") }, singleLine = true)
            }
        }
    })
}

@Composable
fun TrendPanel(expenses: List<Expense>, categories: List<String>) {
    var months by remember { mutableIntStateOf(6) }
    var category by remember { mutableStateOf("All") }
    val zone = ZoneId.systemDefault()
    val totals = expenses.filter { category == "All" || it.category == category }
        .groupBy { YearMonth.from(Instant.ofEpochMilli(it.timestamp).atZone(zone)) }.mapValues { m -> m.value.sumOf { it.amountCents } }
    val range = (months - 1 downTo 0).map { YearMonth.now().minusMonths(it.toLong()) }
    val max = range.maxOf { totals[it] ?: 0L }.coerceAtLeast(1L)
    SettingsPanel {
        Text(stringResource(R.string.trend_title), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(6, 12).forEach { n -> FilterChip(selected = months == n, onClick = { months = n }, label = { Text(stringResource(R.string.trend_months, n)) }) } }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { (listOf("All") + categories).forEach { c -> FilterChip(selected = category == c, onClick = { category = c }, label = { Text(localizedCategory(c)) }) } }
        range.forEach { m ->
            val v = totals[m] ?: 0L
            Row { Text("${m.monthValue}/${m.year}", Modifier.weight(1f)); Text(v.money()) }
            LinearProgressIndicator(progress = { v.toFloat() / max }, modifier = Modifier.fillMaxWidth())
        }
    }
}
