package com.example.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.reports.SummaryChartStyle
import com.example.reports.SummaryDashboardState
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
fun SummaryDashboardHeader(
    chartStyle: SummaryChartStyle,
    onChartStyleChange: (SummaryChartStyle) -> Unit,
    isArabic: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("summary_dashboard_section"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isArabic) "لوحة الملخص المالي" else "Summary Dashboard",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (isArabic) "إجمالي الديون المستحقة واتجاهات المعاملات" else "Outstanding debts & recent transaction trends",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = chartStyle == SummaryChartStyle.BAR,
                onClick = { onChartStyleChange(SummaryChartStyle.BAR) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.BarChart,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text(if (isArabic) "أعمدة" else "Bar") },
                modifier = Modifier.testTag("summary_chart_style_bar")
            )
            FilterChip(
                selected = chartStyle == SummaryChartStyle.LINE,
                onClick = { onChartStyleChange(SummaryChartStyle.LINE) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ShowChart,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text(if (isArabic) "خطي" else "Line") },
                modifier = Modifier.testTag("summary_chart_style_line")
            )
        }
    }
}

@Composable
fun SummaryDashboardSection(
    state: SummaryDashboardState,
    chartStyle: SummaryChartStyle,
    onChartStyleChange: (SummaryChartStyle) -> Unit,
    onDaysWindowChange: (Int) -> Unit,
    currencySymbol: String,
    isArabic: Boolean,
    onOpenCustomerBalances: () -> Unit,
    onOpenCustomerDetails: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SummaryDashboardHeader(
            chartStyle = chartStyle,
            onChartStyleChange = onChartStyleChange,
            isArabic = isArabic
        )

        OutstandingDebtsSummaryCard(
            state = state,
            chartStyle = chartStyle,
            currencySymbol = currencySymbol,
            isArabic = isArabic,
            onOpenCustomerBalances = onOpenCustomerBalances,
            onOpenCustomerDetails = onOpenCustomerDetails
        )

        RecentTransactionTrendsCard(
            state = state,
            chartStyle = chartStyle,
            onDaysWindowChange = onDaysWindowChange,
            currencySymbol = currencySymbol,
            isArabic = isArabic
        )
    }
}

@Composable
fun OutstandingDebtsSummaryCard(
    state: SummaryDashboardState,
    chartStyle: SummaryChartStyle,
    currencySymbol: String,
    isArabic: Boolean,
    onOpenCustomerBalances: () -> Unit,
    onOpenCustomerDetails: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalLedgerColors.current
    val debtColor = semantic.danger
    val warningColor = semantic.warning
    val successColor = semantic.success
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    val debtors = state.topOutstandingDebtors
    val series = state.recentTransactionSeries

    val showBarDebtors = chartStyle == SummaryChartStyle.BAR
    val hasBarData = debtors.isNotEmpty()
    val hasLineData = series.isNotEmpty() && series.any { it.cumulativeOutstanding > 0.0 }
    val hasChartData = if (showBarDebtors) hasBarData else hasLineData

    var selectedDebtorIdx by remember(debtors.size) { mutableIntStateOf(0) }
    val safeDebtorIdx = selectedDebtorIdx.coerceIn(0, (debtors.size - 1).coerceAtLeast(0))
    val selectedDebtor = debtors.getOrNull(safeDebtorIdx)

    val modelProducer = remember { CartesianChartModelProducer() }
    LaunchedEffect(debtors, series, chartStyle, hasChartData) {
        if (hasChartData) {
            modelProducer.runTransaction {
                if (showBarDebtors) {
                    columnSeries {
                        series(debtors.map { it.outstandingBalance.coerceAtLeast(0.0) })
                    }
                } else {
                    lineSeries {
                        series(series.map { it.cumulativeOutstanding.coerceAtLeast(0.0) })
                    }
                }
            }
        }
    }

    val yFormatter = remember {
        CartesianValueFormatter { _, value, _ -> compactSummaryAxisNumber(value) }
    }
    val xFormatter = remember(debtors, series, showBarDebtors) {
        CartesianValueFormatter { _, x, _ ->
            val idx = x.toInt()
            if (showBarDebtors) {
                debtors.getOrNull(idx)?.shortName ?: ""
            } else {
                series.getOrNull(idx)?.shortLabel ?: ""
            }
        }
    }

    LedgerCard(modifier = modifier.testTag("summary_outstanding_debts_card")) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(semantic.dangerContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountBalanceWallet,
                            contentDescription = if (isArabic) "إجمالي الديون المستحقة" else "Total Outstanding Debts",
                            tint = debtColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = if (isArabic) "إجمالي الديون المستحقة" else "Total Outstanding Debts",
                            style = MaterialTheme.typography.labelLarge,
                            color = labelColor
                        )
                        Text(
                            text = Formatters.formatAmount(state.totalOutstandingDebts, currencySymbol),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = debtColor,
                            modifier = Modifier.testTag("summary_total_outstanding_value")
                        )
                    }
                }

                StatusPill(
                    text = String.format(
                        Locale.US,
                        "%.0f%% %s",
                        state.collectionRatePct,
                        if (isArabic) "تحصيل" else "Collected"
                    ),
                    textColor = successColor,
                    backgroundColor = semantic.successContainer
                )
            }

            // Compact Breakdown Pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SummaryStatChip(
                    label = if (isArabic) "عملاء مدينون" else "Active Debtors",
                    value = "${state.activeDebtorsCount}",
                    tint = MaterialTheme.colorScheme.primary,
                    container = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.weight(1f)
                )
                SummaryStatChip(
                    label = if (isArabic) "ديون متأخرة" else "Overdue",
                    value = "${state.overdueDebtorsCount}",
                    tint = warningColor,
                    container = semantic.warningContainer.copy(alpha = 0.7f),
                    modifier = Modifier.weight(1f)
                )
                SummaryStatChip(
                    label = if (isArabic) "مبلغ التأخير" else "Overdue Bal.",
                    value = Formatters.formatAmount(state.overdueAmount, currencySymbol),
                    tint = debtColor,
                    container = semantic.dangerContainer.copy(alpha = 0.7f),
                    modifier = Modifier.weight(1.25f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (showBarDebtors) {
                        if (isArabic) "أعلى الأرصدة المستحقة حسب العميل" else "Top Outstanding Balances by Customer"
                    } else {
                        if (isArabic) "مسار الرصيد التراكمي للديون (${state.recentDaysWindow} يوم)" else "Cumulative Outstanding Debt (${state.recentDaysWindow}D)"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = labelColor
                )
                TextButton(
                    onClick = onOpenCustomerBalances,
                    modifier = Modifier.testTag("summary_view_balances_btn")
                ) {
                    Text(if (isArabic) "الأرصدة" else "All Balances")
                }
            }

            if (!hasChartData) {
                SummaryChartEmptyBox(
                    message = if (isArabic) {
                        "لا توجد أرصدة ديون مستحقة حالياً لعرض الرسم البياني"
                    } else {
                        "No outstanding customer debts recorded yet"
                    }
                )
            } else {
                ProvideVicoTheme(rememberM3VicoTheme()) {
                    val columnLayer = rememberColumnCartesianLayer(
                        columnProvider = ColumnCartesianLayer.ColumnProvider.series(
                            rememberLineComponent(
                                fill = fill(debtColor),
                                thickness = 16.dp,
                                shape = CorneredShape.rounded(allDp = 6f)
                            )
                        )
                    )
                    val lineLayer = rememberLineCartesianLayer(
                        lineProvider = LineCartesianLayer.LineProvider.series(
                            LineCartesianLayer.rememberLine(
                                fill = LineCartesianLayer.LineFill.single(fill(debtColor)),
                                areaFill = LineCartesianLayer.AreaFill.single(
                                    fill(
                                        ShaderProvider.verticalGradient(
                                            colors = arrayOf(debtColor.copy(alpha = 0.30f), Color.Transparent)
                                        )
                                    )
                                )
                            )
                        )
                    )
                    val chart = if (showBarDebtors) {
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
                        chart = chart,
                        modelProducer = modelProducer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .testTag("summary_outstanding_debts_chart")
                    )
                }

                if (showBarDebtors && debtors.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        debtors.forEachIndexed { idx, debtor ->
                            FilterChip(
                                selected = idx == safeDebtorIdx,
                                onClick = { selectedDebtorIdx = idx },
                                label = {
                                    Text(
                                        text = debtor.shortName,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }

                    selectedDebtor?.let { debtor ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("summary_selected_debtor_card"),
                            shape = RoundedCornerShape(12.dp),
                            color = semantic.dangerContainer.copy(alpha = 0.45f),
                            onClick = { onOpenCustomerDetails(debtor.customerId) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = debtor.customerName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (debtor.isOverdue) {
                                            Icon(
                                                imageVector = Icons.Default.Warning,
                                                contentDescription = if (isArabic) "متأخر" else "Overdue",
                                                tint = warningColor,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "%.1f%% %s",
                                            debtor.sharePercent,
                                            if (isArabic) "من إجمالي الديون" else "of outstanding debts"
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = labelColor
                                    )
                                }
                                Text(
                                    text = Formatters.formatAmount(debtor.outstandingBalance, currencySymbol),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = debtColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RecentTransactionTrendsCard(
    state: SummaryDashboardState,
    chartStyle: SummaryChartStyle,
    onDaysWindowChange: (Int) -> Unit,
    currencySymbol: String,
    isArabic: Boolean,
    modifier: Modifier = Modifier
) {
    val semantic = LocalLedgerColors.current
    val debtColor = semantic.danger
    val paymentColor = semantic.success
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    val series = state.recentTransactionSeries
    val hasData = series.isNotEmpty() && series.any { it.debtsAmount > 0.0 || it.paymentsAmount > 0.0 }

    var selectedDayIdx by remember(series.size) {
        mutableIntStateOf(
            series.indexOfLast { it.transactionCount > 0 }
                .takeIf { it >= 0 } ?: (series.size - 1).coerceAtLeast(0)
        )
    }
    val safeDayIdx = selectedDayIdx.coerceIn(0, (series.size - 1).coerceAtLeast(0))
    val selectedDay = series.getOrNull(safeDayIdx)

    val modelProducer = remember { CartesianChartModelProducer() }
    LaunchedEffect(series, chartStyle, hasData) {
        if (hasData) {
            val debts = series.map { it.debtsAmount.coerceAtLeast(0.0) }
            val payments = series.map { it.paymentsAmount.coerceAtLeast(0.0) }
            modelProducer.runTransaction {
                if (chartStyle == SummaryChartStyle.BAR) {
                    columnSeries {
                        series(debts)
                        series(payments)
                    }
                } else {
                    lineSeries {
                        series(debts)
                        series(payments)
                    }
                }
            }
        }
    }

    val yFormatter = remember {
        CartesianValueFormatter { _, value, _ -> compactSummaryAxisNumber(value) }
    }
    val xFormatter = remember(series) {
        CartesianValueFormatter { _, x, _ ->
            series.getOrNull(x.toInt())?.shortLabel ?: ""
        }
    }

    LedgerCard(modifier = modifier.testTag("summary_recent_trends_card")) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) "اتجاهات المعاملات الحديثة" else "Recent Transaction Trends",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${state.recentPeriodTransactionCount} ${if (isArabic) "معاملة خلال" else "transactions over"} ${state.recentDaysWindow}D",
                        style = MaterialTheme.typography.labelSmall,
                        color = labelColor
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(7, 14, 30).forEach { days ->
                        FilterChip(
                            selected = state.recentDaysWindow == days,
                            onClick = { onDaysWindowChange(days) },
                            label = {
                                Text(
                                    text = if (isArabic) "${days}ي" else "${days}D",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier.testTag("summary_window_${days}d_chip")
                        )
                    }
                }
            }

            // Period totals strip + Legend
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SummaryLegendDot(
                    label = "${if (isArabic) "ديون:" else "Debts:"} ${Formatters.formatAmount(state.recentPeriodDebts, currencySymbol)}",
                    color = debtColor
                )
                SummaryLegendDot(
                    label = "${if (isArabic) "دفعات:" else "Payments:"} ${Formatters.formatAmount(state.recentPeriodPayments, currencySymbol)}",
                    color = paymentColor
                )
            }

            if (!hasData) {
                SummaryChartEmptyBox(
                    message = if (isArabic) {
                        "لا توجد معاملات مسجلة خلال آخر ${state.recentDaysWindow} يوماً"
                    } else {
                        "No recent transactions recorded in the last ${state.recentDaysWindow} days"
                    }
                )
            } else {
                ProvideVicoTheme(rememberM3VicoTheme()) {
                    val columnLayer = rememberColumnCartesianLayer(
                        columnProvider = ColumnCartesianLayer.ColumnProvider.series(
                            rememberLineComponent(
                                fill = fill(debtColor),
                                thickness = 8.dp,
                                shape = CorneredShape.rounded(allDp = 4f)
                            ),
                            rememberLineComponent(
                                fill = fill(paymentColor),
                                thickness = 8.dp,
                                shape = CorneredShape.rounded(allDp = 4f)
                            )
                        ),
                        mergeMode = { ColumnCartesianLayer.MergeMode.Grouped(columnSpacingDp = 3f) }
                    )
                    val lineLayer = rememberLineCartesianLayer(
                        lineProvider = LineCartesianLayer.LineProvider.series(
                            LineCartesianLayer.rememberLine(
                                fill = LineCartesianLayer.LineFill.single(fill(debtColor)),
                                areaFill = LineCartesianLayer.AreaFill.single(
                                    fill(
                                        ShaderProvider.verticalGradient(
                                            colors = arrayOf(debtColor.copy(alpha = 0.28f), Color.Transparent)
                                        )
                                    )
                                )
                            ),
                            LineCartesianLayer.rememberLine(
                                fill = LineCartesianLayer.LineFill.single(fill(paymentColor)),
                                areaFill = LineCartesianLayer.AreaFill.single(
                                    fill(
                                        ShaderProvider.verticalGradient(
                                            colors = arrayOf(paymentColor.copy(alpha = 0.28f), Color.Transparent)
                                        )
                                    )
                                )
                            )
                        )
                    )

                    val chart = if (chartStyle == SummaryChartStyle.BAR) {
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
                        chart = chart,
                        modelProducer = modelProducer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(205.dp)
                            .testTag("summary_recent_trends_chart")
                    )
                }

                // Day selector pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    series.forEachIndexed { idx, pt ->
                        FilterChip(
                            selected = idx == safeDayIdx,
                            onClick = { selectedDayIdx = idx },
                            label = { Text(pt.shortLabel, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                selectedDay?.let { pt ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("summary_selected_day_card"),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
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
                                Text(
                                    text = pt.fullLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${pt.transactionCount} ${if (isArabic) "حركة" else "entries"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = labelColor
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = if (isArabic) "الديون" else "Debts",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = labelColor
                                    )
                                    Text(
                                        text = Formatters.formatAmount(pt.debtsAmount, currencySymbol),
                                        color = debtColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Column {
                                    Text(
                                        text = if (isArabic) "المدفوعات" else "Payments",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = labelColor
                                    )
                                    Text(
                                        text = Formatters.formatAmount(pt.paymentsAmount, currencySymbol),
                                        color = paymentColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = if (isArabic) "الرصيد التراكمي" else "Running Debt",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = labelColor
                                    )
                                    Text(
                                        text = Formatters.formatAmount(pt.cumulativeOutstanding, currencySymbol),
                                        color = MaterialTheme.colorScheme.primary,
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
private fun SummaryStatChip(
    label: String,
    value: String,
    tint: Color,
    container: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = container
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SummaryChartEmptyBox(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(136.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}

@Composable
private fun SummaryLegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun compactSummaryAxisNumber(value: Double): String {
    return when {
        value >= 1_000_000.0 -> String.format(Locale.US, "%.1fM", value / 1_000_000.0)
        value >= 1_000.0 -> String.format(Locale.US, "%.1fK", value / 1_000.0)
        else -> String.format(Locale.US, "%.0f", value)
    }
}
