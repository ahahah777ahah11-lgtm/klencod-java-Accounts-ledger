package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.reports.CategoryBreakdownItem
import com.example.reports.MonthlyFinancialPoint
import com.example.reports.ReportingChartMode
import com.example.ui.theme.LocalLedgerColors
import com.example.utils.Formatters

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
    val primaryColor = MaterialTheme.colorScheme.primary
    val incomeColor = semantic.success
    val spendingColor = semantic.danger
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val surfaceColor = MaterialTheme.colorScheme.surface
    val textMeasurer = rememberTextMeasurer()

    var selectedIdx by remember(series.size) {
        mutableIntStateOf((series.size - 1).coerceAtLeast(0))
    }
    val safeSelectedIdx = selectedIdx.coerceIn(0, (series.size - 1).coerceAtLeast(0))
    val selectedPoint = series.getOrNull(safeSelectedIdx)

    val revealProgress by animateFloatAsState(
        targetValue = if (series.isEmpty()) 0f else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 280f),
        label = "chart_reveal"
    )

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

            if (series.isEmpty() || series.all { it.incomeAmount == 0.0 && it.spendingAmount == 0.0 }) {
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
                val maxVal = remember(series) {
                    maxOf(
                        series.maxOfOrNull { maxOf(it.incomeAmount, it.spendingAmount) } ?: 1.0,
                        1.0
                    )
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .pointerInput(series.size) {
                            detectTapGestures { offset ->
                                val leftPad = 56f
                                val plotW = (size.width - leftPad - 16f).coerceAtLeast(1f)
                                val relX = (offset.x - leftPad).coerceIn(0f, plotW)
                                val step = plotW / series.size.coerceAtLeast(1)
                                selectedIdx = (relX / step).toInt().coerceIn(0, series.lastIndex)
                            }
                        }
                        .testTag("monthly_trends_canvas")
                ) {
                    val leftPad = 56f
                    val rightPad = 14f
                    val topPad = 16f
                    val bottomPad = 28f
                    val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                    val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                    // Horizontal dashed gridlines & Y ticks
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                    listOf(0f, 0.5f, 1f).forEach { frac ->
                        val gy = topPad + plotH * (1f - frac)
                        drawLine(
                            color = gridColor.copy(alpha = 0.6f),
                            start = Offset(leftPad, gy),
                            end = Offset(size.width - rightPad, gy),
                            strokeWidth = 1.2f,
                            pathEffect = if (frac > 0f) dashEffect else null
                        )
                        val tickLabel = compactAxisNumber(maxVal * frac)
                        drawAxisLabel(
                            textMeasurer = textMeasurer,
                            text = tickLabel,
                            color = labelColor,
                            x = 2f,
                            y = (gy - 8f).coerceAtLeast(0f)
                        )
                    }

                    val count = series.size
                    val slotW = plotW / count.coerceAtLeast(1)

                    // Highlight band on selected month
                    val selLeft = leftPad + safeSelectedIdx * slotW
                    drawRoundRect(
                        color = primaryColor.copy(alpha = 0.08f),
                        topLeft = Offset(selLeft, topPad),
                        size = Size(slotW, plotH),
                        cornerRadius = CornerRadius(10f, 10f)
                    )

                    if (chartMode == ReportingChartMode.GROUPED_BAR) {
                        val barW = (slotW * 0.28f).coerceIn(6f, 26f)
                        val gap = 4f
                        series.forEachIndexed { idx, pt ->
                            val cx = leftPad + idx * slotW + slotW / 2f
                            val incH = ((pt.incomeAmount / maxVal) * plotH * revealProgress).toFloat().coerceAtLeast(if (pt.incomeAmount > 0) 4f else 0f)
                            val spdH = ((pt.spendingAmount / maxVal) * plotH * revealProgress).toFloat().coerceAtLeast(if (pt.spendingAmount > 0) 4f else 0f)

                            if (incH > 0f) {
                                drawRoundRect(
                                    color = incomeColor,
                                    topLeft = Offset(cx - barW - gap / 2f, topPad + plotH - incH),
                                    size = Size(barW, incH),
                                    cornerRadius = CornerRadius(8f, 8f)
                                )
                            }
                            if (spdH > 0f) {
                                drawRoundRect(
                                    color = spendingColor,
                                    topLeft = Offset(cx + gap / 2f, topPad + plotH - spdH),
                                    size = Size(barW, spdH),
                                    cornerRadius = CornerRadius(8f, 8f)
                                )
                            }
                        }
                    } else {
                        val incOffsets = series.mapIndexed { idx, pt ->
                            val x = leftPad + idx * slotW + slotW / 2f
                            val y = topPad + plotH - ((pt.incomeAmount / maxVal) * plotH * revealProgress).toFloat()
                            Offset(x, y)
                        }
                        val spdOffsets = series.mapIndexed { idx, pt ->
                            val x = leftPad + idx * slotW + slotW / 2f
                            val y = topPad + plotH - ((pt.spendingAmount / maxVal) * plotH * revealProgress).toFloat()
                            Offset(x, y)
                        }

                        drawSmoothAreaAndLine(incOffsets, topPad + plotH, incomeColor)
                        drawSmoothAreaAndLine(spdOffsets, topPad + plotH, spendingColor)

                        // Data points
                        incOffsets.forEachIndexed { idx, p ->
                            val r = if (idx == safeSelectedIdx) 6.5f else 3.8f
                            drawCircle(color = surfaceColor, radius = r + 2f, center = p)
                            drawCircle(color = incomeColor, radius = r, center = p)
                        }
                        spdOffsets.forEachIndexed { idx, p ->
                            val r = if (idx == safeSelectedIdx) 6.5f else 3.8f
                            drawCircle(color = surfaceColor, radius = r + 2f, center = p)
                            drawCircle(color = spendingColor, radius = r, center = p)
                        }
                    }

                    // X-axis month labels (skip every other label when showing 12 months so labels never overlap)
                    val labelStride = if (count > 8) 2 else 1
                    series.forEachIndexed { idx, pt ->
                        if (idx % labelStride == 0 || idx == count - 1) {
                            val cx = leftPad + idx * slotW + slotW / 2f - 14f
                            drawAxisLabel(
                                textMeasurer = textMeasurer,
                                text = pt.shortLabel,
                                color = if (idx == safeSelectedIdx) primaryColor else labelColor,
                                x = cx.coerceIn(leftPad, size.width - 36f),
                                y = topPad + plotH + 6f
                            )
                        }
                    }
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

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSmoothAreaAndLine(
    points: List<Offset>,
    baselineY: Float,
    color: Color
) {
    if (points.isEmpty()) return
    val linePath = Path().apply {
        moveTo(points.first().x, points.first().y)
        for (i in 0 until points.lastIndex) {
            val p0 = points[i]
            val p1 = points[i + 1]
            val ctrlX = (p0.x + p1.x) / 2f
            cubicTo(ctrlX, p0.y, ctrlX, p1.y, p1.x, p1.y)
        }
    }
    val areaPath = Path().apply {
        addPath(linePath)
        lineTo(points.last().x, baselineY)
        lineTo(points.first().x, baselineY)
        close()
    }
    drawPath(
        path = areaPath,
        brush = Brush.verticalGradient(
            colors = listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0.02f)),
            startY = 0f,
            endY = baselineY
        )
    )
    drawPath(
        path = linePath,
        color = color,
        style = Stroke(width = 4.5f, cap = StrokeCap.Round)
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAxisLabel(
    textMeasurer: TextMeasurer,
    text: String,
    color: Color,
    x: Float,
    y: Float
) {
    val result = textMeasurer.measure(
        text = text,
        style = TextStyle(color = color, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    )
    drawText(textLayoutResult = result, topLeft = Offset(x, y))
}

private fun compactAxisNumber(value: Double): String {
    return when {
        value >= 1_000_000.0 -> String.format(java.util.Locale.US, "%.1fM", value / 1_000_000.0)
        value >= 1_000.0 -> String.format(java.util.Locale.US, "%.1fK", value / 1_000.0)
        else -> String.format(java.util.Locale.US, "%.0f", value)
    }
}
