package dev.spese.tracker

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/** Foreground only; fixed hosts, no redirects, no payload logging, bounded response. */
object OnlineLookup {
    enum class Status { MATCH, UNKNOWN, UNAVAILABLE, DISABLED, LIMIT }
    data class Result(val status: Status, val category: String? = null)
    private val mutex = Mutex()
    private val lock = Any()
    private var active: HttpsURLConnection? = null
    private var generation = 0L
    private var foreground = false
    fun isForeground() = synchronized(lock) { foreground }
    fun setForeground(value: Boolean) {
        synchronized(lock) {
            foreground = value
            if (!value) { generation++; active?.disconnect() }
        }
    }
    fun disable(ctx: Context) {
        synchronized(lock) {
            Prefs.setOnline(ctx, false)
            generation++
            active?.disconnect()
        }
    }
    private fun encoded(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun request(ctx: Context, url: String, token: Long, headers: Map<String, String> = emptyMap(), body: String? = null): JSONObject {
        val target = URL(url)
        require(target.protocol == "https" && target.host in setOf("www.wikidata.org", "places.googleapis.com") && target.port == -1)
        val connection = target.openConnection() as HttpsURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        connection.useCaches = false
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "SpeseTracker/0.4.0 (Android personal expense tracker; user-initiated merchant lookup)")
        headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
        try {
            synchronized(lock) {
                if (!foreground || !Prefs.online(ctx) || generation != token) throw CancellationException("Online disabled")
                active = connection
            }
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            if (connection.responseCode != 200) error("Provider unavailable")
            val deadline = android.os.SystemClock.elapsedRealtime() + 15000L
            val bytes = java.io.ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(4096)
                while (true) {
                    if (android.os.SystemClock.elapsedRealtime() > deadline) error("Response timeout")
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (bytes.size() + count > 256 * 1024) error("Response too large")
                    bytes.write(buffer, 0, count)
                }
            }
            synchronized(lock) { if (!foreground || !Prefs.online(ctx) || generation != token) throw CancellationException("Online disabled") }
            return JSONObject(bytes.toString("UTF-8"))
        } finally {
            synchronized(lock) { if (active === connection) active = null }
            connection.disconnect()
        }
    }
    private suspend fun lookup(ctx: Context, merchant: String, operation: (String, Long) -> String?): Result = mutex.withLock {
        val query = OnlineRules.queryFor(merchant) ?: return@withLock Result(Status.UNKNOWN)
        if (!Prefs.online(ctx) || !isForeground()) return@withLock Result(Status.DISABLED)
        val token = synchronized(lock) { generation }
        // Serial requests; rate limit shared with the optional Google provider.
        delay(1100)
        withContext(Dispatchers.IO) {
            if (!Prefs.online(ctx) || synchronized(lock) { !foreground || generation != token }) return@withContext Result(Status.DISABLED)
            if (!Prefs.reserveRequest(ctx)) return@withContext Result(Status.LIMIT)
            try {
                val category = operation(query, token)
                if (category == null) Result(Status.UNKNOWN) else Result(Status.MATCH, category)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { Result(Status.UNAVAILABLE) }
        }
    }
    suspend fun wikidata(ctx: Context, merchant: String): Result = lookup(ctx, merchant) { query, token ->
        val json = request(ctx, "https://www.wikidata.org/w/api.php?action=wbsearchentities&format=json&language=it&uselang=it&type=item&limit=8&maxlag=5&search=${encoded(query)}", token)
        if (json.has("error")) error("Wikidata error")
        val array = json.getJSONArray("search")
        val candidates = (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            OnlineRules.Candidate(item.optString("label"), OnlineRules.wikiCategory(item.optString("description")))
        }
        OnlineRules.choose(query, candidates)
    }
    /** Optional explicit search. Key stays in memory; no Google response is cached or stored. */
    suspend fun google(ctx: Context, merchant: String, key: String): Result {
        if (!key.matches(Regex("[A-Za-z0-9_-]{20,150}"))) return Result(Status.UNAVAILABLE)
        return lookup(ctx, merchant) { query, token ->
            val signatures = if (Build.VERSION.SDK_INT >= 28) {
                ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
            } else {
                @Suppress("DEPRECATION")
                ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNATURES).signatures
            }
            val signature = signatures?.singleOrNull() ?: error("Signing certificate unavailable")
            val fingerprint = MessageDigest.getInstance("SHA-1").digest(signature.toByteArray()).joinToString("") { "%02X".format(it.toInt() and 255) }
            val json = request(ctx, "https://places.googleapis.com/v1/places:searchText", token, mapOf(
                "X-Goog-Api-Key" to key, "X-Goog-FieldMask" to "places.displayName,places.primaryType",
                "X-Android-Package" to ctx.packageName, "X-Android-Cert" to fingerprint
            ), JSONObject().put("textQuery", query).put("languageCode", "it").put("regionCode", "IT").put("pageSize", 5).toString())
            val array = json.optJSONArray("places")
            val candidates = (0 until (array?.length() ?: 0)).mapNotNull { i ->
                val item = array?.optJSONObject(i) ?: return@mapNotNull null
                OnlineRules.Candidate(item.optJSONObject("displayName")?.optString("text") ?: "", OnlineRules.googleCategory(item.optString("primaryType")))
            }
            OnlineRules.choose(query, candidates)
        }
    }
}
