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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.*

val LocalCustomCategories = compositionLocalOf<Map<String, CustomCategory>> { emptyMap() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseEditor(dao: ExpenseDao, categories: List<String>, existing: Expense?, initialCash: Boolean,
                  onClose: () -> Unit, onDelete: (() -> Unit)?, onGoogle: (() -> Unit)?, onSave: (Expense, Boolean) -> Unit) {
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
    var saved by remember { mutableStateOf(false) }
    val normalized = normalizeMerchant(merchant).take(100).ifBlank { if(cash) "CONTANTI" else "CARTA" }
    var suggested by remember(normalized) { mutableStateOf("Altro") }
    LaunchedEffect(normalized) { suggested = Categorizer.categorize(normalized, dao) }
    val cents = SmsParser.toCents(amount)?.takeIf { it > 0 }
    val picked = cat ?: suggested
    BackHandler { onClose() }
    Scaffold(topBar = { TopAppBar(title = { Text(if(existing == null) "New expense" else "Edit expense") }, navigationIcon = { TextButton(onClick = onClose) { Text("Back") } }) }, bottomBar = {
        Surface(tonalElevation = 2.dp) { Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            Button(enabled = cents != null && !saved, onClick = {
                val value = cents ?: return@Button
                saved = true
                val timestamp = if(existing != null && date == originalDate) existing.timestamp else if(date == LocalDate.now()) System.currentTimeMillis() else date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
                onSave(Expense(id = existing?.id ?: 0L, amountCents = value, merchant = normalized, category = picked, isCash = cash, timestamp = timestamp, smsKey = existing?.smsKey, categoryLocked = cat != null, merchantLocked = existing != null, lookupEligible = false, note = note.trim(), manualEdited = existing != null), learn && cat != null)
            }, modifier = Modifier.fillMaxWidth()) { Text(if(existing == null) "Save expense" else "Save changes") }
        } }
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            OutlinedTextField(amount, { amount = it.take(24) }, label = { Text("Amount (€)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Payment method", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(true, false).forEach { method ->
                FilterChip(selected = cash == method, onClick = { cash = method }, label = { Text(if(method) "Cash" else "Card") }, modifier = Modifier.weight(1f))
            } }
            OutlinedTextField(merchant, { merchant = it.take(100) }, label = { Text("Merchant or description") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Category", style = MaterialTheme.typography.titleMedium)
            FilterChip(selected = cat == null, onClick = { cat = null }, label = { Text("Automatic · ${OfflineCategories.label(suggested)}") })
            categories.chunked(2).forEach { pair -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { c -> Card(onClick = { cat = c }, modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = if(picked == c) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { CategoryIcon(c, true); Text(OfflineCategories.label(c), Modifier.weight(1f)); if(picked == c) Text("✓") }
                } }; if(pair.size == 1) Spacer(Modifier.weight(1f))
            } }
            if(cat != null && OfflineCategories.canLearn(normalized)) SettingSwitch("Remember category", "For future payments with the same name", learn) { learn = it }
            OutlinedButton(onClick = { datePicker = true }, modifier = Modifier.fillMaxWidth()) { Text("Date: ${date.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd"))}") }
            OutlinedTextField(note, { note = it.take(500) }, label = { Text("Personal notes (stored locally only)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            if(existing?.smsKey != null) Text("Source: SMS · the original identifier is kept.", style = MaterialTheme.typography.bodySmall)
            onGoogle?.let { OutlinedButton(onClick = it) { Text("Look up with Google Places") } }
            onDelete?.let { TextButton(onClick = it) { Text("Delete transaction", color = MaterialTheme.colorScheme.error) } }
        }
    }
    if(datePicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest = { datePicker = false }, confirmButton = { TextButton(onClick = { state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().coerceAtMost(LocalDate.now()) }; datePicker = false }) { Text("OK") } }, dismissButton = { TextButton(onClick = { datePicker = false }) { Text("Cancel") } }) { DatePicker(state) }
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
    AlertDialog(onDismissRequest = onClose, title = { Text(if(initial) "Opening balance" else "Cash change") }, text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if(initial) "Enter the cash you have now. The balance accounts for expenses recorded from this moment on." else "A withdrawal or adjustment is not counted as a purchase. Record any expenses separately.")
        if(!initial) Row { FilterChip(!subtract, { subtract = false }, label = { Text("Add") }); Spacer(Modifier.width(8.dp)); FilterChip(subtract, { subtract = true }, label = { Text("Subtract") }) }
        OutlinedTextField(amount, { amount = it.take(24) }, label = { Text("Amount (€)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
        if(!initial) OutlinedTextField(label, { label = it.take(100) }, label = { Text("Reason") }, singleLine = true)
    } }, confirmButton = { Button(enabled = cents != null, onClick = { cents?.let { onSave(if(subtract) -it else it, if(initial) "Opening balance" else label.trim().ifBlank { "Cash adjustment" }) } }) { Text("Save") } }, dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } })
}

@Composable
fun CustomCategoryDialog(existing: CustomCategory?, categories: List<String>, onClose: () -> Unit, onSave: (CustomCategory) -> Unit) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    val colors = listOf(0xFF38966DL, 0xFFCF8655L, 0xFF548FCBL, 0xFF8C78C6L, 0xFFD36F83L, 0xFFB39739L, 0xFF4F9DA8L)
    var color by remember { mutableLongStateOf(existing?.color ?: colors.first()) }
    var glyph by remember { mutableStateOf(existing?.glyph ?: "Altro") }
    val clean = name.trim(); val valid = clean.length in 1..30 && (existing != null || (categories + categories.map { OfflineCategories.label(it) } + "All").none { it.equals(clean, true) })
    AlertDialog(onDismissRequest = onClose, title = { Text(if(existing == null) "New category" else "Category appearance") }, text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(name, { name = it.take(30) }, enabled = existing == null, label = { Text("Name") }, singleLine = true)
        Text("Color"); colors.chunked(4).forEach { group -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { group.forEach { c -> FilterChip(selected = c == color, onClick = { color = c }, label = { Text("●", color = Color(c.toInt())) }) } } }
        Text("Icon"); OfflineCategories.categories.chunked(2).forEach { group -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { group.forEach { g -> FilterChip(selected = g == glyph, onClick = { glyph = g }, label = { Text(OfflineCategories.label(g)) }, leadingIcon = { Glyph(g, MaterialTheme.colorScheme.primary, Modifier.size(18.dp)) }) } } }
    } }, confirmButton = { Button(enabled = valid, onClick = { onSave(CustomCategory(clean, color, glyph)) }) { Text("Save") } }, dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DemoScreen(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val fake = remember { listOf(Expense(1, 170, "TRENITALIA", "Trasporti", false, 0), Expense(2, 519, "UNICOOP", "Spesa", false, 0), Expense(3, 1250, "PRANZO", "Ristoranti", true, 0), Expense(4, 690, "AMAZON", "Shopping", false, 0)) }
    Scaffold(topBar = { TopAppBar(title = { Text("SpeseTracker · Demo") }, actions = { TextButton(onClick = onClose) { Text("Exit") } }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Demo data · no access to the real database", color = MaterialTheme.colorScheme.primary)
            MonthlyCard("Sample month", fake.sumOf { it.amountCents }, 75000, fake.size)
            PaymentBreakdown(fake)
            SectionHeading("Recent transactions")
            fake.forEach { ExpenseRow(it) {} }
            CategoryCard(fake.groupBy { it.category }.mapValues { it.value.sumOf { e -> e.amountCents } }.entries.toList(), fake.sumOf { it.amountCents })
        }
    }
}
