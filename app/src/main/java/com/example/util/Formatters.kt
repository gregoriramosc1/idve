package com.example.util

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

object Formatters {
    private val vesSymbols = DecimalFormatSymbols(Locale("es", "VE")).apply {
        groupingSeparator = '.'
        decimalSeparator = ','
    }
    private val vesFormatter = DecimalFormat("#,##0.00", vesSymbols)
    private val rateFormatter = DecimalFormat("#,##0.00", vesSymbols)

    fun formatVes(amount: Double): String = "Bs. ${vesFormatter.format(amount)}"
    fun formatRate(rate: Double): String = "${rateFormatter.format(rate)} Bs."
    fun formatAmount(amount: Double, symbol: String): String =
        if (symbol == "Bs.") formatVes(amount) else "$symbol ${String.format(Locale.US, "%.2f", amount)}"
}
