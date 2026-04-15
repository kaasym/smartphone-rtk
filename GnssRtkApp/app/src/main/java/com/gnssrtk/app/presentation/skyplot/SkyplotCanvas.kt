package com.gnssrtk.app.presentation.skyplot

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import com.gnssrtk.app.domain.model.SatelliteInfo
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SkyplotCanvas(
    satellites: List<SatelliteInfo>,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
    ) {
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val radius = size.width / 2f * 0.9f

        // Background circles (elevation rings)
        val elevations = listOf(0f, 30f, 60f)
        for (el in elevations) {
            val r = radius * (90f - el) / 90f
            drawCircle(
                color = Color.LightGray,
                radius = r,
                center = Offset(centerX, centerY),
                style = Stroke(width = 1.dp.toPx())
            )
        }

        // Center point (90° elevation)
        drawCircle(
            color = Color.LightGray,
            radius = 3.dp.toPx(),
            center = Offset(centerX, centerY)
        )

        // Cardinal lines
        val cardinals = listOf(0f, 90f, 180f, 270f) // N, E, S, W
        for (azimuth in cardinals) {
            val rad = Math.toRadians(azimuth.toDouble())
            drawLine(
                color = Color.LightGray,
                start = Offset(centerX, centerY),
                end = Offset(
                    centerX + radius * sin(rad).toFloat(),
                    centerY - radius * cos(rad).toFloat()
                ),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Cardinal labels
        drawCardinalLabels(centerX, centerY, radius)

        // Draw satellites
        for (sat in satellites) {
            drawSatellite(sat, centerX, centerY, radius)
        }
    }
}

private fun DrawScope.drawCardinalLabels(cx: Float, cy: Float, radius: Float) {
    val labels = listOf("N" to 0f, "E" to 90f, "S" to 180f, "W" to 270f)
    val paint = android.graphics.Paint().apply {
        textSize = 14.dp.toPx()
        textAlign = android.graphics.Paint.Align.CENTER
        color = android.graphics.Color.DKGRAY
        isAntiAlias = true
    }

    for ((label, azimuth) in labels) {
        val rad = Math.toRadians(azimuth.toDouble())
        val offset = radius + 16.dp.toPx()
        val x = cx + offset * sin(rad).toFloat()
        val y = cy - offset * cos(rad).toFloat() + paint.textSize / 3f
        drawContext.canvas.nativeCanvas.drawText(label, x, y, paint)
    }
}

private fun DrawScope.drawSatellite(sat: SatelliteInfo, cx: Float, cy: Float, radius: Float) {
    val rad = Math.toRadians(sat.azimuth.toDouble())
    val r = radius * (90f - sat.elevation) / 90f
    val x = cx + r * sin(rad).toFloat()
    val y = cy - r * cos(rad).toFloat()

    val satRadius = (4.dp.toPx() + sat.cn0 / 50f * 8.dp.toPx())
    val color = sat.constellation.color

    if (sat.usedInFix) {
        drawCircle(color = color, radius = satRadius, center = Offset(x, y))
    } else {
        drawCircle(
            color = color,
            radius = satRadius,
            center = Offset(x, y),
            style = Stroke(width = 2.dp.toPx())
        )
    }

    // L5 indicator (inner ring)
    if (sat.isL5) {
        drawCircle(
            color = Color.White,
            radius = satRadius * 0.4f,
            center = Offset(x, y)
        )
    }

    // PRN label
    val paint = android.graphics.Paint().apply {
        textSize = 9.dp.toPx()
        textAlign = android.graphics.Paint.Align.CENTER
        this.color = if (sat.usedInFix) android.graphics.Color.WHITE else sat.constellation.color.hashCode()
        isAntiAlias = true
    }
    drawContext.canvas.nativeCanvas.drawText(
        sat.svid.toString(),
        x,
        y + paint.textSize / 3f,
        paint
    )
}
