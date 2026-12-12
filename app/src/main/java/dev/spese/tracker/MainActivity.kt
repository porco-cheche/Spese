package dev.spese.tracker

import android.Manifest
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.graphicsLayer
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.content.Intent
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.activity.compose.BackHandler
import java.math.BigDecimal
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.work.ExistingWorkPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.Locale

class MainActivity : androidx.fragment.app.FragmentActivity() {
    private var unlocked by mutableStateOf(false)
    private var sessionVersion by mutableIntStateOf(0)
    private var onboarding by mutableStateOf(false)
    private var wasLockEnabled = false
    private var lastCurrency = ""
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
        val lockedNow = AppLock.enabled(this)
        if (!lockedNow) unlocked = true else if (!wasLockEnabled) unlocked = false
        wasLockEnabled = lockedNow
        val currency = Prefs.currency(this)
        if (LedgerCurrency.selected != currency) LedgerCurrency.selected = currency
        if (lastCurrency != currency) { lastCurrency = currency; sessionVersion++ }
        Widgets.refresh(this)
        foreground = true
    }
    override fun onStop() {
        foreground = false
        if(AppLock.enabled(this)) { unlocked = false; window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        super.onStop()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(if (AppLock.enabled(this)) null else savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        readAction(intent)
        unlocked = !AppLock.enabled(this)
        wasLockEnabled = AppLock.enabled(this)
        onboarding = !Prefs.onboardingDone(this)
        setContent {
            var theme by remember { mutableStateOf(Prefs.theme(this)) }
            var dynamic by remember { mutableStateOf(Prefs.dynamic(this)) }
            var secure by remember { mutableStateOf(Prefs.secure(this)) }
            var onboardingStep by rememberSaveable { mutableIntStateOf(0) }
            var demo by remember { mutableStateOf(false) }
            // Preferences can be replaced by a backup restore in another
            // activity/onboarding; re-read them whenever we return.
            LaunchedEffect(foreground, onboarding) {
                if (foreground) { theme = Prefs.theme(this@MainActivity); dynamic = Prefs.dynamic(this@MainActivity); secure = Prefs.secure(this@MainActivity) }
            }
            val dark = when(theme) { "Light" -> false; "Dark" -> true; else -> isSystemInDarkTheme() }
            SpeseTheme(dark, dynamic) {
                val background = MaterialTheme.colorScheme.background.toArgb()
                SideEffect {
                    if (!unlocked || (secure && !demo)) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    window.statusBarColor = background
                    window.navigationBarColor = background
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }
                val storage by (application as SpeseApp).storage.collectAsState()
                Surface(Modifier.fillMaxSize()) {
                    if (storage != StorageState.READY) StorageGate(storage)
                    else if (!unlocked) LockScreen(this) { if (foreground) { unlocked = true; demo = false } }
                    else if (onboarding) WelcomeScreen(this, onboardingStep, { onboardingStep = it }) { Prefs.finishOnboarding(this); onboarding=false; sessionVersion++; Widgets.refresh(this) }
                    else if (demo) DemoScreen { if(secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE); demo = false }
                    else key(sessionVersion) { Screen(foreground, theme, dynamic, secure, onTheme = { theme = it; Prefs.setTheme(this, it); Widgets.refresh(this) }, onDynamic = { dynamic = it; Prefs.setOption(this, "dynamic", it); Widgets.refresh(this) }, onSecure = { secure = it; Prefs.setOption(this, "secure", it) }, onDemo = { demo = true }, widgetAction = widgetAction, actionVersion = actionVersion, consumeAction = { widgetAction = "" }) }
                }
            }
        }
    }
}

private enum class Page(val label: String, val glyph: String, val subtitle: String) {
    HOME("Home", "home", "Your finances"), MOVEMENTS("Transactions", "movements", "All your spending"),
    STATS("Statistics", "stats", "Understand your habits"), SETTINGS("Settings", "settings", "Control and privacy")
}

@Composable private fun pageText(value: String): String = when(value) {
    "Home" -> androidx.compose.ui.res.stringResource(R.string.ui_home_70f8bb)
    "Transactions" -> androidx.compose.ui.res.stringResource(R.string.ui_transactions_1e3281)
    "Statistics" -> androidx.compose.ui.res.stringResource(R.string.ui_statistics_2086b2)
    "Settings" -> androidx.compose.ui.res.stringResource(R.string.ui_settings_c7f73b)
    "Your finances" -> androidx.compose.ui.res.stringResource(R.string.ui_your_finances_bd67d7)
    "All your spending" -> androidx.compose.ui.res.stringResource(R.string.ui_all_your_spending_4a0615)
    "Understand your habits" -> androidx.compose.ui.res.stringResource(R.string.ui_understand_your_habits_cf8c1b)
    "Control and privacy" -> androidx.compose.ui.res.stringResource(R.string.ui_control_and_privacy_3bcbfc)
    "Expenses" -> androidx.compose.ui.res.stringResource(R.string.ui_expenses_8d437d)
    else -> value
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Screen(foreground: Boolean, theme: String, dynamic: Boolean, secure: Boolean, onTheme: (String) -> Unit, onDynamic: (Boolean) -> Unit, onSecure: (Boolean) -> Unit, onDemo: () -> Unit, widgetAction: String, actionVersion: Int, consumeAction: () -> Unit) {
    val ctx = LocalContext.current
    val db = remember { (ctx.applicationContext as SpeseApp).db }
    val dao = remember { db.dao() }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val allCurrencies by remember { dao.all() }.collectAsState(initial = emptyList())
    val activeCurrency = remember { Prefs.currency(ctx) }
    val all = allCurrencies.filter { it.currency == activeCurrency }
    var pageName by rememberSaveable { mutableStateOf(Page.HOME.name) }
    val page = Page.valueOf(pageName)
    // Sober tab transition: the incoming panel fades in with a short slide
    // from the side the tab sits on. Only the panel container is animated;
    // screen state, dialogs and the saved list positions are untouched.
    var previousPageName by remember { mutableStateOf(pageName) }
    val transitionDirection = remember(pageName) {
        Page.valueOf(pageName).ordinal.compareTo(Page.valueOf(previousPageName).ordinal)
    }
    val panelTransition = remember(pageName) {
        Animatable(if (previousPageName == pageName) 1f else 0f)
    }
    LaunchedEffect(pageName) {
        if (panelTransition.value < 1f) {
            panelTransition.animateTo(1f, tween(200, easing = FastOutSlowInEasing))
        }
        previousPageName = pageName
    }
    var settingsSectionName by rememberSaveable { mutableStateOf(SettingsSection.ROOT.name) }
    val settingsSection = SettingsSection.valueOf(settingsSectionName)
    var settingsSearch by rememberSaveable { mutableStateOf("") }
    // Keep an independent saved list position for each panel and settings section.
    val panelStates = rememberSaveableStateHolder()
    var showAdd by remember { mutableStateOf(false) }
    var initialCash by remember { mutableStateOf(true) }
    val custom by remember { dao.customCategories() }.collectAsState(initial = emptyList())
    val categories = Categorizer.categories + custom.map { it.name }
    val allCashEntries by remember { dao.cashEntries() }.collectAsState(initial = emptyList())
    val cashEntries = allCashEntries.filter { it.currency == activeCurrency }
    val walletStart = cashEntries.firstOrNull { it.initial }?.timestamp ?: 0L
    val balance = walletBalance(walletStart, cashEntries.map { it.timestamp to it.amountCents }, all.filter { it.isCash }.map { it.timestamp to it.amountCents })
    var planDialog by remember { mutableStateOf(false) }
    LaunchedEffect(foreground) { if (foreground) try { withContext(Dispatchers.IO) { Extra.runRecurring(dao) } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { } }
    var walletDialog by remember { mutableStateOf(false) }
    var categoryDialog by remember { mutableStateOf(false) }
    var editCustom by remember { mutableStateOf<CustomCategory?>(null) }
    var hideAmounts by remember { mutableStateOf(Prefs.hideAmounts(ctx)) }
    var hideMerchants by remember { mutableStateOf(Prefs.hideMerchants(ctx)) }
    var secureWarning by remember { mutableStateOf(false) }
    var merge by remember { mutableStateOf<Pair<Expense, Expense>?>(null) }
    var catDelete by remember { mutableStateOf<String?>(null) }
    var cashDelete by remember { mutableStateOf<CashEntry?>(null) }
    val duplicates = remember(all) {
        val sms = all.filter { !it.isCash && it.smsKey != null }.groupBy { it.amountCents to it.merchant }
        all.filter { !it.isCash && it.smsKey == null }.flatMap { manual -> sms[manual.amountCents to manual.merchant].orEmpty().filter { possibleDuplicate(manual, it) }.map { manual to it } }.take(30)
    }
    var editing by remember { mutableStateOf<Expense?>(null) }
    var deleting by remember { mutableStateOf<Expense?>(null) }
    var budget by remember { mutableLongStateOf(Prefs.budgetCents(ctx)) }
    var senders by remember { mutableStateOf(Prefs.sendersRaw(ctx)) }
    var reminders by remember { mutableStateOf(Prefs.remindersOn(ctx)) }
    var busy by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All") }
    var categoryFilter by rememberSaveable { mutableStateOf("All") }
    var monthOffset by rememberSaveable { mutableIntStateOf(0) }
    var transactionPage by rememberSaveable { mutableIntStateOf(0) }
    var scrolledTransactionFilterKey by rememberSaveable { mutableStateOf("") }
    var statsMethod by rememberSaveable { mutableStateOf("All") }
    LaunchedEffect(actionVersion) {
        when (widgetAction) {
            "dev.spese.tracker.CASH", "dev.spese.tracker.CARD" -> { editing = null; initialCash = widgetAction.endsWith("CASH"); showAdd = true }
            "dev.spese.tracker.WALLET" -> { editing = null; showAdd = false; pageName = Page.HOME.name; walletDialog = true }
            "dev.spese.tracker.MOVEMENTS" -> { editing = null; showAdd = false; pageName = Page.MOVEMENTS.name }
        }
        consumeAction()
    }
    BackHandler(page != Page.HOME) {
        if (page == Page.SETTINGS && settingsSection != SettingsSection.ROOT) settingsSectionName = SettingsSection.ROOT.name
        else pageName = Page.HOME.name
    }

    fun message(text: String) { scope.launch { snack.showSnackbar(text) } }
    fun importSms(reanalyze: Boolean = false) {
        if (busy) return
        if (Prefs.senders(ctx).isEmpty()) { message(ctx.getString(R.string.msg_save_at_least_one_bank_sender_first)); return }
        busy = true
        scope.launch {
            try {
                val n = withContext(Dispatchers.IO) { Ingest.importInbox(ctx, reanalyze) }
                message(ctx.getString(R.string.import_result, n.added, n.recovered))
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { message(ctx.getString(R.string.msg_import_failed_check_the_sms_permissions)) }
            finally { busy = false }
        }
    }
    var pendingReanalysis by rememberSaveable { mutableStateOf(false) }
    val smsPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (ctx.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) importSms(pendingReanalysis)
        else message(ctx.getString(R.string.msg_sms_read_permission_not_granted))
    }
    val notifyPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) message(ctx.getString(R.string.msg_notifications_not_allowed))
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
    val recurringItems by remember { dao.recurring() }.collectAsState(initial = emptyList())
    val categoryLimits by remember { dao.categoryLimits() }.collectAsState(initial = emptyList())
    val fixedItems = recurringItems.filter { it.currency == activeCurrency }
    val fixed = thisMonth.filter { e -> fixedItems.any { it.merchant == e.merchant && it.amountCents == e.amountCents } }.sumOf { it.amountCents }
    val pending = fixedItems.filter { java.time.YearMonth.parse(it.lastYearMonth) < currentMonth }.sumOf { it.amountCents }
    val projection = ((total - fixed).toDouble() * currentMonth.lengthOfMonth() / day).toLong() + fixed + pending
    val spent = thisMonth.groupBy { it.category }.mapValues { m -> m.value.sumOf { it.amountCents } }
    val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
    fun monthLabel(m: YearMonth) = m.format(monthFormat).replaceFirstChar { it.titlecase(Locale.getDefault()) }
    val statMonth = expensesFor(selectedMonth)
    val statExpenses = statMonth.filter { statsMethod == "All" || (statsMethod == "Cash") == it.isCash }
    val statTotal = statExpenses.sumOf { it.amountCents }
    val byCat = statExpenses.groupBy { it.category }.mapValues { it.value.sumOf { e -> e.amountCents } }.entries.sortedByDescending { it.value }
    val filtered = all.filter { e ->
        (filter == "All" || (filter == "Cash") == e.isCash) &&
        (categoryFilter == "All" || e.category == categoryFilter) &&
        (query.isBlank() || e.merchant.contains(query.trim(), true) || e.category.contains(query.trim(), true) || UiLabels.category(ctx,e.category).contains(query.trim(), true) ||
            UiLabels.merchant(ctx,e.merchant).contains(query.trim(), true) || e.note.contains(query.trim(), true) ||
            java.math.BigDecimal.valueOf(e.amountCents, 2).toPlainString().startsWith(query.trim().replace(',', '.')))
    }
    val dateFormatter = java.text.SimpleDateFormat("EEEE d MMMM yyyy", Locale.getDefault())
    fun dateLabel(e: Expense) = dateFormatter.format(Date(e.timestamp)).replaceFirstChar { it.titlecase(Locale.getDefault()) }
    // Pagination applies to the already filtered list; the heading total
    // above the list still covers every matching transaction. Changing the
    // search, filters or currency starts again from the first page, and a
    // page left beyond the end by deletions is clamped to the last page.
    val transactionFilterKey = listOf(activeCurrency, query, filter, categoryFilter).joinToString("\u0000")
    var appliedTransactionFilterKey by rememberSaveable { mutableStateOf(transactionFilterKey) }
    LaunchedEffect(transactionFilterKey) {
        if (appliedTransactionFilterKey != transactionFilterKey) {
            appliedTransactionFilterKey = transactionFilterKey
            transactionPage = 0
        }
    }
    val transactionSlice = paginate(filtered, transactionPage)
    LaunchedEffect(transactionSlice.page, filtered.size) {
        if (transactionPage != transactionSlice.page) transactionPage = transactionSlice.page
    }

    CompositionLocalProvider(LocalCustomCategories provides custom.associateBy { it.name }) {
    if (showAdd || editing != null) {
        val existing = editing
        key(actionVersion, existing?.id, initialCash) { ExpenseEditor(dao, categories, existing, initialCash, onClose = { showAdd = false; editing = null }, onDelete = if (existing != null) ({ editing = null; deleting = existing }) else null,
            onSave = { expense, learn, repeat ->
                showAdd = false; editing = null
                scope.launch { try { withContext(Dispatchers.IO) { dao.saveManual(expense, learn); if (repeat) Extra.add(dao, expense) }; Widgets.refresh(ctx); message(ctx.getString(R.string.msg_expense_saved)) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { message(ctx.getString(R.string.msg_saving_failed)) } }
            }) }
    } else Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background), title = {
                Column {
                    Text(pageText(if (page == Page.HOME) "Expenses" else page.label), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("${pageText(page.subtitle)} · $activeCurrency", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            })
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                Page.entries.forEach { tab ->
                    val selected = tab == page
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.14f else 1f,
                        animationSpec = tween(180, easing = FastOutSlowInEasing),
                        label = "navigation icon"
                    )
                    NavigationBarItem(selected = selected, onClick = {
                        if (tab == Page.SETTINGS && selected) settingsSectionName = SettingsSection.ROOT.name
                        pageName = tab.name
                    }, icon = { Glyph(tab.glyph, if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        Modifier.graphicsLayer { scaleX = iconScale; scaleY = iconScale }) },
                        label = { Text(pageText(tab.label), maxLines = 1) })
                }
            }
        },
        floatingActionButton = {
            if (page == Page.HOME || page == Page.MOVEMENTS) ExtendedFloatingActionButton(
                onClick = { initialCash = true; showAdd = true }, icon = { Glyph("add", MaterialTheme.colorScheme.onPrimary) },
                text = { Text(androidx.compose.ui.res.stringResource(R.string.ui_new_expense_4bb4ad), fontWeight = FontWeight.SemiBold) }, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
        }
    ) { pad ->
        val panelKey = if (page == Page.SETTINGS) "$pageName/$settingsSectionName" else pageName
        Box(Modifier.fillMaxSize().padding(pad).graphicsLayer {
            alpha = panelTransition.value
            translationX = transitionDirection * (1f - panelTransition.value) * 24.dp.toPx()
        }) {
        panelStates.SaveableStateProvider(panelKey) {
            val listState = rememberLazyListState()
            // A new search/filter/currency combination starts at the top of
            // the first page; returning to Transactions with the same
            // combination keeps the saved scroll position.
            LaunchedEffect(transactionFilterKey, pageName) {
                if (page == Page.MOVEMENTS && scrolledTransactionFilterKey != transactionFilterKey) {
                    scrolledTransactionFilterKey = transactionFilterKey
                    listState.scrollToItem(0)
                }
            }
            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = if (page == Page.HOME || page == Page.MOVEMENTS) 96.dp else 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (page) {
                    Page.HOME -> {
                        item { SectionHeading(androidx.compose.ui.res.stringResource(R.string.ui_overview_0efc2e), androidx.compose.ui.res.stringResource(R.string.ui_track_your_daily_spending_d033a6)) }
                        item { MonthlyCard(monthLabel(currentMonth), total, budget, thisMonth.size) }
                        item { OutlinedButton(onClick = { planDialog = true }, modifier = Modifier.fillMaxWidth()) { Text(androidx.compose.ui.res.stringResource(R.string.plan_title)) } }
                        categories.forEach { c ->
                            val limit = categoryLimits.firstOrNull { it.currency == activeCurrency && it.category == c }?.limitCents ?: 0L; val used = spent[c] ?: 0L
                            if (limit > 0 && used * 5 >= limit * 4) item { Text(androidx.compose.ui.res.stringResource(R.string.limit_warning, localizedCategory(c), used.money(), limit.money()), color = MaterialTheme.colorScheme.error) }
                        }
                        item { SectionHeading(androidx.compose.ui.res.stringResource(R.string.ui_payment_methods_dc8012)) }
                        item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(true, false).forEach { cash ->
                                val list = thisMonth.filter { it.isCash == cash }
                                Column(Modifier.weight(1f)) {
                                    MetricCard(paymentLabel(cash), list.sumOf { it.amountCents }.money(), androidx.compose.ui.res.stringResource(R.string.payment_count, list.size), Modifier.fillMaxWidth())
                                    TextButton(onClick = { filter = if(cash) "Cash" else "Card"; query = ""; categoryFilter = "All"; pageName = Page.MOVEMENTS.name }) { Text(androidx.compose.ui.res.stringResource(R.string.ui_view_transactions_1e3b29)) }
                                    OutlinedButton(onClick = { initialCash = cash; showAdd = true }, modifier = Modifier.fillMaxWidth()) { Text(androidx.compose.ui.res.stringResource(R.string.add_cash_card, paymentLabel(cash))) }
                                }
                            }
                        } }
                        item { SettingsPanel {
                            SectionHeading(androidx.compose.ui.res.stringResource(R.string.ui_cash_wallet_603edd), androidx.compose.ui.res.stringResource(R.string.wallet_estimated))
                            Text(balance?.money() ?: androidx.compose.ui.res.stringResource(R.string.widget_not_setup), style = MaterialTheme.typography.headlineMedium)
                            if (balance != null && balance < 0) Text(androidx.compose.ui.res.stringResource(R.string.ui_negative_balance_check_your_entries_c54b3b), color = MaterialTheme.colorScheme.error)
                            Button(onClick = { walletDialog = true }, modifier = Modifier.fillMaxWidth()) { Text(androidx.compose.ui.res.stringResource(if(balance == null) R.string.set_opening else R.string.adjust_cash)) }
                            if (balance != null) cashEntries.filter { it.timestamp >= walletStart }.take(5).forEach { entry ->
                                Row(verticalAlignment = Alignment.CenterVertically) { Text(when { entry.initial -> androidx.compose.ui.res.stringResource(R.string.wallet_opening_label); entry.label == "Cash adjustment" -> androidx.compose.ui.res.stringResource(R.string.wallet_adjust_label); else -> entry.label }, Modifier.weight(1f)); Text(entry.amountCents.money()); if(!entry.initial) TextButton(onClick = { cashDelete = entry }) { Text(androidx.compose.ui.res.stringResource(R.string.ui_remove_e96390)) } }
                            }
                        } }
                        item {
                            val pct = if (prevSame > 0) ((total.toDouble() - prevSame) * 100 / prevSame).toLong() else null
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                MetricCard(androidx.compose.ui.res.stringResource(R.string.ui_projection_8aa49f), if (thisMonth.isNotEmpty()) projection.money() else "—", androidx.compose.ui.res.stringResource(R.string.end_month), Modifier.weight(1f))
                                MetricCard(androidx.compose.ui.res.stringResource(R.string.ui_comparison_2dfcf8), pct?.let { "${if (it >= 0) "+" else ""}$it%" } ?: "—", androidx.compose.ui.res.stringResource(R.string.last_month), Modifier.weight(1f))
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) { SectionHeading(androidx.compose.ui.res.stringResource(R.string.ui_recent_transactions_29da63)) }
                                TextButton(onClick = { pageName = Page.MOVEMENTS.name }) { Text(androidx.compose.ui.res.stringResource(R.string.ui_see_all_2941c5)) }
                            }
                        }
                        if (all.isEmpty()) item { EmptyPanel(androidx.compose.ui.res.stringResource(R.string.no_expenses), androidx.compose.ui.res.stringResource(R.string.no_expenses_detail), androidx.compose.ui.res.stringResource(R.string.add_expense)) { showAdd = true } }
                        items(all.take(5), key = { it.id }) { e -> ExpenseRow(e) { editing = e } }
                        item { OutlinedButton(onClick = { pageName = Page.STATS.name }, modifier = Modifier.fillMaxWidth()) { Text(androidx.compose.ui.res.stringResource(R.string.ui_explore_statistics_2238b0)) } }
                    }
                    Page.MOVEMENTS -> {
                        item { OutlinedTextField(query, { query = it.take(100) }, label = { Text(androidx.compose.ui.res.stringResource(R.string.ui_search_merchant_or_category_89acaa)) }, leadingIcon = { Glyph("search", MaterialTheme.colorScheme.onSurfaceVariant) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                        item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("All", "Card", "Cash").forEach { label -> FilterChip(selected = filter == label, onClick = { filter = label }, label = { Text(filterLabel(label)) }) } } }
                        item { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { (listOf("All") + categories).forEach { label -> FilterChip(selected = categoryFilter == label, onClick = { categoryFilter = label }, label = { Text(localizedCategory(label)) }) } } }
                        if (duplicates.isNotEmpty()) item { SettingsPanel {
                            SectionHeading(androidx.compose.ui.res.stringResource(R.string.ui_possible_duplicates_259e5d), androidx.compose.ui.res.stringResource(R.string.duplicate_explanation))
                            duplicates.take(5).forEach { pair -> OutlinedButton(onClick = { merge = pair }, modifier = Modifier.fillMaxWidth()) { Text("${localizedMerchant(pair.first.merchant)} · ${pair.first.amountCents.money()}") } }
                        } }
                        item { SectionHeading(androidx.compose.ui.res.stringResource(R.string.transaction_count, filtered.size), androidx.compose.ui.res.stringResource(R.string.transaction_total, filtered.sumOf { it.amountCents }.money())) }
                        if (transactionSlice.pageCount > 1) item(key = "pagination-top") {
                            PaginationControls(transactionSlice.page, transactionSlice.pageCount) { target ->
                                transactionPage = target
                                scope.launch { listState.scrollToItem(0) }
                            }
                        }
                        if (filtered.isEmpty()) item { EmptyPanel(androidx.compose.ui.res.stringResource(R.string.no_transactions), androidx.compose.ui.res.stringResource(R.string.no_results), androidx.compose.ui.res.stringResource(R.string.clear_filters)) { query = ""; filter = "All"; categoryFilter = "All" } }
                        transactionSlice.items.groupBy(::dateLabel).forEach { (date, expenses) ->
                            item(key = "date-$date") { Text(date, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
                            items(expenses, key = { it.id }) { e -> ExpenseRow(e) { editing = e } }
                        }
                        if (transactionSlice.pageCount > 1) item(key = "pagination-bottom") {
                            PaginationControls(transactionSlice.page, transactionSlice.pageCount) { target ->
                                transactionPage = target
                                scope.launch { listState.scrollToItem(0) }
                            }
                        }
                    }
                    Page.STATS -> {
                        item { MonthSelector(monthLabel(selectedMonth), monthOffset < 120, monthOffset > 0, { monthOffset++ }, { monthOffset-- }) }
                        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("All", "Cash", "Card").forEach { m -> FilterChip(selected = statsMethod == m, onClick = { statsMethod = m }, label = { Text(filterLabel(m)) }) } } }
                        item { MonthlyCard(monthLabel(selectedMonth), statTotal, if (monthOffset == 0 && statsMethod == "All") budget else 0L, statExpenses.size, historical = monthOffset != 0 || statsMethod != "All") }
                        item { SectionHeading(androidx.compose.ui.res.stringResource(R.string.ui_breakdown_by_category_89cc13), androidx.compose.ui.res.stringResource(R.string.where_money_goes)) }
                        item { CategoryCard(byCat, statTotal) }
                        item { SectionHeading(androidx.compose.ui.res.stringResource(R.string.ui_payment_method_0e55fb)) }
                        item { PaymentBreakdown(statMonth) }
                        item { TrendPanel(all, categories) }
                    }
                    Page.SETTINGS -> when (settingsSection) {
                        SettingsSection.ROOT -> item { SettingsMenu(settingsSearch, { settingsSearch = it }, { settingsSectionName = it.name }) }
                        else -> {
                            item { SettingsSectionHeader(settingsSection) { settingsSectionName = SettingsSection.ROOT.name } }
                            when (settingsSection) {
                                SettingsSection.GENERAL -> item { SettingsPanel {
                                    Text(androidx.compose.ui.res.stringResource(R.string.currency), style = MaterialTheme.typography.titleMedium)
                                    Text(activeCurrency)
                                    SettingsToolButton(R.string.settings_general_manage, "general")
                                } }
                                SettingsSection.APPEARANCE -> {
                        item { SectionHeading(androidx.compose.ui.res.stringResource(R.string.ui_appearance_41def7)) }
                        item { SettingsPanel {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { listOf("System", "Light", "Dark").forEach { t -> FilterChip(selected = theme == t, onClick = { onTheme(t) }, label = { Text(themeLabel(t)) }) } }
                            SettingSwitch(androidx.compose.ui.res.stringResource(R.string.ui_material_you_colors_57184f), androidx.compose.ui.res.stringResource(R.string.ui_android_12_and_later_fa30aa), dynamic, onDynamic)
                        } }
                                }
                                SettingsSection.SECURITY -> item { SettingsPanel {
                                    SecurityOverview(AppLock.enabled(ctx))
                                    SettingSwitch(androidx.compose.ui.res.stringResource(R.string.ui_screen_protection_3fe56b), androidx.compose.ui.res.stringResource(R.string.ui_block_screenshots_and_screen_recordi_ea9b8a), secure) { if(it) onSecure(true) else secureWarning = true }
                                    SettingsToolButton(R.string.settings_manage_lock, "security")
                                } }
                                SettingsSection.TRANSACTIONS -> {
                        item { SectionHeading(androidx.compose.ui.res.stringResource(R.string.ui_bank_sms_7bb97c), androidx.compose.ui.res.stringResource(R.string.local_sms)) }
                        item { SettingsPanel {
                            OutlinedTextField(senders, { senders = it.take(500) }, label = { Text(androidx.compose.ui.res.stringResource(R.string.ui_authorized_senders_212e4d)) }, modifier = Modifier.fillMaxWidth(), supportingText = { Text(androidx.compose.ui.res.stringResource(R.string.ui_separate_exact_sender_names_with_com_bac761)) })
                            Button(onClick = { Prefs.setSenders(ctx, senders); message(ctx.getString(R.string.msg_senders_saved)) }, modifier = Modifier.fillMaxWidth()) { Text(androidx.compose.ui.res.stringResource(R.string.ui_save_senders_26014c)) }
                            OutlinedButton(enabled = !busy, onClick = {
                                if (Prefs.senders(ctx).isEmpty()) message(ctx.getString(R.string.msg_save_a_bank_sender_first))
                                else {
                                    val needed = listOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS).filter { ctx.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                                    if (needed.isEmpty()) importSms() else { pendingReanalysis = false; smsPerm.launch(needed.toTypedArray()) }
                                }
                            }, modifier = Modifier.fillMaxWidth()) { Text(androidx.compose.ui.res.stringResource(if(busy) R.string.importing_sms else R.string.import_sms_90)) }
                            Text(androidx.compose.ui.res.stringResource(R.string.ui_a_sender_name_does_not_prove_a_messa_7a3cec), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } }
                        item { SectionHeading(androidx.compose.ui.res.stringResource(R.string.ui_automatic_categories_a43f0e), androidx.compose.ui.res.stringResource(R.string.recognition_device)) }
                        item { SettingsPanel {
                            Text(androidx.compose.ui.res.stringResource(R.string.local_rule_count, OfflineCategories.ruleCount), fontWeight = FontWeight.SemiBold)
                            Text(androidx.compose.ui.res.stringResource(R.string.ui_local_dictionary_and_your_own_correc_635c28), style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(enabled = !busy, onClick = {
                                if (Prefs.senders(ctx).isEmpty()) message(ctx.getString(R.string.msg_save_a_bank_sender_first))
                                else if (ctx.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) importSms(true)
                                else { pendingReanalysis = true; smsPerm.launch(arrayOf(Manifest.permission.READ_SMS)) }
                            }, modifier = Modifier.fillMaxWidth()) { Text(androidx.compose.ui.res.stringResource(R.string.ui_re_analyze_existing_transactions_fa872e)) }
                            Text(androidx.compose.ui.res.stringResource(R.string.ui_re_analysis_looks_at_the_sms_still_a_2c65a7), style = MaterialTheme.typography.bodySmall)
                            val otherCount = all.count { it.category == "Altro" }
                            OutlinedButton(enabled = otherCount > 0, onClick = { query = ""; filter = "All"; categoryFilter = "Altro"; pageName = Page.MOVEMENTS.name }, modifier = Modifier.fillMaxWidth()) { Text(androidx.compose.ui.res.stringResource(R.string.review_other, otherCount)) }
                        } }
                                }
                                SettingsSection.BUDGET -> {
                        item { SectionHeading(androidx.compose.ui.res.stringResource(R.string.settings_budget)) }
                        item { BudgetPanel(budget, onSave = { value -> Prefs.setBudgetCents(ctx, value); budget = value; Widgets.refresh(ctx); message(ctx.getString(R.string.msg_budget_saved)) }) }
                        item { SectionHeading(androidx.compose.ui.res.stringResource(R.string.ui_custom_categories_b79e37)) }
                        item { SettingsPanel {
                            custom.forEach { c -> Row(verticalAlignment = Alignment.CenterVertically) { CategoryIcon(c.name, true); Text(c.name, Modifier.weight(1f).padding(start = 8.dp)); TextButton(onClick = { editCustom = c; categoryDialog = true }) { Text(androidx.compose.ui.res.stringResource(R.string.ui_edit_530164)) }; TextButton(onClick = { catDelete = c.name }) { Text(androidx.compose.ui.res.stringResource(R.string.ui_delete_f6fdbe)) } } }
                            OutlinedButton(onClick = { editCustom = null; categoryDialog = true }, modifier = Modifier.fillMaxWidth()) { Text(androidx.compose.ui.res.stringResource(R.string.ui_new_category_f41ff0)) }
                        } }
                                    item { SettingsPanel {
                                        Text(androidx.compose.ui.res.stringResource(R.string.settings_cash_wallet), style = MaterialTheme.typography.titleMedium)
                                        OutlinedButton(onClick = { walletDialog = true }, modifier = Modifier.fillMaxWidth()) { Text(androidx.compose.ui.res.stringResource(R.string.settings_wallet_manage)) }
                                    } }
                                }
                                SettingsSection.BACKUP -> item { SettingsPanel {
                                    Text(androidx.compose.ui.res.stringResource(R.string.settings_backup_detail))
                                    SettingsToolButton(R.string.backup_restore, "backup")
                                    SettingsToolButton(R.string.export_data, "export")
                                } }
                                SettingsSection.NOTIFICATIONS -> {
                                    item { SettingsPanel { ReminderSetting(reminders, { enabled ->
                            reminders = enabled; Prefs.setRemindersOn(ctx, enabled)
                            if (enabled) {
                                Reminders.scheduleNext(ctx, ExistingWorkPolicy.REPLACE)
                                if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) notifyPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else Reminders.cancel(ctx)
                        }) } }
                        item { SectionHeading(androidx.compose.ui.res.stringResource(R.string.ui_widget_privacy_442b7e)) }
                        item { SettingsPanel {
                            SettingSwitch(androidx.compose.ui.res.stringResource(R.string.ui_hide_amounts_3ef4a4), androidx.compose.ui.res.stringResource(R.string.ui_also_on_the_android_home_screen_115a33), hideAmounts) { hideAmounts = it; Widgets.setPrivacy(ctx, "widget_hide_amounts", it) }
                            SettingSwitch(androidx.compose.ui.res.stringResource(R.string.ui_hide_merchants_ef2d15), androidx.compose.ui.res.stringResource(R.string.ui_names_replaced_by_the_payment_method_e14364), hideMerchants) { hideMerchants = it; Widgets.setPrivacy(ctx, "widget_hide_merchants", it) }
                        } }
                                }
                                SettingsSection.PRIVACY -> item { SettingsPanel {
                                    Text(androidx.compose.ui.res.stringResource(R.string.settings_privacy_detail))
                                    OutlinedButton(onClick = { ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${ctx.packageName}"))) }, modifier = Modifier.fillMaxWidth()) { Text(androidx.compose.ui.res.stringResource(R.string.settings_permissions)) }
                                    OutlinedButton(enabled = !busy, onClick = onDemo, modifier = Modifier.fillMaxWidth()) { Text(androidx.compose.ui.res.stringResource(R.string.ui_open_demo_mode_fake_data_52ab35)) }
                                } }
                                SettingsSection.ABOUT -> item { SettingsAbout() }
                                SettingsSection.ROOT -> Unit
                            }
                        }
                    }
                }
            }
        }
        }
    }
    if (secureWarning) AlertDialog(onDismissRequest = { secureWarning = false }, title = { Text(androidx.compose.ui.res.stringResource(R.string.ui_allow_screen_capture_dcc4eb)) }, text = { Text(androidx.compose.ui.res.stringResource(R.string.ui_real_financial_data_could_appear_in__935bae)) }, confirmButton = { Button(onClick = { secureWarning = false; onSecure(false) }) { Text(androidx.compose.ui.res.stringResource(R.string.ui_turn_off_protection_b744c1)) } }, dismissButton = { TextButton(onClick = { secureWarning = false }) { Text(androidx.compose.ui.res.stringResource(R.string.cancel)) } })
    if (walletDialog) WalletDialog(balance == null, onClose = { walletDialog = false }) { cents, label ->
        walletDialog = false
        scope.launch { try { val now = System.currentTimeMillis(); withContext(Dispatchers.IO) { dao.recordCash(CashEntry(amountCents = cents, timestamp = now, label = label, initial = walletStart == 0L, currency = activeCurrency)) }; Widgets.refresh(ctx) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { message(ctx.getString(R.string.msg_unable_to_save_the_wallet)) } }
    }
    cashDelete?.let { entry -> AlertDialog(onDismissRequest = { cashDelete = null }, title = { Text(androidx.compose.ui.res.stringResource(R.string.ui_remove_this_change_e2cd15)) }, text = { Text(androidx.compose.ui.res.stringResource(R.string.ui_the_estimated_balance_will_be_recalc_246dbf)) }, confirmButton = { Button(onClick = { cashDelete = null; scope.launch { try { withContext(Dispatchers.IO) { dao.deleteCash(entry) }; Widgets.refresh(ctx) } catch (x: kotlinx.coroutines.CancellationException) { throw x } catch (_: Exception) { message(ctx.getString(R.string.msg_saving_failed)) } } }) { Text(androidx.compose.ui.res.stringResource(R.string.ui_remove_e96390)) } }, dismissButton = { TextButton(onClick = { cashDelete = null }) { Text(androidx.compose.ui.res.stringResource(R.string.cancel)) } }) }
    if (categoryDialog) CustomCategoryDialog(editCustom, categories, { categoryDialog = false }) { c ->
        val updating = editCustom != null; categoryDialog = false
        scope.launch { try { withContext(Dispatchers.IO) { if(updating) dao.updateCategory(c) else dao.addCategory(c) } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { message(ctx.getString(R.string.msg_category_not_saved)) } }
    }
    catDelete?.let { name -> AlertDialog(onDismissRequest = { catDelete = null }, title = { Text(name) }, text = { Text(androidx.compose.ui.res.stringResource(R.string.delete_category_detail)) },
        confirmButton = { Button(onClick = { catDelete = null; if (categoryFilter == name) categoryFilter = "All"; scope.launch { try { withContext(Dispatchers.IO) { dao.removeCategory(name) } } catch (x: kotlinx.coroutines.CancellationException) { throw x } catch (_: Exception) { message(ctx.getString(R.string.msg_saving_failed)) } } }) { Text(androidx.compose.ui.res.stringResource(R.string.ui_delete_f6fdbe)) } },
        dismissButton = { TextButton(onClick = { catDelete = null }) { Text(androidx.compose.ui.res.stringResource(R.string.cancel)) } }) }
    if (planDialog) PlanDialog(dao, categories, spent) { planDialog = false }
    merge?.let { pair -> AlertDialog(onDismissRequest = { merge = null }, title = { Text(androidx.compose.ui.res.stringResource(R.string.ui_merge_the_two_transactions_4f4e8e)) }, text = { Text(androidx.compose.ui.res.stringResource(R.string.merge_detail, dateLabel(pair.first), pair.first.amountCents.money(), dateLabel(pair.second), pair.second.amountCents.money())) }, confirmButton = { Button(onClick = { merge = null; scope.launch { try { withContext(Dispatchers.IO) { dao.mergeDuplicate(pair.first.id, pair.second.id) }; Widgets.refresh(ctx) } catch (x: kotlinx.coroutines.CancellationException) { throw x } catch (_: Exception) { message(ctx.getString(R.string.msg_saving_failed)) } } }) { Text(androidx.compose.ui.res.stringResource(R.string.ui_merge_ea8f0d)) } }, dismissButton = { TextButton(onClick = { merge = null }) { Text(androidx.compose.ui.res.stringResource(R.string.ui_keep_both_60c801)) } }) }
    deleting?.let { e -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text(androidx.compose.ui.res.stringResource(R.string.ui_delete_this_expense_c2a771)) }, text = { Text(androidx.compose.ui.res.stringResource(R.string.delete_detail, localizedMerchant(e.merchant), e.amountCents.money())) }, confirmButton = { Button(onClick = { deleting = null; scope.launch {
            try {
                withContext(Dispatchers.IO) { dao.delete(e) }
                val r = snack.showSnackbar(ctx.getString(R.string.expense_deleted), ctx.getString(R.string.undo), duration = SnackbarDuration.Long)
                if (r == SnackbarResult.ActionPerformed) withContext(Dispatchers.IO) { dao.restoreDeleted(e) }
            } catch (x: kotlinx.coroutines.CancellationException) { throw x } catch (_: Exception) { message(ctx.getString(R.string.msg_saving_failed)) }
        } }) { Text(androidx.compose.ui.res.stringResource(R.string.ui_delete_f6fdbe)) } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text(androidx.compose.ui.res.stringResource(R.string.cancel)) } }) }

    }
}

@Composable
private fun PaginationControls(page: Int, pageCount: Int, onPage: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(enabled = page > 0, onClick = { onPage(page - 1) }) {
            Text(androidx.compose.ui.res.stringResource(R.string.pagination_previous))
        }
        Text(
            androidx.compose.ui.res.stringResource(R.string.pagination_page, page + 1, pageCount),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
        )
        OutlinedButton(enabled = page < pageCount - 1, onClick = { onPage(page + 1) }) {
            Text(androidx.compose.ui.res.stringResource(R.string.pagination_next))
        }
    }
}

@Composable
fun CategoryChips(selected: String?, onPick: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        (Categorizer.categories + LocalCustomCategories.current.keys).chunked(2).forEach { group ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                group.forEach { c ->
                    FilterChip(selected = c == selected, onClick = { onPick(c) }, label = { Text(localizedCategory(c), maxLines = 1) })
                }
            }
        }
    }
}

