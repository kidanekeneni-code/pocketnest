package com.keneni.finance.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keneni.finance.ui.theme.LocalFinanceColors
import com.keneni.finance.ui.util.CashflowBucketBar
import com.keneni.finance.ui.util.FinanceFormatters
import com.keneni.finance.ui.util.LocalStrings
import java.time.YearMonth
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max

data class MonthlyChartPoint(
    val yearMonth: YearMonth,
    val income: Double,
    val expense: Double
)

data class CategorySlice(
    val categoryId: Long,
    val name: String,
    val iconKey: String,
    val colorHex: Long,
    val amount: Double,
    val percentage: Float
)

@Composable
fun ChartLegendRow(
    modifier: Modifier = Modifier
) {
    val financeColors = LocalFinanceColors.current
    val strings = LocalStrings.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LegendDot(color = financeColors.income, label = strings.income)
        LegendDot(color = financeColors.expense, label = strings.expenses)
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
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
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Crisp Income vs Expenses bar chart with zero animation delay and bar-group tap selection.
 */
@Composable
fun MonthlyCashflowBarChart(
    points: List<MonthlyChartPoint>,
    modifier: Modifier = Modifier,
    selectedIndex: Int? = null,
    onBarGroupClick: ((Int) -> Unit)? = null
) {
    val financeColors = LocalFinanceColors.current
    val highlightColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    val selectedStrokeColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    val safePoints = points.map { pt ->
        val inc = if (pt.income.isFinite() && pt.income > 0.0) pt.income else 0.0
        val exp = if (pt.expense.isFinite() && pt.expense > 0.0) pt.expense else 0.0
        pt.copy(income = inc, expense = exp)
    }
    val rawMax = safePoints.maxOfOrNull { max(it.income, it.expense) } ?: 0.0
    val maxVal = if (rawMax.isFinite() && rawMax > 0.0) rawMax else 1.0

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(172.dp)
                .then(
                    if (onBarGroupClick != null && safePoints.isNotEmpty()) {
                        Modifier.pointerInput(safePoints, onBarGroupClick) {
                            detectTapGestures { offset ->
                                val groupWidth = size.width.toFloat() / safePoints.size
                                val tappedIndex = (offset.x / groupWidth)
                                    .toInt()
                                    .coerceIn(0, safePoints.lastIndex)
                                onBarGroupClick(tappedIndex)
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            val gridLines = 3
            val topPad = 12.dp.toPx()
            val bottomPad = 8.dp.toPx()
            val chartHeight = (size.height - topPad - bottomPad).coerceAtLeast(0f)
            if (chartHeight <= 0f || size.width <= 0f) return@Canvas

            for (i in 0..gridLines) {
                val y = topPad + (chartHeight / gridLines) * i
                drawLine(
                    color = financeColors.chartGrid,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            if (safePoints.isEmpty()) return@Canvas

            val groupWidth = size.width / safePoints.size
            val barWidth = when {
                safePoints.size == 1 -> 34.dp.toPx()
                safePoints.size <= 4 -> (groupWidth * 0.24f).coerceIn(14.dp.toPx(), 24.dp.toPx())
                else -> (groupWidth * 0.30f).coerceIn(5.dp.toPx(), 12.dp.toPx())
            }
            val gapBetweenBars = when {
                safePoints.size == 1 -> 12.dp.toPx()
                safePoints.size <= 4 -> 6.dp.toPx()
                else -> 2.dp.toPx()
            }
            val radius = CornerRadius(
                x = if (safePoints.size > 6) 3.dp.toPx() else 6.dp.toPx(),
                y = if (safePoints.size > 6) 3.dp.toPx() else 6.dp.toPx()
            )

            safePoints.forEachIndexed { index, point ->
                val groupLeft = groupWidth * index
                val centerX = groupLeft + groupWidth / 2f
                val isSelected = selectedIndex == index

                if (isSelected) {
                    val highlightWidth = (barWidth * 2f + gapBetweenBars + 10.dp.toPx())
                        .coerceIn(0f, (groupWidth - 2.dp.toPx()).coerceAtLeast(0f))
                    val highlightLeft = centerX - highlightWidth / 2f
                    if (highlightWidth > 0f) {
                        drawRoundRect(
                            color = highlightColor,
                            topLeft = Offset(highlightLeft, topPad - 4.dp.toPx()),
                            size = Size(highlightWidth, chartHeight + 8.dp.toPx()),
                            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                        )
                        drawRoundRect(
                            color = selectedStrokeColor,
                            topLeft = Offset(highlightLeft, topPad - 4.dp.toPx()),
                            size = Size(highlightWidth, chartHeight + 8.dp.toPx()),
                            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }

                val incomeHeight = ((point.income / maxVal).toFloat() * chartHeight)
                    .coerceIn(0f, chartHeight)
                val expenseHeight = ((point.expense / maxVal).toFloat() * chartHeight)
                    .coerceIn(0f, chartHeight)

                val baseY = topPad + chartHeight

                if (incomeHeight > 0f) {
                    drawRoundRect(
                        color = financeColors.income,
                        topLeft = Offset(centerX - gapBetweenBars / 2f - barWidth, baseY - incomeHeight),
                        size = Size(barWidth, incomeHeight),
                        cornerRadius = radius
                    )
                }
                if (expenseHeight > 0f) {
                    drawRoundRect(
                        color = financeColors.expense,
                        topLeft = Offset(centerX + gapBetweenBars / 2f, baseY - expenseHeight),
                        size = Size(barWidth, expenseHeight),
                        cornerRadius = radius
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            points.forEachIndexed { index, point ->
                val isSelected = selectedIndex == index
                val label = when {
                    points.size == 1 -> FinanceFormatters.formatYearMonth(point.yearMonth)
                    points.size > 6 -> FinanceFormatters.formatShortMonth(point.yearMonth).take(1)
                    else -> FinanceFormatters.formatShortMonth(point.yearMonth)
                }
                Text(
                    text = label,
                    style = if (points.size > 6) {
                        MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                    } else {
                        MaterialTheme.typography.labelSmall
                    },
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Paired Income vs Expenses bar chart for Daily (hourly / today In vs Out) and Weekly (Mon–Sun) periods.
 */
@Composable
fun CashflowBucketBarChart(
    bars: List<CashflowBucketBar>,
    modifier: Modifier = Modifier,
    selectedIndex: Int? = null,
    onBarGroupClick: ((Int) -> Unit)? = null
) {
    val financeColors = LocalFinanceColors.current
    val highlightColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    val selectedStrokeColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    val safeBars = bars.map { bar ->
        bar.copy(
            income = if (bar.income.isFinite() && bar.income > 0.0) bar.income else 0.0,
            expense = if (bar.expense.isFinite() && bar.expense > 0.0) bar.expense else 0.0
        )
    }
    val rawMax = safeBars.maxOfOrNull { max(it.income, it.expense) } ?: 0.0
    val maxVal = if (rawMax.isFinite() && rawMax > 0.0) rawMax else 1.0

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(172.dp)
                .then(
                    if (onBarGroupClick != null && safeBars.isNotEmpty()) {
                        Modifier.pointerInput(safeBars, onBarGroupClick) {
                            detectTapGestures { offset ->
                                val groupWidth = size.width.toFloat() / safeBars.size
                                val tappedIndex = (offset.x / groupWidth)
                                    .toInt()
                                    .coerceIn(0, safeBars.lastIndex)
                                onBarGroupClick(tappedIndex)
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            val gridLines = 3
            val topPad = 12.dp.toPx()
            val bottomPad = 8.dp.toPx()
            val chartHeight = (size.height - topPad - bottomPad).coerceAtLeast(0f)
            if (chartHeight <= 0f || size.width <= 0f) return@Canvas

            for (i in 0..gridLines) {
                val y = topPad + (chartHeight / gridLines) * i
                drawLine(
                    color = financeColors.chartGrid,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            if (safeBars.isEmpty()) return@Canvas

            val groupWidth = size.width / safeBars.size
            val barWidth = when {
                safeBars.size == 1 -> 38.dp.toPx()
                safeBars.size <= 4 -> (groupWidth * 0.24f).coerceIn(14.dp.toPx(), 24.dp.toPx())
                else -> (groupWidth * 0.28f).coerceIn(8.dp.toPx(), 16.dp.toPx())
            }
            val gapBetweenBars = when {
                safeBars.size == 1 -> 14.dp.toPx()
                safeBars.size <= 4 -> 6.dp.toPx()
                else -> 3.dp.toPx()
            }
            val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())

            safeBars.forEachIndexed { index, bar ->
                val groupLeft = groupWidth * index
                val centerX = groupLeft + groupWidth / 2f
                val isSelected = selectedIndex == index

                if (isSelected) {
                    val highlightWidth = (barWidth * 2f + gapBetweenBars + 10.dp.toPx())
                        .coerceIn(0f, (groupWidth - 2.dp.toPx()).coerceAtLeast(0f))
                    val highlightLeft = centerX - highlightWidth / 2f
                    if (highlightWidth > 0f) {
                        drawRoundRect(
                            color = highlightColor,
                            topLeft = Offset(highlightLeft, topPad - 4.dp.toPx()),
                            size = Size(highlightWidth, chartHeight + 8.dp.toPx()),
                            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                        )
                        drawRoundRect(
                            color = selectedStrokeColor,
                            topLeft = Offset(highlightLeft, topPad - 4.dp.toPx()),
                            size = Size(highlightWidth, chartHeight + 8.dp.toPx()),
                            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }

                val incomeHeight = ((bar.income / maxVal).toFloat() * chartHeight)
                    .coerceIn(0f, chartHeight)
                val expenseHeight = ((bar.expense / maxVal).toFloat() * chartHeight)
                    .coerceIn(0f, chartHeight)

                val baseY = topPad + chartHeight

                if (incomeHeight > 0f) {
                    drawRoundRect(
                        color = financeColors.income,
                        topLeft = Offset(centerX - gapBetweenBars / 2f - barWidth, baseY - incomeHeight),
                        size = Size(barWidth, incomeHeight),
                        cornerRadius = radius
                    )
                }
                if (expenseHeight > 0f) {
                    drawRoundRect(
                        color = financeColors.expense,
                        topLeft = Offset(centerX + gapBetweenBars / 2f, baseY - expenseHeight),
                        size = Size(barWidth, expenseHeight),
                        cornerRadius = radius
                    )
                }
            }
        }

        if (safeBars.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                safeBars.forEachIndexed { index, bar ->
                    val isSelected = selectedIndex == index
                    Text(
                        text = bar.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected || bar.isToday) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * Crisp category donut chart with immediate rendering, center summary, and slice tap detection.
 */
@Composable
fun CategoryDonutChart(
    slices: List<CategorySlice>,
    totalAmount: Double,
    currencyCode: String,
    centerLabel: String,
    modifier: Modifier = Modifier,
    selectedCategoryId: Long? = null,
    onSliceClick: ((CategorySlice) -> Unit)? = null
) {
    val financeColors = LocalFinanceColors.current
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val safeTotal = if (totalAmount.isFinite() && totalAmount > 0.0) totalAmount else 0.0
    val safeSlices = slices.mapNotNull { slice ->
        val amt = if (slice.amount.isFinite() && slice.amount > 0.0) slice.amount else 0.0
        if (amt > 0.0) slice.copy(amount = amt) else null
    }

    Box(
        modifier = modifier.size(204.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(190.dp)
                .then(
                    if (onSliceClick != null && safeSlices.isNotEmpty() && safeTotal > 0.0) {
                        Modifier.pointerInput(safeSlices, safeTotal, onSliceClick) {
                            detectTapGestures { offset ->
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val dx = offset.x - cx
                                val dy = offset.y - cy
                                val distance = hypot(dx, dy)

                                val strokeWidth = 24.dp.toPx()
                                val outerRadius = minOf(size.width, size.height) / 2f
                                val innerRadius = outerRadius - strokeWidth
                                val hitPadding = 12.dp.toPx()

                                if (distance in (innerRadius - hitPadding)..(outerRadius + hitPadding)) {
                                    val rawDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                                    val clockwiseFromTop = ((rawDeg + 90f) % 360f + 360f) % 360f
                                    var cumulative = 0f
                                    for (slice in safeSlices) {
                                        val sweep = ((slice.amount / safeTotal).toFloat() * 360f).coerceIn(0f, 360f)
                                        if (clockwiseFromTop >= cumulative && clockwiseFromTop <= cumulative + sweep) {
                                            onSliceClick(slice)
                                            break
                                        }
                                        cumulative += sweep
                                    }
                                }
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            val baseStrokeWidth = 24.dp.toPx()
            val inset = baseStrokeWidth / 2f + 2.dp.toPx()
            val arcW = (size.width - inset * 2f).coerceAtLeast(0f)
            val arcH = (size.height - inset * 2f).coerceAtLeast(0f)
            if (arcW <= 0f || arcH <= 0f) return@Canvas
            val arcSize = Size(arcW, arcH)
            val topLeft = Offset(inset, inset)

            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = baseStrokeWidth)
            )

            if (safeSlices.isNotEmpty() && safeTotal > 0.0) {
                var startAngle = -90f
                val gapDegrees = if (safeSlices.size > 1) 2.5f else 0f
                safeSlices.forEach { slice ->
                    val rawSweep = ((slice.amount / safeTotal).toFloat() * 360f).coerceIn(0f, 360f)
                    val sweep = (rawSweep - gapDegrees).coerceIn(0f, 360f)
                    if (sweep > 0f) {
                        val isSelected = selectedCategoryId == slice.categoryId
                        drawArc(
                            color = Color(slice.colorHex),
                            startAngle = startAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(
                                width = if (isSelected) 28.dp.toPx() else baseStrokeWidth,
                                cap = StrokeCap.Butt
                            )
                        )
                    }
                    startAngle += rawSweep
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = FinanceFormatters.formatCompactMoney(safeTotal, currencyCode),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun BalanceHistoryLineChart(
    points: List<com.keneni.finance.sms.AccountBalancePoint>,
    currencyCode: String,
    modifier: Modifier = Modifier,
    graphPoints: List<com.keneni.finance.ui.util.AccountGraphPoint>? = null
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val financeColors = LocalFinanceColors.current
    val incomeColor = financeColors.income
    val expenseColor = financeColors.expense
    val gridColor = financeColors.chartGrid
    val v123 = com.keneni.finance.ui.util.LocalV123Strings.current

    val safePoints = remember(points, graphPoints) {
        val raw = graphPoints ?: points.map {
            com.keneni.finance.ui.util.AccountGraphPoint(
                balance = it.balance,
                dateEpochMillis = it.dateEpochMillis,
                isExplicitSnapshot = true
            )
        }
        raw.filter { it.balance.isFinite() && it.balance >= 0.0 }
            .sortedBy { it.dateEpochMillis }
    }

    var selectedIndex by remember(safePoints) {
        mutableStateOf(if (safePoints.size == 1) 0 else -1)
    }

    val minBal = safePoints.minOfOrNull { it.balance } ?: 0.0
    val maxBal = safePoints.maxOfOrNull { it.balance } ?: 1.0
    val span = if ((maxBal - minBal).isFinite() && (maxBal - minBal) > 0.0) maxBal - minBal else 1.0
    val dateFormatter = remember {
        java.time.format.DateTimeFormatter.ofPattern("MMM d, HH:mm")
    }
    val selectedPoint = safePoints.getOrNull(selectedIndex)

    Column(
        modifier = modifier.testTag("balance_history_line_chart"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Selected point readout (tap-to-inspect) or subtle hint
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectedPoint != null) {
                val formattedDate = runCatching {
                    java.time.Instant.ofEpochMilli(selectedPoint.dateEpochMillis)
                        .atZone(java.time.ZoneId.systemDefault())
                        .format(dateFormatter)
                }.getOrDefault("")
                val pointTint = when (selectedPoint.isIncoming) {
                    true -> incomeColor
                    false -> expenseColor
                    null -> primaryColor
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = FinanceFormatters.formatMoney(selectedPoint.balance, currencyCode),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = pointTint,
                        modifier = Modifier.testTag("balance_chart_selected_amount")
                    )
                    Text(
                        text = buildString {
                            append(formattedDate)
                            selectedPoint.deltaAmount?.let { delta ->
                                val sign = if (delta >= 0) "+" else "-"
                                append(" · ")
                                append(sign)
                                append(FinanceFormatters.formatCompactMoney(kotlin.math.abs(delta), currencyCode))
                            }
                            if (safePoints.size == 1) {
                                append(" · ")
                                append(v123.chartSinglePointNote)
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("balance_chart_selected_date")
                    )
                }
            } else {
                Text(
                    text = v123.chartTapToInspectHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }

            if (safePoints.size > 1) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(incomeColor, shape = androidx.compose.foundation.shape.CircleShape)
                        )
                        Text(v123.chartIncomingLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(expenseColor, shape = androidx.compose.foundation.shape.CircleShape)
                        )
                        Text(v123.chartOutgoingLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .pointerInput(safePoints) {
                    detectTapGestures { offset ->
                        if (safePoints.isEmpty() || size.width <= 0) return@detectTapGestures
                        if (safePoints.size == 1) {
                            selectedIndex = 0
                        } else {
                            val padX = 10.dp.toPx()
                            val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
                            val relX = ((offset.x - padX) / usableW).coerceIn(0f, 1f)
                            val nearest = kotlin.math.round(relX * (safePoints.size - 1)).toInt()
                                .coerceIn(0, safePoints.lastIndex)
                            selectedIndex = nearest
                        }
                    }
                }
        ) {
            val gridLines = 3
            val topPad = 10.dp.toPx()
            val bottomPad = 10.dp.toPx()
            val padX = 10.dp.toPx()
            val usableW = (size.width - padX * 2f).coerceAtLeast(0f)
            val chartH = (size.height - topPad - bottomPad).coerceAtLeast(0f)
            if (chartH <= 0f || usableW <= 0f) return@Canvas

            for (i in 0..gridLines) {
                val y = topPad + (chartH / gridLines) * i
                drawLine(
                    color = gridColor,
                    start = androidx.compose.ui.geometry.Offset(0f, y),
                    end = androidx.compose.ui.geometry.Offset(size.width, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            if (safePoints.isEmpty()) return@Canvas

            val stepX = if (safePoints.size > 1) usableW / (safePoints.size - 1) else usableW / 2f
            val pathPoints = safePoints.mapIndexed { index, pt ->
                val x = if (safePoints.size > 1) padX + index * stepX else size.width / 2f
                val normalized = ((pt.balance - minBal) / span).toFloat().coerceIn(0f, 1f)
                val y = if (safePoints.size == 1) topPad + chartH / 2f else topPad + chartH * (1f - normalized)
                androidx.compose.ui.geometry.Offset(x, y)
            }

            if (pathPoints.size == 1) {
                val ptColor = when (safePoints.first().isIncoming) {
                    true -> incomeColor
                    false -> expenseColor
                    null -> primaryColor
                }
                drawCircle(
                    color = ptColor.copy(alpha = 0.22f),
                    radius = 12.dp.toPx(),
                    center = pathPoints.first()
                )
                drawCircle(
                    color = ptColor,
                    radius = 5.5.dp.toPx(),
                    center = pathPoints.first()
                )
            } else {
                // Draw colored segments based on balance movement direction (up=income, down=expense)
                for (i in 0 until pathPoints.lastIndex) {
                    val segColor = when {
                        safePoints[i + 1].balance > safePoints[i].balance -> incomeColor
                        safePoints[i + 1].balance < safePoints[i].balance -> expenseColor
                        else -> primaryColor
                    }
                    drawLine(
                        color = segColor,
                        start = pathPoints[i],
                        end = pathPoints[i + 1],
                        strokeWidth = 2.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Vertical guide for selected point
                if (selectedIndex in pathPoints.indices) {
                    val selOffset = pathPoints[selectedIndex]
                    drawLine(
                        color = primaryColor.copy(alpha = 0.45f),
                        start = androidx.compose.ui.geometry.Offset(selOffset.x, topPad),
                        end = androidx.compose.ui.geometry.Offset(selOffset.x, size.height - bottomPad),
                        strokeWidth = 1.25.dp.toPx()
                    )
                }

                pathPoints.forEachIndexed { idx, offset ->
                    val pt = safePoints[idx]
                    val dotColor = when (pt.isIncoming) {
                        true -> incomeColor
                        false -> expenseColor
                        null -> primaryColor
                    }
                    val isSelected = idx == selectedIndex
                    if (isSelected) {
                        drawCircle(
                            color = dotColor.copy(alpha = 0.24f),
                            radius = 9.dp.toPx(),
                            center = offset
                        )
                    }
                    drawCircle(
                        color = dotColor,
                        radius = if (isSelected) 5.dp.toPx() else 3.2.dp.toPx(),
                        center = offset
                    )
                }
            }
        }
    }
}


