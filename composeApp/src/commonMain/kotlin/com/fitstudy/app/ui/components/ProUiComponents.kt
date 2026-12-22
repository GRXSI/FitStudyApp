package com.fitstudy.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fitstudy.app.ui.theme.fitStudyAccents
import com.fitstudy.shared.domain.analytics.DailyWeightPoint
import com.fitstudy.shared.domain.dashboard.CoachAdvice
import com.fitstudy.shared.domain.dashboard.CoachPriority
import com.fitstudy.shared.domain.dashboard.DailyActivityBar
import kotlin.math.roundToInt

@Composable
fun ProCard(
    modifier: Modifier = Modifier,
    accentBorder: Color? = null,
    containerColor: Color = MaterialTheme.fitStudyAccents.cardElevated,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val borderColor = accentBorder?.copy(alpha = 0.45f) ?: MaterialTheme.fitStudyAccents.cardBorder
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (icon != null) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.fitStudyAccents.mutedText
                    )
                }
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun CircularMetricRing(
    progress: Float,
    valueText: String,
    labelText: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 128.dp,
    strokeWidth: Dp = 11.dp
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "metricRing"
    )
    val trackColor = accentColor.copy(alpha = 0.16f)

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (animatedProgress > 0.005f) {
                drawArc(
                    color = accentColor,
                    startAngle = -90f,
                    sweepAngle = 360f * animatedProgress,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.fitStudyAccents.mutedText,
                maxLines = 1
            )
        }
    }
}

@Composable
fun MacroPillBar(
    label: String,
    currentG: Double,
    targetG: Int,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val ratio = (currentG.toFloat() / maxOf(1, targetG)).coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = ratio,
        animationSpec = tween(durationMillis = 450),
        label = "macroBar"
    )
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.fitStudyAccents.mutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${currentG.roundToInt()} / ${targetG}g",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
        ) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(
                color = accentColor.copy(alpha = 0.18f),
                size = size,
                cornerRadius = radius
            )
            if (animated > 0.01f) {
                drawRoundRect(
                    color = accentColor,
                    size = Size(size.width * animated, size.height),
                    cornerRadius = radius
                )
            }
        }
    }
}

@Composable
fun StatTile(
    label: String,
    value: String,
    sublabel: String? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.fitStudyAccents.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.fitStudyAccents.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            if (sublabel != null) {
                Text(
                    text = sublabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun WeeklyActivityBarChart(
    bars: List<DailyActivityBar>,
    valueSelector: (DailyActivityBar) -> Int,
    accentColor: Color,
    unitLabel: String,
    modifier: Modifier = Modifier
) {
    if (bars.isEmpty()) return
    val maxVal = maxOf(1, bars.maxOf(valueSelector))
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Bottom
        ) {
            bars.forEachIndexed { idx, bar ->
                val value = valueSelector(bar).coerceAtLeast(0)
                val fraction = (value.toFloat() / maxVal.toFloat()).coerceIn(0.06f, 1f)
                val isToday = idx == bars.lastIndex
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                    modifier = Modifier.weight(1f)
                ) {
                    if (value > 0) {
                        Text(
                            text = value.toString(),
                            fontSize = 10.sp,
                            color = if (isToday) accentColor else MaterialTheme.fitStudyAccents.mutedText,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .width(18.dp)
                            .height((56f * fraction).dp)
                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                            .background(
                                if (value == 0) {
                                    accentColor.copy(alpha = 0.14f)
                                } else if (isToday) {
                                    accentColor
                                } else {
                                    accentColor.copy(alpha = 0.55f)
                                }
                            )
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            bars.forEachIndexed { idx, bar ->
                val isToday = idx == bars.lastIndex
                Text(
                    text = bar.labelDe,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                    color = if (isToday) accentColor else MaterialTheme.fitStudyAccents.mutedText
                )
            }
        }
        Text(
            text = "Einheit: $unitLabel (letzte 7 Tage)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.fitStudyAccents.mutedText
        )
    }
}

@Composable
fun CoachHeroCard(
    advice: CoachAdvice,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = MaterialTheme.fitStudyAccents
    val badgeColor = when (advice.priority) {
        CoachPriority.EXAM_FOCUS -> accents.study
        CoachPriority.RECOVERY -> accents.water
        CoachPriority.PROTEIN_BOOST -> accents.nutrition
        CoachPriority.PR_READY -> accents.training
        CoachPriority.BALANCED -> accents.training
    }
    val gradient = Brush.linearGradient(
        colors = listOf(accents.heroStart, accents.heroEnd)
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(gradient)
            .padding(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = badgeColor.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = FitStudyIcons.Sparkle,
                            contentDescription = null,
                            tint = badgeColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Smart Coach · ${advice.badgeDe}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Text(
                text = advice.headlineDe,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = advice.reasonDe,
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFD8E4EA)
            )
            Button(
                onClick = onActionClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = badgeColor,
                    contentColor = Color(0xFF061214)
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(advice.actionLabelDe, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun LiveSessionMiniBar(
    title: String,
    subtitle: String,
    accentColor: Color,
    isPaused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = accentColor.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (isPaused) Color(0xFFF59E0B) else accentColor)
                )
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.fitStudyAccents.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = "Öffnen →",
                style = MaterialTheme.typography.labelLarge,
                color = accentColor
            )
        }
    }
}

@Composable
fun WeightTrendLineChart(
    points: List<DailyWeightPoint>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    if (points.size < 2) {
        Text(
            text = "Mindestens 2 Gewichtsmessungen nötig, um deinen Trend zu zeichnen.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.fitStudyAccents.mutedText,
            modifier = modifier
        )
        return
    }
    val sorted = points.sortedBy { it.date }
    val minW = sorted.minOf { it.weightKg }
    val maxW = sorted.maxOf { it.weightKg }
    val span = (maxW - minW).coerceAtLeast(0.5)
    val paddedMin = minW - span * 0.15
    val paddedMax = maxW + span * 0.15
    val range = (paddedMax - paddedMin).coerceAtLeast(0.5)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Max: ${formatOneDecimalDe(maxW)} kg",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.fitStudyAccents.mutedText
            )
            Text(
                text = "Aktuell: ${formatOneDecimalDe(sorted.last().weightKg)} kg",
                style = MaterialTheme.typography.labelMedium,
                color = accentColor,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Min: ${formatOneDecimalDe(minW)} kg",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.fitStudyAccents.mutedText
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
        ) {
            val padX = 16f
            val padY = 16f
            val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
            val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
            val coords = sorted.mapIndexed { idx, p ->
                val x = padX + usableW * (idx.toFloat() / (sorted.lastIndex).coerceAtLeast(1))
                val normY = ((p.weightKg - paddedMin) / range).toFloat().coerceIn(0f, 1f)
                val y = size.height - padY - usableH * normY
                Offset(x, y)
            }
            for (i in 0 until coords.lastIndex) {
                drawLine(
                    color = accentColor,
                    start = coords[i],
                    end = coords[i + 1],
                    strokeWidth = 4.5f,
                    cap = StrokeCap.Round
                )
            }
            coords.forEachIndexed { idx, pt ->
                drawCircle(
                    color = if (idx == coords.lastIndex) accentColor else accentColor.copy(alpha = 0.7f),
                    radius = if (idx == coords.lastIndex) 6.5f else 4.2f,
                    center = pt
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatDateDe(sorted.first().date),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.fitStudyAccents.mutedText
            )
            Text(
                text = "${sorted.size} Messungen",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.fitStudyAccents.mutedText
            )
            Text(
                text = formatDateDe(sorted.last().date),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.fitStudyAccents.mutedText
            )
        }
    }
}

@Composable
fun MuscleVolumeBars(
    volumes: Map<String, Int>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    if (volumes.isEmpty()) {
        Text(
            text = "Noch keine Kraftsätze in den letzten 7 Tagen protokolliert.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.fitStudyAccents.mutedText,
            modifier = modifier
        )
        return
    }
    val sorted = volumes.entries.sortedByDescending { it.value }
    val maxSets = maxOf(12, sorted.maxOf { it.value })
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        sorted.forEach { (muscle, sets) ->
            val ratio = (sets.toFloat() / maxSets.toFloat()).coerceIn(0.05f, 1f)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = muscle,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "$sets Sätze",
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                ) {
                    val radius = CornerRadius(size.height / 2f, size.height / 2f)
                    drawRoundRect(
                        color = accentColor.copy(alpha = 0.16f),
                        size = size,
                        cornerRadius = radius
                    )
                    drawRoundRect(
                        color = accentColor,
                        size = Size(size.width * ratio, size.height),
                        cornerRadius = radius
                    )
                }
            }
        }
        Text(
            text = "Richtwert für Hypertrophie: ca. 10–18 Arbeitssätze pro Muskelgruppe/Woche.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.fitStudyAccents.mutedText
        )
    }
}
