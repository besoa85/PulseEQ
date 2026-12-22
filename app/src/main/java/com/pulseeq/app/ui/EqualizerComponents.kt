package com.pulseeq.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulseeq.app.audio.EqBand
import kotlin.math.roundToInt

@Composable
fun FrequencyCurveCanvas(
    bands: List<EqBand>,
    isEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(110.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(PulseColors.CardDark)
            .border(1.dp, PulseColors.BorderSubtle, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val midY = h / 2f

            // Grid lines
            drawLine(
                color = PulseColors.BorderSubtle.copy(alpha = 0.7f),
                start = Offset(0f, midY),
                end = Offset(w, midY),
                strokeWidth = 1.5f
            )
            drawLine(
                color = PulseColors.BorderSubtle.copy(alpha = 0.35f),
                start = Offset(0f, h * 0.25f),
                end = Offset(w, h * 0.25f),
                strokeWidth = 1f
            )
            drawLine(
                color = PulseColors.BorderSubtle.copy(alpha = 0.35f),
                start = Offset(0f, h * 0.75f),
                end = Offset(w, h * 0.75f),
                strokeWidth = 1f
            )

            if (bands.isEmpty()) return@Canvas

            val points = bands.mapIndexed { index, band ->
                val x = if (bands.size == 1) w / 2f else (index.toFloat() / (bands.size - 1)) * w
                val range = (band.maxMb - band.minMb).coerceAtLeast(1)
                val normalized = (band.levelMb - band.minMb).toFloat() / range.toFloat() // 0..1
                val y = h - (normalized * h * 0.84f + h * 0.08f)
                Offset(x, y)
            }

            val linePath = Path().apply {
                moveTo(points.first().x, points.first().y)
                for (i in 0 until points.size - 1) {
                    val p0 = points[i]
                    val p1 = points[i + 1]
                    val cx = (p0.x + p1.x) / 2f
                    cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                }
            }

            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(points.last().x, h)
                lineTo(points.first().x, h)
                close()
            }

            val primaryColor = if (isEnabled) PulseColors.CyanAccent else PulseColors.TextSecondary
            val secondaryColor = if (isEnabled) PulseColors.VioletAccent else PulseColors.TextSecondary

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.28f),
                        secondaryColor.copy(alpha = 0.04f)
                    )
                )
            )

            drawPath(
                path = linePath,
                brush = Brush.horizontalGradient(listOf(primaryColor, secondaryColor)),
                style = Stroke(width = 3.5f, cap = StrokeCap.Round)
            )

            points.forEach { pt ->
                drawCircle(
                    color = PulseColors.BgDark,
                    radius = 6f,
                    center = pt
                )
                drawCircle(
                    color = primaryColor,
                    radius = 4f,
                    center = pt
                )
            }
        }
    }
}

@Composable
fun VerticalEqSlider(
    band: EqBand,
    isEnabled: Boolean,
    onLevelChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var trackHeightPx by remember { mutableFloatStateOf(1f) }
    val range = (band.maxMb - band.minMb).coerceAtLeast(1)
    val fraction = ((band.levelMb - band.minMb).toFloat() / range.toFloat()).coerceIn(0f, 1f)

    fun updateFromY(y: Float) {
        val clampedRatio = (1f - (y / trackHeightPx)).coerceIn(0f, 1f)
        val newMb = (band.minMb + clampedRatio * range).roundToInt()
        onLevelChange(newMb)
    }

    val accent = if (isEnabled) PulseColors.CyanAccent else PulseColors.TextSecondary

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // dB value
        val dbText = if (band.dbValue >= 0) {
            String.format("+%.0f", band.dbValue)
        } else {
            String.format("%.0f", band.dbValue)
        }
        Text(
            text = "${dbText}dB",
            color = if (isEnabled) PulseColors.TextPrimary else PulseColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Vertical Fader Track
        Box(
            modifier = Modifier
                .width(42.dp)
                .height(185.dp)
                .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                .pointerInput(band.index, band.minMb, band.maxMb) {
                    detectTapGestures { offset -> updateFromY(offset.y) }
                }
                .pointerInput(band.index, band.minMb, band.maxMb) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        updateFromY(change.position.y)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val centerX = size.width / 2f
                val h = size.height
                val midY = h / 2f
                val thumbY = h - (fraction * h)

                // Background rail
                drawLine(
                    color = PulseColors.SurfaceElevated,
                    start = Offset(centerX, 8f),
                    end = Offset(centerX, h - 8f),
                    strokeWidth = 8f,
                    cap = StrokeCap.Round
                )

                // Zero tick mark
                drawLine(
                    color = PulseColors.BorderSubtle,
                    start = Offset(centerX - 12f, midY),
                    end = Offset(centerX + 12f, midY),
                    strokeWidth = 2f
                )

                // Active fill from 0 dB center to thumb
                drawLine(
                    brush = Brush.verticalGradient(
                        colors = listOf(PulseColors.CyanAccent, PulseColors.VioletAccent)
                    ),
                    start = Offset(centerX, midY),
                    end = Offset(centerX, thumbY.coerceIn(8f, h - 8f)),
                    strokeWidth = 8f,
                    cap = StrokeCap.Round,
                    alpha = if (isEnabled) 1f else 0.35f
                )

                // Thumb glow + circle
                val clampedThumbY = thumbY.coerceIn(12f, h - 12f)
                drawCircle(
                    color = accent.copy(alpha = 0.25f),
                    radius = 15f,
                    center = Offset(centerX, clampedThumbY)
                )
                drawCircle(
                    color = accent,
                    radius = 9f,
                    center = Offset(centerX, clampedThumbY)
                )
                drawCircle(
                    color = PulseColors.BgDark,
                    radius = 3.5f,
                    center = Offset(centerX, clampedThumbY)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Frequency Label
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(PulseColors.SurfaceElevated)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text(
                text = band.label,
                color = PulseColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun EffectSliderRow(
    title: String,
    subtitle: String,
    value: Float,
    enabled: Boolean,
    supported: Boolean,
    accentColor: Color,
    onValueChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PulseColors.CardDark)
            .border(1.dp, PulseColors.BorderSubtle, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = title,
                    color = PulseColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (supported) subtitle else "غير مدعوم على هذا الجهاز",
                    color = PulseColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.15f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "${(value * 100).roundToInt()}%",
                    color = accentColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Slider(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled && supported,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = PulseColors.SurfaceElevated
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
