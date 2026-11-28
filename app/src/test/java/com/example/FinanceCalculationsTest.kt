package com.example

import com.example.model.FinancialTransaction
import com.example.model.TransactionType
import com.example.util.computeFinancialSummary
import com.example.util.parseBrlInputToCents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FinanceCalculationsTest {

    @Test
    fun parseBrlInput_handlesBrazilianAndDecimalFormats() {
        assertEquals(15000L, parseBrlInputToCents("150"))
        assertEquals(15050L, parseBrlInputToCents("150,50"))
        assertEquals(125075L, parseBrlInputToCents("R$ 1.250,75"))
        assertEquals(4250L, parseBrlInputToCents("42.50"))
        assertNull(parseBrlInputToCents("0"))
        assertNull(parseBrlInputToCents("-10"))
    }

    @Test
    fun computeSummary_calculatesTotalsProfitAndMonthlyAverages() {
        val txs = listOf(
            // Month 2026-10: Sales 1000.00, Purchases 300.00, Expenses 100.00 -> Profit 600.00
            FinancialTransaction(
                id = "1",
                type = TransactionType.SALE.name,
                title = "Vendas Outubro",
                amountCents = 100_000L,
                monthKey = "2026-10",
                occurredAtMillis = 1L
            ),
            FinancialTransaction(
                id = "2",
                type = TransactionType.PURCHASE.name,
                title = "Estoque Outubro",
                amountCents = 30_000L,
                monthKey = "2026-10",
                occurredAtMillis = 2L
            ),
            FinancialTransaction(
                id = "3",
                type = TransactionType.EXPENSE.name,
                title = "Frete Outubro",
                amountCents = 10_000L,
                monthKey = "2026-10",
                occurredAtMillis = 3L
            ),
            // Month 2026-11: Sales 2000.00, Purchases 600.00, Expenses 200.00 -> Profit 1200.00
            FinancialTransaction(
                id = "4",
                type = TransactionType.SALE.name,
                title = "Vendas Novembro",
                amountCents = 200_000L,
                monthKey = "2026-11",
                occurredAtMillis = 4L
            ),
            FinancialTransaction(
                id = "5",
                type = TransactionType.PURCHASE.name,
                title = "Estoque Novembro",
                amountCents = 60_000L,
                monthKey = "2026-11",
                occurredAtMillis = 5L
            ),
            FinancialTransaction(
                id = "6",
                type = TransactionType.EXPENSE.name,
                title = "Aluguel Novembro",
                amountCents = 20_000L,
                monthKey = "2026-11",
                occurredAtMillis = 6L
            )
        )

        val overall = computeFinancialSummary(txs, selectedMonthKey = null)
        assertEquals(2, overall.activeMonthsCount)
        assertEquals(300_000L, overall.periodSalesCents)
        assertEquals(90_000L, overall.periodPurchasesCents)
        assertEquals(30_000L, overall.periodExpensesCents)
        assertEquals(180_000L, overall.periodNetProfitCents)
        assertEquals(60.0, overall.profitMarginPercent, 0.01)
        assertEquals(150_000L, overall.avgMonthlySalesCents)
        assertEquals(45_000L, overall.avgMonthlyPurchasesCents)
        assertEquals(15_000L, overall.avgMonthlyExpensesCents)
        assertEquals(90_000L, overall.avgMonthlyProfitCents)

        val novemberOnly = computeFinancialSummary(txs, selectedMonthKey = "2026-11")
        assertEquals(200_000L, novemberOnly.periodSalesCents)
        assertEquals(120_000L, novemberOnly.periodNetProfitCents)
        // Monthly averages remain across active months
        assertEquals(90_000L, novemberOnly.avgMonthlyProfitCents)
    }
}
