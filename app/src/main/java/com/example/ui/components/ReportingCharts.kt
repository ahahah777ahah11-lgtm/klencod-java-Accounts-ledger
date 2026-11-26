package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.reports.CategoryBreakdownItem
import com.example.reports.MonthlyFinancialPoint
import com.example.reports.ReportingChartMode
import com.example.ui.theme.LocalLedgerColors
import com.example.utils.Formatters
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberBottom
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberStart
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.ProvideVicoTheme
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.fill
import com.patrykandpatrick.vico.compose.common.shader.verticalGradient
import com.patrykandpatrick.vico.compose.m3.common.rememberM3VicoTheme
import com.patrykandpatrick.vico.core.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.core.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.core.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.core.cartesian.data.columnSeries
import com.patrykandpatrick.vico.core.cartesian.data.lineSeries
import com.patrykandpatrick.vico.core.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.core.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.core.common.shader.ShaderProvider
import com.patrykandpatrick.vico.core.common.shape.CorneredShape
import java.util.Locale

@Composable
fun MonthlyTrendsChartCard(
    series: List<MonthlyFinancialPoint>,
    chartMode: ReportingChartMode,
    onChartModeChange: (ReportingChartMode) -> Unit,
    currencySymbol: String,
    isArabic: Boolean,
    modifier: Modifier = Modifier
) {
    val semantic = LocalLedgerColors.current
    val incomeColor = semantic.success
    val spendingColor = semantic.danger
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    var selectedIdx by remember(series.size) {
        mutableIntStateOf((series.size - 1).coerceAtLeast(0))
    }
    val safeSelectedIdx = selectedIdx.coerceIn(0, (series.size - 1).coerceAtLeast(0))
    val selectedPoint = series.getOrNull(safeSelectedIdx)

    val modelProducer = remember { CartesianChartModelProducer() }
    val hasData = series.isNotEmpty() && series.any { it.incomeAmount > 0.0 || it.spendingAmount > 0.0 }

    LaunchedEffect(series, chartMode, hasData) {
        if (hasData) {
            val incomes = series.map { it.incomeAmount.coerceAtLeast(0.0) }
            val spendings = series.map { it.spendingAmount.coerceAtLeast(0.0) }
            modelProducer.runTransaction {
                if (chartMode == ReportingChartMode.GROUPED_BAR) {
                    columnSeries {
                        series(incomes)
                        series(spendings)
                    }
                } else {
                    lineSeries {
                        series(incomes)
                        series(spendings)
                    }
                }
            }
        }
    }

    val yFormatter = remember {
        CartesianValueFormatter { _, value, _ ->
            compactAxisNumber(value)
        }
    }
    val xFormatter = remember(series) {
        CartesianValueFormatter { _, x, _ ->
            val idx = x.toInt().coerceIn(0, (series.size - 1).coerceAtLeast(0))
            series.getOrNull(idx)?.shortLabel ?: ""
        }
    }

    LedgerCard(modifier = modifier.testTag("monthly_trends_chart_card")) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) "اتجاهات الإنفاق والدخل الشهرية" else "Monthly Spending & Income Trends",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isArabic) "بيانات حية من قاعدة بيانات Room" else "Live Room database cashflow patterns",
                        style = MaterialTheme.typography.labelSmall,
                        color = labelColor
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = chartMode == ReportingChartMode.AREA_TREND,
                        onClick = { onChartModeChange(ReportingChartMode.AREA_TREND) },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Filled.ShowChart, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(if (isArabic) "منحنى" else "Area") },
                        modifier = Modifier.testTag("chart_mode_area")
                    )
                    FilterChip(
                        selected = chartMode == ReportingChartMode.GROUPED_BAR,
                        onClick = { onChartModeChange(ReportingChartMode.GROUPED_BAR) },
                        leadingIcon = {
                            Icon(Icons.Default.BarChart, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(if (isArabic) "أعمدة" else "Bars") },
                        modifier = Modifier.testTag("chart_mode_bar")
                    )
                }
            }

            // Legend
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendDot(
                    label = if (isArabic) "الدخل والتحصيل" else "Income & Inflow",
                    color = incomeColor
                )
                LegendDot(
                    label = if (isArabic) "الإنفاق والديون" else "Spending & Outflow",
                    color = spendingColor
                )
            }

            if (!hasData) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isArabic) "سجّل معاملات أو مصروفات لعرض الرسم البياني الشهري" else "Record transactions or expenses to populate monthly trend charts",
                        style = MaterialTheme.typography.bodySmall,
                        color = labelColor
                    )
                }
            } else {
                ProvideVicoTheme(rememberM3VicoTheme()) {
                    val lineLayer = rememberLineCartesianLayer(
                        lineProvider = LineCartesianLayer.LineProvider.series(
                            LineCartesianLayer.rememberLine(
                                fill = LineCartesianLayer.LineFill.single(fill(incomeColor)),
                                areaFill = LineCartesianLayer.AreaFill.single(
                                    fill(
                                        ShaderProvider.verticalGradient(
                                            colors = arrayOf(incomeColor.copy(alpha = 0.30f), Color.Transparent)
                                        )
                                    )
                                )
                            ),
                            LineCartesianLayer.rememberLine(
                                fill = LineCartesianLayer.LineFill.single(fill(spendingColor)),
                                areaFill = LineCartesianLayer.AreaFill.single(
                                    fill(
                                        ShaderProvider.verticalGradient(
                                            colors = arrayOf(spendingColor.copy(alpha = 0.25f), Color.Transparent)
                                        )
                                    )
                                )
                            )
                        )
                    )
                    val columnLayer = rememberColumnCartesianLayer(
                        columnProvider = ColumnCartesianLayer.ColumnProvider.series(
                            rememberLineComponent(
                                fill = fill(incomeColor),
                                thickness = 10.dp,
                                shape = CorneredShape.rounded(allDp = 4f)
                            ),
                            rememberLineComponent(
                                fill = fill(spendingColor),
                                thickness = 10.dp,
                                shape = CorneredShape.rounded(allDp = 4f)
                            )
                        ),
                        mergeMode = { ColumnCartesianLayer.MergeMode.Grouped(columnSpacingDp = 4f) }
                    )

                    val activeChart = if (chartMode == ReportingChartMode.GROUPED_BAR) {
                        rememberCartesianChart(
                            columnLayer,
                            startAxis = VerticalAxis.rememberStart(valueFormatter = yFormatter),
                            bottomAxis = HorizontalAxis.rememberBottom(valueFormatter = xFormatter)
                        )
                    } else {
                        rememberCartesianChart(
                            lineLayer,
                            startAxis = VerticalAxis.rememberStart(valueFormatter = yFormatter),
                            bottomAxis = HorizontalAxis.rememberBottom(valueFormatter = xFormatter)
                        )
                    }

                    CartesianChartHost(
                        chart = activeChart,
                        modelProducer = modelProducer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(215.dp)
                            .testTag("monthly_trends_canvas")
                    )
                }

                // Accessible month selector row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    series.forEachIndexed { idx, pt ->
                        FilterChip(
                            selected = idx == safeSelectedIdx,
                            onClick = { selectedIdx = idx },
                            label = { Text(pt.shortLabel, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                // Interactive Selected Month Tooltip Card
                selectedPoint?.let { pt ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("selected_month_tooltip"),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(pt.fullLabel, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${pt.transactionCount} ${if (isArabic) "عملية" else "records"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = labelColor
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(if (isArabic) "الدخل" else "Income", style = MaterialTheme.typography.labelSmall, color = labelColor)
                                    Text(Formatters.formatAmount(pt.incomeAmount, currencySymbol), color = incomeColor, fontWeight = FontWeight.Bold)
                                }
                                Column {
                                    Text(if (isArabic) "الإنفاق" else "Spending", style = MaterialTheme.typography.labelSmall, color = labelColor)
                                    Text(Formatters.formatAmount(pt.spendingAmount, currencySymbol), color = spendingColor, fontWeight = FontWeight.Bold)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(if (isArabic) "الصافي" else "Net", style = MaterialTheme.typography.labelSmall, color = labelColor)
                                    val netColor = if (pt.netCashflow >= 0) incomeColor else spendingColor
                                    Text(
                                        text = (if (pt.netCashflow > 0) "+" else "") + Formatters.formatAmount(pt.netCashflow, currencySymbol),
                                        color = netColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CategoryBreakdownCard(
    items: List<CategoryBreakdownItem>,
    currencySymbol: String,
    isArabic: Boolean,
    modifier: Modifier = Modifier
) {
    val semantic = LocalLedgerColors.current
    LedgerCard(modifier = modifier.testTag("category_breakdown_card")) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = if (isArabic) "توزيع أنماط الدخل والإنفاق" else "Income & Spending Pattern Drivers",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (items.isEmpty()) {
                Text(
                    text = if (isArabic) "لا توجد بيانات تصنيفات ضمن الفترة المحددة" else "No categorized entries in the selected period",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                items.forEach { item ->
                    val barColor = if (item.isIncome) semantic.success else semantic.danger
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(item.categoryName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = Formatters.formatAmount(item.amount, currencySymbol),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = barColor
                            )
                        }
                        LinearProgressIndicator(
                            progress = { item.shareFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = barColor,
                            trackColor = barColor.copy(alpha = 0.14f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
    }
}

private fun compactAxisNumber(value: Double): String {
    return when {
        value >= 1_000_000.0 -> String.format(Locale.US, "%.1fM", value / 1_000_000.0)
        value >= 1_000.0 -> String.format(Locale.US, "%.1fK", value / 1_000.0)
        else -> String.format(Locale.US, "%.0f", value)
    }
}
