package dev.spese.tracker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Optional, local SMS setup. Permissions are requested only after an explicit action. */
@Composable
fun WelcomeScreen(activity: FragmentActivity, step: Int, onStep: (Int) -> Unit, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf(Prefs.currency(activity)) }
    var senders by remember { mutableStateOf(Prefs.sendersRaw(activity)) }
    var busy by remember { mutableStateOf(false) }
    var restoreBusy by remember { mutableStateOf(false) }
    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    var result by remember { mutableStateOf("") }
    fun granted(permission: String) = activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    var readGranted by remember { mutableStateOf(granted(Manifest.permission.READ_SMS)) }
    var receiveGranted by remember { mutableStateOf(granted(Manifest.permission.RECEIVE_SMS)) }

    fun importExisting() {
        readGranted = granted(Manifest.permission.READ_SMS)
        receiveGranted = granted(Manifest.permission.RECEIVE_SMS)
        if (!readGranted) {
            result = activity.getString(R.string.msg_sms_read_permission_not_granted)
            return
        }
        if (busy) return
        if (Prefs.senders(activity).isEmpty()) {
            result = activity.getString(R.string.msg_save_at_least_one_bank_sender_first)
            return
        }
        busy = true
        result = ""
        scope.launch {
            try {
                val imported = withContext(Dispatchers.IO) { Ingest.importInbox(activity.applicationContext) }
                result = activity.getString(R.string.import_result, imported.added, imported.recovered)
                Widgets.refresh(activity)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                result = activity.getString(R.string.msg_import_failed_check_the_sms_permissions)
            } finally {
                busy = false
            }
        }
    }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        importExisting()
    }
    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { picked ->
        val uri = picked.data?.data
        if (picked.resultCode == android.app.Activity.RESULT_OK && uri != null && uri.scheme == "content") {
            result = ""
            restoreUri = uri
        }
    }
    fun restoreBackup(uri: Uri, password: CharArray) {
        if (restoreBusy) { password.fill('\u0000'); return }
        restoreBusy = true
        result = ""
        scope.launch {
            try {
                val restored = BackupData.restoreEncrypted(activity.applicationContext, uri, password)
                // Show the restored ledger straight away. Senders and
                // preferences come back with a v3 backup, but no PIN,
                // biometrics or permission consents: access and Android
                // permissions never change here.
                restored.currency?.let { Prefs.setCurrency(activity, it) }
                Widgets.refresh(activity)
                done()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                result = activity.getString(R.string.restore_failed)
            } finally {
                password.fill('\u0000')
                restoreBusy = false
            }
        }
    }
    val hasSenders = senders.split(',').any { it.isNotBlank() }
    BackHandler(step > 0) { if (!busy && !restoreBusy) onStep(step - 1) }

    key(step) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.onboarding_step, step + 1), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LinearProgressIndicator(progress = { (step + 1) / 3f }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            when (step) {
                0 -> {
                    Glyph("sms", MaterialTheme.colorScheme.primary, Modifier.size(56.dp))
                    Text(stringResource(R.string.welcome), style = MaterialTheme.typography.headlineLarge)
                    Text(stringResource(R.string.onboarding_intro), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.onboarding_manual), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider()
                    Text(stringResource(R.string.currency), style = MaterialTheme.typography.titleMedium)
                    CurrencyPicker(code, enabled = !restoreBusy) { code = it; Prefs.setCurrency(activity, it) }
                    if (Build.VERSION.SDK_INT >= 33) {
                        OutlinedButton(enabled = !restoreBusy, onClick = { openLanguageSettings(activity) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.language))
                        }
                    }
                    Button(enabled = !restoreBusy, onClick = { result = ""; onStep(1) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.onboarding_setup_sms))
                    }
                    HorizontalDivider()
                    Text(stringResource(R.string.onboarding_restore_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.onboarding_restore_detail), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(enabled = !busy && !restoreBusy, onClick = {
                        result = ""
                        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                            putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                        }
                        try { restorePicker.launch(intent) } catch (_: Exception) {
                            result = activity.getString(R.string.restore_failed)
                        }
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.restore_backup))
                    }
                    if (restoreBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (result.isNotEmpty()) Text(result, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                1 -> {
                    Glyph("sms", MaterialTheme.colorScheme.primary, Modifier.size(56.dp))
                    Text(stringResource(R.string.onboarding_sms_title), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(R.string.onboarding_sms_intro))
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.onboarding_sms_privacy), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.onboarding_sms_permissions), style = MaterialTheme.typography.bodySmall)
                            Text(stringResource(R.string.onboarding_sms_eur), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    OutlinedTextField(
                        value = senders,
                        onValueChange = { senders = it.take(500); result = "" },
                        enabled = !busy,
                        label = { Text(stringResource(R.string.ui_authorized_senders_212e4d)) },
                        supportingText = { Text(stringResource(R.string.onboarding_sender_help)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(enabled = hasSenders && !busy, onClick = {
                        Prefs.setSenders(activity, senders.trim())
                        val missing = listOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS).filterNot { granted(it) }
                        if (missing.isEmpty()) importExisting() else permissions.launch(missing.toTypedArray())
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (busy) R.string.importing_sms else R.string.onboarding_enable_import))
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (readGranted || receiveGranted || result.isNotEmpty()) {
                        Text(stringResource(if (readGranted) R.string.onboarding_read_on else R.string.onboarding_read_off), style = MaterialTheme.typography.bodySmall)
                        Text(stringResource(if (receiveGranted) R.string.onboarding_receive_on else R.string.onboarding_receive_off), style = MaterialTheme.typography.bodySmall)
                    }
                    if (result.isNotEmpty()) Text(result, style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.ui_a_sender_name_does_not_prove_a_messa_7a3cec), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(enabled = !busy, onClick = { onStep(2) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (result.isNotEmpty() || (hasSenders && receiveGranted)) R.string.continue_label else R.string.onboarding_skip_sms))
                    }
                }
                else -> {
                    Glyph("shield", MaterialTheme.colorScheme.primary, Modifier.size(56.dp))
                    Text(stringResource(R.string.onboarding_security_title), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(R.string.storage_scope))
                    Text(stringResource(R.string.onboarding_security_intro), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = {
                        activity.startActivity(Intent(activity, DataToolsActivity::class.java).putExtra("section", "security"))
                    }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.app_lock)) }
                    Button(onClick = done, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.onboarding_start)) }
                }
            }
            if (step > 0) TextButton(enabled = !busy && !restoreBusy, onClick = { onStep(step - 1) }) { Text(stringResource(R.string.back)) }
        }
    }
    restoreUri?.let { uri ->
        if (!restoreBusy) OperationDialog(DataAction.RESTORE, { restoreUri = null }) { password ->
            restoreUri = null
            restoreBackup(uri, password)
        }
    }
}
