package com.polaraicoach.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.polaraicoach.domain.analytics.Baseline
import com.polaraicoach.domain.analytics.Point
import com.polaraicoach.domain.model.HeartRateSample
import com.polaraicoach.domain.model.HypnogramPoint
import com.polaraicoach.domain.model.SleepStage
import com.polaraicoach.ui.theme.Pc
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val dayFmt = DateTimeFormatter.ofPattern("d.MM")

@Composable
private fun rememberProgress(key: Any?): Float {
    val a = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { a.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    return a.value
}

/**
 * Time-series chart over a fixed date window. Missing days are gaps (not zeros).
 * Optional personal-norm band = median ± robust SD from [baseline].
 */
@Composable
fun TrendChart(
    points: List<Point>,
    from: LocalDate,
    to: LocalDate,
    modifier: Modifier = Modifier,
    color: Color = Pc.Cyan,
    bars: Boolean = false,
    baseline: Baseline? = null,
    goal: Double? = null,
    height: Dp = 170.dp,
    yLabel: (Double) -> String = { "%.0f".format(it) },
) {
    val pts = points.filter { !it.date.isBefore(from) && !it.date.isAfter(to) }
    val progress = rememberProgress(pts.hashCode() + from.hashCode())
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = Pc.Muted, fontSize = 10.sp)
    if (pts.isEmpty()) {
        Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
            Text("Brak danych w wybranym okresie", color = Pc.Muted, style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    val days = ChronoUnit.DAYS.between(from, to).toInt().coerceAtLeast(1)
    val values = pts.map { it.value } + listOfNotNull(goal, baseline?.let { it.median + (it.robustSd ?: 0.0) }, baseline?.let { it.median - (it.robustSd ?: 0.0) })
    var minV = values.min()
    var maxV = values.max()
    if (bars) minV = minOf(0.0, minV)
    if (maxV - minV < 1e-6) { maxV += 1; minV -= 1 }
    val pad = (maxV - minV) * 0.08
    val lo = if (bars) minV else minV - pad
    val hi = maxV + pad

    Canvas(modifier.fillMaxWidth().height(height)) {
        val left = 36.dp.toPx()
        val bottom = size.height - 18.dp.toPx()
        val w = size.width - left
        fun x(d: LocalDate) = left + (ChronoUnit.DAYS.between(from, d).toFloat() + 0.5f) / (days + 1) * w
        fun y(v: Double) = (bottom - ((v - lo) / (hi - lo)) * bottom).toFloat()

        // grid + y labels
        listOf(lo, (lo + hi) / 2, hi).forEach { gv ->
            val gy = y(gv)
            drawLine(Pc.Outline, Offset(left, gy), Offset(size.width, gy), 1f)
            drawText(measurer, yLabel(gv), Offset(0f, (gy - 7.dp.toPx()).coerceAtLeast(0f)), labelStyle)
        }
        // personal norm band
        baseline?.let { b ->
            val sd = b.robustSd ?: 0.0
            val top = y(b.median + sd)
            val bot = y(b.median - sd)
            drawRect(Pc.Blue.copy(alpha = 0.12f), Offset(left, top), Size(w, (bot - top).coerceAtLeast(1f)))
            drawLine(Pc.Blue.copy(alpha = 0.6f), Offset(left, y(b.median)), Offset(size.width, y(b.median)), 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        }
        goal?.let { g ->
            drawLine(Pc.Teal, Offset(left, y(g)), Offset(size.width, y(g)), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f)))
        }
        clipRect(right = left + w * progress) {
            if (bars) {
                val bw = (w / (days + 1) * 0.62f).coerceAtLeast(2f)
                pts.forEach { p ->
                    val top = y(p.value)
                    val isLast = p.date == pts.last().date
                    drawRoundRect(
                        brush = Brush.verticalGradient(listOf(if (isLast) Pc.Cyan else color, (if (isLast) Pc.Cyan else color).copy(alpha = 0.35f)), startY = top, endY = y(lo)),
                        topLeft = Offset(x(p.date) - bw / 2, top),
                        size = Size(bw, (y(lo) - top).coerceAtLeast(1f)),
                        cornerRadius = CornerRadius(bw / 3, bw / 3),
                    )
                }
            } else {
                // segments: break the line when a day is missing (gap > 1 day)
                var path = Path()
                var prev: Point? = null
                pts.forEach { p ->
                    val px = x(p.date); val py = y(p.value)
                    if (prev == null || ChronoUnit.DAYS.between(prev!!.date, p.date) > 2) {
                        if (prev != null) { drawPath(path, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round)) ; path = Path() }
                        path.moveTo(px, py)
                    } else path.lineTo(px, py)
                    prev = p
                }
                drawPath(path, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                pts.forEach { p -> drawCircle(color, 3.dp.toPx(), Offset(x(p.date), y(p.value))) }
                drawCircle(Pc.Bg, 2.dp.toPx(), Offset(x(pts.last().date), y(pts.last().value)))
            }
        }
        // x labels
        drawText(measurer, from.format(dayFmt), Offset(left, bottom + 3.dp.toPx()), labelStyle)
        val endLabel = measurer.measure(to.format(dayFmt), labelStyle)
        drawText(endLabel, topLeft = Offset(size.width - endLabel.size.width, bottom + 3.dp.toPx()))
    }
}

@Composable
fun ChartLegend(vararg items: Pair<Color, String>) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        items.forEach { (c, l) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp, 4.dp).background(c, RoundedCornerShape(2.dp)))
                Spacer(Modifier.width(5.dp))
                Text(l, color = Pc.Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

fun stageColor(s: SleepStage): Color = when (s) {
    SleepStage.WAKE -> Pc.Wake
    SleepStage.REM -> Pc.Rem
    SleepStage.LIGHT -> Pc.Light
    SleepStage.DEEP -> Pc.Deep
    SleepStage.UNKNOWN -> Pc.Outline
}

/** Hypnogram: one step per Polar sample; rows WAKE / REM / LIGHT / DEEP. */
@Composable
fun HypnogramChart(points: List<HypnogramPoint>, totalMinutes: Int, modifier: Modifier = Modifier) {
    val progress = rememberProgress(points.hashCode())
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = Pc.Muted, fontSize = 10.sp)
    val rows = listOf(SleepStage.WAKE, SleepStage.REM, SleepStage.LIGHT, SleepStage.DEEP)
    val labels = listOf("Czuwanie", "REM", "Lekki", "Głęboki")
    Canvas(modifier.fillMaxWidth().height(130.dp)) {
        val left = 58.dp.toPx()
        val rowH = size.height / rows.size
        rows.forEachIndexed { i, _ ->
            drawText(measurer, labels[i], Offset(0f, i * rowH + rowH / 2 - 7.dp.toPx()), labelStyle)
            drawLine(Pc.Outline, Offset(left, (i + 1) * rowH), Offset(size.width, (i + 1) * rowH), 1f)
        }
        val total = totalMinutes.coerceAtLeast(points.maxOfOrNull { it.minuteOffset + 1 } ?: 1)
        val w = size.width - left
        clipRect(right = left + w * progress) {
            points.forEachIndexed { idx, p ->
                val row = rows.indexOf(p.stage).takeIf { it >= 0 } ?: return@forEachIndexed
                val end = points.getOrNull(idx + 1)?.minuteOffset ?: total
                val x0 = left + p.minuteOffset.toFloat() / total * w
                val x1 = left + end.toFloat() / total * w
                drawRoundRect(stageColor(p.stage), Offset(x0, row * rowH + rowH * 0.2f), Size((x1 - x0).coerceAtLeast(1f), rowH * 0.6f), CornerRadius(3f, 3f))
            }
        }
    }
}

/** Stacked bar of sleep stage shares. */
@Composable
fun StageBar(deepMin: Double, remMin: Double, lightMin: Double, wakeMin: Double) {
    val total = (deepMin + remMin + lightMin + wakeMin).coerceAtLeast(1.0)
    Column {
        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
            listOf(deepMin to Pc.Deep, lightMin to Pc.Light, remMin to Pc.Rem, wakeMin to Pc.Wake).forEach { (v, c) ->
                if (v > 0) Box(Modifier.weight((v / total).toFloat()).height(14.dp).background(c))
            }
        }
        Spacer(Modifier.height(8.dp))
        ChartLegend(Pc.Deep to "Głęboki", Pc.Light to "Lekki", Pc.Rem to "REM", Pc.Wake to "Przerwy")
    }
}

/** 24 h heart-rate curve from continuous HR samples. */
@Composable
fun HeartRateDayChart(samples: List<HeartRateSample>, modifier: Modifier = Modifier) {
    val progress = rememberProgress(samples.size)
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = Pc.Muted, fontSize = 10.sp)
    if (samples.isEmpty()) {
        Text("Brak próbek tętna dla tego dnia", color = Pc.Muted, style = MaterialTheme.typography.bodySmall); return
    }
    val lo = samples.minOf { it.bpm } - 5
    val hi = samples.maxOf { it.bpm } + 5
    Canvas(modifier.fillMaxWidth().height(150.dp)) {
        val left = 30.dp.toPx()
        val bottom = size.height - 16.dp.toPx()
        val w = size.width - left
        fun x(sec: Int) = left + sec / 86400f * w
        fun y(b: Int) = bottom - (b - lo).toFloat() / (hi - lo) * bottom
        listOf(lo, (lo + hi) / 2, hi).forEach { v ->
            drawLine(Pc.Outline, Offset(left, y(v)), Offset(size.width, y(v)), 1f)
            drawText(measurer, "$v", Offset(0f, (y(v) - 7.dp.toPx()).coerceAtLeast(0f)), labelStyle)
        }
        listOf(0, 6, 12, 18).forEach { h -> drawText(measurer, "%02d:00".format(h), Offset(x(h * 3600), bottom + 2.dp.toPx()), labelStyle) }
        clipRect(right = left + w * progress) {
            val path = Path()
            var prevSec = -10_000
            samples.forEach { s ->
                if (s.secondOfDay - prevSec > 1800) path.moveTo(x(s.secondOfDay), y(s.bpm)) else path.lineTo(x(s.secondOfDay), y(s.bpm))
                prevSec = s.secondOfDay
            }
            drawPath(path, Brush.horizontalGradient(listOf(Pc.Blue, Pc.Cyan)), style = Stroke(2.dp.toPx()))
        }
    }
}

/** Circular gauge (e.g. sleep score 0–100 or ANS charge −10…+10). */
@Composable
fun Gauge(value: Double?, min: Double, max: Double, label: String, display: String?, size: Dp = 110.dp, color: Color = Pc.Cyan) {
    val progress = rememberProgress(value)
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) { drawGauge(value, min, max, progress, color) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(display ?: "—", style = MaterialTheme.typography.titleLarge, color = if (value == null) Pc.Muted else Pc.Text)
            Text(label, style = MaterialTheme.typography.labelSmall, color = Pc.Muted)
        }
    }
}

private fun DrawScope.drawGauge(value: Double?, min: Double, max: Double, progress: Float, color: Color) {
    val stroke = 10.dp.toPx()
    val inset = stroke / 2
    val arcSize = Size(size.width - stroke, size.height - stroke)
    drawArc(Pc.Surface2, 135f, 270f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
    if (value != null) {
        val frac = ((value - min) / (max - min)).coerceIn(0.0, 1.0).toFloat()
        drawArc(Brush.sweepGradient(listOf(Pc.Blue, color, Pc.Blue)), 135f, 270f * frac * progress, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

/** Hourly SleepWise alertness levels (1 = minimal … 6 = very high). Unknown levels are drawn as empty slots. */
@Composable
fun AlertnessChart(hours: List<com.polaraicoach.domain.model.AlertnessHour>, modifier: Modifier = Modifier) {
    val progress = rememberProgress(hours.hashCode())
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = Pc.Muted, fontSize = 10.sp)
    if (hours.isEmpty()) {
        Text("Brak godzinowej prognozy czujności", color = Pc.Muted, style = MaterialTheme.typography.bodySmall); return
    }
    Canvas(modifier.fillMaxWidth().height(110.dp)) {
        val bottom = size.height - 16.dp.toPx()
        val slot = size.width / hours.size
        hours.forEachIndexed { i, h ->
            val lvl = h.level ?: return@forEachIndexed
            val frac = lvl / 6f * progress
            val top = bottom - bottom * frac
            val c = when { lvl <= 2 -> Pc.Attention; lvl <= 3 -> Pc.Blue; else -> Pc.Cyan }
            drawRoundRect(c, Offset(i * slot + slot * 0.15f, top), Size(slot * 0.7f, bottom - top), CornerRadius(4f, 4f))
            if (i % 3 == 0) drawText(measurer, "%02d".format(h.start.hour), Offset(i * slot, bottom + 2.dp.toPx()), labelStyle)
        }
    }
}
