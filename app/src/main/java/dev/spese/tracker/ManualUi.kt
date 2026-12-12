package dev.spese.tracker

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.*

val LocalCustomCategories = compositionLocalOf<Map<String, CustomCategory>> { emptyMap() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseEditor(dao: ExpenseDao, categories: List<String>, existing: Expense?, initialCash: Boolean,
                  onClose: () -> Unit, onDelete: (() -> Unit)?, onSave: (Expense, Boolean, Boolean) -> Unit) {
    var cash by remember(existing?.id) { mutableStateOf(existing?.isCash ?: initialCash) }
    var amount by remember(existing?.id) { mutableStateOf(existing?.let { java.math.BigDecimal.valueOf(it.amountCents, 2).toPlainString().replace('.', ',') } ?: "") }
    var merchant by remember(existing?.id) { mutableStateOf(existing?.merchant ?: "") }
    var note by remember(existing?.id) { mutableStateOf(existing?.note ?: "") }
    val zone = ZoneId.systemDefault()
    val originalDate = existing?.let { Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate() } ?: LocalDate.now()
    var date by remember(existing?.id) { mutableStateOf(originalDate) }
    var datePicker by remember { mutableStateOf(false) }
    var cat by remember(existing?.id) { mutableStateOf(existing?.category) }
    var learn by remember { mutableStateOf(false) }
    var repeat by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    val normalized = normalizeMerchant(merchant).take(100).ifBlank { if(cash) "CONTANTI" else "CARTA" }
    var suggested by remember(normalized) { mutableStateOf("Altro") }
    LaunchedEffect(normalized) { suggested = Categorizer.categorize(normalized, dao) }
    val cents = SmsParser.toCents(amount)?.takeIf { it > 0 }
    val picked = cat ?: suggested
    val initial = remember(existing?.id) { listOf(amount, merchant, note, date, cat, cash) }
    var discard by remember { mutableStateOf(false) }
    fun leave() { if (initial != listOf(amount, merchant, note, date, cat, cash)) discard = true else onClose() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (existing == null) focus.requestFocus() }
    BackHandler { leave() }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text(androidx.compose.ui.res.stringResource(R.string.discard_title)) },
        confirmButton = { Button(onClick = onClose) { Text(androidx.compose.ui.res.stringResource(R.string.discard)) } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text(androidx.compose.ui.res.stringResource(R.string.keep_editing)) } })
    Scaffold(topBar = { TopAppBar(title = { Text(if(existing == null) androidx.compose.ui.res.stringResource(R.string.ui_new_expense_4bb4ad) else androidx.compose.ui.res.stringResource(R.string.ui_edit_expense_5b77ee)) }, navigationIcon = { TextButton(onClick = { leave() }) { Text(androidx.compose.ui.res.stringResource(R.string.back)) } }) }, bottomBar = {
        Surface(tonalElevation = 2.dp) { Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            Button(enabled = cents != null && !saved, onClick = {
                val value = cents ?: return@Button
                saved = true
                val timestamp = if(existing != null && date == originalDate) existing.timestamp else if(date == LocalDate.now()) System.currentTimeMillis() else date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
                val result = (Expense(id = existing?.id ?: 0L, amountCents = value, merchant = normalized, category = picked, isCash = cash, timestamp = timestamp, smsKey = existing?.smsKey, categoryLocked = cat != null, merchantLocked = existing != null, lookupEligible = false, note = note.trim(), manualEdited = existing != null, currency = existing?.currency ?: LedgerCurrency.selected))
                onSave(result, learn && cat != null, repeat)
            }, modifier = Modifier.fillMaxWidth()) { Text(if(existing == null) androidx.compose.ui.res.stringResource(R.string.ui_save_expense_0402d1) else androidx.compose.ui.res.stringResource(R.string.ui_save_changes_179359)) }
        } }
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            OutlinedTextField(amount, { amount = it.take(24) }, label = { Text(androidx.compose.ui.res.stringResource(R.string.amount_currency, LedgerCurrency.selected)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, isError = amount.isNotBlank() && cents == null, modifier = Modifier.fillMaxWidth().focusRequester(focus))
            Text(androidx.compose.ui.res.stringResource(R.string.ui_payment_method_0e55fb), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(true, false).forEach { method ->
                FilterChip(selected = cash == method, onClick = { cash = method }, label = { Text(if(method) androidx.compose.ui.res.stringResource(R.string.ui_cash_758ec5) else androidx.compose.ui.res.stringResource(R.string.ui_card_4d4ce7)) }, modifier = Modifier.weight(1f))
            } }
            OutlinedTextField(merchant, { merchant = it.take(100) }, label = { Text(androidx.compose.ui.res.stringResource(R.string.ui_merchant_or_description_20b05d)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text(androidx.compose.ui.res.stringResource(R.string.ui_category_a3c686), style = MaterialTheme.typography.titleMedium)
            FilterChip(selected = cat == null, onClick = { cat = null }, label = { Text(androidx.compose.ui.res.stringResource(R.string.automatic_category, localizedCategory(suggested))) })
            categories.chunked(2).forEach { pair -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { c -> Card(onClick = { cat = c }, modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = if(picked == c) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { CategoryIcon(c, true); Text(localizedCategory(c), Modifier.weight(1f)); if(picked == c) Text("✓") }
                } }; if(pair.size == 1) Spacer(Modifier.weight(1f))
            } }
            if(cat != null && OfflineCategories.canLearn(normalized)) SettingSwitch(androidx.compose.ui.res.stringResource(R.string.ui_remember_category_6dbd0e), androidx.compose.ui.res.stringResource(R.string.ui_for_future_payments_with_the_same_na_b05c6f), learn) { learn = it }
            SettingSwitch(androidx.compose.ui.res.stringResource(R.string.repeat_title), androidx.compose.ui.res.stringResource(R.string.recurring_help), repeat) { repeat = it }
            OutlinedButton(onClick = { datePicker = true }, modifier = Modifier.fillMaxWidth()) { Text(androidx.compose.ui.res.stringResource(R.string.date_value, date.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.LONG)))) }
            OutlinedTextField(note, { note = it.take(500) }, label = { Text(androidx.compose.ui.res.stringResource(R.string.ui_personal_notes_stored_locally_only_8ed07b)) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            if(existing?.smsKey != null) Text(androidx.compose.ui.res.stringResource(R.string.ui_source_sms_the_original_identifier_i_d823e7), style = MaterialTheme.typography.bodySmall)
            onDelete?.let { TextButton(onClick = it) { Text(androidx.compose.ui.res.stringResource(R.string.ui_delete_transaction_8baf93), color = MaterialTheme.colorScheme.error) } }
        }
    }
    if(datePicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest = { datePicker = false }, confirmButton = { TextButton(onClick = { state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().coerceAtMost(LocalDate.now()) }; datePicker = false }) { Text(androidx.compose.ui.res.stringResource(R.string.ui_ok_9ce3bd)) } }, dismissButton = { TextButton(onClick = { datePicker = false }) { Text(androidx.compose.ui.res.stringResource(R.string.cancel)) } }) { DatePicker(state) }
    }
}

@Composable
fun SettingSwitch(title: String, detail: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) { Text(title); Text(detail, style = MaterialTheme.typography.bodySmall) }
        Switch(checked = checked, onCheckedChange = change)
    }
}

@Composable
fun WalletDialog(initial: Boolean, onClose: () -> Unit, onSave: (Long, String) -> Unit) {
    var amount by remember { mutableStateOf("") }; var subtract by remember { mutableStateOf(false) }; var label by remember { mutableStateOf("") }
    val cents = SmsParser.toCents(amount)?.takeIf { initial || it > 0 }
    AlertDialog(onDismissRequest = onClose, title = { Text(if(initial) androidx.compose.ui.res.stringResource(R.string.ui_opening_balance_7622a7) else androidx.compose.ui.res.stringResource(R.string.ui_cash_change_e88e53)) }, text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if(initial) androidx.compose.ui.res.stringResource(R.string.wallet_opening_help) else androidx.compose.ui.res.stringResource(R.string.wallet_change_help))
        if(!initial) Row { FilterChip(!subtract, { subtract = false }, label = { Text(androidx.compose.ui.res.stringResource(R.string.ui_add_61cc55)) }); Spacer(Modifier.width(8.dp)); FilterChip(subtract, { subtract = true }, label = { Text(androidx.compose.ui.res.stringResource(R.string.ui_subtract_ae5f61)) }) }
        OutlinedTextField(amount, { amount = it.take(24) }, label = { Text(androidx.compose.ui.res.stringResource(R.string.amount_currency, LedgerCurrency.selected)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
        if(!initial) OutlinedTextField(label, { label = it.take(100) }, label = { Text(androidx.compose.ui.res.stringResource(R.string.ui_reason_f219cc)) }, singleLine = true)
    } }, confirmButton = { Button(enabled = cents != null, onClick = { cents?.let { onSave(if(subtract) -it else it, if(initial) "Opening balance" else label.trim().ifBlank { "Cash adjustment" }) } }) { Text(androidx.compose.ui.res.stringResource(R.string.save)) } }, dismissButton = { TextButton(onClick = onClose) { Text(androidx.compose.ui.res.stringResource(R.string.cancel)) } })
}

@Composable
fun CustomCategoryDialog(existing: CustomCategory?, categories: List<String>, onClose: () -> Unit, onSave: (CustomCategory) -> Unit) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    val colors = listOf(0xFF38966DL, 0xFFCF8655L, 0xFF548FCBL, 0xFF8C78C6L, 0xFFD36F83L, 0xFFB39739L, 0xFF4F9DA8L)
    var color by remember { mutableLongStateOf(existing?.color ?: colors.first()) }
    var glyph by remember { mutableStateOf(existing?.glyph ?: "Altro") }
    val clean = name.trim(); val valid = clean.length in 1..30 && (existing != null || (categories + categories.map { OfflineCategories.label(it) } + "All").none { it.equals(clean, true) })
    AlertDialog(onDismissRequest = onClose, title = { Text(if(existing == null) androidx.compose.ui.res.stringResource(R.string.ui_new_category_f41ff0) else androidx.compose.ui.res.stringResource(R.string.ui_category_appearance_daa269)) }, text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(name, { name = it.take(30) }, enabled = existing == null, label = { Text(androidx.compose.ui.res.stringResource(R.string.ui_name_709a23)) }, singleLine = true)
        Text(androidx.compose.ui.res.stringResource(R.string.ui_color_1d0c83)); colors.chunked(4).forEach { group -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { group.forEach { c -> FilterChip(selected = c == color, onClick = { color = c }, label = { Text("●", color = Color(c.toInt())) }) } } }
        Text(androidx.compose.ui.res.stringResource(R.string.ui_icon_716f63)); OfflineCategories.categories.chunked(2).forEach { group -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { group.forEach { g -> FilterChip(selected = g == glyph, onClick = { glyph = g }, label = { Text(localizedCategory(g)) }, leadingIcon = { Glyph(g, MaterialTheme.colorScheme.primary, Modifier.size(18.dp)) }) } } }
    } }, confirmButton = { Button(enabled = valid, onClick = { onSave(CustomCategory(clean, color, glyph)) }) { Text(androidx.compose.ui.res.stringResource(R.string.save)) } }, dismissButton = { TextButton(onClick = onClose) { Text(androidx.compose.ui.res.stringResource(R.string.cancel)) } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DemoScreen(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val fake = remember { listOf(Expense(1, 170, "TRENITALIA", "Trasporti", false, 0), Expense(2, 519, "UNICOOP", "Spesa", false, 0), Expense(3, 1250, "PRANZO", "Ristoranti", true, 0), Expense(4, 690, "AMAZON", "Shopping", false, 0)) }
    Scaffold(topBar = { TopAppBar(title = { Text("Spese · Demo") }, actions = { TextButton(onClick = onClose) { Text(androidx.compose.ui.res.stringResource(R.string.ui_exit_f83b6f)) } }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(androidx.compose.ui.res.stringResource(R.string.ui_demo_data_no_access_to_the_real_data_1a5548), color = MaterialTheme.colorScheme.primary)
            MonthlyCard(androidx.compose.ui.res.stringResource(R.string.demo_month), fake.sumOf { it.amountCents }, 75000, fake.size)
            PaymentBreakdown(fake)
            SectionHeading(androidx.compose.ui.res.stringResource(R.string.ui_recent_transactions_29da63))
            fake.forEach { ExpenseRow(it) {} }
            CategoryCard(fake.groupBy { it.category }.mapValues { it.value.sumOf { e -> e.amountCents } }.entries.toList(), fake.sumOf { it.amountCents })
        }
    }
}
