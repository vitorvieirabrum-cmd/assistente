package com.example.data

import android.util.Log
import com.example.model.FinancialSummary
import com.example.model.FinancialTransaction
import com.example.model.TransactionType
import com.example.util.formatBrl
import com.example.util.formatFullMonthLabel
import com.example.util.formatShortDate
import com.example.util.parseDateIsoOrFallback
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong

data class ExtractedTransactionDraft(
    val type: TransactionType,
    val title: String,
    val category: String,
    val amountCents: Long,
    val occurredAtMillis: Long,
    val notes: String?
)

enum class ConversationIntent {
    LOG_AND_REPLY,
    QUESTION_ONLY,
    NEEDS_DEEP_ANALYSIS
}

data class ConversationalParseResult(
    val intent: ConversationIntent,
    val reply: String,
    val transactions: List<ExtractedTransactionDraft>
)

data class DeepStreamUpdate(
    val thoughtSummary: String,
    val answerText: String
)

class FinanceAiService {

    private val extractionSchema = Schema.obj(
        properties = mapOf(
            "intent" to Schema.enumeration(
                values = listOf("LOG_AND_REPLY", "QUESTION_ONLY", "NEEDS_DEEP_ANALYSIS"),
                description = "Use LOG_AND_REPLY if the user mentions any spending, purchase, or sale to record. Use NEEDS_DEEP_ANALYSIS if the user asks a complex analytical, diagnostic, strategy, projection, or optimization question requiring deep reasoning. Use QUESTION_ONLY for quick simple balance questions or greetings."
            ),
            "reply" to Schema.string(
                description = "Warm, natural, concise Brazilian Portuguese conversational response as a smart human financial partner. Confirm recorded entries clearly with values or answer simple questions using the provided summary."
            ),
            "transactions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "type" to Schema.enumeration(
                            values = listOf("SALE", "PURCHASE", "EXPENSE"),
                            description = "SALE = venda/receita/faturamento/recebimento de cliente; PURCHASE = compra de mercadoria, estoque, insumos, equipamentos ou bens; EXPENSE = gasto operacional, conta, transporte, alimentação, aluguel, taxa, despesa pessoal."
                        ),
                        "title" to Schema.string(description = "Short Portuguese title (2-60 chars), e.g., 'Venda de 3 bolos' or 'Farinha e ovos'"),
                        "category" to Schema.string(description = "Short Portuguese category (1-30 chars), e.g., 'Vendas', 'Estoque', 'Insumos', 'Alimentação', 'Transporte', 'Contas', 'Marketing', 'Outros'"),
                        "amountReais" to Schema.double(description = "Positive monetary amount in BRL (Reais), e.g., 150.0 or 42.5"),
                        "dateIso" to Schema.string(description = "Date in YYYY-MM-DD format resolved relative to today's date (default to today if unspecified)."),
                        "notes" to Schema.string(description = "Optional brief detail or quantity/unit context if mentioned.", nullable = true)
                    ),
                    optionalProperties = listOf("notes")
                ),
                description = "List of zero or more financial transactions mentioned in the user message."
            )
        )
    )

    // Fast structured conversational parser (gemini-3.8-flash)
    private val conversationalModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = extractionSchema
                temperature = 0.2f
            }
        )
    }

    // High-thinking strategic analyst (gemini-4-carbon + ThinkingLevel.HIGH, NO maxOutputTokens)
    private val deepThinkingModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-carbon",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                    includeThoughts = true
                }
            }
        )
    }

    suspend fun processNaturalMessage(
        userMessage: String,
        summary: FinancialSummary,
        recentTransactions: List<FinancialTransaction>
    ): ConversationalParseResult {
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val contextSnapshot = buildFinancialContextPrompt(summary, recentTransactions)

        val prompt = """
            Você é o assistente financeiro pessoal do app Fluxo IA. Fale em português do Brasil de forma natural, humana, acolhedora e objetiva (sem parecer robô).
            Data de hoje: $todayIso.

            RESUMO ATUAL DO USUÁRIO:
            $contextSnapshot

            INSTRUÇÕES DE CLASSIFICAÇÃO:
            - Venda / Recebimento / Serviço prestado -> type = "SALE"
            - Compra de mercadoria, estoque, matéria-prima, insumos ou itens adquiridos -> type = "PURCHASE"
            - Gasto, despesa, conta, frete, transporte, alimentação, aluguel, taxa -> type = "EXPENSE"
            - Se a frase do usuário contiver múltiplos valores (ex: "vendi X por 150 e gastei 40 com uber e 60 de compras"), extraia TODOS separadamente na lista `transactions`.
            - Se o usuário pedir uma análise profunda, projeção, estratégia, diagnóstico de lucro, corte de gastos ou comparação detalhada entre meses, defina `intent = "NEEDS_DEEP_ANALYSIS"`.
            - Se for apenas um lançamento ou pergunta direta simples sobre números do resumo, responda diretamente de forma humana e defina `intent = "LOG_AND_REPLY"` ou `"QUESTION_ONLY"`.

            MENSAGEM DO USUÁRIO:
            "$userMessage"
        """.trimIndent()

        val response = withTimeout(60_000L) {
            conversationalModel.generateContent(prompt)
        }
        val rawJson = response.text ?: throw IllegalStateException("A IA retornou uma resposta vazia.")
        return parseStructuredResponse(rawJson)
    }

    fun streamDeepFinancialAnalysis(
        userQuestion: String,
        summary: FinancialSummary,
        allTransactions: List<FinancialTransaction>
    ): Flow<DeepStreamUpdate> = flow {
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val contextSnapshot = buildFinancialContextPrompt(summary, allTransactions.take(80))

        val prompt = """
            Você é um consultor financeiro sênior humano e prático no app Fluxo IA. Responda em português do Brasil claro, empático e direto ao ponto, usando os números reais do usuário abaixo.
            Data de hoje: $todayIso.

            DADOS FINANCEIROS REAIS DO USUÁRIO:
            $contextSnapshot

            SOLICITAÇÃO / PERGUNTA DO USUÁRIO:
            $userQuestion

            Orientações para sua resposta:
            - Analise o equilíbrio entre Vendas, Compras e Gastos, a margem de lucro e a média mensal real.
            - Aponte padrões relevantes por categoria ou por mês (ex: meses mais fortes, gargalos de gastos/compras).
            - Dê recomendações práticas, concretas e calculadas com base nos valores reais em Reais (R$).
            - Use parágrafos curtos e marcadores simples para fácil leitura no celular. Não invente dados que não estejam na lista.
        """.trimIndent()

        val thoughtBuffer = StringBuilder()
        val answerBuffer = StringBuilder()

        withTimeout(60_000L) {
            deepThinkingModel.generateContentStream(prompt).collect { chunk ->
                val thoughtChunk = chunk.thoughtSummary
                if (!thoughtChunk.isNullOrEmpty()) {
                    thoughtBuffer.append(thoughtChunk)
                }
                val textChunk = chunk.text
                if (!textChunk.isNullOrEmpty()) {
                    answerBuffer.append(textChunk)
                }
                emit(
                    DeepStreamUpdate(
                        thoughtSummary = thoughtBuffer.toString(),
                        answerText = answerBuffer.toString()
                    )
                )
            }
        }

        if (answerBuffer.isBlank()) {
            throw IllegalStateException("Não foi possível gerar a análise profunda no momento.")
        }
    }

    private fun parseStructuredResponse(jsonString: String): ConversationalParseResult {
        val json = JSONObject(jsonString)
        val intentRaw = json.optString("intent", "QUESTION_ONLY")
        val intent = when (intentRaw) {
            "LOG_AND_REPLY" -> ConversationIntent.LOG_AND_REPLY
            "NEEDS_DEEP_ANALYSIS" -> ConversationIntent.NEEDS_DEEP_ANALYSIS
            else -> ConversationIntent.QUESTION_ONLY
        }
        val reply = json.optString("reply", "").trim()
            .ifEmpty { "Entendido! Como posso ajudar no seu balanço agora?" }

        val txArray = json.optJSONArray("transactions")
        val drafts = mutableListOf<ExtractedTransactionDraft>()
        if (txArray != null) {
            for (i in 0 until txArray.length()) {
                val item = txArray.optJSONObject(i) ?: continue
                val amountReais = item.optDouble("amountReais", 0.0)
                val amountCents = (amountReais * 100.0).roundToLong()
                if (amountCents <= 0L) continue

                val type = TransactionType.fromRaw(item.optString("type", "EXPENSE"))
                val title = item.optString("title", type.labelPt).trim().take(100)
                    .ifEmpty { type.labelPt }
                val category = item.optString("category", "Outros").trim().take(40)
                    .ifEmpty { "Outros" }
                val dateIso = item.optString("dateIso", "")
                val occurredAtMillis = parseDateIsoOrFallback(dateIso)
                val notes = if (item.isNull("notes")) null else item.optString("notes").trim().takeIf { it.isNotEmpty() }?.take(300)

                drafts.add(
                    ExtractedTransactionDraft(
                        type = type,
                        title = title,
                        category = category,
                        amountCents = amountCents,
                        occurredAtMillis = occurredAtMillis,
                        notes = notes
                    )
                )
            }
        }

        return ConversationalParseResult(
            intent = intent,
            reply = reply,
            transactions = drafts
        )
    }

    private fun buildFinancialContextPrompt(
        summary: FinancialSummary,
        transactions: List<FinancialTransaction>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("- Meses ativos com lançamentos: ${summary.activeMonthsCount}")
        sb.appendLine("- Total do período exibido -> Vendas: ${formatBrl(summary.periodSalesCents)}, Compras: ${formatBrl(summary.periodPurchasesCents)}, Gastos: ${formatBrl(summary.periodExpensesCents)}, Lucro Líquido: ${formatBrl(summary.periodNetProfitCents)} (Margem: ${String.format(Locale.US, "%.1f", summary.profitMarginPercent)}%)")
        sb.appendLine("- Médias Mensais -> Vendas/mês: ${formatBrl(summary.avgMonthlySalesCents)}, Compras/mês: ${formatBrl(summary.avgMonthlyPurchasesCents)}, Gastos/mês: ${formatBrl(summary.avgMonthlyExpensesCents)}, Lucro Médio Mensal: ${formatBrl(summary.avgMonthlyProfitCents)}")

        if (summary.monthlySeries.isNotEmpty()) {
            sb.appendLine("\nSérie Mensal:")
            summary.monthlySeries.forEach { m ->
                sb.appendLine("  * ${formatFullMonthLabel(m.monthKey)} (${m.monthKey}): Vendas=${formatBrl(m.salesCents)}, Compras=${formatBrl(m.purchasesCents)}, Gastos=${formatBrl(m.expensesCents)}, Lucro=${formatBrl(m.netProfitCents)}")
            }
        }

        if (transactions.isNotEmpty()) {
            sb.appendLine("\nLançamentos recentes (até ${transactions.size}):")
            transactions.forEach { tx ->
                sb.appendLine("  * [${formatShortDate(tx.occurredAtMillis)} | ${tx.monthKey}] ${tx.transactionType().labelPt}: ${tx.title} (${tx.category}) = ${formatBrl(tx.amountCents)}")
            }
        } else {
            sb.appendLine("\nNenhum lançamento registrado ainda.")
        }
        return sb.toString()
    }

    companion object {
        private const val TAG = "FinanceAiService"

        fun friendlyErrorMessage(error: Throwable): String {
            if (error is CancellationException) throw error
            Log.e(TAG, "AI error", error)
            return error.localizedMessage ?: "Falha na comunicação com a IA. Verifique sua conexão e tente novamente."
        }
    }
}
