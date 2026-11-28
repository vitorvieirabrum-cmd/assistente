package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class TransactionType(val labelPt: String, val pluralPt: String) {
    SALE("Venda", "Vendas"),
    PURCHASE("Compra", "Compras"),
    EXPENSE("Gasto", "Gastos");

    companion object {
        fun fromRaw(raw: String?): TransactionType =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: EXPENSE
    }
}

enum class TransactionSource {
    AI_CHAT,
    MANUAL;

    companion object {
        fun fromRaw(raw: String?): TransactionSource =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: MANUAL
    }
}

enum class ChatRole {
    USER,
    ASSISTANT;

    companion object {
        fun fromRaw(raw: String?): ChatRole =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: ASSISTANT
    }
}

enum class AiReasoningMode {
    STANDARD,
    DEEP_THINKING;

    companion object {
        fun fromRaw(raw: String?): AiReasoningMode =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: STANDARD
    }
}

@Keep
@IgnoreExtraProperties
data class FinancialTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val type: String = TransactionType.EXPENSE.name,
    val title: String = "",
    val category: String = "Outros",
    val amountCents: Long = 0L,
    val monthKey: String = "",
    val occurredAtMillis: Long = 0L,
    val notes: String? = null,
    val source: String = TransactionSource.MANUAL.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun transactionType(): TransactionType = TransactionType.fromRaw(type)
    fun transactionSource(): TransactionSource = TransactionSource.fromRaw(source)
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = ChatRole.USER.name,
    val text: String = "",
    val mode: String = AiReasoningMode.STANDARD.name,
    val linkedTransactionIds: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun chatRole(): ChatRole = ChatRole.fromRaw(role)
    fun reasoningMode(): AiReasoningMode = AiReasoningMode.fromRaw(mode)
}

data class MonthlyBreakdown(
    val monthKey: String,
    val label: String,
    val salesCents: Long,
    val purchasesCents: Long,
    val expensesCents: Long
) {
    val totalOutflowCents: Long get() = purchasesCents + expensesCents
    val netProfitCents: Long get() = salesCents - totalOutflowCents
}

data class FinancialSummary(
    val periodSalesCents: Long,
    val periodPurchasesCents: Long,
    val periodExpensesCents: Long,
    val periodNetProfitCents: Long,
    val profitMarginPercent: Double,
    val activeMonthsCount: Int,
    val avgMonthlySalesCents: Long,
    val avgMonthlyPurchasesCents: Long,
    val avgMonthlyExpensesCents: Long,
    val avgMonthlyOutflowCents: Long,
    val avgMonthlyProfitCents: Long,
    val availableMonths: List<String>,
    val monthlySeries: List<MonthlyBreakdown>
) {
    val periodOutflowCents: Long get() = periodPurchasesCents + periodExpensesCents
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
