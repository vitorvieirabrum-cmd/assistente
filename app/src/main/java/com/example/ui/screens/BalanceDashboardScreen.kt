package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.FinancialSummary
import com.example.model.FinancialTransaction
import com.example.model.UiState
import com.example.ui.components.MonthlyCashflowChartCard
import com.example.ui.components.TransactionRow
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.CoralExpenseSoft
import com.example.ui.theme.EmeraldDeep
import com.example.ui.theme.EmeraldMint
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAmberBright
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.formatBrl
import com.example.util.formatFullMonthLabel
import com.example.util.formatShortMonthLabel
import com.example.viewmodel.DeepAnalysisUiState
import java.util.Locale

@Composable
fun BalanceDashboardScreen(
    userName: String,
    transactionsState: UiState<List<FinancialTransaction>>,
    summary: FinancialSummary,
    selectedMonthKey: String?,
    deepAnalysisState: DeepAnalysisUiState,
    onSelectMonth: (String?) -> Unit,
    onOpenChat: () -> Unit,
    onOpenLedger: () -> Unit,
    onRunDeepDiagnosis: () -> Unit,
    onEditTransaction: (FinancialTransaction) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Olá, ${userName.ifBlank { "empreendedor" }}",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (selectedMonthKey == null) "Visão geral acumulada" else formatFullMonthLabel(selectedMonthKey),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onSignOut,
                    modifier = Modifier.testTag("sign_out_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                        contentDescription = "Sair da conta",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Month selector chips
        if (summary.availableMonths.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedMonthKey == null,
                        onClick = { onSelectMonth(null) },
                        label = { Text("Todos os meses") },
                        modifier = Modifier.testTag("month_filter_all")
                    )
                    summary.availableMonths.forEach { mk ->
                        FilterChip(
                            selected = selectedMonthKey == mk,
                            onClick = { onSelectMonth(mk) },
                            label = { Text(formatShortMonthLabel(mk)) },
                            modifier = Modifier.testTag("month_filter_$mk")
                        )
                    }
                }
            }
        }

        // Hero Net Profit & Vendas / Compras / Gastos Card
        item {
            HeroBalanceCard(
                summary = summary,
                selectedMonthKey = selectedMonthKey
            )
        }

        // Monthly Averages Card (Média Mensal e Lucro Médio)
        item {
            MonthlyAveragesCard(summary = summary)
        }

        when (transactionsState) {
            is UiState.Loading -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            is UiState.Error -> {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = transactionsState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            is UiState.Success -> {
                val allTransactions = transactionsState.data
                if (allTransactions.isEmpty()) {
                    item {
                        EmptyBalanceOnboardingCard(onOpenChat = onOpenChat)
                    }
                } else {
                    if (summary.monthlySeries.isNotEmpty()) {
                        item {
                            MonthlyCashflowChartCard(monthlySeries = summary.monthlySeries)
                        }
                    }

                    // Deep Thinking AI Diagnosis Card (gemini-4-carbon + ThinkingLevel.HIGH)
                    item {
                        DeepThinkingDiagnosisCard(
                            state = deepAnalysisState,
                            onRunDiagnosis = onRunDeepDiagnosis
                        )
                    }

                    val filteredRecent = if (selectedMonthKey == null) {
                        allTransactions.take(5)
                    } else {
                        allTransactions.filter { it.monthKey == selectedMonthKey }.take(5)
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Lançamentos recentes",
                                style = MaterialTheme.typography.titleLarge
                            )
                            TextButton(
                                onClick = onOpenLedger,
                                modifier = Modifier.testTag("see_all_ledger_button")
                            ) {
                                Text("Ver extrato")
                            }
                        }
                    }

                    items(filteredRecent, key = { it.id }) { tx ->
                        TransactionRow(
                            transaction = tx,
                            onClick = { onEditTransaction(tx) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroBalanceCard(
    summary: FinancialSummary,
    selectedMonthKey: String?
) {
    val isPositive = summary.periodNetProfitCents >= 0L
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            EmeraldDeep,
                            EmeraldPrimary
                        )
                    )
                )
                .padding(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (selectedMonthKey == null) "Lucro Líquido Total" else "Lucro de ${formatShortMonthLabel(selectedMonthKey)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.82f)
                    )
                    Surface(
                        color = if (isPositive) EmeraldMint.copy(alpha = 0.22f) else CoralExpenseSoft.copy(alpha = 0.24f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = "Margem ${String.format(Locale("pt", "BR"), "%.1f%%", summary.profitMarginPercent)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isPositive) EmeraldMint else Color(0xFFFECACA),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    text = formatBrl(summary.periodNetProfitCents),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (isPositive) Color.White else Color(0xFFFECACA),
                    modifier = Modifier.testTag("hero_net_profit_text")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HeroBreakdownPill(
                        label = "Vendas",
                        value = formatBrl(summary.periodSalesCents),
                        icon = Icons.AutoMirrored.Rounded.TrendingUp,
                        accent = EmeraldMint,
                        modifier = Modifier.weight(1f)
                    )
                    HeroBreakdownPill(
                        label = "Compras",
                        value = formatBrl(summary.periodPurchasesCents),
                        icon = Icons.Rounded.ShoppingBag,
                        accent = GoldAmberBright,
                        modifier = Modifier.weight(1f)
                    )
                    HeroBreakdownPill(
                        label = "Gastos",
                        value = formatBrl(summary.periodExpensesCents),
                        icon = Icons.Rounded.ReceiptLong,
                        accent = CoralExpenseSoft,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroBreakdownPill(
    label: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = Color.White.copy(alpha = 0.11f),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.8f)
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MonthlyAveragesCard(summary: FinancialSummary) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Médias Mensais",
                    style = MaterialTheme.typography.titleLarge
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = if (summary.activeMonthsCount == 1) "1 mês ativo" else "${summary.activeMonthsCount} meses ativos",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AverageMetricTile(
                    label = "Média de Lucro",
                    value = formatBrl(summary.avgMonthlyProfitCents),
                    highlightColor = if (summary.avgMonthlyProfitCents >= 0) MaterialTheme.colorScheme.primary else CoralExpense,
                    modifier = Modifier.weight(1f)
                )
                AverageMetricTile(
                    label = "Média de Vendas",
                    value = formatBrl(summary.avgMonthlySalesCents),
                    highlightColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AverageMetricTile(
                    label = "Média de Compras",
                    value = formatBrl(summary.avgMonthlyPurchasesCents),
                    highlightColor = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
                AverageMetricTile(
                    label = "Média de Gastos",
                    value = formatBrl(summary.avgMonthlyExpensesCents),
                    highlightColor = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun AverageMetricTile(
    label: String,
    value: String,
    highlightColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = highlightColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DeepThinkingDiagnosisCard(
    state: DeepAnalysisUiState,
    onRunDiagnosis: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = "Diagnóstico IA",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Diagnóstico Financeiro Profundo",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Modo Pensamento Avançado • Gemini 4",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            when (state) {
                is DeepAnalysisUiState.Idle -> {
                    Text(
                        text = "Peça para a IA avaliar suas vendas, compras, gastos e média mensal para encontrar onde seu lucro pode crescer.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onRunDiagnosis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("run_deep_diagnosis_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Analisar meu balanço com IA")
                    }
                }

                is DeepAnalysisUiState.Streaming -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    if (state.thoughtSummary.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Raciocínio: ${state.thoughtSummary}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    if (state.partialAnswer.isNotBlank()) {
                        Text(
                            text = state.partialAnswer,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    } else {
                        Text(
                            text = "Analisando seus meses, margens e categorias...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                is DeepAnalysisUiState.Success -> {
                    Text(
                        text = state.answer,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedButton(
                        onClick = onRunDiagnosis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Atualizar diagnóstico")
                    }
                }

                is DeepAnalysisUiState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    OutlinedButton(
                        onClick = onRunDiagnosis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Tentar novamente")
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyBalanceOnboardingCard(onOpenChat: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_ledger),
                contentDescription = "Comece registrando seus gastos, compras e vendas",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(18.dp))
            )
            Text(
                text = "Seu balanço começa com uma frase",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Conte para a IA o que você vendeu, comprou ou gastou hoje. Ela monta todo o histórico, calcula sua média mensal e mostra seu lucro.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onOpenChat,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("empty_state_open_chat_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChatBubbleOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Conversar com a IA agora")
            }
        }
    }
}
