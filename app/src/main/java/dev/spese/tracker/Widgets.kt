package dev.spese.tracker

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.widget.RemoteViews
import androidx.work.*
import androidx.room.withTransaction
import java.time.YearMonth
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Native RemoteViews: no third-party dependency, no networking, explicit immutable intents. */
object Widgets {
    private val types = listOf(QuickWidget::class.java, BudgetWidget::class.java, CashWidget::class.java, SplitWidget::class.java, RecentWidget::class.java)
    fun hasWidgets(ctx: Context): Boolean = types.any { AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, it)).isNotEmpty() }
    fun refresh(ctx: Context) {
        if (!hasWidgets(ctx)) return
        WorkManager.getInstance(ctx).enqueueUniqueWork("widgets-refresh", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<WidgetWorker>().build())
    }
    fun schedule(ctx: Context) {
        if (!hasWidgets(ctx)) return
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("widgets-periodic", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<WidgetWorker>(1, TimeUnit.HOURS).build())
        refresh(ctx)
    }
    private val privacyLock = Any()
    fun setPrivacy(ctx: Context, key: String, enabled: Boolean) {
        synchronized(privacyLock) { Prefs.setOption(ctx, key, enabled); if(enabled) redactImmediately(ctx) }
        refresh(ctx)
    }
    private fun redactImmediately(ctx: Context) {
        val manager = AppWidgetManager.getInstance(ctx)
        types.forEach { cls -> manager.getAppWidgetIds(ComponentName(ctx, cls)).forEach { id ->
            val views = RemoteViews(ctx.packageName, R.layout.widget_summary)
            views.setTextViewText(R.id.widget_title, ctx.getString(R.string.app_name))
            views.setTextViewText(R.id.widget_value, ctx.getString(R.string.widget_data_hidden))
            views.setTextViewText(R.id.widget_detail, ctx.getString(R.string.widget_local_update))
            views.setViewVisibility(R.id.widget_value, android.view.View.VISIBLE)
            views.setViewVisibility(R.id.widget_detail, android.view.View.VISIBLE)
            views.setViewVisibility(R.id.widget_progress, android.view.View.GONE)
            views.setTextViewText(R.id.widget_first, ctx.getString(R.string.widget_open))
            views.setTextViewText(R.id.widget_second, ctx.getString(R.string.widget_transactions))
            views.setOnClickPendingIntent(R.id.widget_first, action(ctx, id, 0, "OPEN"))
            views.setOnClickPendingIntent(R.id.widget_second, action(ctx, id, 1, "MOVEMENTS"))
            manager.updateAppWidget(id, views)
        } }
    }
    fun lockChanged(ctx: Context) {
        synchronized(privacyLock) { if(AppLock.enabled(ctx)) redactImmediately(ctx) }
        refresh(ctx)
    }
    fun action(ctx: Context, id: Int, slot: Int, action: String): PendingIntent = PendingIntent.getActivity(ctx, id * 4 + slot,
        Intent(ctx, MainActivity::class.java).setAction("dev.spese.tracker.$action").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    suspend fun render(ctx: Context) {
        synchronized(privacyLock) { if(AppLock.enabled(ctx) || (ctx.applicationContext as SpeseApp).storage.value != StorageState.READY) { redactImmediately(ctx); return } }
        val manager = AppWidgetManager.getInstance(ctx)
        val db = (ctx.applicationContext as SpeseApp).db
        val code = Prefs.currency(ctx)
        val (expenses, cash) = db.withTransaction { db.dao().snapshot().filter { it.currency == code } to db.dao().cashSnapshot().filter { it.currency == code } }
        val zone = ZoneId.systemDefault()
        val month = YearMonth.now()
        val from = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val monthly = expenses.filter { it.timestamp in from until end }
        val total = monthly.sumOf { it.amountCents }
        val cashTotal = monthly.filter { it.isCash }.sumOf { it.amountCents }
        val balance = walletBalance(cash.firstOrNull { it.initial }?.timestamp ?: 0L, cash.map { it.timestamp to it.amountCents }, expenses.filter { it.isCash }.map { it.timestamp to it.amountCents })
        val dark = when(Prefs.theme(ctx)) { "Dark" -> true; "Light" -> false; else -> ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES }
        val dynamic = Prefs.dynamic(ctx) && Build.VERSION.SDK_INT >= 31
        val background = if(dynamic) ctx.getColor(if(dark) android.R.color.system_accent1_800 else android.R.color.system_accent1_100) else android.graphics.Color.parseColor(if(dark) "#123F35" else "#D4F0E5")
        val foreground = if(dynamic) ctx.getColor(if(dark) android.R.color.system_accent1_50 else android.R.color.system_accent1_900) else android.graphics.Color.parseColor(if(dark) "#E3F0E9" else "#104B3D")
        types.forEachIndexed { index, cls -> manager.getAppWidgetIds(ComponentName(ctx, cls)).forEach { id ->
            synchronized(privacyLock) {
            if(AppLock.enabled(ctx) || Prefs.currency(ctx) != code) { redactImmediately(ctx); return }
            // Re-read privacy immediately before publishing every widget.
            fun money(v: Long) = if(Prefs.hideAmounts(ctx)) "•••" else LedgerCurrency.format(v, code)
            val views = RemoteViews(ctx.packageName, R.layout.widget_summary)
            val title: String; val value: String; val detail: String; val first: String; val second: String; val a: String; val b: String
            when(index) {
                0 -> { title = ctx.getString(R.string.widget_new_expense); value = ""; detail = ""; first = ctx.getString(R.string.widget_cash); second = ctx.getString(R.string.widget_card); a = "CASH"; b = "CARD" }
                1 -> { title = ctx.getString(R.string.widget_budget); value = money(total); val budget = Prefs.budgetCents(ctx); detail = if(budget > 0) ctx.getString(R.string.widget_remaining, money(budget - total)) else ctx.getString(R.string.widget_no_budget); first = ctx.getString(R.string.widget_new_expense); second = ctx.getString(R.string.widget_open); a = "CASH"; b = "OPEN" }
                2 -> { title = ctx.getString(R.string.widget_wallet); value = balance?.let { money(it) } ?: ctx.getString(R.string.widget_not_setup); detail = ctx.getString(R.string.widget_estimated); first = ctx.getString(R.string.widget_adjust); second = ctx.getString(R.string.widget_expense); a = "WALLET"; b = "CASH" }
                3 -> { title = ctx.getString(R.string.widget_split); value = ctx.getString(R.string.widget_cash_amount, money(cashTotal)); detail = ctx.getString(R.string.widget_card_amount, money(total - cashTotal)); first = ctx.getString(R.string.widget_cash); second = ctx.getString(R.string.widget_card); a = "CASH"; b = "CARD" }
                else -> { title = ctx.getString(R.string.widget_recent); value = ""; detail = expenses.take(4).joinToString("\n") { e -> "${if(Prefs.hideMerchants(ctx)) if(e.isCash) ctx.getString(R.string.widget_cash) else ctx.getString(R.string.widget_card) else UiLabels.merchant(ctx,e.merchant).take(28)} · ${money(e.amountCents)}" }.ifBlank { ctx.getString(R.string.widget_no_transactions) }; first = ctx.getString(R.string.widget_transactions); second = ctx.getString(R.string.widget_new_expense); a = "MOVEMENTS"; b = "CASH" }
            }
            views.setInt(R.id.widget_root, "setBackgroundColor", background)
            listOf(R.id.widget_title, R.id.widget_value, R.id.widget_detail, R.id.widget_first, R.id.widget_second).forEach { views.setTextColor(it, foreground) }
            views.setTextViewText(R.id.widget_title, title); views.setTextViewText(R.id.widget_value, value); views.setTextViewText(R.id.widget_detail, detail)
            views.setViewVisibility(R.id.widget_value, if(value.isBlank()) android.view.View.GONE else android.view.View.VISIBLE)
            views.setViewVisibility(R.id.widget_detail, if(detail.isBlank()) android.view.View.GONE else android.view.View.VISIBLE)
            val budget = Prefs.budgetCents(ctx)
            val showProgress = index == 1 && budget > 0 && !Prefs.hideAmounts(ctx)
            views.setViewVisibility(R.id.widget_progress, if(showProgress) android.view.View.VISIBLE else android.view.View.GONE)
            if(showProgress) views.setProgressBar(R.id.widget_progress, 100, (100.0 * total / budget).toInt().coerceIn(0,100), false)
            views.setTextViewText(R.id.widget_first, first); views.setTextViewText(R.id.widget_second, second)
            views.setOnClickPendingIntent(R.id.widget_first, action(ctx, id, 0, a)); views.setOnClickPendingIntent(R.id.widget_second, action(ctx, id, 1, b))
            manager.updateAppWidget(id, views)
            }
        } }
    }
}
class WidgetWorker(ctx: Context, p: WorkerParameters): CoroutineWorker(ctx,p) {
    override suspend fun doWork(): Result = try { if(Widgets.hasWidgets(applicationContext)) Widgets.render(applicationContext); Result.success() } catch(e: kotlinx.coroutines.CancellationException) { throw e } catch(_: Exception) { Result.retry() }
}
open class BaseSpeseWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) { Widgets.schedule(context) }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: android.os.Bundle) { Widgets.refresh(context) }
    override fun onDisabled(context: Context) { if(!Widgets.hasWidgets(context)) WorkManager.getInstance(context).cancelUniqueWork("widgets-periodic") }
}
class QuickWidget: BaseSpeseWidget()
class BudgetWidget: BaseSpeseWidget()
class CashWidget: BaseSpeseWidget()
class SplitWidget: BaseSpeseWidget()
class RecentWidget: BaseSpeseWidget()
