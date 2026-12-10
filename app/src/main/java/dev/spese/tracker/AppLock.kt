package dev.spese.tracker

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/** UI access control, separate from database encryption. Keystore key is non-exportable. */
object AppLock {
    private const val alias = "spese_pin_verifier_v1"
    private fun prefs(c: Context) = c.getSharedPreferences("app_lock_v1", Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("enabled", false)
    fun biometric(c: Context) = prefs(c).getBoolean("biometric", false)
    fun validPin(pin: String) = pin.matches(Regex("[0-9]{6,12}"))
    fun biometricAvailable(c: Context) = BiometricManager.from(c).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        check(create) { "Missing verifier key" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY).setDigests(KeyProperties.DIGEST_SHA256).build())
        }.generateKey()
    }
    private fun verifier(pin: CharArray, salt: ByteArray, create: Boolean): ByteArray {
        val derived = BackupCrypto.derive(pin, salt)
        return try { Mac.getInstance("HmacSHA256").apply { init(key(create)) }.doFinal(derived) }
        finally { derived.fill(0) }
    }
    @Synchronized fun configure(c: Context, pin: CharArray, bio: Boolean) {
        require(pin.size in 6..12 && pin.all { it in '0'..'9' })
        require(!bio || biometricAvailable(c))
        val salt=BackupCrypto.random(16); val v=verifier(pin,salt,true)
        try { check(prefs(c).edit().putBoolean("enabled",true).putBoolean("biometric",bio)
            .putString("salt",Base64.encodeToString(salt,Base64.NO_WRAP)).putString("verifier",Base64.encodeToString(v,Base64.NO_WRAP))
            .putInt("attempts",0).putLong("retry",0).putLong("elapsed_retry",0).commit()) }
        finally { v.fill(0) }
        Widgets.lockChanged(c)
    }
    @Synchronized fun disable(c: Context) { check(prefs(c).edit().clear().commit()); Widgets.lockChanged(c) }
    @Synchronized fun remaining(c: Context): Long {
        val p=prefs(c)
        val wall=(p.getLong("retry",0)-System.currentTimeMillis()).coerceIn(0,300_000)
        val monotonic=(p.getLong("elapsed_retry",0)-android.os.SystemClock.elapsedRealtime()).coerceIn(0,300_000)
        return maxOf(wall,monotonic)
    }
    @Synchronized fun verify(c: Context, pin: CharArray): Boolean {
        if(!enabled(c) || remaining(c)>0 || pin.size !in 6..12 || pin.any { it !in '0'..'9' }) return false
        val p=prefs(c)
        val salt=Base64.decode(p.getString("salt", ""),Base64.NO_WRAP)
        val expected=Base64.decode(p.getString("verifier", ""),Base64.NO_WRAP)
        val v=verifier(pin,salt,false)
        val ok=try { salt.size==16 && expected.size==32 && MessageDigest.isEqual(v,expected) } finally { v.fill(0);expected.fill(0) }
        val count=if(ok) 0 else (p.getInt("attempts",0)+1).coerceAtMost(30)
        val delay=if(count<5) 0L else (5_000L shl (count-5).coerceAtMost(6)).coerceAtMost(300_000L)
        check(p.edit().putInt("attempts",count).putLong("retry",if(delay==0L)0L else System.currentTimeMillis()+delay)
            .putLong("elapsed_retry",if(delay==0L)0L else android.os.SystemClock.elapsedRealtime()+delay).commit())
        return ok
    }
    fun prompt(activity: FragmentActivity, success: () -> Unit, error: (String) -> Unit): BiometricPrompt {
        val prompt=BiometricPrompt(activity,ContextCompat.getMainExecutor(activity),object:BiometricPrompt.AuthenticationCallback(){
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { if(enabled(activity) && biometric(activity)) success() }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { error(errString.toString()) }
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(activity.getString(R.string.unlock_app)).setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG).setNegativeButtonText(activity.getString(R.string.use_pin)).build())
        return prompt
    }
}

@Composable
fun LockScreen(activity: FragmentActivity, unlocked: () -> Unit) {
    var pin by remember { mutableStateOf("") }; var error by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    var prompt by remember { mutableStateOf<BiometricPrompt?>(null) }
    val scope=rememberCoroutineScope()
    val latest by rememberUpdatedState(unlocked)
    // Discard results from authentication started before the activity stopped.
    var authEpoch by remember { mutableIntStateOf(0) }
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                authEpoch++
                prompt?.cancelAuthentication(); prompt=null
                pin=""; error=""
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose {
            authEpoch++
            activity.lifecycle.removeObserver(observer)
            prompt?.cancelAuthentication(); pin=""
        }
    }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
        Text(androidx.compose.ui.res.stringResource(R.string.app_locked),style=MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(pin,{pin=it.filter { c->c in '0'..'9' }.take(12)},enabled=!busy,label={Text(androidx.compose.ui.res.stringResource(R.string.app_pin))},singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword))
        Button(enabled=AppLock.validPin(pin) && !busy,onClick={
            val chars=pin.toCharArray();pin="";error="";busy=true
            val epoch=++authEpoch
            prompt?.cancelAuthentication(); prompt=null
            scope.launch { try {
                val ok=withContext(Dispatchers.IO){ AppLock.verify(activity,chars) }
                if(epoch==authEpoch) { if(ok) latest() else error=activity.getString(R.string.pin_rejected) }
            } catch(e:kotlinx.coroutines.CancellationException){throw e} catch(_:Exception){if(epoch==authEpoch) error=activity.getString(R.string.auth_error)} finally{chars.fill('\u0000');busy=false} }
        }){
            if(busy) {
                CircularProgressIndicator(Modifier.size(18.dp), color=MaterialTheme.colorScheme.onSurfaceVariant, strokeWidth=2.dp)
                Spacer(Modifier.width(10.dp))
                Text(androidx.compose.ui.res.stringResource(R.string.auth_verifying))
            } else Text(androidx.compose.ui.res.stringResource(R.string.unlock_app))
        }
        if(AppLock.biometric(activity) && AppLock.biometricAvailable(activity)) OutlinedButton(enabled=!busy,onClick={
            val epoch=++authEpoch
            prompt?.cancelAuthentication()
            error=""
            prompt=AppLock.prompt(activity,{if(epoch==authEpoch && !busy) latest()},{if(epoch==authEpoch) error=it})
        }){Text(androidx.compose.ui.res.stringResource(R.string.unlock_biometrics))}
        if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
        Text(androidx.compose.ui.res.stringResource(R.string.pin_help),style=MaterialTheme.typography.bodySmall)
    }
}
