package dev.spese.tracker

import android.app.Application
import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.work.ExistingWorkPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@Entity(tableName = "expenses", indices = [Index(value = ["smsKey"], unique = true)])
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountCents: Long,
    val merchant: String,
    val category: String,
    val isCash: Boolean,
    val timestamp: Long,
    val smsKey: String? = null,
    @ColumnInfo(defaultValue = "0") val categoryLocked: Boolean = false,
    @ColumnInfo(defaultValue = "0") val merchantLocked: Boolean = false,
    // Deprecated and unused: kept only so existing databases keep opening without a schema migration.
    @ColumnInfo(defaultValue = "0") val lookupEligible: Boolean = false,
    @ColumnInfo(defaultValue = "''") val note: String = "",
    @ColumnInfo(defaultValue = "0") val manualEdited: Boolean = false,
    @ColumnInfo(defaultValue = "'EUR'") val currency: String = "EUR"
)

/** Learned from the user's corrections: merchant -> category. */
@Entity(tableName = "merchant_rules")
data class MerchantRule(@PrimaryKey val merchant: String, val category: String)

@Entity(tableName = "custom_categories")
data class CustomCategory(@PrimaryKey val name: String, val color: Long, val glyph: String)

@Entity(tableName = "cash_entries")
data class CashEntry(@PrimaryKey(autoGenerate = true) val id: Long = 0, val amountCents: Long, val timestamp: Long, val label: String, @ColumnInfo(defaultValue = "0") val initial: Boolean = false, @ColumnInfo(defaultValue = "'EUR'") val currency: String = "EUR")

/** A monthly recurring template. The stable id lets identical subscriptions coexist. */
@Entity(tableName = "recurring_expenses")
data class RecurringExpense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val merchant: String,
    val amountCents: Long,
    val category: String,
    val isCash: Boolean,
    val currency: String,
    val dayOfMonth: Int,
    val lastYearMonth: String
)

@Entity(tableName = "category_limits", primaryKeys = ["currency", "category"])
data class CategoryLimit(val currency: String, val category: String, val limitCents: Long)

/**
 * One row per generated month. The composite primary key is the idempotence
 * guard: expense insertion and this marker commit in the same transaction.
 */
@Entity(
    tableName = "recurring_generations",
    primaryKeys = ["recurringId", "yearMonth"],
    foreignKeys = [ForeignKey(
        entity = RecurringExpense::class,
        parentColumns = ["id"],
        childColumns = ["recurringId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index(value = ["recurringId"])]
)
data class RecurringGeneration(val recurringId: Long, val yearMonth: String, val expenseId: Long? = null)

/** A deleted SMS expense must not come back on inbox import or reanalysis. */
@Entity(tableName = "sms_tombstones")
data class SmsTombstone(@PrimaryKey val smsKey: String, val deletedAt: Long)

@Dao
interface ExpenseDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(e: Expense): Long // -1 if duplicate

    @Query("SELECT * FROM merchant_rules ORDER BY merchant")
    suspend fun rulesSnapshot(): List<MerchantRule>
    @Query("SELECT * FROM custom_categories ORDER BY name")
    suspend fun categoriesSnapshot(): List<CustomCategory>
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun restoreExpenses(items: List<Expense>)
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun restoreRules(items: List<MerchantRule>)
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun restoreCategories(items: List<CustomCategory>)
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun restoreCash(items: List<CashEntry>)
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun restoreRecurring(items: List<RecurringExpense>)
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun restoreGenerations(items: List<RecurringGeneration>)
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun restoreLimits(items: List<CategoryLimit>)
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun restoreTombstones(items: List<SmsTombstone>)
    @Query("SELECT * FROM recurring_expenses ORDER BY merchant, amountCents, id")
    fun recurring(): Flow<List<RecurringExpense>>
    @Query("SELECT * FROM recurring_expenses ORDER BY merchant, amountCents, id")
    suspend fun recurringSnapshot(): List<RecurringExpense>
    @Query("SELECT * FROM recurring_expenses WHERE id = :id")
    suspend fun recurringById(id: Long): RecurringExpense?
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRecurring(item: RecurringExpense): Long
    @Update
    suspend fun updateRecurring(item: RecurringExpense)
    @Delete
    suspend fun deleteRecurring(item: RecurringExpense)
    @Query("SELECT * FROM recurring_generations ORDER BY recurringId, yearMonth")
    suspend fun generationsSnapshot(): List<RecurringGeneration>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertGeneration(item: RecurringGeneration): Long
    @Query("SELECT * FROM category_limits ORDER BY currency, category")
    fun categoryLimits(): Flow<List<CategoryLimit>>
    @Query("SELECT * FROM category_limits ORDER BY currency, category")
    suspend fun limitsSnapshot(): List<CategoryLimit>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveLimit(item: CategoryLimit)
    @Query("DELETE FROM category_limits WHERE currency = :currency AND category = :category")
    suspend fun deleteLimit(currency: String, category: String)
    @Query("SELECT * FROM sms_tombstones ORDER BY smsKey")
    suspend fun tombstonesSnapshot(): List<SmsTombstone>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTombstone(item: SmsTombstone): Long
    @Query("DELETE FROM sms_tombstones WHERE smsKey = :key")
    suspend fun deleteTombstone(key: String)
    @Query("SELECT EXISTS(SELECT 1 FROM sms_tombstones WHERE smsKey = :key)")
    suspend fun isTombstoned(key: String): Boolean
    @Transaction
    suspend fun generateRecurring(item: RecurringExpense, yearMonth: String, expense: Expense): Boolean {
        val expenseId = insert(expense)
        check(expenseId != -1L) { "Could not insert recurring expense" }
        if (insertGeneration(RecurringGeneration(item.id, yearMonth, expenseId)) == -1L) {
            // Throwing rolls back the expense inserted above: the month was
            // already generated, possibly by a previous process.
            throw RecurringAlreadyGenerated()
        }
        val current = recurringById(item.id)
        if (current != null && yearMonth > current.lastYearMonth) {
            updateRecurring(current.copy(lastYearMonth = yearMonth))
        }
        return true
    }
    @Query("SELECT * FROM expenses ORDER BY timestamp DESC")
    fun all(): Flow<List<Expense>>

    @Query("SELECT * FROM expenses ORDER BY timestamp DESC")
    suspend fun snapshot(): List<Expense>
    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun byId(id: Long): Expense?
    @Update
    suspend fun update(e: Expense)
    @Query("SELECT * FROM custom_categories ORDER BY name")
    fun customCategories(): Flow<List<CustomCategory>>
    @Query("SELECT * FROM custom_categories WHERE name = :name")
    suspend fun customCategory(name: String): CustomCategory?
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addCategory(c: CustomCategory)
    @Update
    suspend fun updateCategory(c: CustomCategory)
    @Query("SELECT * FROM cash_entries ORDER BY timestamp DESC, id DESC")
    fun cashEntries(): Flow<List<CashEntry>>
    @Query("SELECT * FROM cash_entries ORDER BY timestamp DESC, id DESC")
    suspend fun cashSnapshot(): List<CashEntry>
    @Query("SELECT EXISTS(SELECT 1 FROM cash_entries WHERE initial = 1 AND currency = :currency)")
    suspend fun walletInitialized(currency: String): Boolean
    @Insert
    suspend fun addCash(e: CashEntry)
    @Transaction
    suspend fun recordCash(e: CashEntry) {
        if (e.initial == walletInitialized(e.currency)) return
        addCash(e)
    }
    @Delete
    suspend fun deleteCash(e: CashEntry)
    @Transaction
    suspend fun saveManual(e: Expense, learn: Boolean) {
        if (e.id == 0L) insert(e) else {
            val current = byId(e.id) ?: return
            update(e.copy(smsKey = current.smsKey))
        }
        if (learn && OfflineCategories.canLearn(e.merchant)) {
            saveRule(MerchantRule(e.merchant, e.category))
            recategorize(e.merchant, e.category)
        }
    }
    @Transaction
    suspend fun mergeDuplicate(manualId: Long, smsId: Long) {
        val manual = byId(manualId) ?: return
        val sms = byId(smsId) ?: return
        if (!possibleDuplicate(manual, sms)) return
        update(sms.copy(note = listOf(sms.note, manual.note).filter { it.isNotBlank() }.distinct().joinToString("\n").take(1000), category = if (manual.categoryLocked) manual.category else sms.category, categoryLocked = manual.categoryLocked || sms.categoryLocked))
        delete(manual)
    }
    @Query("UPDATE expenses SET category = 'Altro', categoryLocked = 0 WHERE category = :n")
    suspend fun clearCategory(n: String)
    @Query("DELETE FROM merchant_rules WHERE category = :n")
    suspend fun deleteRules(n: String)
    @Query("DELETE FROM custom_categories WHERE name = :n")
    suspend fun deleteCategory(n: String)
    @Transaction
    suspend fun removeCategory(n: String) { clearCategory(n); deleteRules(n); deleteCategory(n) }
    @Delete
    suspend fun deleteRow(e: Expense)
    @Transaction
    suspend fun delete(e: Expense) {
        e.smsKey?.let { insertTombstone(SmsTombstone(it, System.currentTimeMillis())) }
        deleteRow(e)
    }
    @Transaction
    suspend fun restoreDeleted(e: Expense): Long {
        e.smsKey?.let { deleteTombstone(it) }
        return insert(e)
    }

    @Query("UPDATE expenses SET category = :c, categoryLocked = 1 WHERE id = :id")
    suspend fun setCategory(id: Long, c: String)

    @Query("UPDATE expenses SET category = :c, categoryLocked = 1 WHERE merchant = :m AND categoryLocked = 0")
    suspend fun recategorize(m: String, c: String)

    @Query("SELECT category FROM merchant_rules WHERE merchant = :m")
    suspend fun ruleFor(m: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveRule(r: MerchantRule)

    @Query("SELECT EXISTS(SELECT 1 FROM expenses WHERE smsKey = :key AND timestamp BETWEEN :from AND :to)")
    suspend fun hasLegacySms(key: String, from: Long, to: Long): Boolean

    @Transaction
    suspend fun correctCategory(e: Expense, c: String) {
        setCategory(e.id, c)
        if (OfflineCategories.canLearn(e.merchant)) {
            saveRule(MerchantRule(e.merchant, c))
            recategorize(e.merchant, c)
        }
    }

    @Query("SELECT * FROM expenses WHERE smsKey = :key")
    suspend fun bySms(key: String): Expense?

    @Query("SELECT * FROM expenses WHERE smsKey = :key AND timestamp BETWEEN :from AND :to")
    suspend fun legacyRows(key: String, from: Long, to: Long): List<Expense>

    @Query("UPDATE expenses SET merchant = :merchant, category = CASE WHEN categoryLocked = 0 AND category = 'Altro' THEN :category ELSE category END WHERE id = :id AND merchant = 'SCONOSCIUTO' AND merchantLocked = 0 AND amountCents = :amount")
    suspend fun recover(id: Long, merchant: String, category: String, amount: Long): Int

    @Query("UPDATE expenses SET merchant = :merchant, merchantLocked = 1, category = :category, categoryLocked = 1 WHERE id = :id")
    suspend fun editMerchant(id: Long, merchant: String, category: String)

    @Query("SELECT MAX(timestamp) FROM expenses WHERE isCash = 1")
    suspend fun lastCash(): Long?
}

@Database(entities = [Expense::class, MerchantRule::class, CustomCategory::class, CashEntry::class, RecurringExpense::class, CategoryLimit::class, RecurringGeneration::class, SmsTombstone::class], version = 5, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): ExpenseDao
}

enum class StorageState { LOADING, READY, LEGACY, ERROR }

class SpeseApp : Application() {
    private val mutableStorage = MutableStateFlow(StorageState.LOADING)
    val storage = mutableStorage.asStateFlow()
    val db by lazy { Room.databaseBuilder(this, AppDb::class.java, EncryptedStorage.name)
        .openHelperFactory(EncryptedStorage.factory(this)).addMigrations(object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE expenses ADD COLUMN categoryLocked INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE expenses ADD COLUMN merchantLocked INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE expenses ADD COLUMN lookupEligible INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE expenses SET categoryLocked = 1 WHERE category != 'Altro' OR merchant IN (SELECT merchant FROM merchant_rules)")
        }
    }, object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE expenses ADD COLUMN note TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE expenses ADD COLUMN manualEdited INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE TABLE IF NOT EXISTS custom_categories (name TEXT NOT NULL PRIMARY KEY, color INTEGER NOT NULL, glyph TEXT NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS cash_entries (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, amountCents INTEGER NOT NULL, timestamp INTEGER NOT NULL, label TEXT NOT NULL, initial INTEGER NOT NULL DEFAULT 0)")
        }
    }, object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE expenses ADD COLUMN currency TEXT NOT NULL DEFAULT 'EUR'")
            db.execSQL("ALTER TABLE cash_entries ADD COLUMN currency TEXT NOT NULL DEFAULT 'EUR'")
        }
    }, object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS recurring_expenses (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, merchant TEXT NOT NULL, amountCents INTEGER NOT NULL, category TEXT NOT NULL, isCash INTEGER NOT NULL, currency TEXT NOT NULL, dayOfMonth INTEGER NOT NULL, lastYearMonth TEXT NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS category_limits (currency TEXT NOT NULL, category TEXT NOT NULL, limitCents INTEGER NOT NULL, PRIMARY KEY(currency, category))")
            db.execSQL("CREATE TABLE IF NOT EXISTS recurring_generations (recurringId INTEGER NOT NULL, yearMonth TEXT NOT NULL, expenseId INTEGER, PRIMARY KEY(recurringId, yearMonth), FOREIGN KEY(recurringId) REFERENCES recurring_expenses(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_recurring_generations_recurringId ON recurring_generations (recurringId)")
            db.execSQL("CREATE TABLE IF NOT EXISTS sms_tombstones (smsKey TEXT NOT NULL PRIMARY KEY, deletedAt INTEGER NOT NULL)")
        }
    }).build() }

    override fun onCreate() {
        super.onCreate()
        cleanupRemovedFeatures()
        AppLock.backfillMarker(this)
        LedgerCurrency.selected = Prefs.currency(this)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            if (EncryptedStorage.legacyPresent(this@SpeseApp)) {
                mutableStorage.value = StorageState.LEGACY
                Widgets.refresh(this@SpeseApp)
                return@launch
            }
            try {
                // Open and verify on IO before exposing any financial UI.
                db.openHelper.writableDatabase.query("PRAGMA cipher_version").use {
                    check(it.moveToFirst() && !it.getString(0).isNullOrBlank())
                }
                // One-time, idempotent move of recurring templates and category
                // limits from SharedPreferences into SQLCipher. Legacy keys are
                // removed only after the Room transaction has succeeded.
                Extra.migrateLegacy(this@SpeseApp, db.dao())
                db.invalidationTracker.addObserver(object : InvalidationTracker.Observer("expenses", "cash_entries") {
                    override fun onInvalidated(tables: Set<String>) { Widgets.refresh(this@SpeseApp) }
                })
                mutableStorage.value = StorageState.READY
                if (Prefs.remindersOn(this@SpeseApp)) Reminders.scheduleNext(this@SpeseApp, ExistingWorkPolicy.KEEP)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { mutableStorage.value = StorageState.ERROR }
            catch (_: LinkageError) { mutableStorage.value = StorageState.ERROR }
            Widgets.refresh(this@SpeseApp)
        }
    }
}

/** Removes obsolete preferences left by previous installations. */
private fun Context.cleanupRemovedFeatures() {
    getSharedPreferences("prefs", Context.MODE_PRIVATE).edit()
        .remove("online_wiki").remove("lookup_day").remove("lookup_count").commit()
    getSharedPreferences("extra", Context.MODE_PRIVATE).edit()
        .remove("seen").remove("allowed").commit()
}

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    // Preference writes use commit(), not apply(): revoking a sender, hiding
    // widget data, turning reminders off or saving a budget must not be lost
    // if the process dies immediately after the UI reports success.

    // "Chiaro", "Scuro" and "Sistema" are values saved by older (Italian) versions of the app.
    fun theme(c: Context): String = when (sp(c).getString("theme", "System")) {
        "Light", "Chiaro" -> "Light"
        "Dark", "Scuro" -> "Dark"
        else -> "System"
    }
    fun dynamic(c: Context) = sp(c).getBoolean("dynamic", true)
    fun secure(c: Context) = sp(c).getBoolean("secure", true)
    fun hideAmounts(c: Context) = sp(c).getBoolean("widget_hide_amounts", true)
    fun hideMerchants(c: Context) = sp(c).getBoolean("widget_hide_merchants", true)
    fun setOption(c: Context, key: String, value: Boolean) { sp(c).edit().putBoolean(key, value).commit() }
    fun setTheme(c: Context, value: String) { sp(c).edit().putString("theme", value).commit() }

    fun sendersRaw(c: Context): String = sp(c).getString("senders", "") ?: ""
    fun senders(c: Context): List<String> =
        sendersRaw(c).split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase(java.util.Locale.ROOT) }.take(50)
    fun setSenders(c: Context, v: String) = sp(c).edit().putString("senders", v).commit()

    fun currency(c: Context): String = sp(c).getString("ledger_currency", "EUR")?.takeIf(LedgerCurrency::valid) ?: "EUR"
    fun setCurrency(c: Context, code: String) { require(LedgerCurrency.valid(code)); check(sp(c).edit().putString("ledger_currency", code).commit()); LedgerCurrency.selected = code }
    fun budgetCents(c: Context, code: String = currency(c)): Long = sp(c).getLong(if(code == "EUR") "budget" else "budget_$code", 0L)
    fun setBudgetCents(c: Context, v: Long) = sp(c).edit().putLong(if(currency(c)=="EUR") "budget" else "budget_${currency(c)}", v).commit()
    fun backupSettings(c: Context) = BackupData.Settings(
        senders = senders(c),
        selectedCurrency = currency(c),
        theme = theme(c),
        dynamicColor = dynamic(c),
        secureScreen = secure(c),
        hideWidgetAmounts = hideAmounts(c),
        hideWidgetMerchants = hideMerchants(c),
        reminders = remindersOn(c)
    )

    /**
     * Replaces every restorable preference with the backup's state (defaults
     * for legacy backups without settings), so no residue from a previous
     * installation survives a restore. App Lock, consents and URI permissions
     * live outside this file / are handled separately and are never touched
     * here; onboarding completion is preserved.
     */
    fun replaceFromBackup(c: Context, budgets: Map<String,Long>, settings: BackupData.Settings): Boolean {
        val onboarding = onboardingDone(c)
        val editor = sp(c).edit().clear()
        if (onboarding) editor.putBoolean("onboarding_v6", true)
        for ((code, value) in budgets) {
            if (value > 0) editor.putLong(if (code == "EUR") "budget" else "budget_$code", value)
        }
        editor.putString("senders", settings.senders.joinToString(","))
            .putString("ledger_currency", settings.selectedCurrency)
            .putString("theme", settings.theme)
            .putBoolean("dynamic", settings.dynamicColor)
            .putBoolean("secure", settings.secureScreen)
            .putBoolean("widget_hide_amounts", settings.hideWidgetAmounts)
            .putBoolean("widget_hide_merchants", settings.hideWidgetMerchants)
            .putBoolean("reminders", settings.reminders)
        val ok = editor.commit()
        if (ok) LedgerCurrency.selected = settings.selectedCurrency
        return ok
    }
    fun onboardingDone(c: Context) = sp(c).getBoolean("onboarding_v6", false)
    fun finishOnboarding(c: Context) { sp(c).edit().putBoolean("onboarding_v6", true).commit() }

    fun remindersOn(c: Context): Boolean = sp(c).getBoolean("reminders", false)
    fun setRemindersOn(c: Context, v: Boolean) = sp(c).edit().putBoolean("reminders", v).commit()
}

fun possibleDuplicate(manual: Expense, sms: Expense): Boolean = manual.currency == sms.currency && !manual.isCash && !sms.isCash && manual.smsKey == null && sms.smsKey != null &&
    duplicateFields(manual.amountCents, sms.amountCents, manual.merchant, sms.merchant, manual.timestamp, sms.timestamp)

class RecurringAlreadyGenerated : Exception()
