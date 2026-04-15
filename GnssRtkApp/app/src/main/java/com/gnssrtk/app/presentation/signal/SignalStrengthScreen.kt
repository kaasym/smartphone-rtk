package com.gnssrtk.app.presentation.signal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.gnssrtk.app.domain.model.ConstellationType
import com.gnssrtk.app.domain.model.SatelliteInfo

@Composable
fun SignalStrengthScreen(
    viewModel: SignalViewModel = hiltViewModel()
) {
    val satellites by viewModel.satellites.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            "Signal Strength (CN0)",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))

        val grouped = satellites.groupBy { it.constellation }
            .toSortedMap(compareBy { it.gnssId })

        for ((constellation, sats) in grouped) {
            Text(
                "${constellation.label} (${sats.size})",
                style = MaterialTheme.typography.titleSmall,
                color = constellation.color
            )
            Spacer(modifier = Modifier.height(4.dp))
            Cn0BarChart(
                satellites = sats.sortedBy { it.svid },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
fun Cn0BarChart(
    satellites: List<SatelliteInfo>,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier.horizontalScroll(rememberScrollState())) {
        Canvas(
            modifier = Modifier
                .width((satellites.size * 32 + 40).dp)
                .height(120.dp)
        ) {
            val barWidth = 20.dp.toPx()
            val spacing = 12.dp.toPx()
            val maxCn0 = 50f
            val chartHeight = size.height - 20.dp.toPx()

            for ((index, sat) in satellites.withIndex()) {
                val x = 20.dp.toPx() + index * (barWidth + spacing)
                val barHeight = (sat.cn0 / maxCn0 * chartHeight).coerceAtMost(chartHeight)

                val color = when {
                    sat.cn0 < 20f -> Color(0xFFF44336) // Red
                    sat.cn0 < 30f -> Color(0xFFFFEB3B) // Yellow
                    else -> Color(0xFF4CAF50) // Green
                }

                // L1 bar
                drawRect(
                    color = color,
                    topLeft = Offset(x, chartHeight - barHeight),
                    size = Size(barWidth / 2, barHeight)
                )

                // L5 bar (if dual-freq)
                if (sat.isL5) {
                    drawRect(
                        color = color.copy(alpha = 0.5f),
                        topLeft = Offset(x + barWidth / 2, chartHeight - barHeight * 0.8f),
                        size = Size(barWidth / 2, barHeight * 0.8f)
                    )
                }

                // usedInFix marker
                if (sat.usedInFix) {
                    drawCircle(
                        color = sat.constellation.color,
                        radius = 3.dp.toPx(),
                        center = Offset(x + barWidth / 2, chartHeight - barHeight - 6.dp.toPx())
                    )
                }

                // PRN label
                val paint = android.graphics.Paint().apply {
                    textSize = 8.dp.toPx()
                    textAlign = android.graphics.Paint.Align.CENTER
                    this.color = android.graphics.Color.DKGRAY
                    isAntiAlias = true
                }
                drawContext.canvas.nativeCanvas.drawText(
                    sat.svid.toString(),
                    x + barWidth / 2,
                    size.height,
                    paint
                )
            }
        }
    }
}
