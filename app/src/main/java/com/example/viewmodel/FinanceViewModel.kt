package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ConversationIntent
import com.example.data.FinanceAiService
import com.example.data.FinanceRepository
import com.example.model.AiReasoningMode
import com.example.model.ChatMessage
import com.example.model.ChatRole
import com.example.model.FinancialSummary
import com.example.model.FinancialTransaction
import com.example.model.TransactionSource
import com.example.model.TransactionType
import com.example.model.UiState
import com.example.util.computeFinancialSummary
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ChatProcessingState {
    data object Idle : ChatProcessingState
    data object Parsing : ChatProcessingState
    data class ThinkingDeeply(
        val thoughtSummary: String,
        val partialAnswer: String
    ) : ChatProcessingState
    data class Error(val message: String) : ChatProcessingState
}

sealed interface DeepAnalysisUiState {
    data object Idle : DeepAnalysisUiState
    data class Streaming(
        val thoughtSummary: String,
        val partialAnswer: String
    ) : DeepAnalysisUiState
    data class Success(val answer: String) : DeepAnalysisUiState
    data class Error(val message: String) : DeepAnalysisUiState
}

class FinanceViewModel(
    private val repository: FinanceRepository,
    private val aiService: FinanceAiService,
    private val currentUserId: String
) : ViewModel() {

    val transactionsState: StateFlow<UiState<List<FinancialTransaction>>> =
        repository.observeTransactions(currentUserId)
            .map<List<FinancialTransaction>, UiState<List<FinancialTransaction>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing transactions", rootError)
                emit(UiState.Error(rootError.message ?: "Não foi possível carregar os lançamentos."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    val messagesState: StateFlow<UiState<List<ChatMessage>>> =
        repository.observeChatMessages(currentUserId)
            .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing chat messages", rootError)
                emit(UiState.Error(rootError.message ?: "Não foi possível carregar as mensagens."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    private val _selectedMonthKey = MutableStateFlow<String?>(null)
    val selectedMonthKey: StateFlow<String?> = _selectedMonthKey.asStateFlow()

    val summaryState: StateFlow<FinancialSummary> =
        combine(transactionsState, _selectedMonthKey) { txUiState, monthKey ->
            val txs = (txUiState as? UiState.Success)?.data.orEmpty()
            computeFinancialSummary(txs, monthKey)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = computeFinancialSummary(emptyList(), null)
        )

    private val _chatProcessing = MutableStateFlow<ChatProcessingState>(ChatProcessingState.Idle)
    val chatProcessing: StateFlow<ChatProcessingState> = _chatProcessing.asStateFlow()

    private val _deepAnalysisState = MutableStateFlow<DeepAnalysisUiState>(DeepAnalysisUiState.Idle)
    val deepAnalysisState: StateFlow<DeepAnalysisUiState> = _deepAnalysisState.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    fun selectMonth(monthKey: String?) {
        _selectedMonthKey.value = monthKey
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun dismissChatError() {
        if (_chatProcessing.value is ChatProcessingState.Error) {
            _chatProcessing.value = ChatProcessingState.Idle
        }
    }

    fun sendNaturalMessage(rawInput: String, forceDeepThinking: Boolean = false) {
        val text = rawInput.trim()
        if (text.isEmpty()) return
        if (_chatProcessing.value is ChatProcessingState.Parsing ||
            _chatProcessing.value is ChatProcessingState.ThinkingDeeply
        ) {
            return
        }

        viewModelScope.launch {
            val mode = if (forceDeepThinking) AiReasoningMode.DEEP_THINKING else AiReasoningMode.STANDARD
            val userMsgResult = repository.addChatMessage(
                role = ChatRole.USER,
                text = text,
                mode = mode
            )
            if (userMsgResult.isFailure) {
                _chatProcessing.value = ChatProcessingState.Error(
                    userMsgResult.exceptionOrNull()?.localizedMessage ?: "Falha ao salvar mensagem."
                )
                return@launch
            }

            val allTxs = (transactionsState.value as? UiState.Success)?.data.orEmpty()
            val currentSummary = computeFinancialSummary(allTxs, _selectedMonthKey.value)

            try {
                if (forceDeepThinking) {
                    runDeepChatResponse(
                        userQuestion = text,
                        summary = currentSummary,
                        transactions = allTxs,
                        linkedIds = emptyList(),
                        introPrefix = null
                    )
                } else {
                    _chatProcessing.value = ChatProcessingState.Parsing
                    val parsed = aiService.processNaturalMessage(
                        userMessage = text,
                        summary = currentSummary,
                        recentTransactions = allTxs.take(40)
                    )

                    val createdIds = mutableListOf<String>()
                    for (draft in parsed.transactions) {
                        val res = repository.addTransaction(
                            type = draft.type,
                            title = draft.title,
                            category = draft.category,
                            amountCents = draft.amountCents,
                            occurredAtMillis = draft.occurredAtMillis,
                            notes = draft.notes,
                            source = TransactionSource.AI_CHAT
                        )
                        res.getOrNull()?.let { createdIds.add(it) }
                    }

                    if (parsed.intent == ConversationIntent.NEEDS_DEEP_ANALYSIS) {
                        val updatedTxs = (transactionsState.value as? UiState.Success)?.data ?: allTxs
                        val updatedSummary = computeFinancialSummary(updatedTxs, _selectedMonthKey.value)
                        val prefix = if (createdIds.isNotEmpty()) "${parsed.reply}\n\n" else null
                        runDeepChatResponse(
                            userQuestion = text,
                            summary = updatedSummary,
                            transactions = updatedTxs,
                            linkedIds = createdIds,
                            introPrefix = prefix
                        )
                    } else {
                        repository.addChatMessage(
                            role = ChatRole.ASSISTANT,
                            text = parsed.reply,
                            mode = AiReasoningMode.STANDARD,
                            linkedTransactionIds = createdIds
                        )
                        _chatProcessing.value = ChatProcessingState.Idle
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat AI timed out", e)
                _chatProcessing.value = ChatProcessingState.Error(
                    "A IA demorou mais de 60 segundos para responder. Tente novamente."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat AI failed", e)
                _chatProcessing.value = ChatProcessingState.Error(
                    FinanceAiService.friendlyErrorMessage(e)
                )
            }
        }
    }

    private suspend fun runDeepChatResponse(
        userQuestion: String,
        summary: FinancialSummary,
        transactions: List<FinancialTransaction>,
        linkedIds: List<String>,
        introPrefix: String?
    ) {
        var finalAnswer = ""
        _chatProcessing.value = ChatProcessingState.ThinkingDeeply(
            thoughtSummary = "",
            partialAnswer = introPrefix.orEmpty()
        )
        aiService.streamDeepFinancialAnalysis(
            userQuestion = userQuestion,
            summary = summary,
            allTransactions = transactions
        ).collect { update ->
            finalAnswer = (introPrefix.orEmpty()) + update.answerText
            _chatProcessing.value = ChatProcessingState.ThinkingDeeply(
                thoughtSummary = update.thoughtSummary,
                partialAnswer = finalAnswer
            )
        }
        if (finalAnswer.isNotBlank()) {
            repository.addChatMessage(
                role = ChatRole.ASSISTANT,
                text = finalAnswer,
                mode = AiReasoningMode.DEEP_THINKING,
                linkedTransactionIds = linkedIds
            )
        }
        _chatProcessing.value = ChatProcessingState.Idle
    }

    fun runDeepBalanceDiagnosis(customQuestion: String? = null) {
        if (_deepAnalysisState.value is DeepAnalysisUiState.Streaming) return

        val allTxs = (transactionsState.value as? UiState.Success)?.data.orEmpty()
        if (allTxs.isEmpty()) {
            _deepAnalysisState.value = DeepAnalysisUiState.Error(
                "Registre pelo menos um gasto, compra ou venda para a IA analisar seu balanço."
            )
            return
        }

        val summary = computeFinancialSummary(allTxs, _selectedMonthKey.value)
        val question = customQuestion?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Faça um diagnóstico financeiro completo do meu balanço, avaliando lucro líquido, média mensal de entradas e saídas, peso de compras vs gastos e 3 ações práticas para melhorar meu lucro."

        viewModelScope.launch {
            _deepAnalysisState.value = DeepAnalysisUiState.Streaming(
                thoughtSummary = "",
                partialAnswer = ""
            )
            var latestAnswer = ""
            try {
                aiService.streamDeepFinancialAnalysis(
                    userQuestion = question,
                    summary = summary,
                    allTransactions = allTxs
                ).collect { update ->
                    latestAnswer = update.answerText
                    _deepAnalysisState.value = DeepAnalysisUiState.Streaming(
                        thoughtSummary = update.thoughtSummary,
                        partialAnswer = update.answerText
                    )
                }
                _deepAnalysisState.value = if (latestAnswer.isNotBlank()) {
                    DeepAnalysisUiState.Success(latestAnswer)
                } else {
                    DeepAnalysisUiState.Error("A IA retornou uma análise vazia.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Deep analysis timed out", e)
                _deepAnalysisState.value = DeepAnalysisUiState.Error(
                    "A análise profunda expirou após 60 segundos. Tente novamente."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Deep analysis failed", e)
                _deepAnalysisState.value = DeepAnalysisUiState.Error(
                    FinanceAiService.friendlyErrorMessage(e)
                )
            }
        }
    }

    fun saveTransaction(
        existingId: String?,
        type: TransactionType,
        title: String,
        category: String,
        amountCents: Long,
        occurredAtMillis: Long,
        notes: String?
    ) {
        viewModelScope.launch {
            val result = if (existingId.isNullOrBlank()) {
                repository.addTransaction(
                    type = type,
                    title = title,
                    category = category,
                    amountCents = amountCents,
                    occurredAtMillis = occurredAtMillis,
                    notes = notes,
                    source = TransactionSource.MANUAL
                ).map { Unit }
            } else {
                repository.updateTransaction(
                    transactionId = existingId,
                    type = type,
                    title = title,
                    category = category,
                    amountCents = amountCents,
                    occurredAtMillis = occurredAtMillis,
                    notes = notes
                )
            }
            _snackbarMessage.value = if (result.isSuccess) {
                if (existingId.isNullOrBlank()) "Lançamento adicionado." else "Lançamento atualizado."
            } else {
                result.exceptionOrNull()?.localizedMessage ?: "Erro ao salvar lançamento."
            }
        }
    }

    fun deleteTransaction(transactionId: String) {
        viewModelScope.launch {
            val result = repository.deleteTransaction(transactionId)
            _snackbarMessage.value = if (result.isSuccess) {
                "Lançamento removido."
            } else {
                result.exceptionOrNull()?.localizedMessage ?: "Erro ao remover lançamento."
            }
        }
    }

    fun clearChatHistory() {
        val msgs = (messagesState.value as? UiState.Success)?.data.orEmpty()
        if (msgs.isEmpty()) return
        viewModelScope.launch {
            val result = repository.clearChatHistory(msgs.map { it.id })
            if (result.isFailure) {
                _snackbarMessage.value = result.exceptionOrNull()?.localizedMessage ?: "Erro ao limpar conversa."
            }
        }
    }

    private companion object {
        const val TAG = "FinanceVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
