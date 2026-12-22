package com.pulseeq.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pulseeq.app.audio.AudioMode
import com.pulseeq.app.audio.EqualizerViewModel
import com.pulseeq.app.ui.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        setContent {
            PulseEQTheme {
                val vm: EqualizerViewModel = viewModel()
                PulseEqScreen(vm)
            }
        }
    }
}

@Composable
fun PulseEqScreen(vm: EqualizerViewModel) {
    val state by vm.uiState.collectAsState()
    var showSaveDialog by remember { mutableStateOf(false) }
    var showW5GuideDialog by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf("") }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            vm.playAudioUri(uri)
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        vm.onBluetoothPermissionUpdated()
    }

    Scaffold(
        containerColor = PulseColors.BgDark
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Header + Power Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(PulseColors.CyanAccent.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = PulseColors.CyanAccent
                        )
                    }
                    Column {
                        Text(
                            text = "ACEFAST W5 EQ",
                            color = PulseColors.TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = state.statusMessage,
                            color = if (state.isEnabled) PulseColors.GreenActive else PulseColors.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Master Power Toggle
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            if (state.isEnabled) PulseColors.CyanAccent else PulseColors.SurfaceElevated
                        )
                        .border(
                            1.5.dp,
                            if (state.isEnabled) PulseColors.CyanAccent else PulseColors.BorderSubtle,
                            CircleShape
                        )
                        .clickable { vm.togglePower() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = "Power",
                        tint = if (state.isEnabled) Color.Black else PulseColors.TextSecondary
                    )
                }
            }

            // Mode Switcher (Global Mix vs Built-in Player)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(PulseColors.CardDark)
                    .border(1.dp, PulseColors.BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ModeTab(
                    label = "صوت النظام (Global)",
                    selected = state.audioMode == AudioMode.GLOBAL_MIX,
                    onClick = { vm.switchMode(AudioMode.GLOBAL_MIX) },
                    modifier = Modifier.weight(1f)
                )
                ModeTab(
                    label = "المشغل الداخلي (Player)",
                    selected = state.audioMode == AudioMode.BUILT_IN_PLAYER,
                    onClick = { vm.switchMode(AudioMode.BUILT_IN_PLAYER) },
                    modifier = Modifier.weight(1f)
                )
            }

            // Quick Audio Test / File Picker Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { vm.toggleDemoSynth() },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (state.isDemoPlaying) PulseColors.VioletAccent.copy(alpha = 0.2f) else PulseColors.CardDark,
                        contentColor = if (state.isDemoPlaying) PulseColors.VioletAccent else PulseColors.TextPrimary
                    )
                ) {
                    Icon(
                        imageVector = if (state.isDemoPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (state.isDemoPlaying) "إيقاف التجربة" else "صوت تجريبي",
                        fontSize = 12.sp
                    )
                }

                OutlinedButton(
                    onClick = { audioPicker.launch("audio/*") },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = PulseColors.CardDark,
                        contentColor = PulseColors.CyanAccent
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LibraryMusic,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(text = "اختر ملف صوتي", fontSize = 12.sp)
                }
            }

            // Track Player Mini-Bar when a file is loaded
            if (state.trackName != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(PulseColors.SurfaceElevated)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { vm.toggleTrackPlayPause() }) {
                        Icon(
                            imageVector = if (state.isTrackPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = PulseColors.CyanAccent
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.trackName ?: "",
                            color = PulseColors.TextPrimary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Slider(
                            value = state.trackProgress,
                            onValueChange = { vm.seekTrack(it) },
                            colors = SliderDefaults.colors(
                                thumbColor = PulseColors.CyanAccent,
                                activeTrackColor = PulseColors.CyanAccent,
                                inactiveTrackColor = PulseColors.CardDark
                            ),
                            modifier = Modifier.height(24.dp)
                        )
                    }
                }
            }

            // Frequency Curve Visualizer
            FrequencyCurveCanvas(
                bands = state.bands,
                isEnabled = state.isEnabled
            )

            // Presets Row + Save Button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistChip(
                    onClick = { showSaveDialog = true },
                    label = { Text("+ حفظ", fontSize = 12.sp) },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = PulseColors.VioletAccent.copy(alpha = 0.2f),
                        labelColor = PulseColors.VioletAccent
                    )
                )

                state.presets.forEach { preset ->
                    val selected = state.activePresetId == preset.id
                    FilterChip(
                        selected = selected,
                        onClick = { vm.applyPreset(preset) },
                        label = { Text(preset.nameAr, fontSize = 12.sp) },
                        trailingIcon = if (preset.isCustom) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Delete",
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clickable { vm.deleteCustomPreset(preset.id) }
                                )
                            }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PulseColors.CyanAccent.copy(alpha = 0.2f),
                            selectedLabelColor = PulseColors.CyanAccent,
                            containerColor = PulseColors.CardDark,
                            labelColor = PulseColors.TextSecondary
                        )
                    )
                }
            }

            // Multi-Band EQ Faders Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(PulseColors.CardDark)
                    .border(1.dp, PulseColors.BorderSubtle, RoundedCornerShape(18.dp))
                    .padding(vertical = 16.dp, horizontal = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    state.bands.forEach { band ->
                        VerticalEqSlider(
                            band = band,
                            isEnabled = state.isEnabled,
                            onLevelChange = { newMb -> vm.setBandLevel(band.index, newMb) }
                        )
                    }
                }
            }

            // Bass Boost, Virtualizer & Loudness Enhancers
            EffectSliderRow(
                title = "تضخيم البيس (Bass Boost)",
                subtitle = "تعزيز الترددات المنخفضة والعميقة",
                value = state.bassBoost,
                enabled = state.isEnabled,
                supported = state.bassSupported,
                accentColor = PulseColors.CyanAccent,
                onValueChange = { vm.setBassBoost(it) }
            )

            EffectSliderRow(
                title = "الصوت المحيطي (3D Virtualizer)",
                subtitle = "توسيع المسرح الصوتي المجسم",
                value = state.virtualizer,
                enabled = state.isEnabled,
                supported = state.virtualizerSupported,
                accentColor = PulseColors.VioletAccent,
                onValueChange = { vm.setVirtualizer(it) }
            )

            EffectSliderRow(
                title = "مضخم الصوت (Loudness)",
                subtitle = "رفع مستوى الصوت العام حتى +12 dB",
                value = state.loudness,
                enabled = state.isEnabled,
                supported = state.loudnessSupported,
                accentColor = PulseColors.GreenActive,
                onValueChange = { vm.setLoudness(it) }
            )

            AcefastW5ControlCard(
                status = state.headsetStatus,
                autoEqEnabled = state.autoEqForW5,
                onRequestPermission = {
                    val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        arrayOf(
                            Manifest.permission.BLUETOOTH_CONNECT,
                            Manifest.permission.BLUETOOTH_SCAN
                        )
                    } else {
                        arrayOf(
                            Manifest.permission.BLUETOOTH,
                            Manifest.permission.ACCESS_FINE_LOCATION
                        )
                    }
                    btPermissionLauncher.launch(perms)
                },
                onRefresh = { vm.refreshHeadset() },
                onToggleAutoEq = { vm.toggleAutoEqForW5() },
                onToggleFinder = { channel -> vm.toggleFinderTone(channel) },
                onOpenGuide = { showW5GuideDialog = true },
                onPrevTrack = { vm.sendMediaPrevious() },
                onPlayPause = { vm.sendMediaPlayPause() },
                onNextTrack = { vm.sendMediaNext() },
                onVolumeChange = { vm.setMediaVolume(it) }
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showW5GuideDialog) {
        AlertDialog(
            onDismissRequest = { showW5GuideDialog = false },
            containerColor = PulseColors.CardDark,
            title = {
                Text(
                    "دليل ACEFAST W5 Hybrid ANC",
                    color = PulseColors.CyanAccent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "• التبديل بين أوضاع ANC (-52dB) / الشفافية / العادي: اضغط مطولاً (2 ثانية) على السماعة اليمين أو اليسار حسب إعدادات المصنع.",
                        color = PulseColors.TextPrimary,
                        fontSize = 12.sp
                    )
                    Text(
                        "• تشغيل / إيقاف الصوت: ضغطة واحدة أو مزدوجة على منطقة اللمس.",
                        color = PulseColors.TextPrimary,
                        fontSize = 12.sp
                    )
                    Text(
                        "• وضع الألعاب (Low-Latency Game Mode): 3 ضغطات سريعة على السماعة اليسار، واستخدم Preset (ألعاب W5) هنا لأوضح خطوات وتفاصيل.",
                        color = PulseColors.TextPrimary,
                        fontSize = 12.sp
                    )
                    Text(
                        "• المواصفات: بلوتوث 5.4 • مشغل صوت 13mm • 6 مايكروفونات ANC + ENC • بطارية 6 ساعات (30 ساعة مع العلبة) • مقاومة ماء IPX4.",
                        color = PulseColors.TextSecondary,
                        fontSize = 11.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showW5GuideDialog = false }) {
                    Text("حسناً", color = PulseColors.CyanAccent)
                }
            }
        )
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            containerColor = PulseColors.CardDark,
            title = { Text("حفظ إعداد مخصص", color = PulseColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = presetNameInput,
                    onValueChange = { presetNameInput = it },
                    label = { Text("اسم الإعداد") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.saveCustomPreset(presetNameInput)
                        presetNameInput = ""
                        showSaveDialog = false
                    }
                ) {
                    Text("حفظ", color = PulseColors.CyanAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text("إلغاء", color = PulseColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ModeTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) PulseColors.SurfaceElevated else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) PulseColors.CyanAccent else PulseColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
