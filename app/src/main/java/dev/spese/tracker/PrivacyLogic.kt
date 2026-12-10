package dev.spese.tracker

import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.util.Locale

fun normalizeMerchant(s: String): String = s.uppercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

/** Interprets bank SMS using plain regular expressions: no cloud, no remote AI. */
object SmsParser {
    data class Parsed(val cents: Long, val merchant: String)

    private val ignore = Regex("accredit|bonifico ricevut|stipendio|rimbors|storno|preliev|otp|codice|password", RegexOption.IGNORE_CASE)
    private val spend = Regex("pagament|acquist|addebit|prelev|spesa|transazion|\\bpos\\b|utilizzo carta", RegexOption.IGNORE_CASE)
    private const val NUM = """(\d{1,3}(?:\.\d{3})+(?:,\d{1,2})?|\d+(?:[.,]\d{1,2})?)"""
    private val amountA = Regex("(?:EUR|€|euro)\\s*$NUM(?!\\d|[.,]\\d)", RegexOption.IGNORE_CASE)
    private val amountB = Regex("(?<![\\d.,-])$NUM\\s*(?:EUR|€|euro)", RegexOption.IGNORE_CASE)
    private val explicitAmount = Regex("""\bimporto\s*:\s*$NUM\s*(?:EUR|€|euro)""", RegexOption.IGNORE_CASE)
    private val merchantRx = Regex(
        """(?:\bper\s*:|\bpresso\b\s*:?|c/o\s*:?|\besercente\b\s*:?|@)\s*(.+?)(?=\s*[.;,]?\s*(?:info|saldo|disponibilit[aà]|codice|rif(?:erimento)?|carta)\s*:|\s+(?:il|in data|alle|ore|saldo|disp)\s+\d|[;\r\n]|$)""",
        RegexOption.IGNORE_CASE
    )
    private val declined = Regex("""\b(?:negat[oa]|rifiutat[oa]|non autorizzat[oa]|annullat[oa]|respint[oa]|fallit[oa])\b""", RegexOption.IGNORE_CASE)
    private val suffix = Regex("""\s+(?:con carta|carta|saldo|disp)\b.*$""", RegexOption.IGNORE_CASE)
    fun parse(body: String): Parsed? {
        if (body.length > 8192) return null
        parseEnglish(body)?.let { return it }
        if (!spend.containsMatchIn(body)) return null
        // The Info trailer is not part of the payment (may contain bank contact details).
        val payment = body.substringBeforeInfo()
        if (ignore.containsMatchIn(payment) || declined.containsMatchIn(payment)) return null
        val explicit = explicitAmount.find(payment)
        if (explicit == null && Regex("""\bimporto\s*:""", RegexOption.IGNORE_CASE).containsMatchIn(payment)) return null
        val m = explicit ?: listOfNotNull(amountA.find(payment), amountB.find(payment)).minByOrNull { it.range.first } ?: return null
        val cents = toCents(m.groupValues[1]) ?: return null
        if (cents <= 0) return null
        val raw = merchantRx.find(payment, m.range.last + 1)?.groupValues?.get(1) ?: ""
        val merchant = normalizeMerchant(raw.replace(suffix, "").trim().trimEnd('.', ',', ';')).take(100).trim().ifBlank { "SCONOSCIUTO" }
        return Parsed(cents, merchant)
    }
    // Experimental English EUR-only format: explicit amount and delimited merchant. Other currencies are not guessed.
    private fun parseEnglish(body: String): Parsed? {
        if (!Regex("""\b(?:card purchase|card payment|purchase authorized|card transaction)\b""",RegexOption.IGNORE_CASE).containsMatchIn(body)) return null
        if (Regex("""\b(?:declined|denied|failed|reversed|refund|withdrawal|otp|password|not authorized|unsuccessful)\b""",RegexOption.IGNORE_CASE).containsMatchIn(body)) return null
        val englishNumber = """\d+(?:\.\d{1,2})?"""
        val amount = Regex("""\bamount\s*:\s*(?:EUR\s+($englishNumber)|($englishNumber)\s+EUR)(?![\p{L}\d]|[.,]\d)""",RegexOption.IGNORE_CASE).find(body) ?: return null
        val rawAmount = amount.groupValues.drop(1).firstOrNull { it.isNotBlank() } ?: return null
        val cents = toCents(rawAmount)?.takeIf { it > 0 } ?: return null
        val raw = Regex("""\b(?:merchant|at)\s*:\s*(.+?)(?=\s*[.;,]?\s*(?:info|balance|reference|card)\s*:|[;\r\n]|$)""",RegexOption.IGNORE_CASE).find(body,amount.range.last+1)?.groupValues?.get(1) ?: return null
        return Parsed(cents, normalizeMerchant(raw.trim().trimEnd('.',',',';')).take(100).trim().ifBlank { "SCONOSCIUTO" })
    }
    private fun String.substringBeforeInfo(): String = Regex("""\s*[.;,]?\s*\binfo\s*:""", RegexOption.IGNORE_CASE).find(this)?.let { substring(0, it.range.first) } ?: this

    /** Accepts "12,50", "12.50", "1.234,56", "1.250". */
    fun toCents(s: String): Long? {
        val t = s.trim()
        if (t.length > 24 || !Regex(NUM).matches(t)) return null
        val n = when {
            ',' in t -> t.replace(".", "").replace(',', '.')
            Regex("\\d{1,3}(\\.\\d{3})+").matches(t) -> t.replace(".", "")
            else -> t
        }
        return try {
            n.toBigDecimalOrNull()?.multiply(BigDecimal(100))?.setScale(0, RoundingMode.UNNECESSARY)?.longValueExact()?.takeIf { it in 0L..100_000_000L }
        } catch (_: ArithmeticException) { null }
    }
}

/** SHA-256 identifier that also includes the message timestamp. */
fun smsKey(sender: String, body: String, sentAt: Long): String {
        val data = "${sender.trim().lowercase(Locale.ROOT)}\u0000$sentAt\u0000$body"
        return "v2:" + MessageDigest.getInstance("SHA-256").digest(data.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

fun csvCell(value: String): String = hardenedCsv(value)
