package dev.spese.tracker

import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

internal enum class SettingsSection(@StringRes val title: Int, @StringRes val detail: Int, val glyph: String, val keywords: List<Int> = emptyList()) {
    ROOT(R.string.ui_settings_c7f73b, R.string.ui_control_and_privacy_3bcbfc, "settings"),
    GENERAL(R.string.settings_general, R.string.settings_general_detail, "settings", listOf(R.string.currency, R.string.language)),
    APPEARANCE(R.string.ui_appearance_41def7, R.string.settings_appearance_detail, "palette", listOf(R.string.ui_material_you_colors_57184f)),
    SECURITY(R.string.settings_security, R.string.settings_security_detail, "shield", listOf(R.string.app_lock, R.string.biometrics, R.string.change_pin, R.string.ui_screen_protection_3fe56b)),
    TRANSACTIONS(R.string.ui_transactions_1e3281, R.string.settings_transactions_detail, "movements", listOf(R.string.ui_authorized_senders_212e4d, R.string.ui_hybrid_mode_wikidata_ec122f, R.string.ui_re_analyze_existing_transactions_fa872e, R.string.import_sms_90)),
    BUDGET(R.string.settings_budget, R.string.settings_budget_detail, "wallet", listOf(R.string.ui_custom_categories_b79e37, R.string.settings_cash_wallet)),
    BACKUP(R.string.settings_backup, R.string.settings_backup_detail, "backup", listOf(R.string.create_backup, R.string.restore_backup, R.string.export_excel, R.string.export_csv)),
    NOTIFICATIONS(R.string.settings_notifications, R.string.settings_notifications_detail, "bell", listOf(R.string.ui_cash_reminders_629cc7, R.string.ui_hide_amounts_3ef4a4, R.string.ui_hide_merchants_ef2d15)),
    PRIVACY(R.string.settings_privacy, R.string.settings_privacy_detail, "lock", listOf(R.string.settings_permissions, R.string.ui_open_demo_mode_fake_data_52ab35)),
    ABOUT(R.string.settings_about, R.string.settings_about_detail, "info", listOf(R.string.app_name));
}

@Composable internal fun SettingsMenu(query: String, change: (String) -> Unit, open: (SettingsSection) -> Unit) {
    val ctx = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(query, { change(it.take(100)) }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, label = { Text(stringResource(R.string.settings_search)) },
            leadingIcon = { Glyph("search", MaterialTheme.colorScheme.onSurfaceVariant) },
            trailingIcon = { if (query.isNotEmpty()) TextButton(onClick = { change("") }) { Text(stringResource(R.string.settings_clear)) } })
        if (query.isBlank()) Card(onClick = { open(SettingsSection.SECURITY) }, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Glyph("shield", MaterialTheme.colorScheme.onPrimaryContainer)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.storage_encrypted), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.storage_scope), style = MaterialTheme.typography.bodySmall)
                }
                Glyph("right", MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        val matches = SettingsSection.entries.filter { section ->
            section != SettingsSection.ROOT && (query.isBlank() || (listOf(section.title, section.detail) + section.keywords).any { ctx.getString(it).contains(query.trim(), ignoreCase = true) })
        }
        if (matches.isEmpty()) Text(stringResource(R.string.settings_no_results))
        matches.forEach { section ->
            Card(onClick = { open(section) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) { Glyph(section.glyph, MaterialTheme.colorScheme.onSecondaryContainer) }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(stringResource(section.title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(section.detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Glyph("right", MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable internal fun SettingsSectionHeader(section: SettingsSection, back: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = back) { Glyph("left", MaterialTheme.colorScheme.primary); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.ui_settings_c7f73b)) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) { Glyph(section.glyph, MaterialTheme.colorScheme.onPrimaryContainer) }
            }
            Column(Modifier.weight(1f)) { SectionHeading(stringResource(section.title), stringResource(section.detail)) }
        }
    }
}

@Composable internal fun SettingsToolButton(@StringRes label: Int, section: String) {
    val ctx = LocalContext.current
    OutlinedButton(onClick = { ctx.startActivity(Intent(ctx, DataToolsActivity::class.java).putExtra("section", section)) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(label)) }
}

@Composable internal fun SecurityOverview(lockEnabled: Boolean) {
    Text(stringResource(R.string.storage_encrypted), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Text(stringResource(R.string.storage_scope), style = MaterialTheme.typography.bodySmall)
    HorizontalDivider()
    Text(stringResource(R.string.storage_key_status))
    Text(stringResource(if (lockEnabled) R.string.lock_on else R.string.lock_off))
    Text(stringResource(R.string.storage_background_limit), style = MaterialTheme.typography.bodySmall)
}

@Composable internal fun StorageGate(state: StorageState) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.Start) {
        if (state == StorageState.LOADING) {
            CircularProgressIndicator(); Spacer(Modifier.height(16.dp)); Text(stringResource(R.string.storage_opening))
        } else {
            Text(stringResource(if (state == StorageState.LEGACY) R.string.storage_legacy_title else R.string.storage_error_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(if (state == StorageState.LEGACY) R.string.storage_legacy_detail else R.string.storage_error_detail))
            if (state == StorageState.LEGACY) {
                Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = { ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) }) { Text(stringResource(R.string.settings_permissions)) }
            }
        }
    }
}

@Composable internal fun SettingsAbout() {
    SettingsPanel {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
        Text("0.6.0-beta.3", style = MaterialTheme.typography.titleMedium)
        Text("GPL-3.0")
        Text(stringResource(R.string.settings_sqlcipher_notice), style = MaterialTheme.typography.bodySmall)
        val ctx = LocalContext.current
        var showLicense by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        OutlinedButton(onClick = { showLicense = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings_licenses)) }
        if (showLicense) AlertDialog(onDismissRequest = { showLicense = false }, title = { Text("SQLCipher") }, text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(ctx.assets.open("sqlcipher-license.txt").bufferedReader().use { it.readText() }, style = MaterialTheme.typography.bodySmall) } }, confirmButton = { TextButton(onClick = { showLicense = false }) { Text(stringResource(R.string.back)) } })
        OutlinedButton(onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/porco-cheche/Spese"))) } }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings_source)) }
        OutlinedButton(onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/porco-cheche/Spese/issues"))) } }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings_report)) }
    }
}
