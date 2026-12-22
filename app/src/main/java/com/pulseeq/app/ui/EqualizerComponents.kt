package com.pulseeq.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import com.pulseeq.app.audio.FinderChannel
import com.pulseeq.app.audio.HeadsetStatus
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

@Composable
fun AcefastW5ControlCard(
    status: HeadsetStatus,
    autoEqEnabled: Boolean,
    onRequestPermission: () -> Unit,
    onRefresh: () -> Unit,
    onToggleAutoEq: () -> Unit,
    onToggleFinder: (FinderChannel) -> Unit,
    onOpenGuide: () -> Unit,
    onPrevTrack: () -> Unit,
    onPlayPause: () -> Unit,
    onNextTrack: () -> Unit,
    onVolumeChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(PulseColors.CardDark)
            .border(
                1.dp,
                if (status.isConnected) PulseColors.CyanAccent.copy(alpha = 0.5f) else PulseColors.BorderSubtle,
                RoundedCornerShape(16.dp)
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header Row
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
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (status.isConnected) PulseColors.CyanAccent.copy(alpha = 0.16f)
                            else PulseColors.SurfaceElevated
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = if (status.isConnected) PulseColors.CyanAccent else PulseColors.TextSecondary
                    )
                }
                Column {
                    Text(
                        text = "ACEFAST W5 Hybrid ANC",
                        color = PulseColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = status.deviceName,
                        color = if (status.isConnected) PulseColors.GreenActive else PulseColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            IconButton(onClick = onRefresh) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "تحديث",
                    tint = PulseColors.TextSecondary
                )
            }
        }

        // Specs & Active Codec Badges
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SpecBadge(text = status.codecName, accent = PulseColors.CyanAccent, modifier = Modifier.weight(1f))
            SpecBadge(text = "-52dB ANC", accent = PulseColors.VioletAccent, modifier = Modifier.weight(1f))
            SpecBadge(text = "13mm • 30H", accent = PulseColors.GreenActive, modifier = Modifier.weight(1f))
        }

        // Permission prompt if Bluetooth permissions are not granted
        if (!status.hasBluetoothPermission) {
            OutlinedButton(
                onClick = onRequestPermission,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = PulseColors.SurfaceElevated,
                    contentColor = PulseColors.CyanAccent
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bluetooth,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("تفعيل صلاحية البلوتوث لقراءة البطارية والكودك", fontSize = 12.sp)
            }
        }

        // Battery Row
        if (status.leftBattery != null || status.rightBattery != null || status.caseBattery != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BatteryPill(
                    label = "يسار (L)",
                    percent = status.leftBattery,
                    isCharging = status.isLeftCharging,
                    modifier = Modifier.weight(1f)
                )
                BatteryPill(
                    label = "يمين (R)",
                    percent = status.rightBattery,
                    isCharging = status.isRightCharging,
                    modifier = Modifier.weight(1f)
                )
                BatteryPill(
                    label = "العلبة",
                    percent = status.caseBattery,
                    isCharging = status.isCaseCharging,
                    modifier = Modifier.weight(1f)
                )
            }
        } else if (status.genericBattery != null) {
            BatteryPill(
                label = "بطارية السماعة",
                percent = status.genericBattery,
                isCharging = false,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Find My Earbuds (L / R / Both)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(PulseColors.SurfaceElevated)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "العثور على السماعة (Find My W5)",
                color = PulseColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FinderButton(
                    label = if (status.finderChannel == FinderChannel.LEFT) "إيقاف L" else "رن يسار (L)",
                    active = status.finderChannel == FinderChannel.LEFT,
                    onClick = { onToggleFinder(FinderChannel.LEFT) },
                    modifier = Modifier.weight(1f)
                )
                FinderButton(
                    label = if (status.finderChannel == FinderChannel.RIGHT) "إيقاف R" else "رن يمين (R)",
                    active = status.finderChannel == FinderChannel.RIGHT,
                    onClick = { onToggleFinder(FinderChannel.RIGHT) },
                    modifier = Modifier.weight(1f)
                )
                FinderButton(
                    label = if (status.finderChannel == FinderChannel.BOTH) "إيقاف" else "الكل",
                    active = status.finderChannel == FinderChannel.BOTH,
                    onClick = { onToggleFinder(FinderChannel.BOTH) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Media Playback Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(PulseColors.SurfaceElevated)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onPrevTrack) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "السابق",
                    tint = PulseColors.TextPrimary
                )
            }
            IconButton(
                onClick = onPlayPause,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(PulseColors.CyanAccent.copy(alpha = 0.2f))
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "تشغيل / إيقاف",
                    tint = PulseColors.CyanAccent
                )
            }
            IconButton(onClick = onNextTrack) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "التالي",
                    tint = PulseColors.TextPrimary
                )
            }
        }

        // Volume Slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.VolumeUp,
                contentDescription = null,
                tint = PulseColors.CyanAccent,
                modifier = Modifier.size(20.dp)
            )
            Slider(
                value = status.volumeRatio,
                onValueChange = onVolumeChange,
                colors = SliderDefaults.colors(
                    thumbColor = PulseColors.CyanAccent,
                    activeTrackColor = PulseColors.CyanAccent,
                    inactiveTrackColor = PulseColors.SurfaceElevated
                ),
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${(status.volumeRatio * 100).roundToInt()}%",
                color = PulseColors.TextSecondary,
                fontSize = 11.sp
            )
        }

        // Auto-EQ toggle + Touch/ANC Guide Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "تطبيق توازن W5 تلقائياً عند التوصيل",
                color = PulseColors.TextSecondary,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = autoEqEnabled,
                onCheckedChange = { onToggleAutoEq() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.Black,
                    checkedTrackColor = PulseColors.CyanAccent
                )
            )
        }

        OutlinedButton(
            onClick = onOpenGuide,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = PulseColors.SurfaceElevated,
                contentColor = PulseColors.VioletAccent
            )
        ) {
            Icon(
                imageVector = Icons.Rounded.TouchApp,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text("دليل أوضاع ANC واللمس لـ ACEFAST W5", fontSize = 12.sp)
        }
    }
}

@Composable
private fun SpecBadge(text: String, accent: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.12f))
            .padding(vertical = 5.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = accent,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun FinderButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (active) Color(0xFFFF5252).copy(alpha = 0.2f) else PulseColors.CardDark,
            contentColor = if (active) Color(0xFFFF5252) else PulseColors.CyanAccent
        )
    ) {
        Text(text = label, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun BatteryPill(
    label: String,
    percent: Int?,
    isCharging: Boolean,
    modifier: Modifier = Modifier
) {
    val pctText = if (percent != null) "$percent%${if (isCharging) " ⚡" else ""}" else "--"
    val color = when {
        percent == null -> PulseColors.TextSecondary
        percent <= 20 -> Color(0xFFFF5252)
        else -> PulseColors.GreenActive
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(PulseColors.SurfaceElevated)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = label, color = PulseColors.TextSecondary, fontSize = 10.sp)
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = pctText, color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}
