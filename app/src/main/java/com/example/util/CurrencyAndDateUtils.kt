package com.example.util

import com.example.model.FinancialSummary
import com.example.model.FinancialTransaction
import com.example.model.MonthlyBreakdown
import com.example.model.TransactionType
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

private val ptBrLocale = Locale("pt", "BR")

fun formatBrl(cents: Long, includeSign: Boolean = false): String {
    val formatter = NumberFormat.getCurrencyInstance(ptBrLocale)
    val absValue = abs(cents) / 100.0
    val formatted = formatter.format(absValue)
    return when {
        cents < 0 -> "-$formatted"
        includeSign && cents > 0 -> "+$formatted"
        else -> formatted
    }
}

fun formatCompactBrl(cents: Long): String {
    val reais = cents / 100.0
    return if (abs(reais) >= 1000.0) {
        String.format(ptBrLocale, "R$ %.1fk", reais / 1000.0)
    } else {
        String.format(ptBrLocale, "R$ %.0f", reais)
    }
}

fun parseBrlInputToCents(input: String): Long? {
    val cleaned = input.trim()
        .replace("R$", "")
        .replace(" ", "")
    if (cleaned.isEmpty()) return null

    // Handle Brazilian format ("1.250,50") vs dot-decimal ("1250.50")
    val normalized = when {
        cleaned.contains(",") && cleaned.contains(".") -> {
            cleaned.replace(".", "").replace(",", ".")
        }
        cleaned.contains(",") -> {
            cleaned.replace(",", ".")
        }
        else -> cleaned
    }
    val value = normalized.toDoubleOrNull() ?: return null
    if (value <= 0.0) return null
    return (value * 100.0).roundToLong()
}

fun monthKeyFromMillis(millis: Long): String {
    val formatter = SimpleDateFormat("yyyy-MM", Locale.US)
    return formatter.format(Date(millis))
}

fun currentMonthKey(): String = monthKeyFromMillis(System.currentTimeMillis())

fun formatShortMonthLabel(monthKey: String): String {
    return try {
        val parser = SimpleDateFormat("yyyy-MM", Locale.US)
        val date = parser.parse(monthKey) ?: return monthKey
        val fmt = SimpleDateFormat("MMM/yy", ptBrLocale)
        fmt.format(date).replace(".", "").replaceFirstChar { it.uppercase() }
    } catch (_: Exception) {
        monthKey
    }
}

fun formatFullMonthLabel(monthKey: String): String {
    return try {
        val parser = SimpleDateFormat("yyyy-MM", Locale.US)
        val date = parser.parse(monthKey) ?: return monthKey
        val fmt = SimpleDateFormat("MMMM yyyy", ptBrLocale)
        fmt.format(date).replaceFirstChar { it.uppercase() }
    } catch (_: Exception) {
        monthKey
    }
}

fun formatShortDate(millis: Long): String {
    if (millis <= 0L) return ""
    val fmt = SimpleDateFormat("dd MMM", ptBrLocale)
    return fmt.format(Date(millis)).replace(".", "")
}

fun millisForMonthAndDayOffset(monthOffset: Int = 0, dayOfMonth: Int? = null): Long {
    val cal = Calendar.getInstance()
    cal.add(Calendar.MONTH, monthOffset)
    if (dayOfMonth != null) {
        val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        cal.set(Calendar.DAY_OF_MONTH, dayOfMonth.coerceIn(1, maxDay))
    }
    return cal.timeInMillis
}

fun parseDateIsoOrFallback(dateIso: String?, fallbackMillis: Long = System.currentTimeMillis()): Long {
    if (dateIso.isNullOrBlank()) return fallbackMillis
    return try {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        fmt.isLenient = false
        fmt.parse(dateIso.trim())?.time ?: fallbackMillis
    } catch (_: Exception) {
        fallbackMillis
    }
}

fun computeFinancialSummary(
    allTransactions: List<FinancialTransaction>,
    selectedMonthKey: String? = null
): FinancialSummary {
    val groupedByMonth = allTransactions
        .filter { it.monthKey.matches(Regex("^[0-9]{4}-(0[1-9]|1[0-2])$")) }
        .groupBy { it.monthKey }

    val sortedMonthKeys = groupedByMonth.keys.sorted()

    val monthlySeries = sortedMonthKeys.map { month ->
        val items = groupedByMonth[month].orEmpty()
        var sales = 0L
        var purchases = 0L
        var expenses = 0L
        for (tx in items) {
            when (tx.transactionType()) {
                TransactionType.SALE -> sales += tx.amountCents
                TransactionType.PURCHASE -> purchases += tx.amountCents
                TransactionType.EXPENSE -> expenses += tx.amountCents
            }
        }
        MonthlyBreakdown(
            monthKey = month,
            label = formatShortMonthLabel(month),
            salesCents = sales,
            purchasesCents = purchases,
            expensesCents = expenses
        )
    }

    val activeMonths = monthlySeries.size.coerceAtLeast(1)
    val totalAllSales = monthlySeries.sumOf { it.salesCents }
    val totalAllPurchases = monthlySeries.sumOf { it.purchasesCents }
    val totalAllExpenses = monthlySeries.sumOf { it.expensesCents }
    val totalAllOutflow = totalAllPurchases + totalAllExpenses
    val totalAllProfit = totalAllSales - totalAllOutflow

    val periodTransactions = if (selectedMonthKey == null) {
        allTransactions
    } else {
        allTransactions.filter { it.monthKey == selectedMonthKey }
    }

    var periodSales = 0L
    var periodPurchases = 0L
    var periodExpenses = 0L
    for (tx in periodTransactions) {
        when (tx.transactionType()) {
            TransactionType.SALE -> periodSales += tx.amountCents
            TransactionType.PURCHASE -> periodPurchases += tx.amountCents
            TransactionType.EXPENSE -> periodExpenses += tx.amountCents
        }
    }
    val periodNetProfit = periodSales - (periodPurchases + periodExpenses)
    val marginPercent = if (periodSales > 0L) {
        (periodNetProfit.toDouble() / periodSales.toDouble()) * 100.0
    } else {
        0.0
    }

    return FinancialSummary(
        periodSalesCents = periodSales,
        periodPurchasesCents = periodPurchases,
        periodExpensesCents = periodExpenses,
        periodNetProfitCents = periodNetProfit,
        profitMarginPercent = marginPercent,
        activeMonthsCount = if (monthlySeries.isEmpty()) 0 else monthlySeries.size,
        avgMonthlySalesCents = if (monthlySeries.isEmpty()) 0L else totalAllSales / activeMonths,
        avgMonthlyPurchasesCents = if (monthlySeries.isEmpty()) 0L else totalAllPurchases / activeMonths,
        avgMonthlyExpensesCents = if (monthlySeries.isEmpty()) 0L else totalAllExpenses / activeMonths,
        avgMonthlyOutflowCents = if (monthlySeries.isEmpty()) 0L else totalAllOutflow / activeMonths,
        avgMonthlyProfitCents = if (monthlySeries.isEmpty()) 0L else totalAllProfit / activeMonths,
        availableMonths = sortedMonthKeys.reversed(),
        monthlySeries = monthlySeries
    )
}
