package dev.spese.tracker

import android.content.Context
import android.os.Build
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
import android.security.keystore.KeyPermanentlyInvalidatedException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/** UI access control, separate from database encryption. Keystore key is non-exportable. */
object AppLock {
    enum class State { DISABLED, ENABLED, CORRUPT }

    private const val alias = "spese_pin_verifier_v1"
    private const val biometricAlias = "spese_biometric_signing_v1"
    private fun prefs(c: Context) = c.getSharedPreferences("app_lock_v1", Context.MODE_PRIVATE)

    // A separate marker records that a lock was configured. If the verifier
    // preferences are later deleted or corrupted, the app stays locked instead
    // of silently opening. The marker is backfilled for locks created before
    // The marker is written when the lock is configured and removed only by an authenticated disable().
    private fun markerPrefs(c: Context) = c.getSharedPreferences("app_lock_marker_v1", Context.MODE_PRIVATE)

    private fun keyExists(name: String = alias): Boolean = try {
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.containsAlias(name)
    } catch (_: Exception) {
        false
    }

    fun state(c: Context): State {
        val p = prefs(c)
        val salt = p.getString("salt", null)
        val verifier = p.getString("verifier", null)
        val hasVerifier = !salt.isNullOrBlank() && !verifier.isNullOrBlank()
        val declared = p.getBoolean("enabled", false) || markerPrefs(c).getBoolean("enabled", false)
        if (!declared && !hasVerifier) return State.DISABLED
        if (!hasVerifier || !keyExists()) return State.CORRUPT
        val valid = try {
            Base64.decode(salt, Base64.NO_WRAP).size == 16 &&
                Base64.decode(verifier, Base64.NO_WRAP).size == 32
        } catch (_: IllegalArgumentException) {
            false
        }
        return if (valid) State.ENABLED else State.CORRUPT
    }

    /** Fail closed: a corrupt lock is still a lock. */
    fun enabled(c: Context) = state(c) != State.DISABLED
    fun corrupt(c: Context) = state(c) == State.CORRUPT
    fun biometricDesired(c: Context) = state(c) == State.ENABLED && prefs(c).getBoolean("biometric", false)
    private fun biometricBound(c: Context) = prefs(c).getBoolean("biometric_bound", false)
    fun biometricGate(c: Context): BiometricGate = biometricGateDecision(
        lockEnabled = state(c) == State.ENABLED,
        desired = prefs(c).getBoolean("biometric", false),
        bound = biometricBound(c),
        keyPresent = keyExists(biometricAlias),
        available = biometricAvailable(c)
    )
    /** Only a CryptoObject-bound key may unlock; legacy callback-only opt-ins must re-register. */
    fun biometric(c: Context) = biometricGate(c) == BiometricGate.READY
    fun biometricNeedsReactivation(c: Context) = biometricGate(c) == BiometricGate.NEEDS_REACTIVATION

    private fun deleteBiometricKey() {
        try {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(biometricAlias)
        } catch (_: Exception) {
            // PIN unlock remains available; a stale entry is replaced on re-registration.
        }
    }

    /**
     * Creates a fresh auth-per-use signing key. Android invalidates it when a
     * new biometric is enrolled, so a fingerprint added later by someone who
     * knows the device unlock cannot sign the unlock challenge.
     */
    @Suppress("DEPRECATION") // pre-API-30 auth-per-use setting
    private fun createBiometricKey() {
        deleteBiometricKey()
        val builder = KeyGenParameterSpec.Builder(
            biometricAlias,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
        )
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= 30) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
            initialize(builder.build())
        }.generateKeyPair()
        check(keyExists(biometricAlias)) { "Biometric key was not created" }
    }

    @Synchronized private fun markBiometricNeedsReactivation(c: Context) {
        prefs(c).edit().putBoolean("biometric_bound", false).commit()
    }

    @Synchronized fun backfillMarker(c: Context) {
        if (state(c) == State.ENABLED && !markerPrefs(c).getBoolean("enabled", false)) {
            markerPrefs(c).edit().putBoolean("enabled", true).commit()
        }
    }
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
        // Create/replace the bound key before publishing the new verifier. If
        // this fails, the previous PIN remains usable and biometric unlock
        // falls back to reactivation instead of callback-only trust.
        if (bio) createBiometricKey() else deleteBiometricKey()
        val salt=BackupCrypto.random(16); val v=verifier(pin,salt,true)
        try { check(prefs(c).edit().putBoolean("enabled",true).putBoolean("biometric",bio).putBoolean("biometric_bound",bio)
            .putString("salt",Base64.encodeToString(salt,Base64.NO_WRAP)).putString("verifier",Base64.encodeToString(v,Base64.NO_WRAP))
            .putInt("attempts",0).putLong("retry",0).putLong("elapsed_retry",0).commit())
            check(markerPrefs(c).edit().putBoolean("enabled",true).commit()) }
        finally { v.fill(0) }
        Widgets.lockChanged(c)
    }
    @Synchronized fun disable(c: Context) {
        check(state(c) != State.CORRUPT) { "App lock data is corrupt" }
        // Remove the marker first: if the process dies mid-disable, the intact
        // verifier still keeps the app locked rather than opening it.
        check(markerPrefs(c).edit().clear().commit())
        check(prefs(c).edit().clear().commit())
        try {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
        } catch (_: Exception) {
            // The verifier is gone, so the lock is disabled even if the unused
            // Keystore entry could not be removed.
        }
        deleteBiometricKey()
        Widgets.lockChanged(c)
    }
    @Synchronized fun remaining(c: Context): Long {
        val p=prefs(c)
        val wall=(p.getLong("retry",0)-System.currentTimeMillis()).coerceIn(0,300_000)
        val monotonic=(p.getLong("elapsed_retry",0)-android.os.SystemClock.elapsedRealtime()).coerceIn(0,300_000)
        return maxOf(wall,monotonic)
    }
    @Synchronized fun verify(c: Context, pin: CharArray): Boolean {
        if(state(c) != State.ENABLED || remaining(c)>0 || pin.size !in 6..12 || pin.any { it !in '0'..'9' }) return false
        val p=prefs(c)
        val salt=try { Base64.decode(p.getString("salt", ""),Base64.NO_WRAP) } catch (_: IllegalArgumentException) { return false }
        val expected=try { Base64.decode(p.getString("verifier", ""),Base64.NO_WRAP) } catch (_: IllegalArgumentException) { return false }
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
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                // The callback alone is never enough: the authenticated
                // CryptoObject must sign this attempt's random challenge and
                // the signature must verify against the Keystore certificate.
                val verified = try {
                    val signature = result.cryptoObject?.signature ?: throw IllegalStateException("Missing CryptoObject")
                    val challenge = pendingChallenge ?: throw IllegalStateException("Missing challenge")
                    signature.update(challenge)
                    val signed = signature.sign()
                    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                    val publicKey = store.getCertificate(biometricAlias)?.publicKey ?: throw IllegalStateException("Missing public key")
                    Signature.getInstance("SHA256withECDSA").apply {
                        initVerify(publicKey); update(challenge)
                    }.verify(signed)
                } catch (_: KeyPermanentlyInvalidatedException) {
                    markBiometricNeedsReactivation(activity); false
                } catch (_: Exception) {
                    false
                } finally {
                    pendingChallenge?.fill(0); pendingChallenge = null
                }
                if (verified && enabled(activity) && biometric(activity)) success()
                else error(activity.getString(R.string.biometric_reactivate))
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                pendingChallenge?.fill(0); pendingChallenge = null
                error(errString.toString())
            }
        })
        try {
            check(biometric(activity)) { "Biometric unlock is not bound" }
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val privateKey = store.getKey(biometricAlias, null) as? PrivateKey
                ?: throw IllegalStateException("Missing biometric key")
            val signature = Signature.getInstance("SHA256withECDSA").apply { initSign(privateKey) }
            pendingChallenge?.fill(0)
            pendingChallenge = BackupCrypto.random(32)
            prompt.authenticate(
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle(activity.getString(R.string.unlock_app))
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                    .setNegativeButtonText(activity.getString(R.string.use_pin))
                    .build(),
                BiometricPrompt.CryptoObject(signature)
            )
        } catch (_: KeyPermanentlyInvalidatedException) {
            // New biometric enrollment (or a changed biometric set) killed
            // the key by design. PIN still works; biometrics must be set up
            // again from Security settings.
            markBiometricNeedsReactivation(activity)
            error(activity.getString(R.string.biometric_reactivate))
        } catch (_: Exception) {
            if (biometricDesired(activity)) markBiometricNeedsReactivation(activity)
            error(activity.getString(R.string.biometric_reactivate))
        }
        return prompt
    }
    @Volatile private var pendingChallenge: ByteArray? = null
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
        if (AppLock.corrupt(activity)) {
            Text(androidx.compose.ui.res.stringResource(R.string.lock_corrupt_title),style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(8.dp))
            Text(androidx.compose.ui.res.stringResource(R.string.lock_corrupt_detail),style=MaterialTheme.typography.bodyMedium)
            return@Column
        }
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
        if(AppLock.biometricNeedsReactivation(activity)) Text(androidx.compose.ui.res.stringResource(R.string.biometric_reactivate),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        if(AppLock.biometric(activity)) OutlinedButton(enabled=!busy,onClick={
            val epoch=++authEpoch
            prompt?.cancelAuthentication()
            error=""
            prompt=AppLock.prompt(activity,{if(epoch==authEpoch && !busy) latest()},{if(epoch==authEpoch) error=it})
        }){Text(androidx.compose.ui.res.stringResource(R.string.unlock_biometrics))}
        if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
        Text(androidx.compose.ui.res.stringResource(R.string.pin_help),style=MaterialTheme.typography.bodySmall)
    }
}
