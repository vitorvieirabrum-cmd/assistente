package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.FinancialTransaction
import com.example.model.TransactionType
import com.example.util.formatShortMonthLabel
import com.example.util.millisForMonthAndDayOffset
import com.example.util.monthKeyFromMillis
import com.example.util.parseBrlInputToCents
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TransactionEditorSheet(
    existing: FinancialTransaction?,
    onDismiss: () -> Unit,
    onSave: (
        existingId: String?,
        type: TransactionType,
        title: String,
        category: String,
        amountCents: Long,
        occurredAtMillis: Long,
        notes: String?
    ) -> Unit,
    onDelete: ((String) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedType by remember(existing) {
        mutableStateOf(existing?.transactionType() ?: TransactionType.EXPENSE)
    }
    var title by remember(existing) { mutableStateOf(existing?.title ?: "") }
    var amountInput by remember(existing) {
        mutableStateOf(
            if (existing != null && existing.amountCents > 0L) {
                String.format(Locale("pt", "BR"), "%.2f", existing.amountCents / 100.0)
            } else {
                ""
            }
        )
    }
    var category by remember(existing) {
        mutableStateOf(
            existing?.category ?: defaultCategoryForType(selectedType)
        )
    }
    var notes by remember(existing) { mutableStateOf(existing?.notes ?: "") }
    var monthOffset by remember(existing) { mutableIntStateOf(0) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val categoriesForType = remember(selectedType) {
        when (selectedType) {
            TransactionType.SALE -> listOf("Vendas", "Serviços", "Encomendas", "Comissões", "Outros")
            TransactionType.PURCHASE -> listOf("Mercadoria", "Estoque", "Insumos", "Equipamentos", "Outros")
            TransactionType.EXPENSE -> listOf("Alimentação", "Transporte", "Contas", "Marketing", "Operacional", "Outros")
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = if (existing == null) "Novo lançamento" else "Editar lançamento",
                style = MaterialTheme.typography.headlineSmall
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                TransactionType.entries.forEachIndexed { index, type ->
                    SegmentedButton(
                        selected = selectedType == type,
                        onClick = {
                            selectedType = type
                            if (existing == null) {
                                category = defaultCategoryForType(type)
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = TransactionType.entries.size
                        ),
                        modifier = Modifier.testTag("editor_type_${type.name.lowercase()}")
                    ) {
                        Text(type.labelPt)
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(100); validationError = null },
                label = { Text("Descrição") },
                placeholder = { Text("Ex: Venda de bolos, Farinha, Uber...") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_title_input")
            )

            OutlinedTextField(
                value = amountInput,
                onValueChange = { amountInput = it.take(20); validationError = null },
                label = { Text("Valor (R$)") },
                placeholder = { Text("0,00") },
                prefix = { Text("R$ ") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_amount_input")
            )

            Text(
                text = "Categoria",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                categoriesForType.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat) }
                    )
                }
            }

            if (existing == null) {
                Text(
                    text = "Mês de referência",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, -1, -2).forEach { offset ->
                        val mk = monthKeyFromMillis(millisForMonthAndDayOffset(offset))
                        FilterChip(
                            selected = monthOffset == offset,
                            onClick = { monthOffset = offset },
                            label = {
                                Text(
                                    if (offset == 0) "Este mês (${formatShortMonthLabel(mk)})"
                                    else formatShortMonthLabel(mk)
                                )
                            }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it.take(300) },
                label = { Text("Observações (opcional)") },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            validationError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (existing != null && onDelete != null) {
                    OutlinedButton(
                        onClick = {
                            onDelete(existing.id)
                            onDismiss()
                        },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("editor_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Excluir lançamento"
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Excluir")
                    }
                }

                Button(
                    onClick = {
                        val cleanTitle = title.trim()
                        val cents = parseBrlInputToCents(amountInput)
                        if (cleanTitle.isEmpty()) {
                            validationError = "Informe uma descrição."
                            return@Button
                        }
                        if (cents == null || cents <= 0L) {
                            validationError = "Informe um valor válido maior que zero."
                            return@Button
                        }
                        val millis = existing?.occurredAtMillis?.takeIf { it > 0L }
                            ?: millisForMonthAndDayOffset(monthOffset)
                        onSave(
                            existing?.id,
                            selectedType,
                            cleanTitle,
                            category,
                            cents,
                            millis,
                            notes.trim().takeIf { it.isNotEmpty() }
                        )
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("editor_save_button")
                ) {
                    Text(if (existing == null) "Salvar lançamento" else "Atualizar")
                }
            }
        }
    }
}

private fun defaultCategoryForType(type: TransactionType): String = when (type) {
    TransactionType.SALE -> "Vendas"
    TransactionType.PURCHASE -> "Mercadoria"
    TransactionType.EXPENSE -> "Operacional"
}
