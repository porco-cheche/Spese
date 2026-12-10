package dev.spese.tracker

import android.content.Context
import androidx.room.withTransaction
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** Logical snapshot: no raw bank SMS, API keys, PIN, biometric configuration or URI permissions. */
object BackupData {
    data class Snapshot(val expenses: List<Expense>, val cash: List<CashEntry>, val rules: List<MerchantRule>, val categories: List<CustomCategory>, val budgets: Map<String,Long>)
    suspend fun snapshot(ctx: Context): Snapshot {
        val db=(ctx.applicationContext as SpeseApp).db
        return db.withTransaction { val d=db.dao(); Snapshot(d.snapshot(),d.cashSnapshot(),d.rulesSnapshot(),d.categoriesSnapshot(),LedgerCurrency.supported.associateWith { Prefs.budgetCents(ctx,it) }.filterValues { it>0 }) }
    }
    private fun <T> array(items: List<T>, f:(T)->JSONObject)=JSONArray().apply{items.forEach { put(f(it)) }}
    fun encode(s: Snapshot): ByteArray = JSONObject().apply {
        put("version",1)
        put("expenses",array(s.expenses){ e->JSONObject().apply { put("id",e.id);put("amount",e.amountCents);put("merchant",e.merchant);put("category",e.category);put("cash",e.isCash);put("time",e.timestamp);put("smsKey",e.smsKey?:JSONObject.NULL);put("categoryLocked",e.categoryLocked);put("merchantLocked",e.merchantLocked);put("note",e.note);put("manualEdited",e.manualEdited);put("currency",e.currency) } })
        put("wallet",array(s.cash){ e->JSONObject().apply{put("id",e.id);put("amount",e.amountCents);put("time",e.timestamp);put("label",e.label);put("initial",e.initial);put("currency",e.currency)} })
        put("rules",array(s.rules){e->JSONObject().apply{put("merchant",e.merchant);put("category",e.category)}})
        put("categories",array(s.categories){e->JSONObject().apply{put("name",e.name);put("color",e.color);put("glyph",e.glyph)}})
        put("budgets",JSONObject().apply{s.budgets.forEach{(k,v)->put(k,v)}})
    }.toString().toByteArray(Charsets.UTF_8).also{require(it.size<=BackupCrypto.maxPlain)}
    private fun JSONObject.text(key:String,max:Int,blank:Boolean=false):String { val v=get(key);require(v is String && v.length<=max && (blank||v.isNotBlank()));return v }
    private fun JSONObject.long(key:String,min:Long,max:Long):Long {val v=get(key);require(v is Int || v is Long);return (v as Number).toLong().also{require(it in min..max)}}
    private fun JSONObject.bool(key:String):Boolean=get(key).let{require(it is Boolean);it}
    private fun JSONObject.code():String=text("currency",3).also{require(LedgerCurrency.valid(it))}
    private fun <T> JSONArray.mapBounded(max:Int, transform:(JSONObject)->T):List<T>{require(length()<=max);return (0 until length()).map{transform(getJSONObject(it))}}
    fun decode(bytes:ByteArray):Snapshot {
        require(bytes.size<=BackupCrypto.maxPlain)
        val j=JSONObject(bytes.toString(Charsets.UTF_8));require(j.long("version",1,1)==1L)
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
        return Snapshot(expenses,cash,rules,cats,budgets)
    }
    /** Restore only into an empty ledger; no deletes and no silent merge. Room rollback on conflicts. */
    suspend fun restore(ctx:Context,s:Snapshot): Boolean {
        val db=(ctx.applicationContext as SpeseApp).db
        db.withTransaction { val d=db.dao();check(d.snapshot().isEmpty() && d.cashSnapshot().isEmpty() && d.rulesSnapshot().isEmpty() && d.categoriesSnapshot().isEmpty())
            d.restoreCategories(s.categories);d.restoreRules(s.rules);d.restoreExpenses(s.expenses);d.restoreCash(s.cash) }
        // Existing budgets are not overwritten. This preference write is separate from the DB transaction.
        val budgetsRestored = runCatching { Prefs.restoreBudgets(ctx,s.budgets) }.getOrDefault(false)
        runCatching { Widgets.refresh(ctx) }
        return budgetsRestored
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
