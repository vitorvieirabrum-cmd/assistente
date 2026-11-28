package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.MonthlyBreakdown
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.GoldAmberBright
import com.example.util.formatCompactBrl
import kotlin.math.max

@Composable
fun MonthlyCashflowChartCard(
    monthlySeries: List<MonthlyBreakdown>,
    modifier: Modifier = Modifier
) {
    val displayed = monthlySeries.takeLast(6)
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Evolução Mensal",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Vendas vs. Compras + Gastos",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChartLegendItem(color = EmeraldBright, label = "Vendas")
                ChartLegendItem(color = GoldAmberBright, label = "Compras")
                ChartLegendItem(color = CoralExpense, label = "Gastos")
                ChartLegendItem(color = MaterialTheme.colorScheme.primary, label = "Lucro")
            }

            Spacer(modifier = Modifier.height(16.dp))

            val maxVal = displayed.maxOfOrNull {
                max(it.salesCents, it.purchasesCents + it.expensesCents)
            }?.coerceAtLeast(100L) ?: 100L

            val gridColor = MaterialTheme.colorScheme.outlineVariant
            val profitLineColor = MaterialTheme.colorScheme.primary

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom
            ) {
                // Y-axis reference labels
                Column(
                    modifier = Modifier
                        .height(150.dp)
                        .padding(end = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatCompactBrl(maxVal),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatCompactBrl(maxVal / 2),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "R$ 0",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Box(modifier = Modifier.weight(1f)) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                    ) {
                        val w = size.width
                        val h = size.height
                        val bottomPad = 6.dp.toPx()
                        val chartH = h - bottomPad

                        // Horizontal dashed/subtle grid lines
                        for (i in 0..2) {
                            val y = chartH * (i / 2f)
                            drawLine(
                                color = gridColor,
                                start = Offset(0f, y),
                                end = Offset(w, y),
                                strokeWidth = 1.dp.toPx()
                            )
                        }

                        if (displayed.isEmpty()) return@Canvas

                        val slotWidth = w / displayed.size
                        val barWidth = (slotWidth * 0.26f).coerceIn(8.dp.toPx(), 22.dp.toPx())
                        val gap = 4.dp.toPx()
                        val profitPoints = mutableListOf<Offset>()

                        displayed.forEachIndexed { index, item ->
                            val centerX = slotWidth * index + slotWidth / 2f
                            val salesHeight = (item.salesCents.toFloat() / maxVal.toFloat()) * chartH
                            val purchasesHeight = (item.purchasesCents.toFloat() / maxVal.toFloat()) * chartH
                            val expensesHeight = (item.expensesCents.toFloat() / maxVal.toFloat()) * chartH
                            val totalOutflowHeight = purchasesHeight + expensesHeight

                            // Bar 1: Sales
                            if (salesHeight > 0f) {
                                drawRoundRect(
                                    color = EmeraldBright,
                                    topLeft = Offset(centerX - barWidth - gap / 2f, chartH - salesHeight),
                                    size = Size(barWidth, salesHeight),
                                    cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                                )
                            }

                            // Bar 2: Stacked Purchases (bottom) + Expenses (top)
                            val outX = centerX + gap / 2f
                            if (purchasesHeight > 0f) {
                                drawRoundRect(
                                    color = GoldAmberBright,
                                    topLeft = Offset(outX, chartH - purchasesHeight),
                                    size = Size(barWidth, purchasesHeight),
                                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                                )
                            }
                            if (expensesHeight > 0f) {
                                drawRoundRect(
                                    color = CoralExpense,
                                    topLeft = Offset(outX, chartH - totalOutflowHeight),
                                    size = Size(barWidth, expensesHeight),
                                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                                )
                            }

                            // Profit point clamped to [0, chartH]
                            val clampedProfitRatio = (item.netProfitCents.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                            val py = chartH - clampedProfitRatio * chartH
                            profitPoints.add(Offset(centerX, py))
                        }

                        if (profitPoints.size >= 2) {
                            val path = Path().apply {
                                moveTo(profitPoints.first().x, profitPoints.first().y)
                                for (i in 1 until profitPoints.size) {
                                    lineTo(profitPoints[i].x, profitPoints[i].y)
                                }
                            }
                            drawPath(
                                path = path,
                                color = profitLineColor,
                                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        profitPoints.forEach { pt ->
                            drawCircle(
                                color = Color.White,
                                radius = 4.5.dp.toPx(),
                                center = pt
                            )
                            drawCircle(
                                color = profitLineColor,
                                radius = 3.dp.toPx(),
                                center = pt
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Month labels row aligned with bars
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 46.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                displayed.forEach { item ->
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartLegendItem(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
