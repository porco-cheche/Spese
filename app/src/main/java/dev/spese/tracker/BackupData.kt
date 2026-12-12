package dev.spese.tracker

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * Logical snapshot (backup format v3): ledger data plus authorized SMS
 * senders, selected currency and restorable user preferences. Never raw bank
 * SMS, API keys, PIN, biometric configuration, permission consents, URI
 * permissions or other secrets. Formats v1/v2 still decode with default
 * settings, so restoring them clears restorable preference residue.
 */
object BackupData {
    data class Settings(
        val senders: List<String> = emptyList(),
        val selectedCurrency: String = "EUR",
        val theme: String = "System",
        val dynamicColor: Boolean = true,
        val secureScreen: Boolean = true,
        val hideWidgetAmounts: Boolean = true,
        val hideWidgetMerchants: Boolean = true,
        val reminders: Boolean = false
    )
    data class Snapshot(
        val expenses: List<Expense>, val cash: List<CashEntry>, val rules: List<MerchantRule>,
        val categories: List<CustomCategory>, val budgets: Map<String,Long>,
        val recurring: List<RecurringExpense> = emptyList(),
        val generations: List<RecurringGeneration> = emptyList(),
        val limits: List<CategoryLimit> = emptyList(),
        val tombstones: List<SmsTombstone> = emptyList(),
        val settings: Settings = Settings(),
        /** True for v3 backups; v1/v2 decode with default settings. */
        val hasSettings: Boolean = false
    )
    suspend fun snapshot(ctx: Context): Snapshot {
        val db=(ctx.applicationContext as SpeseApp).db
        return db.withTransaction { val d=db.dao(); Snapshot(d.snapshot(),d.cashSnapshot(),d.rulesSnapshot(),d.categoriesSnapshot(),LedgerCurrency.supported.associateWith { Prefs.budgetCents(ctx,it) }.filterValues { it>0 },d.recurringSnapshot(),d.generationsSnapshot(),d.limitsSnapshot(),d.tombstonesSnapshot(),Prefs.backupSettings(ctx),true) }
    }
    private fun <T> array(items: List<T>, f:(T)->JSONObject)=JSONArray().apply{items.forEach { put(f(it)) }}
    fun encode(s: Snapshot): ByteArray = JSONObject().apply {
        put("version",3)
        put("expenses",array(s.expenses){ e->JSONObject().apply { put("id",e.id);put("amount",e.amountCents);put("merchant",e.merchant);put("category",e.category);put("cash",e.isCash);put("time",e.timestamp);put("smsKey",e.smsKey?:JSONObject.NULL);put("categoryLocked",e.categoryLocked);put("merchantLocked",e.merchantLocked);put("note",e.note);put("manualEdited",e.manualEdited);put("currency",e.currency) } })
        put("wallet",array(s.cash){ e->JSONObject().apply{put("id",e.id);put("amount",e.amountCents);put("time",e.timestamp);put("label",e.label);put("initial",e.initial);put("currency",e.currency)} })
        put("rules",array(s.rules){e->JSONObject().apply{put("merchant",e.merchant);put("category",e.category)}})
        put("categories",array(s.categories){e->JSONObject().apply{put("name",e.name);put("color",e.color);put("glyph",e.glyph)}})
        put("budgets",JSONObject().apply{s.budgets.forEach{(k,v)->put(k,v)}})
        put("recurring",array(s.recurring){e->JSONObject().apply{put("id",e.id);put("merchant",e.merchant);put("amount",e.amountCents);put("category",e.category);put("cash",e.isCash);put("currency",e.currency);put("day",e.dayOfMonth);put("last",e.lastYearMonth)}})
        put("generations",array(s.generations){e->JSONObject().apply{put("recurringId",e.recurringId);put("yearMonth",e.yearMonth);put("expenseId",e.expenseId?:JSONObject.NULL)}})
        put("limits",array(s.limits){e->JSONObject().apply{put("currency",e.currency);put("category",e.category);put("limit",e.limitCents)}})
        put("tombstones",array(s.tombstones){e->JSONObject().apply{put("smsKey",e.smsKey);put("deletedAt",e.deletedAt)}})
        put("settings",JSONObject().apply{
            put("senders",JSONArray(s.settings.senders));put("selectedCurrency",s.settings.selectedCurrency)
            put("theme",s.settings.theme);put("dynamicColor",s.settings.dynamicColor);put("secureScreen",s.settings.secureScreen)
            put("hideWidgetAmounts",s.settings.hideWidgetAmounts);put("hideWidgetMerchants",s.settings.hideWidgetMerchants)
            put("reminders",s.settings.reminders)
        })
    }.toString().toByteArray(Charsets.UTF_8).also{require(it.size<=BackupCrypto.maxPlain)}
    private fun JSONObject.text(key:String,max:Int,blank:Boolean=false):String { val v=get(key);require(v is String && v.length<=max && (blank||v.isNotBlank()));return v }
    private fun JSONObject.long(key:String,min:Long,max:Long):Long {val v=get(key);require(v is Int || v is Long);return (v as Number).toLong().also{require(it in min..max)}}
    private fun JSONObject.bool(key:String):Boolean=get(key).let{require(it is Boolean);it}
    private fun JSONObject.code():String=text("currency",3).also{require(LedgerCurrency.valid(it))}
    private fun <T> JSONArray.mapBounded(max:Int, transform:(JSONObject)->T):List<T>{require(length()<=max);return (0 until length()).map{transform(getJSONObject(it))}}
    fun decode(bytes:ByteArray):Snapshot {
        require(bytes.size<=BackupCrypto.maxPlain)
        val j=JSONObject(bytes.toString(Charsets.UTF_8));val version=j.long("version",1,3)
        // Version 1 backups have no recurring/limits/tombstones; they decode
        // with empty lists. Versions 1-2 have no settings and decode with
        // defaults. Version 3 requires every array and the settings object.
        fun optionalArray(name:String):JSONArray = if (version==1L && !j.has(name)) JSONArray() else j.getJSONArray(name)
        val cats=j.getJSONArray("categories").mapBounded(1000){CustomCategory(it.text("name",30),it.long("color",0,0xffffffffL),it.text("glyph",30).also{g->require(g in OfflineCategories.categories)})}
        require(cats.map{it.name.lowercase(Locale.ROOT)}.distinct().size==cats.size && cats.none{c->OfflineCategories.categories.any{it.equals(c.name,true)}})
        val valid=(OfflineCategories.categories+cats.map{it.name}).toSet()
        fun JSONObject.cat()=text("category",30).also{require(it in valid)}
        val expenses=j.getJSONArray("expenses").mapBounded(100_000){ e->
            val key=if(e.isNull("smsKey"))null else e.text("smsKey",512)
            Expense(id=e.long("id",1,Long.MAX_VALUE-1),amountCents=e.long("amount",1,100_000_000),merchant=e.text("merchant",100),category=e.cat(),isCash=e.bool("cash"),timestamp=e.long("time",0,253402300799999),smsKey=key,categoryLocked=e.bool("categoryLocked"),merchantLocked=e.bool("merchantLocked"),lookupEligible=false,note=e.text("note",1000,true),manualEdited=e.bool("manualEdited"),currency=e.code())
        }
        require(expenses.map{it.id}.distinct().size==expenses.size && expenses.mapNotNull{it.smsKey}.let{it.distinct().size==it.size})
        val cash=j.getJSONArray("wallet").mapBounded(100_000){CashEntry(id=it.long("id",1,Long.MAX_VALUE-1),amountCents=it.long("amount",-100_000_000,100_000_000),timestamp=it.long("time",0,253402300799999),label=it.text("label",100),initial=it.bool("initial"),currency=it.code())}
        require(cash.map{it.id}.distinct().size==cash.size && cash.filter{it.initial}.groupBy{it.currency}.values.all{it.size==1 && it.first().amountCents>=0})
        val rules=j.getJSONArray("rules").mapBounded(100_000){MerchantRule(it.text("merchant",100),it.cat())};require(rules.map{it.merchant}.distinct().size==rules.size)
        val b=j.getJSONObject("budgets");val budgets=b.keys().asSequence().associateWith{require(LedgerCurrency.valid(it));b.long(it,0,100_000_000)}
        val recurring=optionalArray("recurring").mapBounded(100_000){e->
            val last=e.text("last",7);require(runCatching{java.time.YearMonth.parse(last)}.isSuccess)
            RecurringExpense(id=e.long("id",1,Long.MAX_VALUE-1),merchant=e.text("merchant",100),amountCents=e.long("amount",1,100_000_000),category=e.cat(),isCash=e.bool("cash"),currency=e.code(),dayOfMonth=e.long("day",1,31).toInt(),lastYearMonth=last)
        }
        require(recurring.map{it.id}.distinct().size==recurring.size)
        val generations=optionalArray("generations").mapBounded(1_000_000){e->
            val month=e.text("yearMonth",7);require(runCatching{java.time.YearMonth.parse(month)}.isSuccess)
            RecurringGeneration(recurringId=e.long("recurringId",1,Long.MAX_VALUE-1),yearMonth=month,expenseId=if(e.isNull("expenseId"))null else e.long("expenseId",1,Long.MAX_VALUE-1))
        }
        require(generations.map{it.recurringId to it.yearMonth}.distinct().size==generations.size)
        require(generations.all{g->recurring.any{it.id==g.recurringId}})
        require(generations.mapNotNull{it.expenseId}.all{id->expenses.any{it.id==id}})
        val limits=optionalArray("limits").mapBounded(100_000){CategoryLimit(currency=it.code(),category=it.cat(),limitCents=it.long("limit",1,100_000_000))}
        require(limits.map{it.currency to it.category}.distinct().size==limits.size)
        val tombstones=optionalArray("tombstones").mapBounded(1_000_000){SmsTombstone(smsKey=it.text("smsKey",512),deletedAt=it.long("deletedAt",0,253402300799999))}
        require(tombstones.map{it.smsKey}.distinct().size==tombstones.size)
        require(tombstones.none{t->expenses.any{it.smsKey==t.smsKey}})
        val settings = if (version < 3L) Settings() else {
            val o = j.getJSONObject("settings")
            val sendersArray = o.getJSONArray("senders")
            require(sendersArray.length() <= 50)
            val senders = (0 until sendersArray.length()).map { index ->
                val value = sendersArray.get(index)
                require(value is String && value.length in 1..100 && value == value.trim() &&
                    value.none { it == ',' || Character.isISOControl(it) })
                value as String
            }
            require(senders.map { it.lowercase(Locale.ROOT) }.distinct().size == senders.size)
            val selectedCurrency = o.text("selectedCurrency", 3).also { require(LedgerCurrency.valid(it)) }
            val theme = o.text("theme", 10).also { require(it in setOf("System", "Light", "Dark")) }
            Settings(
                senders = senders,
                selectedCurrency = selectedCurrency,
                theme = theme,
                dynamicColor = o.bool("dynamicColor"),
                secureScreen = o.bool("secureScreen"),
                hideWidgetAmounts = o.bool("hideWidgetAmounts"),
                hideWidgetMerchants = o.bool("hideWidgetMerchants"),
                reminders = o.bool("reminders")
            )
        }
        return Snapshot(expenses,cash,rules,cats,budgets,recurring,generations,limits,tombstones,settings,version==3L)
    }
    data class RestoreResult(val preferencesRestored: Boolean, val currency: String?)

    /**
     * Shared encrypted-restore path used by Settings and first-launch
     * onboarding: bounded read, authenticated decrypt, full validation, then
     * restore into an empty ledger. The returned currency is the one with the
     * selected currency for v3 backups (inferred from the ledger for older
     * ones), so onboarding can show the restored ledger without asking for
     * SMS permissions. Authorized senders and restorable preferences are
     * restored; PIN, biometrics, permission consents and URI permissions are
     * not part of a backup and are never restored or granted.
     */
    suspend fun restoreEncrypted(ctx: Context, uri: Uri, password: CharArray): RestoreResult {
        var plain: ByteArray? = null
        try {
            val snapshot = withContext(Dispatchers.IO) {
                val encrypted = ctx.contentResolver.openInputStream(uri)?.use { input ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        require(out.size() + count <= BackupCrypto.maxPlain + 56)
                        out.write(buffer, 0, count)
                    }
                    out.toByteArray()
                } ?: error("No input")
                try {
                    plain = BackupCrypto.decrypt(encrypted, password)
                    decode(plain!!)
                } finally {
                    encrypted.fill(0)
                }
            }
            currentCoroutineContext().ensureActive()
            val preferencesRestored = restore(ctx, snapshot)
            val currency = snapshot.settings.selectedCurrency.takeIf { snapshot.hasSettings }
                ?: snapshot.expenses.groupingBy { it.currency }.eachCount().maxByOrNull { it.value }?.key
                ?: snapshot.cash.firstOrNull()?.currency
                ?: snapshot.recurring.firstOrNull()?.currency
                ?: snapshot.limits.firstOrNull()?.currency
                ?: snapshot.budgets.keys.firstOrNull()
            return RestoreResult(preferencesRestored, currency)
        } finally {
            plain?.fill(0)
        }
    }

    /** Restore only into an empty ledger; no deletes and no silent merge. Room rollback on conflicts. */
    suspend fun restore(ctx:Context,s:Snapshot): Boolean {
        val db=(ctx.applicationContext as SpeseApp).db
        db.withTransaction { val d=db.dao();check(d.snapshot().isEmpty() && d.cashSnapshot().isEmpty() && d.rulesSnapshot().isEmpty() && d.categoriesSnapshot().isEmpty() && d.recurringSnapshot().isEmpty() && d.generationsSnapshot().isEmpty() && d.limitsSnapshot().isEmpty() && d.tombstonesSnapshot().isEmpty())
            d.restoreCategories(s.categories);d.restoreRules(s.rules);d.restoreExpenses(s.expenses);d.restoreCash(s.cash)
            d.restoreRecurring(s.recurring);d.restoreGenerations(s.generations);d.restoreLimits(s.limits);d.restoreTombstones(s.tombstones) }
        // Preference replacement is separate from the DB transaction (it runs
        // only after the ledger commit) but is itself one atomic commit: all
        // restorable preferences reflect the backup, with no residue. The
        // remembered backup-folder URI permission is not part of a backup,
        // so it is forgotten and released rather than carried over.
        val preferencesRestored = runCatching { Prefs.replaceFromBackup(ctx, s.budgets, s.settings) }.getOrDefault(false)
        runCatching {
            val folderPrefs = ctx.getSharedPreferences("backup_destination", Context.MODE_PRIVATE)
            val folder = folderPrefs.getString("uri", null)?.let { android.net.Uri.parse(it) }
            folderPrefs.edit().clear().commit()
            if (folder != null) {
                val permission = ctx.contentResolver.persistedUriPermissions.firstOrNull { it.uri == folder }
                if (permission != null) {
                    val flags = (if (permission.isReadPermission) android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                        (if (permission.isWritePermission) android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
                    if (flags != 0) ctx.contentResolver.releasePersistableUriPermission(folder, flags)
                }
            }
        }
        // A restored reminders preference never grants notification
        // permission: scheduling is harmless and the worker stays silent
        // until the user grants it.
        runCatching {
            if (Prefs.remindersOn(ctx)) Reminders.scheduleNext(ctx, androidx.work.ExistingWorkPolicy.REPLACE)
            else Reminders.cancel(ctx)
        }
        runCatching { Widgets.refresh(ctx) }
        return preferencesRestored
    }
    fun date(ts:Long)=Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDateTime().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss",Locale.ROOT))
    fun excel(s:Snapshot, names:Boolean, notes:Boolean, summary:Boolean):ByteArray {
        val t=ExcelFile::text;val n=ExcelFile::number
        val header=listOf("Date","Currency","Amount","Merchant","Category","Payment method","Source","Note").map(t)
        val rows=s.expenses.map{e->listOf(t(date(e.timestamp)),t(e.currency),n(e.amountCents),t(if(names) OfflineCategories.merchantLabel(e.merchant) else ""),t(OfflineCategories.label(e.category)),t(if(e.isCash)"Cash" else "Card"),t(if(e.smsKey==null)"Manual" else "SMS"),t(if(notes)e.note else ""))}
        val sheets=mutableListOf(ExcelFile.Sheet("Transactions",listOf(header)+rows))
        if(summary){
            fun group(title:String,key:(Expense)->Pair<String,String>) {
                val grouped=s.expenses.groupBy(key).toSortedMap(compareBy<Pair<String,String>>{it.first}.thenBy{it.second})
                sheets+=ExcelFile.Sheet(title,listOf(listOf(t("Currency"),t("Group"),t("Total")))+grouped.map{(k,v)->listOf(t(k.first),t(k.second),n(v.sumOf{it.amountCents}))})
            }
            group("Monthly summary"){it.currency to date(it.timestamp).take(7)};group("Categories"){it.currency to OfflineCategories.label(it.category)};group("Payment methods"){it.currency to if(it.isCash)"Cash" else "Card"}
            sheets+=ExcelFile.Sheet("Cash wallet",listOf(listOf(t("Date"),t("Currency"),t("Change"),t("Reason")))+s.cash.map{listOf(t(date(it.timestamp)),t(it.currency),n(it.amountCents),t(if(notes)it.label else ""))})
        }
        return ExcelFile.create(sheets)
    }
    fun csv(s:Snapshot,names:Boolean,notes:Boolean):ByteArray=buildString{
        append('\uFEFF');append("date,currency,amount,merchant,category,method,source,note\r\n")
        s.expenses.forEach{e->append(listOf(csvCell(date(e.timestamp)),csvCell(e.currency),java.math.BigDecimal.valueOf(e.amountCents,2).toPlainString(),csvCell(if(names) OfflineCategories.merchantLabel(e.merchant) else ""),csvCell(OfflineCategories.label(e.category)),csvCell(if(e.isCash)"Cash" else "Card"),csvCell(if(e.smsKey==null)"Manual" else "SMS"),csvCell(if(notes)e.note else "")).joinToString(","));append("\r\n")}
    }.toByteArray(Charsets.UTF_8)
}
