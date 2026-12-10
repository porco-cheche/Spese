package dev.spese.tracker

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.provider.DocumentsContract
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlin.coroutines.coroutineContext

private enum class DataAction { XLSX, CSV, BACKUP, RESTORE, FOLDER, BACKUP_FOLDER }
private data class DataRequest(val action:DataAction,val uri:Uri,val names:Boolean,val notes:Boolean,val summary:Boolean)

/** Separate, non-exported activity: authenticate before selecting a destination and again before writing/restore. */
class DataToolsActivity : FragmentActivity() {
    private val section by lazy { intent.getStringExtra("section") ?: "all" }
    private var unlocked by mutableStateOf(false)
    private var active by mutableStateOf(false)
    private var securityAction by mutableStateOf("")
    private var pending by mutableStateOf<DataRequest?>(null)
    private var launched:DataAction?=null
    private var flags=Triple(true,false,true)
    private var folderUri by mutableStateOf<Uri?>(null)
    private fun prefs()=getSharedPreferences("backup_destination",Context.MODE_PRIVATE)
    private val picker=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){ result->
        val action=launched;launched=null
        val uri=result.data?.data
        if(result.resultCode==RESULT_OK && action!=null && uri!=null && uri.scheme=="content") {
            if(action==DataAction.FOLDER){
                try {
                    val f=result.data?.flags ?: 0
                    val take=f and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    check(take and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0)
                    contentResolver.takePersistableUriPermission(uri,take)
                    val old=folderUri;check(prefs().edit().putString("uri",uri.toString()).commit());folderUri=uri
                    if(old!=null && old!=uri) runCatching { val p=contentResolver.persistedUriPermissions.firstOrNull{it.uri==old};if(p!=null)contentResolver.releasePersistableUriPermission(old,(if(p.isReadPermission)Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or (if(p.isWritePermission)Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)) }
                }catch(_:Exception){ android.widget.Toast.makeText(this,R.string.folder_error,android.widget.Toast.LENGTH_LONG).show() }
            } else pending=DataRequest(action,uri,flags.first,flags.second,flags.third)
            if(AppLock.enabled(this)) unlocked=false
        }
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(null)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        unlocked=!AppLock.enabled(this)
        folderUri=prefs().getString("uri",null)?.let(Uri::parse)?.takeIf{u->contentResolver.persistedUriPermissions.any{it.uri==u && it.isWritePermission}}
        setContent {
            val dark=when(Prefs.theme(this)){"Light"->false;"Dark"->true;else->isSystemInDarkTheme()}
            SpeseTheme(dark,Prefs.dynamic(this)){Surface(Modifier.fillMaxSize()){
                val storage by (application as SpeseApp).storage.collectAsState()
                if(storage != StorageState.READY) StorageGate(storage)
                else if(!unlocked) LockScreen(this){if(active)unlocked=true}
                else Tools()
            }}
        }
    }
    override fun onStart(){super.onStart();active=true;if(!AppLock.enabled(this))unlocked=true}
    override fun onStop(){active=false;if(AppLock.enabled(this))unlocked=false;super.onStop()}
    private fun select(action:DataAction,names:Boolean=true,notes:Boolean=false,summary:Boolean=true){
        if(!active || !unlocked)return
        flags=Triple(names,notes,summary);launched=action
        val intent=when(action){
            DataAction.RESTORE->Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="*/*";putExtra(Intent.EXTRA_LOCAL_ONLY,true)}
            DataAction.FOLDER->Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply{addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);putExtra(Intent.EXTRA_LOCAL_ONLY,true)}
            else->Intent(Intent.ACTION_CREATE_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);putExtra(Intent.EXTRA_LOCAL_ONLY,true);type=when(action){DataAction.XLSX->"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";DataAction.CSV->"text/csv";else->"application/octet-stream"};putExtra(Intent.EXTRA_TITLE,"Spese-${LocalDate.now()}."+when(action){DataAction.XLSX->"xlsx";DataAction.CSV->"csv";else->"stbackup"})}
        }
        try{picker.launch(intent)}catch(_:Exception){launched=null;android.widget.Toast.makeText(this,R.string.folder_error,android.widget.Toast.LENGTH_LONG).show()}
    }
    @Composable private fun Tools(){
        val scope=rememberCoroutineScope()
        var currency by remember{mutableStateOf(Prefs.currency(this@DataToolsActivity))}
        var names by remember{mutableStateOf(true)};var notes by remember{mutableStateOf(false)};var summary by remember{mutableStateOf(true)}
        var pinDialog by remember{mutableStateOf(false)};var disableDialog by remember{mutableStateOf(false)}
        var busy by remember{mutableStateOf(false)};var message by remember{mutableStateOf("")}
        var protectionEnabled by remember{mutableStateOf(AppLock.enabled(this@DataToolsActivity))}
        var confirmPlain by remember{mutableStateOf<DataAction?>(null)}
        LaunchedEffect(securityAction) { when(securityAction){ "pin" -> pinDialog=true; "disable" -> disableDialog=true };securityAction="" }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            TextButton(onClick={finish()}){Text(stringResource(R.string.back))}
            Text(stringResource(when(section){"security"->R.string.settings_security;"general"->R.string.settings_general;"export"->R.string.export_data;"backup"->R.string.backup_restore;else->R.string.security_data}),style=MaterialTheme.typography.headlineMedium)
            if(section == "all" || section == "security") {
            Text(stringResource(R.string.app_lock),style=MaterialTheme.typography.titleLarge)
            Text(stringResource(if(protectionEnabled)R.string.lock_on else R.string.lock_off))
            Text(stringResource(R.string.lock_limit),style=MaterialTheme.typography.bodySmall)
            OutlinedButton(enabled=!busy,onClick={if(protectionEnabled){securityAction="pin";unlocked=false}else pinDialog=true},modifier=Modifier.fillMaxWidth()){Text(stringResource(if(protectionEnabled)R.string.change_pin else R.string.set_pin))}
            if(protectionEnabled)TextButton(enabled=!busy,onClick={securityAction="disable";unlocked=false}){Text(stringResource(R.string.disable_lock))}
            }
            if(section == "all" || section == "general") {
            Text(stringResource(R.string.currency),style=MaterialTheme.typography.titleLarge)
            CurrencyPicker(currency){ c->Prefs.setCurrency(this@DataToolsActivity,c);currency=c;Widgets.lockChanged(this@DataToolsActivity) }
            Text(stringResource(R.string.currency_help),style=MaterialTheme.typography.bodySmall)
            if(Build.VERSION.SDK_INT>=33) OutlinedButton(onClick={openLanguageSettings(this@DataToolsActivity)},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.language))}
            }
            if(section == "all" || section == "export") {
            Text(stringResource(R.string.export_data),style=MaterialTheme.typography.titleLarge)
            SettingSwitch(stringResource(R.string.include_merchants),stringResource(R.string.export_option),names){names=it}
            SettingSwitch(stringResource(R.string.include_notes),stringResource(R.string.export_option),notes){notes=it}
            SettingSwitch(stringResource(R.string.include_summary),stringResource(R.string.excel_only),summary){summary=it}
            Text(stringResource(R.string.plain_warning),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
            Button(enabled=!busy,onClick={confirmPlain=DataAction.XLSX},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.export_excel))}
            OutlinedButton(enabled=!busy,onClick={confirmPlain=DataAction.CSV},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.export_csv))}
            }
            if(section == "all" || section == "backup") {
            Text(stringResource(R.string.backup_restore),style=MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.backup_help),style=MaterialTheme.typography.bodySmall)
            OutlinedButton(enabled=!busy,onClick={select(DataAction.FOLDER)},modifier=Modifier.fillMaxWidth()){Text(stringResource(if(folderUri==null)R.string.choose_folder else R.string.change_folder))}
            if(folderUri!=null){Text(stringResource(R.string.folder_selected));TextButton(enabled=!busy,onClick={val old=folderUri;folderUri=null;prefs().edit().remove("uri").apply();if(old!=null)runCatching{val perm=contentResolver.persistedUriPermissions.firstOrNull{it.uri==old};if(perm!=null)contentResolver.releasePersistableUriPermission(old,(if(perm.isReadPermission)Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or (if(perm.isWritePermission)Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0))}}){Text(stringResource(R.string.forget_folder))}}
            Button(enabled=!busy,onClick={val folder=folderUri;if(folder!=null){pending=DataRequest(DataAction.BACKUP_FOLDER,folder,true,true,true);if(AppLock.enabled(this@DataToolsActivity))unlocked=false}else select(DataAction.BACKUP)},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.create_backup))}
            OutlinedButton(enabled=!busy,onClick={select(DataAction.RESTORE)},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.restore_backup))}
            }
            if(busy) CircularProgressIndicator()
            if(message.isNotEmpty()) Text(message)
        }
        confirmPlain?.let { action->AlertDialog(onDismissRequest={confirmPlain=null},title={Text(stringResource(R.string.unencrypted))},text={Text(stringResource(R.string.plain_warning))},confirmButton={Button(onClick={confirmPlain=null;select(action,names,notes,summary)}){Text(stringResource(R.string.continue_label))}},dismissButton={TextButton(onClick={confirmPlain=null}){Text(stringResource(R.string.cancel))}}) }
        if(disableDialog)AlertDialog(onDismissRequest={disableDialog=false},title={Text(stringResource(R.string.disable_lock))},text={Text(stringResource(R.string.disable_warning))},confirmButton={Button(onClick={disableDialog=false;try{AppLock.disable(this@DataToolsActivity);protectionEnabled=false;Widgets.lockChanged(this@DataToolsActivity)}catch(_:Exception){message=getString(R.string.auth_error)}}){Text(stringResource(R.string.disable_lock))}},dismissButton={TextButton(onClick={disableDialog=false}){Text(stringResource(R.string.cancel))}})
        if(pinDialog) PinSetup(this@DataToolsActivity,{pinDialog=false}) { pin,bio->
            pinDialog=false;busy=true
            scope.launch{try{withContext(Dispatchers.IO){AppLock.configure(this@DataToolsActivity,pin,bio)};protectionEnabled=true;Widgets.lockChanged(this@DataToolsActivity);unlocked=false}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){message=getString(R.string.auth_error)}finally{pin.fill('\u0000');busy=false}}
        }
        pending?.let{req->
            if(!busy) OperationDialog(req.action,{pending=null}){password->
                pending=null;busy=true
                scope.launch {
                    var data:ByteArray?=null;var plain:ByteArray?=null;var budgetsRestored=true
                    try {
                        withContext(Dispatchers.IO){
                            if(req.action==DataAction.RESTORE){
                                val encrypted=contentResolver.openInputStream(req.uri)?.use{input->val out=ByteArrayOutputStream();val b=ByteArray(8192);while(true){coroutineContext.ensureActive();val count=input.read(b);if(count<0)break;require(out.size()+count<=BackupCrypto.maxPlain+56);out.write(b,0,count)};out.toByteArray()}?:error("No input")
                                try{plain=BackupCrypto.decrypt(encrypted,password);val snap=BackupData.decode(plain!!);coroutineContext.ensureActive();budgetsRestored=BackupData.restore(this@DataToolsActivity,snap)}finally{encrypted.fill(0)}
                            }else{
                                val snap=BackupData.snapshot(this@DataToolsActivity)
                                data=when(req.action){DataAction.XLSX->BackupData.excel(snap,req.names,req.notes,req.summary);DataAction.CSV->BackupData.csv(snap,req.names,req.notes);else->{plain=BackupData.encode(snap);BackupCrypto.encrypt(plain!!,password)}}
                                coroutineContext.ensureActive()
                                val uri=if(req.action==DataAction.BACKUP_FOLDER){val dir=DocumentsContract.buildDocumentUriUsingTree(req.uri,DocumentsContract.getTreeDocumentId(req.uri));DocumentsContract.createDocument(contentResolver,dir,"application/octet-stream","Spese-${LocalDate.now()}-${System.currentTimeMillis()}.stbackup")?:error("Create failed")}else req.uri
                                contentResolver.openOutputStream(uri,"wt")?.use{it.write(data!!)}?:error("No output")
                            }
                        }
                        message=getString(if(req.action==DataAction.RESTORE) (if(budgetsRestored) R.string.restore_success else R.string.restore_budget_warning) else R.string.export_success)
                    }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){message=getString(if(req.action==DataAction.RESTORE)R.string.restore_failed else R.string.export_failed)}finally{password.fill('\u0000');data?.fill(0);plain?.fill(0);busy=false}
                }
            }
        }
    }
}

@Composable private fun PinSetup(activity:FragmentActivity,close:()->Unit,save:(CharArray,Boolean)->Unit){
    var pin by remember{mutableStateOf("")};var confirm by remember{mutableStateOf("")};var bio by remember{mutableStateOf(AppLock.biometricAvailable(activity))}
    AlertDialog(onDismissRequest=close,title={Text(stringResource(R.string.set_pin))},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text(stringResource(R.string.pin_help));OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(12)},label={Text(stringResource(R.string.app_pin))},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),singleLine=true)
        OutlinedTextField(confirm,{confirm=it.filter{c->c in '0'..'9'}.take(12)},label={Text(stringResource(R.string.confirm_pin))},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),singleLine=true)
        if(AppLock.biometricAvailable(activity))SettingSwitch(stringResource(R.string.biometrics),stringResource(R.string.strong_biometrics),bio){bio=it}
    }},confirmButton={Button(enabled=AppLock.validPin(pin)&&pin==confirm,onClick={val chars=pin.toCharArray();pin="";confirm="";save(chars,bio)}){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick=close){Text(stringResource(R.string.cancel))}})
}

@Composable private fun OperationDialog(action:DataAction,close:()->Unit,run:(CharArray)->Unit){
    val encrypted=action in listOf(DataAction.BACKUP,DataAction.BACKUP_FOLDER,DataAction.RESTORE)
    var password by remember{mutableStateOf("")};var confirm by remember{mutableStateOf("")}
    AlertDialog(onDismissRequest=close,title={Text(stringResource(if(action==DataAction.RESTORE)R.string.restore_backup else if(encrypted)R.string.create_backup else R.string.unencrypted))},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text(stringResource(if(action==DataAction.RESTORE)R.string.restore_warning else if(encrypted)R.string.password_help else R.string.plain_warning))
        if(encrypted){OutlinedTextField(password,{password=it.take(256)},label={Text(stringResource(R.string.backup_password))},singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
            if(action!=DataAction.RESTORE)OutlinedTextField(confirm,{confirm=it.take(256)},label={Text(stringResource(R.string.confirm_password))},singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))}
    }},confirmButton={Button(enabled=!encrypted||(password.length>=12&&(action==DataAction.RESTORE||password==confirm)),onClick={val chars=password.toCharArray();password="";confirm="";run(chars)}){Text(stringResource(R.string.continue_label))}},dismissButton={TextButton(onClick=close){Text(stringResource(R.string.cancel))}})
}

@Composable fun CurrencyPicker(selected:String,change:(String)->Unit){
    var open by remember{mutableStateOf(false)}
    Box{OutlinedButton(onClick={open=true},modifier=Modifier.fillMaxWidth()){Text(selected+" · "+java.util.Currency.getInstance(selected).getDisplayName())};DropdownMenu(expanded=open,onDismissRequest={open=false}){LedgerCurrency.supported.forEach{code->DropdownMenuItem(text={Text(code+" · "+java.util.Currency.getInstance(code).getDisplayName())},onClick={change(code);open=false})}}}
}
private fun openLanguageSettings(c:Context){if(Build.VERSION.SDK_INT>=33)runCatching{c.startActivity(Intent(android.provider.Settings.ACTION_APP_LOCALE_SETTINGS,Uri.parse("package:${c.packageName}")))}}

@Composable fun WelcomeScreen(activity:FragmentActivity,done:()->Unit){
    var code by remember{mutableStateOf(Prefs.currency(activity))}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
        Text(stringResource(R.string.app_name),style=MaterialTheme.typography.headlineLarge)
        Text(stringResource(R.string.welcome),style=MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.welcome_help))
        if(Build.VERSION.SDK_INT>=33)OutlinedButton(onClick={openLanguageSettings(activity)},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.language))}
        Text(stringResource(R.string.currency),style=MaterialTheme.typography.titleLarge)
        CurrencyPicker(code){code=it;Prefs.setCurrency(activity,it)}
        Text(stringResource(R.string.currency_help),style=MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick={activity.startActivity(Intent(activity,DataToolsActivity::class.java).putExtra("section", "security"))},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.settings_security))}
        Text(stringResource(R.string.welcome_privacy),style=MaterialTheme.typography.bodySmall)
        Button(onClick={done()},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.continue_label))}
    }
}
