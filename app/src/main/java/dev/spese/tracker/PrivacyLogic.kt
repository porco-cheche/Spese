package dev.spese.tracker

import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.util.Locale

fun normalizeMerchant(s: String): String = s.uppercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

/** Interprets bank SMS using plain regular expressions: no cloud, no remote AI. */
object SmsParser {
    data class Parsed(val cents: Long, val merchant: String)

    // Cash withdrawals are not card expenses. Cover prelievo/prelevamento/prelevato,
    // not only the old "preliev" stem, which missed "prelevamento".
    private val ignore = Regex(
        "accredit|bonifico ricevut|stipendio|rimbors|storno|preliev|prelevament|prelevat|ritiro contanti|otp|codice|password",
        RegexOption.IGNORE_CASE
    )
    private val spend = Regex("pagament|acquist|addebit|spesa|transazion|\\bpos\\b|utilizzo carta", RegexOption.IGNORE_CASE)

    // Italian amounts: 12,50 / 12.50 / 1.234,56 / 1 234,56 / 1.250.
    // A space is a thousands separator only in complete groups of three digits.
    private const val NUM = """(\d{1,3}(?:[ .]\d{3})+(?:,\d{1,2})?|\d+(?:[.,]\d{1,2})?)"""
    private val amountA = Regex("(?:EUR|€|euro)\\s*$NUM(?!\\d|[.,]\\d)", RegexOption.IGNORE_CASE)
    private val amountB = Regex("(?<![\\d.,-])$NUM\\s*(?:EUR|€|euro)", RegexOption.IGNORE_CASE)

    // Both "Importo: 12,50 EUR" and "Importo: EUR 12,50" are explicit amounts.
    private val explicitAmounts = listOf(
        Regex("""\bimporto\s*:\s*(?:EUR|€|euro)\s*$NUM(?!\d|[.,]\d)""", RegexOption.IGNORE_CASE),
        Regex("""\bimporto\s*:\s*$NUM\s*(?:EUR|€|euro)""", RegexOption.IGNORE_CASE)
    )

    private val merchantRx = Regex(
        """(?:\bper\s*:|\bper\s+(?!(?:il|la|lo|un|una|eur|euro)\b)|\ba favore di\b\s*:?|\bpresso\b\s*:?|c/o\s*:?|\besercente\b\s*:?|@)\s*(.+?)(?=\s*[.;,]?\s*(?:info|codice|rif(?:erimento)?|carta)\s*:|\s*[.;,]?\s*(?:saldo|disponibilit[aà]|balance)\b|\s*,\s*(?:pagamento|importo|addebito|acquisto)\b|\s+(?:EUR|€|euro)\s+\d|\s+\d[\d .]*(?:[.,]\d{1,2})?\s*(?:EUR|€|euro)\b|\s+(?:il|in data|alle|ore|saldo|disp)\s+\d|[;\r\n]|$)""",
        RegexOption.IGNORE_CASE
    )
    private val declined = Regex("""\b(?:negat[oa]|rifiutat[oa]|non autorizzat[oa]|annullat[oa]|respint[oa]|fallit[oa])\b""", RegexOption.IGNORE_CASE)
    private val suffix = Regex("""\s+(?:con carta|carta|saldo|disp)\b.*$""", RegexOption.IGNORE_CASE)

    // Amounts introduced or followed by these labels describe the account/card
    // state, not the payment being reported.
    private val balanceBefore = Regex(
        """\b(?:saldo|disponibilit[aà]|disponibile|balance|plafond|limite carta|credito residuo)\b[^.;,]{0,24}$""",
        RegexOption.IGNORE_CASE
    )
    private val balanceAfter = Regex(
        """^\s*[.;,]?\s*(?:saldo|disponibilit[aà]|disponibile|balance|plafond|limite carta|credito residuo)\b""",
        RegexOption.IGNORE_CASE
    )

    private fun isBalanceAmount(text: String, match: MatchResult): Boolean {
        val before = text.substring(maxOf(0, match.range.first - 48), match.range.first)
        val after = text.substring(match.range.last + 1, minOf(text.length, match.range.last + 49))
        return balanceBefore.containsMatchIn(before) || balanceAfter.containsMatchIn(after)
    }

    private fun paymentAmount(text: String): MatchResult? {
        val explicit = explicitAmounts.firstNotNullOfOrNull { it.find(text) }
        if (explicit != null) return explicit
        if (Regex("""\bimporto\s*:""", RegexOption.IGNORE_CASE).containsMatchIn(text)) return null

        // The same amount can match both EUR-before and EUR-after patterns when
        // both are present; keep the earliest, then the longest match.
        return (amountA.findAll(text) + amountB.findAll(text))
            .filterNot { isBalanceAmount(text, it) }
            .sortedWith(compareBy<MatchResult> { it.range.first }.thenByDescending { it.range.last })
            .firstOrNull()
    }

    fun parse(body: String): Parsed? {
        if (body.length > 8192) return null
        val normalizedBody = body.replace('\u00A0', ' ').replace('\u202F', ' ')
        parseEnglish(normalizedBody)?.let { return it }
        if (!spend.containsMatchIn(normalizedBody)) return null
        // The Info trailer is not part of the payment (may contain bank contact details).
        val payment = normalizedBody.substringBeforeInfo()
        if (ignore.containsMatchIn(payment) || declined.containsMatchIn(payment)) return null

        val match = paymentAmount(payment) ?: return null
        val cents = toCents(match.groupValues[1])?.takeIf { it > 0 } ?: return null

        // Prefer a merchant field after the amount, but support formats that
        // put "presso ESSELUNGA" before the amount.
        val raw = merchantRx.find(payment, match.range.last + 1)?.groupValues?.get(1)
            ?: merchantRx.find(payment)?.takeIf { it.range.first < match.range.first }?.groupValues?.get(1)
            ?: ""
        val merchant = normalizeMerchant(raw.replace(suffix, "").trim().trimEnd('.', ',', ';'))
            .take(100).trim().ifBlank { "SCONOSCIUTO" }
        return Parsed(cents, merchant)
    }

    // Experimental English EUR-only format: explicit amount and delimited merchant. Other currencies are not guessed.
    private fun parseEnglish(body: String): Parsed? {
        if (!Regex("""\b(?:card purchase|card payment|purchase authorized|card transaction)\b""", RegexOption.IGNORE_CASE).containsMatchIn(body)) return null
        if (Regex("""\b(?:declined|denied|failed|reversed|refund|withdrawal|otp|password|not authorized|unsuccessful)\b""", RegexOption.IGNORE_CASE).containsMatchIn(body)) return null
        val englishNumber = """\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?"""
        val amount = Regex("""\bamount\s*:\s*(?:EUR\s+($englishNumber)|($englishNumber)\s+EUR)(?![\p{L}\d]|[.,]\d)""", RegexOption.IGNORE_CASE).find(body) ?: return null
        val rawAmount = amount.groupValues.drop(1).firstOrNull { it.isNotBlank() } ?: return null
        val cents = toCents(rawAmount.replace(",", ""))?.takeIf { it > 0 } ?: return null
        val raw = Regex("""\b(?:merchant|at)\s*:\s*(.+?)(?=\s*[.;,]?\s*(?:info|balance|reference|card)\s*:|[;\r\n]|$)""", RegexOption.IGNORE_CASE)
            .find(body, amount.range.last + 1)?.groupValues?.get(1) ?: return null
        return Parsed(cents, normalizeMerchant(raw.trim().trimEnd('.', ',', ';')).take(100).trim().ifBlank { "SCONOSCIUTO" })
    }

    private fun String.substringBeforeInfo(): String =
        Regex("""\s*[.;,]?\s*\binfo\s*:""", RegexOption.IGNORE_CASE).find(this)?.let { substring(0, it.range.first) } ?: this

    /** Accepts "12,50", "12.50", "1.234,56", "1 234,56", "1.250". */
    fun toCents(s: String): Long? {
        val t = s.trim().replace('\u00A0', ' ').replace('\u202F', ' ')
        if (t.length > 24 || !Regex(NUM).matches(t)) return null
        val compact = t.replace(" ", "")
        val n = when {
            ',' in compact -> compact.replace(".", "").replace(',', '.')
            Regex("""\d{1,3}(\.\d{3})+""").matches(compact) -> compact.replace(".", "")
            else -> compact
        }
        return try {
            n.toBigDecimalOrNull()?.multiply(BigDecimal(100))?.setScale(0, RoundingMode.UNNECESSARY)
                ?.longValueExact()?.takeIf { it in 0L..100_000_000L }
        } catch (_: ArithmeticException) {
            null
        }
    }
}

/** SHA-256 identifier that also includes the message timestamp. */
fun smsKey(sender: String, body: String, sentAt: Long): String {
    val data = "${sender.trim().lowercase(Locale.ROOT)}\u0000$sentAt\u0000$body"
    return "v2:" + MessageDigest.getInstance("SHA-256").digest(data.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

fun csvCell(value: String): String = hardenedCsv(value)
