package com.gopinath.medreminder.ui.health

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gopinath.medreminder.core.designsystem.DropdownField
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.data.db.FamilyMemberEntity

data class ChartSeries(val label: String, val color: Color, val points: List<Pair<Long, Double>>)

/**
 * A plain line chart of readings over time. It shows the numbers only: no target bands and no
 * "high" or "low" labels, because judging a reading is for the doctor.
 */
@Composable
fun TrendChart(series: List<ChartSeries>, unit: String, modifier: Modifier = Modifier) {
    val all = series.flatMap { it.points }
    if (all.size < 2) {
        Text("Add two or more readings to see a trend.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val minX = all.minOf { it.first }
    val maxX = all.maxOf { it.first }.let { if (it == minX) minX + 1 else it }
    val rawMin = all.minOf { it.second }
    val rawMax = all.maxOf { it.second }
    val pad = ((rawMax - rawMin) * 0.12).coerceAtLeast(1.0)
    val minY = rawMin - pad
    val maxY = rawMax + pad
    val grid = MaterialTheme.colorScheme.outlineVariant
    val describe = series.joinToString("; ") { s ->
        val v = s.points.map { it.second }
        "${s.label}: latest ${Fmt.quantity(s.points.maxBy { it.first }.second)}, lowest ${Fmt.quantity(v.min())}, highest ${Fmt.quantity(v.max())} $unit"
    }
    Column(modifier.semantics(mergeDescendants = true) { contentDescription = "Trend chart. $describe" }) {
        Row(Modifier.fillMaxWidth().height(160.dp)) {
            Column(Modifier.width(40.dp).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                Text(Fmt.quantity(Math.round(rawMax).toDouble()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Fmt.quantity(Math.round(rawMin).toDouble()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Canvas(Modifier.weight(1f).fillMaxHeight()) {
                fun x(t: Long) = ((t - minX).toFloat() / (maxX - minX)) * size.width
                fun y(v: Double) = size.height - ((v - minY) / (maxY - minY)).toFloat() * size.height
                val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                drawLine(grid, Offset(0f, y(rawMax)), Offset(size.width, y(rawMax)), strokeWidth = 1f, pathEffect = dash)
                drawLine(grid, Offset(0f, y(rawMin)), Offset(size.width, y(rawMin)), strokeWidth = 1f, pathEffect = dash)
                series.forEach { s ->
                    val pts = s.points.sortedBy { it.first }
                    val path = Path()
                    pts.forEachIndexed { i, (t, v) -> if (i == 0) path.moveTo(x(t), y(v)) else path.lineTo(x(t), y(v)) }
                    drawPath(path, s.color, style = Stroke(width = 2.5.dp.toPx()))
                    pts.forEach { (t, v) -> drawCircle(s.color, radius = 3.dp.toPx(), center = Offset(x(t), y(v))) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 40.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(Fmt.dateOfMillis(minX), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Fmt.dateOfMillis(maxX), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (series.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            series.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(s.color))
                    Spacer(Modifier.width(6.dp))
                    Text(s.label, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}


/** Profile picker shown only when there is more than one profile. */
@Composable
fun MemberPicker(members: List<FamilyMemberEntity>, selectedId: String?, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    if (members.size < 2) return
    DropdownField("For", members.firstOrNull { it.id == selectedId } ?: members.first(), members, { "${it.name} (${it.relationship.label})" }, { onSelect(it.id) }, modifier)
}
