package dev.spese.tracker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private val Light = lightColorScheme(
    primary = Color(0xFF116C59), onPrimary = Color.White,
    primaryContainer = Color(0xFFD4F0E5), onPrimaryContainer = Color(0xFF104B3D),
    secondary = Color(0xFF526B65), secondaryContainer = Color(0xFFE0EEE8),
    onSecondaryContainer = Color(0xFF233F36),
    background = Color(0xFFF4F6F5), onBackground = Color(0xFF182923),
    surface = Color.White, onSurface = Color(0xFF182923),
    surfaceVariant = Color(0xFFE7EEEA), onSurfaceVariant = Color(0xFF50645C),
    outline = Color(0xFF758A81), outlineVariant = Color(0xFFDCE6E0),
    error = Color(0xFFB63F45)
)
private val Dark = darkColorScheme(
    primary = Color(0xFF8CDBBF), onPrimary = Color(0xFF073C2D),
    primaryContainer = Color(0xFF204D40), onPrimaryContainer = Color(0xFFB9F4D9),
    secondary = Color(0xFFACCAC0), secondaryContainer = Color(0xFF293F36),
    onSecondaryContainer = Color(0xFFD6EDE3),
    background = Color(0xFF101A17), onBackground = Color(0xFFE3F0E9),
    surface = Color(0xFF1A2722), onSurface = Color(0xFFE3F0E9),
    surfaceVariant = Color(0xFF283B32), onSurfaceVariant = Color(0xFFB4C7BC),
    outline = Color(0xFF82988C), outlineVariant = Color(0xFF35493D),
    error = Color(0xFFFFB4AB)
)

@Composable
fun SpeseTheme(dark: Boolean = isSystemInDarkTheme(), dynamic: Boolean = true, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dynamic && android.os.Build.VERSION.SDK_INT >= 31) {
            if (dark) dynamicDarkColorScheme(androidx.compose.ui.platform.LocalContext.current) else dynamicLightColorScheme(androidx.compose.ui.platform.LocalContext.current)
        } else if (dark) Dark else Light,
        shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(26.dp)),
        content = content
    )
}

fun Long.money(): String = LedgerCurrency.format(this)

fun categoryColor(category: String): Color = when(category) {
    "Spesa" -> Color(0xFF38966D)
    "Ristoranti" -> Color(0xFFCF8655)
    "Trasporti" -> Color(0xFF548FCB)
    "Casa" -> Color(0xFF8C78C6)
    "Salute" -> Color(0xFFD36F83)
    "Svago" -> Color(0xFFB39739)
    "Shopping" -> Color(0xFF4F9DA8)
    else -> Color(0xFF81928A)
}

// Small vector icons: no extra library.
@Composable
fun Glyph(kind: String, tint: Color, modifier: Modifier = Modifier, description: String? = null) {
    Canvas(modifier.size(24.dp).then(if(description != null) Modifier.semantics { contentDescription = description } else Modifier)) {
        val u = size.minDimension / 24f
        fun p(x: Float, y: Float) = Offset(x*u, y*u)
        fun line(x: Float,y: Float,xx: Float,yy: Float) = drawLine(tint,p(x,y),p(xx,yy),1.7f*u,StrokeCap.Round)
        fun path(vararg points: Pair<Float,Float>, close: Boolean = false) {
            val q = Path(); q.moveTo(points.first().first*u,points.first().second*u)
            points.drop(1).forEach { q.lineTo(it.first*u,it.second*u) }; if(close) q.close()
            drawPath(q,tint,style=Stroke(1.7f*u,cap=StrokeCap.Round))
        }
        fun circle(x:Float,y:Float,r:Float) = drawCircle(tint,r*u,p(x,y),style=Stroke(1.6f*u))
        fun rect(x:Float,y:Float,w:Float,h:Float) = drawRect(tint,p(x,y),Size(w*u,h*u),style=Stroke(1.7f*u))
        when(kind) {
            "Spesa" -> { path(3f to 4f,6f to 4f,8f to 15f,19f to 15f,21f to 7f,7f to 7f); circle(9f,19f,1.3f); circle(18f,19f,1.3f) }
            "Ristoranti" -> { line(5f,3f,5f,9f); line(8f,3f,8f,20f); line(11f,3f,11f,9f); path(5f to 9f,6f to 11f,10f to 11f,11f to 9f); path(18f to 3f,15f to 7f,15f to 12f,19f to 12f,19f to 21f) }
            "Trasporti" -> { path(3f to 11f,6f to 6f,18f to 6f,21f to 11f,21f to 17f,3f to 17f, close=true); line(3f,11f,21f,11f); line(6f,17f,6f,20f); line(18f,17f,18f,20f); circle(7f,14f,0.8f); circle(17f,14f,0.8f) }
            "Casa" -> { path(3f to 11f,12f to 3f,21f to 11f); path(6f to 10f,6f to 21f,18f to 21f,18f to 10f); path(10f to 21f,10f to 14f,14f to 14f,14f to 21f) }
            "Salute" -> { circle(12f,12f,9f); line(12f,7f,12f,17f); line(7f,12f,17f,12f) }
            "Svago" -> { path(5f to 7f,19f to 7f,22f to 16f,19f to 19f,15f to 15f,9f to 15f,5f to 19f,2f to 16f, close=true); line(6f,11f,10f,11f); line(8f,9f,8f,13f); circle(17f,11f,0.8f) }
            "Shopping" -> { rect(5f,8f,14f,13f); path(9f to 10f,9f to 5f,12f to 3f,15f to 5f,15f to 10f) }
            "home" -> { path(3f to 11f,12f to 3f,21f to 11f); path(6f to 10f,6f to 21f,18f to 21f,18f to 10f); path(10f to 21f,10f to 14f,14f to 14f,14f to 21f) }
            "movements" -> { line(4f,7f,20f,7f); path(16f to 3f,20f to 7f,16f to 11f); line(20f,17f,4f,17f); path(8f to 13f,4f to 17f,8f to 21f) }
            "stats" -> { line(4f,20f,21f,20f); rect(5f,12f,3f,6f); rect(11f,7f,3f,11f); rect(17f,3f,3f,15f) }
            "settings" -> { listOf(5f,12f,19f).forEach { line(3f,it,21f,it) }; listOf(7f to 5f,16f to 12f,10f to 19f).forEach { (x,y) -> drawCircle(tint,2.4f*u,p(x,y)) } }
            "sms" -> { path(4f to 4f,20f to 4f,20f to 17f,10f to 17f,4f to 21f,close=true); line(8f,9f,16f,9f); line(8f,13f,14f,13f) }
            "search" -> { circle(10f,10f,6f); line(14.5f,14.5f,20f,20f) }
            "left" -> path(15f to 5f,8f to 12f,15f to 19f)
            "right" -> path(9f to 5f,16f to 12f,9f to 19f)
            "shield" -> { path(12f to 3f,20f to 6f,19f to 15f,12f to 21f,5f to 15f,4f to 6f,close=true); path(8f to 12f,11f to 15f,16f to 9f) }
            "palette" -> { circle(12f,12f,9f); listOf(8f to 8f,15f to 7f,17f to 13f,8f to 15f).forEach { (x,y) -> circle(x,y,1f) } }
            "wallet" -> { rect(3f,6f,18f,13f); rect(14f,10f,7f,5f); circle(17f,12.5f,.5f) }
            "backup" -> { rect(4f,5f,16f,14f); line(4f,10f,20f,10f); path(9f to 14f,12f to 11f,15f to 14f); line(12f,11f,12f,17f) }
            "bell" -> { path(4f to 17f,6f to 14f,6f to 9f,8f to 5f,12f to 4f,16f to 5f,18f to 9f,18f to 14f,20f to 17f,close=true); line(10f,20f,14f,20f) }
            "lock" -> { rect(5f,10f,14f,10f); path(8f to 10f,8f to 5f,12f to 3f,16f to 5f,16f to 10f); line(12f,14f,12f,17f) }
            "info" -> { circle(12f,12f,9f); circle(12f,7f,.5f); line(12f,11f,12f,17f) }
            "add" -> { line(12f,5f,12f,19f); line(5f,12f,19f,12f) }
            "menu" -> { listOf(5f,12f,19f).forEach { drawCircle(tint,1.6f*u,p(12f,it)) } }
            else -> { rect(4f,4f,6f,6f); rect(14f,4f,6f,6f); rect(4f,14f,6f,6f); rect(14f,14f,6f,6f) }
        }
    }
}

@Composable
fun CategoryIcon(category: String, small: Boolean = false) {
    val custom = LocalCustomCategories.current[category]
    val color = custom?.let { Color(it.color.toInt()) } ?: categoryColor(category)
    Box(Modifier.size(if(small) 34.dp else 46.dp).background(color.copy(alpha=.18f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
        Glyph(custom?.glyph ?: category, color, Modifier.size(if(small) 19.dp else 24.dp))
    }
}

@Composable
fun SectionHeading(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        if(subtitle != null) Text(subtitle, style=MaterialTheme.typography.bodySmall, color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun MonthlyCard(month: String, total: Long, budget: Long, count: Int, historical: Boolean = false) {
    val light = MaterialTheme.colorScheme.onPrimaryContainer
    val accent = MaterialTheme.colorScheme.primary
    val warning = MaterialTheme.colorScheme.error
    Card(Modifier.fillMaxWidth(), shape=RoundedCornerShape(28.dp), colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.primaryContainer, contentColor=light)) {
        Box {
            Canvas(Modifier.matchParentSize()) {
                val r = size.width*.48f
                repeat(3) { i -> drawCircle(light.copy(alpha=.055f), radius=r+i*24.dp.toPx(), center=Offset(size.width*1.04f, -size.height*.08f), style=Stroke(1.dp.toPx())) }
            }
            Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement=Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween, verticalAlignment=Alignment.CenterVertically) {
                    Text(androidx.compose.ui.res.stringResource(R.string.ui_this_month_s_spending_af4bea), color=light, style=MaterialTheme.typography.labelMedium, letterSpacing=1.5.sp)
                    Surface(color=light.copy(alpha=.12f), shape=CircleShape) { Text(month, Modifier.padding(horizontal=11.dp,vertical=6.dp), color=light, style=MaterialTheme.typography.labelMedium) }
                }
                Text(total.money(), style=MaterialTheme.typography.displaySmall, fontWeight=FontWeight.Bold, maxLines=1, overflow=TextOverflow.Ellipsis)
                if(budget>0) {
                    val remaining=budget-total
                    val fraction=(total.toFloat()/budget).coerceIn(0f,1f)
                    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) {
                            Text(androidx.compose.ui.res.stringResource(R.string.ui_monthly_budget_f260dd),color=light,style=MaterialTheme.typography.bodySmall)
                            Text(budget.money(),fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.bodyMedium)
                        }
                        LinearProgressIndicator(progress={ fraction }, modifier=Modifier.fillMaxWidth().height(8.dp), color=if(remaining<0) warning else accent, trackColor=light.copy(alpha=.15f), strokeCap=StrokeCap.Round)
                        Text(if(remaining>=0) androidx.compose.ui.res.stringResource(R.string.budget_left, remaining.money()) else androidx.compose.ui.res.stringResource(R.string.budget_over, (-remaining).money()),color=if(remaining>=0) light else warning,style=MaterialTheme.typography.bodySmall)
                    }
                } else if (!historical) Text(androidx.compose.ui.res.stringResource(R.string.ui_set_a_budget_in_settings_2edee9), color=light, style=MaterialTheme.typography.bodySmall)
                Text(androidx.compose.ui.res.stringResource(R.string.month_count, count), color=light, style=MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
fun MetricCard(label: String, value: String, detail: String, modifier: Modifier = Modifier) {
    Card(modifier, colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface), shape=RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(15.dp), verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text(label,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
            Text(detail,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun CategoryCard(categories: List<Map.Entry<String, Long>>, total: Long) {
    val custom = LocalCustomCategories.current
    Card(Modifier.fillMaxWidth(), colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface), shape=RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement=Arrangement.spacedBy(14.dp)) {
            if(total<=0L || categories.isEmpty()) {
                Text(androidx.compose.ui.res.stringResource(R.string.ui_no_expenses_to_analyze_this_month_3612a7), color=MaterialTheme.colorScheme.onSurfaceVariant, style=MaterialTheme.typography.bodyMedium)
            } else {
                Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
                    val chartDescription = androidx.compose.ui.res.stringResource(R.string.chart_description)
                    Canvas(Modifier.size(176.dp).semantics { contentDescription=chartDescription }) {
                        var start = -90f
                        val stroke=20.dp.toPx()
                        categories.forEach { entry ->
                            val sweep=entry.value.toFloat()/total*360f
                            drawArc(custom[entry.key]?.let { Color(it.color.toInt()) } ?: categoryColor(entry.key),start,sweep,false,topLeft=Offset(stroke/2,stroke/2),size=Size(size.width-stroke,size.height-stroke),style=Stroke(stroke))
                            start += sweep
                        }
                    }
                    Column(horizontalAlignment=Alignment.CenterHorizontally) {
                        Text(androidx.compose.ui.res.stringResource(R.string.ui_categories_6ccb60),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${categories.size}",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
                    }
                }
                categories.forEach { (category,amount) ->
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        CategoryIcon(category,true)
                        Column(Modifier.weight(1f)) {
                            Text(localizedCategory(category),style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.Medium)
                            Text(androidx.compose.ui.res.stringResource(R.string.percent_total, (amount.toDouble()/total*100).toInt()),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(amount.money(),fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
fun ExpenseRow(expense: Expense, onClick: () -> Unit) {
    Card(onClick=onClick,modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface),shape=RoundedCornerShape(18.dp)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            CategoryIcon(expense.category)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(localizedMerchant(expense.merchant).lowercase(Locale.getDefault()).replaceFirstChar { it.titlecase(Locale.getDefault()) }, style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis)
                Text("${localizedCategory(expense.category)} · ${paymentLabel(expense.isCash)} · ${if(expense.smsKey == null) androidx.compose.ui.res.stringResource(R.string.manual_source) else if(expense.smsKey.startsWith("ntf:")) androidx.compose.ui.res.stringResource(R.string.source_notification) else "SMS"}",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("−${expense.amountCents.money()}",style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.SemiBold)
        }
    }
}

@Composable
fun SettingsPanel(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
fun EmptyPanel(title: String, detail: String, action: String, onAction: () -> Unit) {
    SettingsPanel {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
fun MonthSelector(label: String, canPrevious: Boolean, canNext: Boolean, previous: () -> Unit, next: () -> Unit) {
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = previous, enabled = canPrevious) { Glyph("left", MaterialTheme.colorScheme.onSurfaceVariant, description = androidx.compose.ui.res.stringResource(R.string.previous_month_description)) }
            Text(label, Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = next, enabled = canNext) { Glyph("right", MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (canNext) 1f else .38f), description = androidx.compose.ui.res.stringResource(R.string.next_month_description)) }
        }
    }
}

@Composable
fun PaymentBreakdown(expenses: List<Expense>) {
    val total = expenses.sumOf { it.amountCents }
    SettingsPanel {
        if (total == 0L) Text(androidx.compose.ui.res.stringResource(R.string.ui_no_expenses_in_this_period_800725), style = MaterialTheme.typography.bodyMedium)
        else listOf("Card" to false, "Cash" to true).forEach { (label, cash) ->
            val amount = expenses.filter { it.isCash == cash }.sumOf { it.amountCents }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(filterLabel(label)); Text(amount.money(), fontWeight = FontWeight.SemiBold) }
            LinearProgressIndicator(progress = { (amount.toDouble() / total).toFloat().coerceIn(0f,1f) }, modifier = Modifier.fillMaxWidth().height(8.dp), color = if(cash) categoryColor("Trasporti") else MaterialTheme.colorScheme.primary, strokeCap = StrokeCap.Round)
        }
    }
}

@Composable
fun BudgetPanel(budget: Long, onSave: (Long) -> Unit) {
    var value by androidx.compose.runtime.remember(budget) { androidx.compose.runtime.mutableStateOf(if (budget == 0L) "" else java.math.BigDecimal.valueOf(budget, 2).toPlainString().replace('.', ',')) }
    val parsed = if (value.isBlank()) 0L else SmsParser.toCents(value)
    SettingsPanel {
        OutlinedTextField(value, { value = it.take(24) }, label = { Text(androidx.compose.ui.res.stringResource(R.string.budget_currency, LedgerCurrency.selected)) }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal), supportingText = { Text(androidx.compose.ui.res.stringResource(R.string.ui_leave_empty_to_turn_it_off_1cac9a)) }, isError = parsed == null || parsed < 0)
        Button(enabled = parsed != null && parsed >= 0, onClick = { parsed?.let(onSave) }, modifier = Modifier.fillMaxWidth()) { Text(androidx.compose.ui.res.stringResource(R.string.ui_save_budget_b5217c)) }

    }
}

@Composable
fun ReminderSetting(reminders: Boolean, onReminders: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) { Text(androidx.compose.ui.res.stringResource(R.string.ui_cash_reminders_629cc7), fontWeight = FontWeight.Medium); Text(androidx.compose.ui.res.stringResource(R.string.ui_1_30_pm_and_8_30_pm_approximate_time_3f9b23), style = MaterialTheme.typography.bodySmall) }
            Switch(checked = reminders, onCheckedChange = onReminders)
        }
}
