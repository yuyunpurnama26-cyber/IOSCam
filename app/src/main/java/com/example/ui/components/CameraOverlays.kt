package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AspectRatioOption
import com.example.model.CameraMode
import com.example.model.CameraSettings
import com.example.model.CustomLutConfig
import com.example.model.FlashMode
import com.example.model.FocusIndicatorState
import com.example.model.LutPreset
import com.example.model.ProSettings
import com.example.model.StabilizationLevel
import com.example.model.TimerOption
import com.example.model.VideoFps
import com.example.model.VideoResolution
import com.example.model.WhiteBalanceMode
import com.example.ui.icons.IOSCamIcons
import com.example.ui.theme.CameraGold
import com.example.ui.theme.StudioCharcoal
import com.example.ui.theme.StudioMuted
import com.example.ui.theme.TitaniumGrey
import com.example.ui.theme.TitaniumWhite
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun RuleOfThirdsGrid(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val color = Color.White.copy(alpha = 0.24f)
        val stroke = 1.dp.toPx()
        val w = size.width
        val h = size.height
        drawLine(color, Offset(w / 3f, 0f), Offset(w / 3f, h), stroke)
        drawLine(color, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), stroke)
        drawLine(color, Offset(0f, h / 3f), Offset(w, h / 3f), stroke)
        drawLine(color, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), stroke)
    }
}

@Composable
fun HorizonLevelIndicator(
    angleDeg: Float,
    modifier: Modifier = Modifier
) {
    val isLevel = abs(angleDeg) < 1.3f
    val clampedAngle = angleDeg.coerceIn(-25f, 25f)
    val animatedAngle by animateFloatAsState(
        targetValue = clampedAngle,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "horizon_angle"
    )
    val lineColor = if (isLevel) CameraGold else Color.White.copy(alpha = 0.55f)

    Box(
        modifier = modifier.size(width = 140.dp, height = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cy = size.height / 2f
            val cx = size.width / 2f
            val stroke = 1.5.dp.toPx()
            // Static side ticks
            drawLine(
                Color.White.copy(alpha = 0.35f),
                Offset(cx - 48.dp.toPx(), cy),
                Offset(cx - 32.dp.toPx(), cy),
                stroke,
                StrokeCap.Round
            )
            drawLine(
                Color.White.copy(alpha = 0.35f),
                Offset(cx + 32.dp.toPx(), cy),
                Offset(cx + 48.dp.toPx(), cy),
                stroke,
                StrokeCap.Round
            )
        }
        Box(
            modifier = Modifier
                .width(52.dp)
                .height(1.8.dp)
                .graphicsLayer { rotationZ = -animatedAngle }
                .background(lineColor, CircleShape)
        )
    }
}

@Composable
fun FocusAndExposureOverlay(
    focusState: FocusIndicatorState?,
    exposureEv: Float,
    containerWidthPx: Float,
    containerHeightPx: Float,
    onExposureDrag: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = focusState != null,
        enter = fadeIn() + scaleIn(initialScale = 1.25f),
        exit = fadeOut() + scaleOut(targetScale = 0.92f),
        modifier = modifier
    ) {
        val f = focusState ?: return@AnimatedVisibility
        val xPx = (f.xFraction * containerWidthPx).roundToInt()
        val yPx = (f.yFraction * containerHeightPx).roundToInt()

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .offset { IntOffset(xPx - 95, yPx - 95) }
                .pointerInput(Unit) {
                    detectVerticalDragGestures { _, dragAmount ->
                        onExposureDrag(-dragAmount / 180f)
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .border(1.4.dp, CameraGold, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(CameraGold.copy(alpha = 0.85f), CircleShape)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(1.5.dp)
                        .height(22.dp)
                        .background(CameraGold.copy(alpha = 0.5f))
                )
                IOSCamIcons.ExposureSun(tint = CameraGold, size = 18.dp)
                Text(
                    text = String.format("%+.1f", exposureEv),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = CameraGold
                )
                Box(
                    modifier = Modifier
                        .width(1.5.dp)
                        .height(22.dp)
                        .background(CameraGold.copy(alpha = 0.5f))
                )
            }
        }
    }
}

@Composable
fun ModeSelectorBar(
    selectedMode: CameraMode,
    enabled: Boolean,
    onSelectMode: (CameraMode) -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassSurface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
    ) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            contentPadding = PaddingValues(horizontal = 6.dp)
        ) {
            items(CameraMode.entries, key = { it.name }) { mode ->
                val isSelected = mode == selectedMode
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) Color.White.copy(alpha = 0.16f) else Color.Transparent,
                            CircleShape
                        )
                        .clickable(enabled = enabled) { onSelectMode(mode) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("mode_${mode.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            letterSpacing = 0.6.sp
                        ),
                        color = if (isSelected) CameraGold else TitaniumWhite.copy(alpha = 0.78f),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun ProControlsBar(
    pro: ProSettings,
    onUpdatePro: ((ProSettings) -> ProSettings) -> Unit,
    modifier: Modifier = Modifier
) {
    val isoSteps = listOf(0, 100, 200, 400, 800, 1600, 3200)
    val shutterSteps = listOf(0, 4000, 1000, 500, 250, 120, 60, 30, 15, 4)

    LiquidGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(22.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "KONTROL PRO",
                    style = MaterialTheme.typography.labelSmall,
                    color = CameraGold
                )
                Text(
                    text = "${if (pro.autoIso) "ISO AUTO" else "ISO ${pro.iso}"} · ${if (pro.autoShutter) "RANA AUTO" else "1/${pro.shutterSpeedDenom}s"} · EV ${String.format("%+.1f", pro.exposureEv)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = TitaniumWhite.copy(alpha = 0.85f)
                )
            }

            // ISO row
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(isoSteps) { isoVal ->
                    val active = (isoVal == 0 && pro.autoIso) || (!pro.autoIso && pro.iso == isoVal)
                    ProChip(
                        label = if (isoVal == 0) "ISO Auto" else "$isoVal",
                        active = active,
                        onClick = {
                            onUpdatePro {
                                if (isoVal == 0) it.copy(autoIso = true)
                                else it.copy(autoIso = false, iso = isoVal)
                            }
                        }
                    )
                }
            }

            // Shutter speed row
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(shutterSteps) { denom ->
                    val active = (denom == 0 && pro.autoShutter) || (!pro.autoShutter && pro.shutterSpeedDenom == denom)
                    ProChip(
                        label = if (denom == 0) "Rana Auto" else "1/$denom",
                        active = active,
                        onClick = {
                            onUpdatePro {
                                if (denom == 0) it.copy(autoShutter = true)
                                else it.copy(autoShutter = false, shutterSpeedDenom = denom)
                            }
                        }
                    )
                }
            }

            // White Balance & Manual Focus row
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(WhiteBalanceMode.entries) { wb ->
                    ProChip(
                        label = "WB ${wb.label}",
                        active = pro.whiteBalance == wb,
                        onClick = { onUpdatePro { it.copy(whiteBalance = wb) } }
                    )
                }
                item {
                    ProChip(
                        label = if (pro.autoFocus) "AF" else "MF",
                        active = !pro.autoFocus,
                        onClick = { onUpdatePro { it.copy(autoFocus = !it.autoFocus) } }
                    )
                }
            }

            if (!pro.autoFocus) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Fokus",
                        style = MaterialTheme.typography.labelSmall,
                        color = TitaniumGrey,
                        modifier = Modifier.width(46.dp)
                    )
                    Slider(
                        value = pro.focusDistanceNorm,
                        onValueChange = { v -> onUpdatePro { it.copy(focusDistanceNorm = v) } },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(thumbColor = CameraGold, activeTrackColor = CameraGold),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ProChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 32.dp)
            .clip(CircleShape)
            .background(if (active) CameraGold else Color.White.copy(alpha = 0.10f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = if (active) Color.Black else TitaniumWhite
        )
    }
}

@Composable
fun CameraToolsDrawer(
    visible: Boolean,
    flashMode: FlashMode,
    isLivePhotoEnabled: Boolean,
    isPhotoMode: Boolean,
    hdrNatural: Boolean,
    stabilization: StabilizationLevel,
    aspectRatio: AspectRatioOption,
    timerOption: TimerOption,
    gridEnabled: Boolean,
    lutLabel: String,
    onCycleFlash: () -> Unit,
    onToggleLive: () -> Unit,
    onToggleHdr: () -> Unit,
    onCycleStabilization: () -> Unit,
    onOpenLut: () -> Unit,
    onCycleAspect: () -> Unit,
    onCycleTimer: () -> Unit,
    onToggleGrid: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 3 },
        exit = fadeOut() + slideOutVertically { it / 3 },
        modifier = modifier
    ) {
        LiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(26.dp),
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    ToolTile(
                        label = "Flash: ${flashMode.label}",
                        active = flashMode != FlashMode.OFF,
                        onClick = onCycleFlash
                    ) {
                        IOSCamIcons.Flash(
                            tint = if (flashMode == FlashMode.ON) CameraGold else TitaniumWhite,
                            slash = flashMode == FlashMode.OFF
                        )
                    }
                    if (isPhotoMode) {
                        ToolTile(
                            label = if (isLivePhotoEnabled) "Live Aktif" else "Live Mati",
                            active = isLivePhotoEnabled,
                            onClick = onToggleLive
                        ) {
                            IOSCamIcons.LivePhoto(
                                tint = if (isLivePhotoEnabled) CameraGold else TitaniumWhite,
                                active = isLivePhotoEnabled
                            )
                        }
                    } else {
                        ToolTile(
                            label = "Stabil: ${stabilization.label}",
                            active = stabilization != StabilizationLevel.OFF,
                            onClick = onCycleStabilization
                        ) {
                            IOSCamIcons.StabilizerWave(
                                tint = if (stabilization != StabilizationLevel.OFF) CameraGold else TitaniumWhite
                            )
                        }
                    }
                    ToolTile(
                        label = "LUT: $lutLabel",
                        active = lutLabel != LutPreset.NATURAL.label,
                        onClick = onOpenLut
                    ) {
                        IOSCamIcons.LutCircles(
                            tint = if (lutLabel != LutPreset.NATURAL.label) CameraGold else TitaniumWhite
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    ToolTile(
                        label = if (hdrNatural) "HDR Aktif" else "HDR Mati",
                        active = hdrNatural,
                        onClick = onToggleHdr
                    ) {
                        Text(
                            text = "HDR",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hdrNatural) CameraGold else TitaniumGrey
                        )
                    }
                    ToolTile(
                        label = "Rasio ${aspectRatio.label}",
                        active = aspectRatio != AspectRatioOption.RATIO_4_3,
                        onClick = onCycleAspect
                    ) {
                        Text(
                            text = aspectRatio.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = TitaniumWhite
                        )
                    }
                    ToolTile(
                        label = "Timer ${timerOption.label}",
                        active = timerOption != TimerOption.OFF,
                        onClick = onCycleTimer
                    ) {
                        IOSCamIcons.Timer(
                            tint = if (timerOption != TimerOption.OFF) CameraGold else TitaniumWhite
                        )
                    }
                    ToolTile(
                        label = "Kisi",
                        active = gridEnabled,
                        onClick = onToggleGrid
                    ) {
                        IOSCamIcons.Grid(
                            tint = if (gridEnabled) CameraGold else TitaniumWhite
                        )
                    }
                    ToolTile(
                        label = "Setelan",
                        active = false,
                        onClick = onOpenSettings
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Pengaturan",
                            tint = TitaniumWhite,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolTile(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .defaultMinSize(minWidth = 56.dp, minHeight = 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(
                    if (active) CameraGold.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.10f),
                    CircleShape
                )
                .border(
                    width = 0.8.dp,
                    color = if (active) CameraGold.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.18f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            icon()
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = if (active) CameraGold else TitaniumWhite.copy(alpha = 0.86f),
            maxLines = 1
        )
    }
}

@Composable
fun LutTunerSheet(
    visible: Boolean,
    lut: CustomLutConfig,
    onSelectPreset: (LutPreset) -> Unit,
    onUpdateLut: ((CustomLutConfig) -> CustomLutConfig) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        LiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(28.dp),
            contentPadding = PaddingValues(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Atur LUT & Filter",
                        style = MaterialTheme.typography.titleMedium,
                        color = TitaniumWhite
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onReset)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("Reset", style = MaterialTheme.typography.labelMedium, color = CameraGold)
                        }
                        IconButton(onClick = onClose) {
                            Icon(Icons.Outlined.Close, contentDescription = "Tutup", tint = TitaniumWhite)
                        }
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(LutPreset.entries, key = { it.id }) { preset ->
                        val selected = preset == lut.preset
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 38.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) CameraGold else Color.White.copy(alpha = 0.12f),
                                    CircleShape
                                )
                                .clickable { onSelectPreset(preset) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) Color.Black else TitaniumWhite
                            )
                        }
                    }
                }

                LutSliderRow(
                    label = "Intensitas",
                    value = lut.intensity,
                    range = 0f..1.4f,
                    onChange = { v -> onUpdateLut { it.copy(intensity = v) } }
                )
                LutSliderRow(
                    label = "Kontras",
                    value = lut.contrastOffset,
                    range = -0.35f..0.35f,
                    onChange = { v -> onUpdateLut { it.copy(contrastOffset = v) } }
                )
                LutSliderRow(
                    label = "Saturasi",
                    value = lut.saturationOffset,
                    range = -0.5f..0.5f,
                    onChange = { v -> onUpdateLut { it.copy(saturationOffset = v) } }
                )
                LutSliderRow(
                    label = "Suhu Warna",
                    value = lut.warmthOffset,
                    range = -0.25f..0.25f,
                    onChange = { v -> onUpdateLut { it.copy(warmthOffset = v) } }
                )
                LutSliderRow(
                    label = "Bayangan",
                    value = lut.shadowLift,
                    range = -0.25f..0.25f,
                    onChange = { v -> onUpdateLut { it.copy(shadowLift = v) } }
                )
            }
        }
    }
}

@Composable
private fun LutSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TitaniumWhite.copy(alpha = 0.85f),
            modifier = Modifier.width(86.dp)
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = TitaniumWhite,
                activeTrackColor = CameraGold,
                inactiveTrackColor = Color.White.copy(alpha = 0.18f)
            ),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun CameraSettingsSheet(
    visible: Boolean,
    settings: CameraSettings,
    onUpdateSettings: (Boolean, (CameraSettings) -> CameraSettings) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.6f))
                .clickable(onClick = onClose),
            contentAlignment = Alignment.BottomCenter
        ) {
            LiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .clickable(enabled = false) {},
                shape = RoundedCornerShape(28.dp),
                contentPadding = PaddingValues(18.dp)
            ) {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Pengaturan Kamera",
                            style = MaterialTheme.typography.titleLarge,
                            color = TitaniumWhite
                        )
                        IconButton(onClick = onClose) {
                            Icon(Icons.Outlined.Close, contentDescription = "Tutup", tint = TitaniumWhite)
                        }
                    }

                    Text("Resolusi & Frame Rate Video", style = MaterialTheme.typography.labelMedium, color = TitaniumGrey)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VideoResolution.entries.forEach { res ->
                            ProChip(
                                label = res.label,
                                active = settings.resolution == res,
                                onClick = { onUpdateSettings(true) { it.copy(resolution = res) } }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VideoFps.entries.forEach { fps ->
                            ProChip(
                                label = "${fps.label} fps",
                                active = settings.fps == fps,
                                onClick = { onUpdateSettings(true) { it.copy(fps = fps) } }
                            )
                        }
                    }

                    Text("Stabilizer Video & Sinematik", style = MaterialTheme.typography.labelMedium, color = TitaniumGrey)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StabilizationLevel.entries.forEach { stab ->
                            ProChip(
                                label = stab.label,
                                active = settings.stabilization == stab,
                                onClick = { onUpdateSettings(true) { it.copy(stabilization = stab) } }
                            )
                        }
                    }

                    Text("Interval Selang Waktu", style = MaterialTheme.typography.labelMedium, color = TitaniumGrey)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(500L to "0.5d", 1000L to "1d", 2000L to "2d", 5000L to "5d").forEach { (ms, lbl) ->
                            ProChip(
                                label = lbl,
                                active = settings.timeLapseIntervalMs == ms,
                                onClick = { onUpdateSettings(false) { it.copy(timeLapseIntervalMs = ms) } }
                            )
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                    SettingToggleRow(
                        title = "HDR Natural iOS",
                        subtitle = "Optimalkan sorotan terang dan warna alami",
                        checked = settings.hdrNatural,
                        onCheckedChange = { c -> onUpdateSettings(false) { it.copy(hdrNatural = c) } }
                    )
                    SettingToggleRow(
                        title = "Kisi Komposisi 3x3",
                        subtitle = "Garis bantu keseimbangan bingkai",
                        checked = settings.gridEnabled,
                        onCheckedChange = { c -> onUpdateSettings(false) { it.copy(gridEnabled = c) } }
                    )
                    SettingToggleRow(
                        title = "Indikator Level Horizon",
                        subtitle = "Penyeimbang kemiringan kamera",
                        checked = settings.levelEnabled,
                        onCheckedChange = { c -> onUpdateSettings(false) { it.copy(levelEnabled = c) } }
                    )
                    SettingToggleRow(
                        title = "Cermin Kamera Depan",
                        subtitle = "Simpan swafoto sesuai pratinjau",
                        checked = settings.mirrorFrontCamera,
                        onCheckedChange = { c -> onUpdateSettings(false) { it.copy(mirrorFrontCamera = c) } }
                    )
                    SettingToggleRow(
                        title = "Suara Rana",
                        subtitle = "Nada klik saat memotret dan merekam",
                        checked = settings.shutterSound,
                        onCheckedChange = { c -> onUpdateSettings(false) { it.copy(shutterSound = c) } }
                    )
                    SettingToggleRow(
                        title = "Salin ke Galeri Perangkat",
                        subtitle = "Ekspor otomatis ke folder DCIM/IOSCam",
                        checked = settings.autoSaveToDeviceGallery,
                        onCheckedChange = { c -> onUpdateSettings(false) { it.copy(autoSaveToDeviceGallery = c) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = TitaniumWhite)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TitaniumGrey)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = TitaniumWhite,
                checkedTrackColor = CameraGold,
                uncheckedThumbColor = TitaniumGrey,
                uncheckedTrackColor = StudioMuted
            )
        )
    }
}
