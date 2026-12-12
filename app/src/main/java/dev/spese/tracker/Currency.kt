package dev.spese.tracker

import java.util.Currency
import java.util.Locale
import java.text.NumberFormat
import java.math.BigDecimal

/** Only two-decimal ledgers are supported. Currency never changes an existing row. */
object LedgerCurrency {
    val supported = Currency.getAvailableCurrencies().filter { it.defaultFractionDigits == 2 }.map { it.currencyCode }.sorted()
    @Volatile var selected = "EUR"
    fun valid(code: String) = code in supported
    fun format(cents: Long, code: String = selected, locale: Locale = Locale.getDefault()): String =
        NumberFormat.getCurrencyInstance(locale).apply { currency = Currency.getInstance(code); minimumFractionDigits = 2; maximumFractionDigits = 2 }.format(BigDecimal.valueOf(cents,2))
}
