package dev.spese.tracker

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.content.Intent
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import java.math.BigDecimal
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.Job
import androidx.room.withTransaction
import androidx.compose.ui.unit.dp
import androidx.work.ExistingWorkPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var foreground by mutableStateOf(false)
    private var widgetAction by mutableStateOf("")
    private var actionVersion by mutableIntStateOf(0)
    private fun readAction(intent: Intent?) {
        widgetAction = intent?.action?.takeIf { it in setOf("dev.spese.tracker.CASH", "dev.spese.tracker.CARD", "dev.spese.tracker.WALLET", "dev.spese.tracker.MOVEMENTS") } ?: ""
        actionVersion++
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); readAction(intent) }
    override fun onStart() {
        super.onStart()
        Widgets.refresh(this)
        OnlineLookup.setForeground(true)
        foreground = true
    }
    override fun onStop() {
        foreground = false
        OnlineLookup.setForeground(false)
        super.onStop()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        readAction(intent)
        setContent {
            var theme by remember { mutableStateOf(Prefs.theme(this)) }
            var dynamic by remember { mutableStateOf(Prefs.dynamic(this)) }
            var secure by remember { mutableStateOf(Prefs.secure(this)) }
            var demo by remember { mutableStateOf(false) }
            val dark = when(theme) { "Light" -> false; "Dark" -> true; else -> isSystemInDarkTheme() }
            SpeseTheme(dark, dynamic) {
                val background = MaterialTheme.colorScheme.background.toArgb()
                SideEffect {
                    if (secure && !demo) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    window.statusBarColor = background
                    window.navigationBarColor = background
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }
                Surface(Modifier.fillMaxSize()) {
                    if (demo) DemoScreen { if(secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE); demo = false }
                    else Screen(foreground, theme, dynamic, secure, onTheme = { theme = it; Prefs.setTheme(this, it); Widgets.refresh(this) }, onDynamic = { dynamic = it; Prefs.setOption(this, "dynamic", it); Widgets.refresh(this) }, onSecure = { secure = it; Prefs.setOption(this, "secure", it) }, onDemo = { demo = true }, widgetAction = widgetAction, actionVersion = actionVersion, consumeAction = { widgetAction = "" })
                }
            }
        }
    }
}

fun Long.eur(): String = String.format(Locale.getDefault(), "%.2f €", this / 100.0)

fun toCsv(list: List<Expense>): String {
    val df = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT)
    return buildString {
        append("date,amount,merchant,category,type,source,note\r\n")
        list.forEach { e ->
            append(listOf(csvCell(df.format(Date(e.timestamp))), BigDecimal.valueOf(e.amountCents, 2).toPlainString(), csvCell(OfflineCategories.merchantLabel(e.merchant)), csvCell(OfflineCategories.label(e.category)), csvCell(if(e.isCash) "cash" else "card"), csvCell(if(e.smsKey == null) "manual" else "sms"), csvCell(e.note)).joinToString(","))
            append("\r\n")
        }
    }
}

private enum class Page(val label: String, val glyph: String, val subtitle: String) {
    HOME("Home", "home", "Your finances"), MOVEMENTS("Transactions", "movements", "All your spending"),
    STATS("Statistics", "stats", "Understand your habits"), SETTINGS("Settings", "settings", "Control and privacy")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Screen(foreground: Boolean, theme: String, dynamic: Boolean, secure: Boolean, onTheme: (String) -> Unit, onDynamic: (Boolean) -> Unit, onSecure: (Boolean) -> Unit, onDemo: () -> Unit, widgetAction: String, actionVersion: Int, consumeAction: () -> Unit) {
    val ctx = LocalContext.current
    val db = remember { (ctx.applicationContext as SpeseApp).db }
    val dao = remember { db.dao() }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val all by remember { dao.all() }.collectAsState(initial = emptyList())
    var pageName by rememberSaveable { mutableStateOf(Page.HOME.name) }
    val page = Page.valueOf(pageName)
    var showAdd by remember { mutableStateOf(false) }
    var initialCash by remember { mutableStateOf(true) }
    val custom by remember { dao.customCategories() }.collectAsState(initial = emptyList())
    val categories = Categorizer.categories + custom.map { it.name }
    val cashEntries by remember { dao.cashEntries() }.collectAsState(initial = emptyList())
    val walletStart = cashEntries.firstOrNull { it.initial }?.timestamp ?: 0L
    val balance = walletBalance(walletStart, cashEntries.map { it.timestamp to it.amountCents }, all.filter { it.isCash }.map { it.timestamp to it.amountCents })
    var walletDialog by remember { mutableStateOf(false) }
    var categoryDialog by remember { mutableStateOf(false) }
    var editCustom by remember { mutableStateOf<CustomCategory?>(null) }
    var hideAmounts by remember { mutableStateOf(Prefs.hideAmounts(ctx)) }
    var hideMerchants by remember { mutableStateOf(Prefs.hideMerchants(ctx)) }
    var secureWarning by remember { mutableStateOf(false) }
    var merge by remember { mutableStateOf<Pair<Expense, Expense>?>(null) }
    var cashDelete by remember { mutableStateOf<CashEntry?>(null) }
    val duplicates = remember(all) {
        val sms = all.filter { !it.isCash && it.smsKey != null }.groupBy { it.amountCents to it.merchant }
        all.filter { !it.isCash && it.smsKey == null }.flatMap { manual -> sms[manual.amountCents to manual.merchant].orEmpty().filter { possibleDuplicate(manual, it) }.map { manual to it } }.take(30)
    }
    var editing by remember { mutableStateOf<Expense?>(null) }
    var deleting by remember { mutableStateOf<Expense?>(null) }
    var confirmExport by remember { mutableStateOf(false) }
    var budget by remember { mutableLongStateOf(Prefs.budgetCents(ctx)) }
    var senders by remember { mutableStateOf(Prefs.sendersRaw(ctx)) }
    var reminders by remember { mutableStateOf(Prefs.remindersOn(ctx)) }
    var busy by remember { mutableStateOf(false) }
    var online by remember { mutableStateOf(Prefs.online(ctx)) }
    var consent by remember { mutableStateOf(false) }
    var lookupBusy by remember { mutableStateOf(false) }
    var lookupRetry by remember { mutableIntStateOf(0) }
    var lookupMessage by remember { mutableStateOf("") }
    val attempted = remember { mutableSetOf<String>() }
    var googleDialog by remember { mutableStateOf<Expense?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All") }
    var categoryFilter by rememberSaveable { mutableStateOf("All") }
    var monthOffset by rememberSaveable { mutableIntStateOf(0) }
    var statsMethod by rememberSaveable { mutableStateOf("All") }
    LaunchedEffect(actionVersion) {
        when (widgetAction) {
            "dev.spese.tracker.CASH", "dev.spese.tracker.CARD" -> { editing = null; initialCash = widgetAction.endsWith("CASH"); showAdd = true }
            "dev.spese.tracker.WALLET" -> { editing = null; showAdd = false; pageName = Page.HOME.name; walletDialog = true }
            "dev.spese.tracker.MOVEMENTS" -> { editing = null; showAdd = false; pageName = Page.MOVEMENTS.name }
        }
        consumeAction()
    }
    BackHandler(page != Page.HOME) { pageName = Page.HOME.name }

    fun message(text: String) { scope.launch { snack.showSnackbar(text) } }
    fun importSms(reanalyze: Boolean = false) {
        if (busy) return
        if (Prefs.senders(ctx).isEmpty()) { message("Save at least one bank sender first."); return }
        busy = true
        scope.launch {
            try {
                val n = withContext(Dispatchers.IO) { Ingest.importInbox(ctx, reanalyze) }
                message("New: ${n.added} · Merchants recovered: ${n.recovered}")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { message("Import failed. Check the SMS permissions.") }
            finally { busy = false }
        }
    }
    var pendingReanalysis by rememberSaveable { mutableStateOf(false) }
    val smsPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (ctx.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) importSms(pendingReanalysis)
        else message("SMS read permission not granted")
    }
    val notifyPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) message("Notifications not allowed")
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && uri != null) {
            val snapshot = all
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val output = ctx.contentResolver.openOutputStream(uri, "wt") ?: error("Unable to write the file")
                        output.bufferedWriter(Charsets.UTF_8).use { it.write(toCsv(snapshot)) }
                    }
                    snack.showSnackbar("CSV exported")
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { snack.showSnackbar("Export failed") }
            }
        }
    }
    val eligibleMerchants = all.filter { !it.isCash && it.lookupEligible && !it.categoryLocked && it.category == "Altro" }
        .map { it.merchant }.distinct().sorted()
    LaunchedEffect(foreground, online, busy, eligibleMerchants, lookupRetry) {
        if (!foreground || !online || busy) { lookupBusy = false; return@LaunchedEffect }
        lookupBusy = true
        try {
            for (merchant in eligibleMerchants) {
                if (!Prefs.online(ctx) || merchant in attempted) continue
                if (withContext(Dispatchers.IO) { dao.ruleFor(merchant) } != null) continue
                val result = OnlineLookup.wikidata(ctx, merchant)
                if (result.status == OnlineLookup.Status.DISABLED) break
                if (result.status != OnlineLookup.Status.LIMIT) attempted.add(merchant)
                lookupMessage = when (result.status) {
                    OnlineLookup.Status.LIMIT -> "Daily limit reached (30 requests)."
                    OnlineLookup.Status.UNAVAILABLE -> "Service unavailable. Try again manually."
                    else -> "Wikidata lookup completed for the merchants checked."
                }
                if (result.status == OnlineLookup.Status.LIMIT || result.status == OnlineLookup.Status.UNAVAILABLE) break
                val category = result.category
                if (category != null && Prefs.online(ctx) && OnlineLookup.isForeground()) withContext(Dispatchers.IO) {
                    db.withTransaction {
                        if (Prefs.online(ctx) && OnlineLookup.isForeground() && dao.ruleFor(merchant) == null) dao.applyOnline(merchant, category)
                    }
                }
            }
        } finally { lookupBusy = false }
    }
    val currentMonth = YearMonth.now()
    val selectedMonth = currentMonth.minusMonths(monthOffset.toLong())
    val zone = ZoneId.systemDefault()
    fun start(m: YearMonth) = m.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    fun expensesFor(m: YearMonth) = all.filter { it.timestamp >= start(m) && it.timestamp < start(m.plusMonths(1)) }
    val thisMonth = expensesFor(currentMonth)
    val total = thisMonth.sumOf { it.amountCents }
    val today = java.time.LocalDate.now()
    val day = today.dayOfMonth
    val previousMonth = currentMonth.minusMonths(1)
    val prevEnd = previousMonth.atDay(minOf(day, previousMonth.lengthOfMonth())).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val prevSame = all.filter { it.timestamp >= start(previousMonth) && it.timestamp < prevEnd }.sumOf { it.amountCents }
    val projection = (total.toDouble() * currentMonth.lengthOfMonth() / day).toLong()
    val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
    fun monthLabel(m: YearMonth) = m.format(monthFormat).replaceFirstChar { it.titlecase(Locale.getDefault()) }
    val statMonth = expensesFor(selectedMonth)
    val statExpenses = statMonth.filter { statsMethod == "All" || (statsMethod == "Cash") == it.isCash }
    val statTotal = statExpenses.sumOf { it.amountCents }
    val byCat = statExpenses.groupBy { it.category }.mapValues { it.value.sumOf { e -> e.amountCents } }.entries.sortedByDescending { it.value }
    val filtered = all.filter { e ->
        (filter == "All" || (filter == "Cash") == e.isCash) &&
        (categoryFilter == "All" || e.category == categoryFilter) &&
        (query.isBlank() || e.merchant.contains(query.trim(), true) || e.category.contains(query.trim(), true) || OfflineCategories.label(e.category).contains(query.trim(), true))
    }
    val dateFormatter = java.text.SimpleDateFormat("EEEE d MMMM yyyy", Locale.getDefault())
    fun dateLabel(e: Expense) = dateFormatter.format(Date(e.timestamp)).replaceFirstChar { it.titlecase(Locale.getDefault()) }

    CompositionLocalProvider(LocalCustomCategories provides custom.associateBy { it.name }) {
    if (showAdd || editing != null) {
        val existing = editing
        key(actionVersion, existing?.id, initialCash) { ExpenseEditor(dao, categories, existing, initialCash, onClose = { showAdd = false; editing = null }, onDelete = if (existing != null) ({ editing = null; deleting = existing }) else null,
            onGoogle = if (existing != null && online && existing.lookupEligible && !existing.categoryLocked && existing.category == "Altro" && OnlineRules.queryFor(existing.merchant) != null) ({ editing = null; googleDialog = existing }) else null,
            onSave = { expense, learn ->
                showAdd = false; editing = null
                scope.launch { try { withContext(Dispatchers.IO) { dao.saveManual(expense, learn) }; Widgets.refresh(ctx); message("Expense saved") } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { message("Saving failed") } }
            }) }
    } else Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background), title = {
                Column {
                    Text(if (page == Page.HOME) "Expenses" else page.label, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(page.subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            })
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                Page.entries.forEach { tab ->
                    NavigationBarItem(selected = tab == page, onClick = { pageName = tab.name },
                        icon = { Glyph(tab.glyph, if (tab == page) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) },
                        label = { Text(tab.label, maxLines = 1) })
                }
            }
        },
        floatingActionButton = {
            if (page == Page.HOME || page == Page.MOVEMENTS) ExtendedFloatingActionButton(
                onClick = { initialCash = true; showAdd = true }, icon = { Glyph("add", MaterialTheme.colorScheme.onPrimary) },
                text = { Text("New expense", fontWeight = FontWeight.SemiBold) }, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
        }
    ) { pad ->
        key(pageName) {
            LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = if (page == Page.HOME || page == Page.MOVEMENTS) 96.dp else 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (page) {
                    Page.HOME -> {
                        item { SectionHeading("Overview", "Track your daily spending") }
                        item { MonthlyCard(monthLabel(currentMonth), total, budget, thisMonth.size) }
                        item { SectionHeading("Payment methods") }
                        item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(true, false).forEach { cash ->
                                val list = thisMonth.filter { it.isCash == cash }
                                Column(Modifier.weight(1f)) {
                                    MetricCard(if(cash) "Cash" else "Card", list.sumOf { it.amountCents }.money(), "${list.size} payments", Modifier.fillMaxWidth())
                                    TextButton(onClick = { filter = if(cash) "Cash" else "Card"; query = ""; categoryFilter = "All"; pageName = Page.MOVEMENTS.name }) { Text("View transactions") }
                                    OutlinedButton(onClick = { initialCash = cash; showAdd = true }, modifier = Modifier.fillMaxWidth()) { Text(if(cash) "+ Cash" else "+ Card") }
                                }
                            }
                        } }
                        item { SettingsPanel {
                            SectionHeading("Cash wallet", "Estimated balance, not linked to your bank account")
                            Text(balance?.money() ?: "Not set up", style = MaterialTheme.typography.headlineMedium)
                            if (balance != null && balance < 0) Text("Negative balance: check your entries.", color = MaterialTheme.colorScheme.error)
                            Button(onClick = { walletDialog = true }, modifier = Modifier.fillMaxWidth()) { Text(if(balance == null) "Set opening balance" else "Add cash / adjust") }
                            if (balance != null) cashEntries.filter { it.timestamp >= walletStart }.take(5).forEach { entry ->
                                Row(verticalAlignment = Alignment.CenterVertically) { Text(entry.label, Modifier.weight(1f)); Text(entry.amountCents.money()); if(!entry.initial) TextButton(onClick = { cashDelete = entry }) { Text("Remove") } }
                            }
                        } }
                        item {
                            val pct = if (prevSame > 0) ((total.toDouble() - prevSame) * 100 / prevSame).toLong() else null
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                MetricCard("Projection", if (thisMonth.isNotEmpty()) projection.money() else "—", "End of month", Modifier.weight(1f))
                                MetricCard("Comparison", pct?.let { "${if (it >= 0) "+" else ""}$it%" } ?: "—", "Last month", Modifier.weight(1f))
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) { SectionHeading("Recent transactions") }
                                TextButton(onClick = { pageName = Page.MOVEMENTS.name }) { Text("See all") }
                            }
                        }
                        if (all.isEmpty()) item { EmptyPanel("No expenses yet", "Add a cash expense or set up your bank SMS.", "Add expense") { showAdd = true } }
                        items(all.take(5), key = { it.id }) { e -> ExpenseRow(e) { editing = e } }
                        item { OutlinedButton(onClick = { pageName = Page.STATS.name }, modifier = Modifier.fillMaxWidth()) { Text("Explore statistics") } }
                    }
                    Page.MOVEMENTS -> {
                        item { OutlinedTextField(query, { query = it.take(100) }, label = { Text("Search merchant or category") }, leadingIcon = { Glyph("search", MaterialTheme.colorScheme.onSurfaceVariant) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                        item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("All", "Card", "Cash").forEach { label -> FilterChip(selected = filter == label, onClick = { filter = label }, label = { Text(label) }) } } }
                        item { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { (listOf("All") + categories).forEach { label -> FilterChip(selected = categoryFilter == label, onClick = { categoryFilter = label }, label = { Text(OfflineCategories.label(label)) }) } } }
                        if (duplicates.isNotEmpty()) item { SettingsPanel {
                            SectionHeading("Possible duplicates", "Same merchant and amount within 24 hours. Check before merging.")
                            duplicates.take(5).forEach { pair -> OutlinedButton(onClick = { merge = pair }, modifier = Modifier.fillMaxWidth()) { Text("${pair.first.merchant} · ${pair.first.amountCents.money()}") } }
                        } }
                        item { SectionHeading("${filtered.size} transactions", "Total: ${filtered.sumOf { it.amountCents }.money()}") }
                        if (filtered.isEmpty()) item { EmptyPanel("No transactions", "No results for the selected filters.", "Clear filters") { query = ""; filter = "All"; categoryFilter = "All" } }
                        filtered.groupBy(::dateLabel).forEach { (date, expenses) ->
                            item(key = "date-$date") { Text(date, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
                            items(expenses, key = { it.id }) { e -> ExpenseRow(e) { editing = e } }
                        }
                    }
                    Page.STATS -> {
                        item { MonthSelector(monthLabel(selectedMonth), monthOffset < 120, monthOffset > 0, { monthOffset++ }, { monthOffset-- }) }
                        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("All", "Cash", "Card").forEach { m -> FilterChip(selected = statsMethod == m, onClick = { statsMethod = m }, label = { Text(m) }) } } }
                        item { MonthlyCard(monthLabel(selectedMonth), statTotal, if (monthOffset == 0 && statsMethod == "All") budget else 0L, statExpenses.size, historical = monthOffset != 0 || statsMethod != "All") }
                        item { SectionHeading("Breakdown by category", "Where your money goes") }
                        item { CategoryCard(byCat, statTotal) }
                        item { SectionHeading("Payment method") }
                        item { PaymentBreakdown(statMonth) }
                    }
                    Page.SETTINGS -> {
                        item { SectionHeading("Bank SMS", "Local import, only from configured senders") }
                        item { SettingsPanel {
                            OutlinedTextField(senders, { senders = it.take(500) }, label = { Text("Authorized senders") }, modifier = Modifier.fillMaxWidth(), supportingText = { Text("Separate exact sender names with commas. Empty = import disabled.") })
                            Button(onClick = { Prefs.setSenders(ctx, senders); message("Senders saved") }, modifier = Modifier.fillMaxWidth()) { Text("Save senders") }
                            OutlinedButton(enabled = !busy, onClick = {
                                if (Prefs.senders(ctx).isEmpty()) message("Save a bank sender first")
                                else {
                                    val needed = listOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS).filter { ctx.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                                    if (needed.isEmpty()) importSms() else { pendingReanalysis = false; smsPerm.launch(needed.toTypedArray()) }
                                }
                            }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Importing…" else "Import SMS (90 days)") }
                            Text("A sender name does not prove a message really comes from your bank. Always check the amounts.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } }
                        item { SectionHeading("Budget and reminders") }
                        item { BudgetPanel(budget, reminders, onSave = { value -> Prefs.setBudgetCents(ctx, value); budget = value; Widgets.refresh(ctx); message("Budget saved") }, onReminders = { enabled ->
                            reminders = enabled; Prefs.setRemindersOn(ctx, enabled)
                            if (enabled) {
                                Reminders.scheduleNext(ctx, ExistingWorkPolicy.REPLACE)
                                if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) notifyPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else Reminders.cancel(ctx)
                        }) }
                        item { SectionHeading("Automatic categories", "Recognition and learning on your device") }
                        item { SettingsPanel {
                            Text("${OfflineCategories.ruleCount} local rules", fontWeight = FontWeight.SemiBold)
                            Text("Local dictionary and your own corrections. Uncertain cases stay in Other.", style = MaterialTheme.typography.bodySmall)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Column(Modifier.weight(1f)) { Text("Hybrid mode · Wikidata", fontWeight = FontWeight.SemiBold); Text("Optional lookup of unrecognized merchants.", style = MaterialTheme.typography.bodySmall) }
                                Switch(checked = online, onCheckedChange = { enabled ->
                                    if (enabled) consent = true else { OnlineLookup.disable(ctx); online = false; attempted.clear(); lookupMessage = "" }
                                })
                            }
                            if (online) {
                                Text(if (lookupBusy) "Searching…" else lookupMessage.ifBlank { "No lookup needed." }, style = MaterialTheme.typography.bodySmall)
                                OutlinedButton(enabled = !lookupBusy && !busy, onClick = { attempted.clear(); lookupRetry++ }, modifier = Modifier.fillMaxWidth()) { Text("Retry Wikidata") }
                                Text("Optional Google Places: open an eligible transaction in Other. Requires a personal key and may incur costs. Google is never queried automatically.", style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedButton(enabled = !busy, onClick = {
                                if (Prefs.senders(ctx).isEmpty()) message("Save a bank sender first")
                                else if (ctx.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) importSms(true)
                                else { pendingReanalysis = true; smsPerm.launch(arrayOf(Manifest.permission.READ_SMS)) }
                            }, modifier = Modifier.fillMaxWidth()) { Text("Re-analyze existing transactions") }
                            Text("Re-analysis looks at the SMS still available, without adding new transactions.", style = MaterialTheme.typography.bodySmall)
                            val otherCount = all.count { it.category == "Altro" }
                            OutlinedButton(enabled = otherCount > 0, onClick = { query = ""; filter = "All"; categoryFilter = "Altro"; pageName = Page.MOVEMENTS.name }, modifier = Modifier.fillMaxWidth()) { Text("Review Other ($otherCount)") }
                        } }
                        item { SectionHeading("Custom categories") }
                        item { SettingsPanel {
                            custom.forEach { c -> Row(verticalAlignment = Alignment.CenterVertically) { CategoryIcon(c.name, true); Text(c.name, Modifier.weight(1f).padding(start = 8.dp)); TextButton(onClick = { editCustom = c; categoryDialog = true }) { Text("Edit") } } }
                            OutlinedButton(onClick = { editCustom = null; categoryDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("New category") }
                        } }
                        item { SectionHeading("Appearance") }
                        item { SettingsPanel {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { listOf("System", "Light", "Dark").forEach { t -> FilterChip(selected = theme == t, onClick = { onTheme(t) }, label = { Text(t) }) } }
                            SettingSwitch("Material You colors", "Android 12 and later", dynamic, onDynamic)
                        } }
                        item { SectionHeading("Widget privacy") }
                        item { SettingsPanel {
                            SettingSwitch("Hide amounts", "Also on the Android home screen", hideAmounts) { hideAmounts = it; Widgets.setPrivacy(ctx, "widget_hide_amounts", it) }
                            SettingSwitch("Hide merchants", "Names replaced by the payment method", hideMerchants) { hideMerchants = it; Widgets.setPrivacy(ctx, "widget_hide_merchants", it) }
                        } }
                        item { SectionHeading("Data and privacy") }
                        item { SettingsPanel {
                            SettingSwitch("Screen protection", "Block screenshots and screen recording", secure) { if(it) onSecure(true) else secureWarning = true }
                            OutlinedButton(enabled = !busy, onClick = { onDemo() }, modifier = Modifier.fillMaxWidth()) { Text("Open demo mode (fake data)") }
                            HorizontalDivider()
                            Text("Export transactions", fontWeight = FontWeight.SemiBold)
                            Text("The CSV contains expenses and notes in plain text; it does not include wallet adjustments. Save it somewhere you trust.", style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(enabled = all.isNotEmpty(), onClick = { confirmExport = true }, modifier = Modifier.fillMaxWidth()) { Text("Export CSV") }
                            Text("SpeseTracker · 0.5.0", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } }
                    }
                }
            }
        }
    }
    if (secureWarning) AlertDialog(onDismissRequest = { secureWarning = false }, title = { Text("Allow screen capture?") }, text = { Text("Real financial data could appear in screenshots, recordings and shared screens. You can use the demo to show the app instead.") }, confirmButton = { Button(onClick = { secureWarning = false; onSecure(false) }) { Text("Turn off protection") } }, dismissButton = { TextButton(onClick = { secureWarning = false }) { Text("Cancel") } })
    if (walletDialog) WalletDialog(balance == null, onClose = { walletDialog = false }) { cents, label ->
        walletDialog = false
        scope.launch { try { val now = System.currentTimeMillis(); withContext(Dispatchers.IO) { dao.recordCash(CashEntry(amountCents = cents, timestamp = now, label = label, initial = walletStart == 0L)) }; Widgets.refresh(ctx) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { message("Unable to save the wallet") } }
    }
    cashDelete?.let { entry -> AlertDialog(onDismissRequest = { cashDelete = null }, title = { Text("Remove this change?") }, text = { Text("The estimated balance will be recalculated.") }, confirmButton = { Button(onClick = { cashDelete = null; scope.launch { withContext(Dispatchers.IO) { dao.deleteCash(entry) }; Widgets.refresh(ctx) } }) { Text("Remove") } }, dismissButton = { TextButton(onClick = { cashDelete = null }) { Text("Cancel") } }) }
    if (categoryDialog) CustomCategoryDialog(editCustom, categories, { categoryDialog = false }) { c ->
        val updating = editCustom != null; categoryDialog = false
        scope.launch { try { withContext(Dispatchers.IO) { if(updating) dao.updateCategory(c) else dao.addCategory(c) } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { message("Category not saved") } }
    }
    merge?.let { pair -> AlertDialog(onDismissRequest = { merge = null }, title = { Text("Merge the two transactions?") }, text = { Text("Manual: ${dateLabel(pair.first)} · ${pair.first.amountCents.money()}\nSMS: ${dateLabel(pair.second)} · ${pair.second.amountCents.money()}\nIf you confirm, the SMS transaction is kept with the notes combined and the manual category, if you chose one.") }, confirmButton = { Button(onClick = { merge = null; scope.launch { withContext(Dispatchers.IO) { dao.mergeDuplicate(pair.first.id, pair.second.id) }; Widgets.refresh(ctx) } }) { Text("Merge") } }, dismissButton = { TextButton(onClick = { merge = null }) { Text("Keep both") } }) }
    if (consent) AlertDialog(onDismissRequest = { consent = false }, title = { Text("Turn on online lookup?") }, text = {
        Text("SpeseTracker will send Wikidata the merchant name extracted from compatible SMS when the local category is uncertain. The name may reveal habits or personal information; the provider also receives your IP address. Amounts, full SMS text and manual notes are never sent. You can turn the lookup off at any time.")
    }, confirmButton = { Button(onClick = { Prefs.setOnline(ctx, true); online = true; consent = false }) { Text("Enable") } }, dismissButton = { TextButton(onClick = { consent = false }) { Text("Cancel") } })
    LaunchedEffect(foreground, online) { if (!foreground || !online) googleDialog = null }
    googleDialog?.let { expense ->
        GoogleLookupDialog(expense, onDismiss = { googleDialog = null }, onCategory = { category ->
            googleDialog = null
            scope.launch(Dispatchers.IO) { dao.correctCategory(expense, category) }
        })
    }
    deleting?.let { e -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete this expense?") }, text = { Text("${e.merchant} · ${e.amountCents.money()}. If it came from an SMS, it may be imported again.") }, confirmButton = { Button(onClick = { deleting = null; scope.launch(Dispatchers.IO) { dao.delete(e); Widgets.refresh(ctx) } }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }) }
    if (confirmExport) AlertDialog(onDismissRequest = { confirmExport = false }, title = { Text("Export financial data?") }, text = { Text("The CSV file contains all your expenses in plain text. Choose a trusted local folder; the system may also offer cloud services.") }, confirmButton = { Button(onClick = {
        confirmExport = false
        export.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "text/csv"; putExtra(Intent.EXTRA_TITLE, "spese.csv"); putExtra(Intent.EXTRA_LOCAL_ONLY, true) })
    }) { Text("Continue") } }, dismissButton = { TextButton(onClick = { confirmExport = false }) { Text("Cancel") } })
    }
}

@Composable
fun CategoryChips(selected: String?, onPick: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        (Categorizer.categories + LocalCustomCategories.current.keys).chunked(2).forEach { group ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                group.forEach { c ->
                    FilterChip(selected = c == selected, onClick = { onPick(c) }, label = { Text(OfflineCategories.label(c), maxLines = 1) })
                }
            }
        }
    }
}

@Composable
private fun GoogleLookupDialog(expense: Expense, onDismiss: () -> Unit, onCategory: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<OnlineLookup.Result?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    fun close() { job?.cancel(); key = ""; onDismiss() }
    AlertDialog(onDismissRequest = { close() }, title = { Text("Google Places · optional") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Searching for: ${expense.merchant}")
            Text("Requires your own Places API (New) key. The request may incur costs. The key stays in memory only and is never saved. Google receives the name and your IP address. Check the key restrictions and the service terms.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(key, { key = it.take(150) }, label = { Text("API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            result?.let { r ->
                Text(when (r.status) {
                    OnlineLookup.Status.MATCH -> "Google Maps suggestion: ${OfflineCategories.label(r.category)}. Check it and choose the category yourself."
                    OnlineLookup.Status.UNKNOWN -> "No unambiguous match."
                    OnlineLookup.Status.LIMIT -> "Daily limit reached."
                    OnlineLookup.Status.DISABLED -> "Online lookup is turned off."
                    else -> "Lookup failed: check the key, permissions, network and billing."
                })
                if (r.status == OnlineLookup.Status.MATCH) CategoryChips(null) { onCategory(it) }
            }
        }
    }, confirmButton = { Button(enabled = !running && key.matches(Regex("[A-Za-z0-9_-]{20,150}")), onClick = {
        val secret = key; key = ""; running = true; result = null
        job = scope.launch { try { result = OnlineLookup.google(ctx, expense.merchant, secret) } finally { running = false } }
    }) { Text(if (running) "Searching…" else "Search (Google Maps)") } }, dismissButton = { TextButton(onClick = { close() }) { Text("Close") } })
}
