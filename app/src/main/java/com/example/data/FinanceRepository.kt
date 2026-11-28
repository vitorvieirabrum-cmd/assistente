package com.example.data

import android.content.Context
import com.example.R
import com.example.model.AiReasoningMode
import com.example.model.ChatMessage
import com.example.model.ChatRole
import com.example.model.FinancialTransaction
import com.example.model.TransactionSource
import com.example.model.TransactionType
import com.example.util.monthKeyFromMillis
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FinanceRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Você precisa entrar com sua conta Google para continuar.")
    }

    fun observeTransactions(userId: String): Flow<List<FinancialTransaction>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/transactions"
        emitAll(
            db.collection("users").document(userId).collection("transactions")
                .orderBy("occurredAtMillis", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FinancialTransaction::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeChatMessages(userId: String): Flow<List<ChatMessage>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/chatMessages"
        emitAll(
            db.collection("users").document(userId).collection("chatMessages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addTransaction(
        type: TransactionType,
        title: String,
        category: String,
        amountCents: Long,
        occurredAtMillis: Long,
        notes: String?,
        source: TransactionSource
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/transactions"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(100)
            require(cleanTitle.isNotEmpty()) { "Informe uma descrição para o lançamento." }
            val cleanCategory = category.trim().ifEmpty { "Outros" }.take(40)
            require(amountCents in 1L..10_000_000_000L) { "O valor deve ser maior que zero." }
            val safeMillis = if (occurredAtMillis > 0L) occurredAtMillis else System.currentTimeMillis()
            val monthKey = monthKeyFromMillis(safeMillis)
            val cleanNotes = notes?.trim()?.takeIf { it.isNotEmpty() }?.take(300)

            val docRef = db.collection("users").document(uid)
                .collection("transactions").document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "type" to type.name,
                "title" to cleanTitle,
                "category" to cleanCategory,
                "amountCents" to amountCents,
                "monthKey" to monthKey,
                "occurredAtMillis" to safeMillis,
                "notes" to cleanNotes,
                "source" to source.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateTransaction(
        transactionId: String,
        type: TransactionType,
        title: String,
        category: String,
        amountCents: Long,
        occurredAtMillis: Long,
        notes: String?
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/transactions/$transactionId"
        return try {
            val uid = requireUserId()
            require(transactionId.isNotBlank()) { "ID do lançamento inválido." }
            val cleanTitle = title.trim().take(100)
            require(cleanTitle.isNotEmpty()) { "Informe uma descrição para o lançamento." }
            val cleanCategory = category.trim().ifEmpty { "Outros" }.take(40)
            require(amountCents in 1L..10_000_000_000L) { "O valor deve ser maior que zero." }
            val safeMillis = if (occurredAtMillis > 0L) occurredAtMillis else System.currentTimeMillis()
            val monthKey = monthKeyFromMillis(safeMillis)
            val cleanNotes = notes?.trim()?.take(300) ?: ""

            val docRef = db.collection("users").document(uid)
                .collection("transactions").document(transactionId)
            docPath = docRef.path

            docRef.update(
                mapOf(
                    "type" to type.name,
                    "title" to cleanTitle,
                    "category" to cleanCategory,
                    "amountCents" to amountCents,
                    "monthKey" to monthKey,
                    "occurredAtMillis" to safeMillis,
                    "notes" to cleanNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTransaction(transactionId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/transactions/$transactionId"
        return try {
            val uid = requireUserId()
            require(transactionId.isNotBlank()) { "ID do lançamento inválido." }
            val docRef = db.collection("users").document(uid)
                .collection("transactions").document(transactionId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addChatMessage(
        role: ChatRole,
        text: String,
        mode: AiReasoningMode,
        linkedTransactionIds: List<String> = emptyList()
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/chatMessages"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(8000)
            require(cleanText.isNotEmpty()) { "Mensagem vazia." }
            val cleanIds = linkedTransactionIds.filter { it.isNotBlank() }.take(10)

            val docRef = db.collection("users").document(uid)
                .collection("chatMessages").document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "role" to role.name,
                "text" to cleanText,
                "mode" to mode.name,
                "linkedTransactionIds" to cleanIds.takeIf { it.isNotEmpty() },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearChatHistory(messageIds: List<String>): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Não autenticado."))
        return try {
            val batch = db.batch()
            val col = db.collection("users").document(uid).collection("chatMessages")
            messageIds.take(400).forEach { id ->
                if (id.isNotBlank()) batch.delete(col.document(id))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid/chatMessages")
            Result.failure(e)
        }
    }
}
