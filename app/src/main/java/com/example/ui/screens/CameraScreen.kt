package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.rememberAsyncImagePainter
import com.example.model.AspectRatioOption
import com.example.model.CameraMode
import com.example.model.FlashMode
import com.example.model.StabilizationLevel
import com.example.ui.components.CameraSettingsSheet
import com.example.ui.components.CameraToolsDrawer
import com.example.ui.components.FocusAndExposureOverlay
import com.example.ui.components.HorizonLevelIndicator
import com.example.ui.components.LiquidGlassCircleButton
import com.example.ui.components.LiquidGlassPill
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.LutTunerSheet
import com.example.ui.components.ModeSelectorBar
import com.example.ui.components.ProControlsBar
import com.example.ui.components.RuleOfThirdsGrid
import com.example.ui.icons.IOSCamIcons
import com.example.ui.theme.CameraGold
import com.example.ui.theme.RecordRed
import com.example.ui.theme.StudioBlack
import com.example.ui.theme.StudioElevated
import com.example.ui.theme.TitaniumGrey
import com.example.ui.theme.TitaniumWhite
import com.example.viewmodel.CameraUiState
import com.example.viewmodel.CameraViewModel
import java.io.File
import java.util.Locale

@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    onOpenGallery: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val cam = results[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val aud = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        viewModel.updatePermissions(cam, aud)
    }

    LaunchedEffect(Unit) {
        val cam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val aud = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        viewModel.updatePermissions(cam, aud)
        if (!cam) {
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val cam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                val aud = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                viewModel.updatePermissions(cam, aud)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioBlack)
    ) {
        if (!state.hasCameraPermission) {
            PermissionGate(
                onRequestPermission = {
                    permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                }
            )
            return@Box
        }

        CameraContent(
            state = state,
            viewModel = viewModel,
            onOpenGallery = onOpenGallery
        )
    }
}

@Composable
private fun PermissionGate(onRequestPermission: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            contentPadding = PaddingValues(24.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                IOSCamIcons.LivePhoto(tint = TitaniumWhite, active = true, size = 42.dp)
                Text(
                    text = "Izin Kamera Diperlukan",
                    style = MaterialTheme.typography.titleLarge,
                    color = TitaniumWhite
                )
                Text(
                    text = "IOSCam membutuhkan akses kamera dan mikrofon untuk mengambil Live Foto, potret, dan video stabil.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TitaniumGrey,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onRequestPermission,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TitaniumWhite,
                        contentColor = Color.Black
                    ),
                    shape = CircleShape,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("grant_permission_button")
                ) {
                    Text("Aktifkan Kamera", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun CameraContent(
    state: CameraUiState,
    viewModel: CameraViewModel,
    onOpenGallery: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var viewfinderWidthPx by remember { mutableFloatStateOf(0f) }
    var viewfinderHeightPx by remember { mutableFloatStateOf(0f) }
    var currentPinchZoom by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(state.currentZoom) {
        currentPinchZoom = state.currentZoom
    }

    val previewView = remember {
        PreviewView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    LaunchedEffect(Unit) {
        viewModel.bindCamera(lifecycleOwner, previewView)
    }

    // Viewfinder aspect ratio frame
    val targetRatio = when (state.aspectRatio) {
        AspectRatioOption.RATIO_4_3 -> 3f / 4f
        AspectRatioOption.RATIO_16_9 -> 9f / 16f
        AspectRatioOption.RATIO_1_1 -> 1f
        AspectRatioOption.RATIO_CINEMA -> 9f / 19.5f
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Viewfinder area centered nicely for clean framing
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 84.dp, bottom = 186.dp),
            contentAlignment = Alignment.Center
        ) {
            val containerRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else 0.75f
            val frameModifier = if (targetRatio > containerRatio) {
                Modifier.fillMaxWidth().aspectRatio(targetRatio)
            } else {
                Modifier.fillMaxSize()
            }

            Box(
                modifier = frameModifier
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.Black)
                    .onSizeChanged {
                        viewfinderWidthPx = it.width.toFloat()
                        viewfinderHeightPx = it.height.toFloat()
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, _, zoom, _ ->
                            if (zoom != 1f) {
                                currentPinchZoom = (currentPinchZoom * zoom)
                                    .coerceIn(state.zoomRange.first, state.zoomRange.second)
                                viewModel.setZoom(currentPinchZoom)
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            viewModel.dismissOverlays()
                            viewModel.onTapToFocus(
                                offset.x,
                                offset.y,
                                viewfinderWidthPx,
                                viewfinderHeightPx
                            )
                        }
                    }
            ) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )

                // Cinematic 2.39:1 top & bottom cinema bars when in Sinematik mode
                if (state.mode == CameraMode.CINEMATIC && state.aspectRatio == AspectRatioOption.RATIO_CINEMA) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp)
                            .align(Alignment.TopCenter)
                            .background(Color.Black)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp)
                            .align(Alignment.BottomCenter)
                            .background(Color.Black)
                    )
                }

                // Rule of thirds grid
                if (state.settings.gridEnabled) {
                    RuleOfThirdsGrid()
                }

                // Horizon level indicator
                if (state.settings.levelEnabled) {
                    HorizonLevelIndicator(
                        angleDeg = state.horizonAngleDeg,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                // Focus & exposure reticle
                FocusAndExposureOverlay(
                    focusState = state.focusIndicator,
                    exposureEv = state.exposureSliderNormalized,
                    containerWidthPx = viewfinderWidthPx,
                    containerHeightPx = viewfinderHeightPx,
                    onExposureDrag = { delta -> viewModel.adjustExposureFromSwipe(delta) }
                )

                // Countdown overlay
                if (state.countdownSeconds > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.28f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${state.countdownSeconds}",
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontSize = 76.sp,
                                fontWeight = FontWeight.Light
                            ),
                            color = TitaniumWhite
                        )
                    }
                }

                // Status toast pill inside top of viewfinder
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.statusNotice != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 14.dp)
                ) {
                    LiquidGlassSurface(
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = state.statusNotice.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            color = CameraGold
                        )
                    }
                }
            }
        }

        // Top & Bottom subtle gradient scrims for crisp legibility
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent))
                )
        )

        // 2. Top Liquid Glass Bar
        TopBar(
            state = state,
            onCycleFlash = viewModel::cycleFlashMode,
            onToggleLive = viewModel::toggleLivePhoto,
            onCycleStabilization = viewModel::cycleStabilization,
            onOpenLut = { viewModel.setShowLutSheet(!state.showLutSheet) },
            onToggleTools = viewModel::toggleToolsDrawer,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp)
        )

        // 3. Floating Overlays above Bottom Dock (Zoom Pills, Portrait Aperture, Pro Bar, Tools Drawer, LUT Sheet)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LutTunerSheet(
                visible = state.showLutSheet,
                lut = state.lutConfig,
                onSelectPreset = viewModel::selectLutPreset,
                onUpdateLut = viewModel::updateLutConfig,
                onReset = viewModel::resetLutAdjustments,
                onClose = { viewModel.setShowLutSheet(false) }
            )

            CameraToolsDrawer(
                visible = state.showToolsDrawer,
                flashMode = state.flashMode,
                isLivePhotoEnabled = state.isLivePhotoEnabled,
                isPhotoMode = state.mode == CameraMode.PHOTO,
                hdrNatural = state.settings.hdrNatural,
                stabilization = state.settings.stabilization,
                aspectRatio = state.aspectRatio,
                timerOption = state.timerOption,
                gridEnabled = state.settings.gridEnabled,
                lutLabel = state.lutConfig.preset.label,
                onCycleFlash = viewModel::cycleFlashMode,
                onToggleLive = viewModel::toggleLivePhoto,
                onToggleHdr = viewModel::toggleHdr,
                onCycleStabilization = viewModel::cycleStabilization,
                onOpenLut = { viewModel.setShowLutSheet(true) },
                onCycleAspect = viewModel::cycleAspectRatio,
                onCycleTimer = viewModel::cycleTimer,
                onToggleGrid = { viewModel.updateSettings { it.copy(gridEnabled = !it.gridEnabled) } },
                onOpenSettings = { viewModel.setShowSettingsSheet(true) }
            )

            if (state.mode == CameraMode.PRO && !state.showLutSheet && !state.showToolsDrawer) {
                ProControlsBar(
                    pro = state.proSettings,
                    onUpdatePro = viewModel::updateProSettings
                )
            }

            if (state.mode == CameraMode.PORTRAIT && !state.showLutSheet && !state.showToolsDrawer) {
                PortraitAperturePill(
                    aperture = state.portraitAperture,
                    onApertureChange = viewModel::setPortraitAperture
                )
            }

            // Zoom presets row
            if (!state.showLutSheet && !state.showToolsDrawer) {
                ZoomSelectorRow(
                    zoomRange = state.zoomRange,
                    currentZoom = state.currentZoom,
                    onSelectZoom = viewModel::setZoom
                )
            }

            // Main Shutter & Dock Row (Matches iOS Liquid Glass reference layout)
            ShutterDockRow(
                state = state,
                onOpenGallery = onOpenGallery,
                onShutterClick = viewModel::onShutterClick,
                onToggleTools = viewModel::toggleToolsDrawer,
                onFlipCamera = viewModel::toggleCameraLens
            )

            // Bottom Mode Selector Wheel
            ModeSelectorBar(
                selectedMode = state.mode,
                enabled = !state.isRecording,
                onSelectMode = viewModel::selectMode
            )
        }

        // 4. Settings Sheet Modal
        CameraSettingsSheet(
            visible = state.showSettingsSheet,
            settings = state.settings,
            onUpdateSettings = viewModel::updateSettings,
            onClose = { viewModel.setShowSettingsSheet(false) }
        )
    }
}

@Composable
private fun TopBar(
    state: CameraUiState,
    onCycleFlash: () -> Unit,
    onToggleLive: () -> Unit,
    onCycleStabilization: () -> Unit,
    onOpenLut: () -> Unit,
    onToggleTools: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Flash button
        LiquidGlassCircleButton(
            onClick = onCycleFlash,
            active = state.flashMode == FlashMode.ON,
            modifier = Modifier.testTag("flash_button")
        ) {
            IOSCamIcons.Flash(
                tint = if (state.flashMode == FlashMode.ON) CameraGold else TitaniumWhite,
                slash = state.flashMode == FlashMode.OFF
            )
        }

        // Center: Recording Timer / Live Photo Pill / Mode Telemetry
        if (state.isRecording) {
            RecordingTimerPill(elapsedMs = state.recordingElapsedMs)
        } else {
            CenterStatusPill(
                state = state,
                onClick = if (state.mode == CameraMode.PHOTO) onToggleLive else onCycleStabilization
            )
        }

        // Right: Live Photo / Stabilizer + LUT quick button
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (state.mode == CameraMode.PHOTO) {
                LiquidGlassCircleButton(
                    onClick = onToggleLive,
                    active = state.isLivePhotoEnabled,
                    modifier = Modifier.testTag("live_photo_toggle")
                ) {
                    IOSCamIcons.LivePhoto(
                        tint = if (state.isLivePhotoEnabled) CameraGold else TitaniumWhite,
                        active = state.isLivePhotoEnabled
                    )
                }
            } else if (state.mode.isVideoMode) {
                LiquidGlassCircleButton(
                    onClick = onCycleStabilization,
                    active = state.settings.stabilization != StabilizationLevel.OFF,
                    modifier = Modifier.testTag("stabilizer_toggle")
                ) {
                    IOSCamIcons.StabilizerWave(
                        tint = if (state.settings.stabilization != StabilizationLevel.OFF) CameraGold else TitaniumWhite
                    )
                }
            } else {
                LiquidGlassCircleButton(
                    onClick = onToggleTools,
                    active = state.showToolsDrawer
                ) {
                    IOSCamIcons.ToolsDots(
                        tint = if (state.showToolsDrawer) CameraGold else TitaniumWhite
                    )
                }
            }

            LiquidGlassCircleButton(
                onClick = onOpenLut,
                active = state.showLutSheet || state.lutConfig.preset.id != "natural",
                modifier = Modifier.testTag("lut_button")
            ) {
                IOSCamIcons.LutCircles(
                    tint = if (state.showLutSheet || state.lutConfig.preset.id != "natural") CameraGold else TitaniumWhite
                )
            }
        }
    }
}

@Composable
private fun CenterStatusPill(
    state: CameraUiState,
    onClick: () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "live_pulse")
    val pulseScale by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "pulse_scale"
    )

    val label = when {
        state.isLiveCapturingPulse -> "LIVE"
        state.mode == CameraMode.PHOTO && state.isLivePhotoEnabled -> "LIVE"
        state.mode == CameraMode.CINEMATIC -> "SINEMATIK · STABIL"
        state.mode == CameraMode.SLOW_MO -> "GERAK LAMBAT"
        state.mode == CameraMode.TIME_LAPSE -> "SELANG WAKTU"
        state.mode == CameraMode.VIDEO -> "${state.settings.resolution.shortLabel} · ${state.settings.fps.label} · ${if (state.settings.stabilization != StabilizationLevel.OFF) "STABIL" else "STD"}"
        state.mode == CameraMode.PORTRAIT -> "f/${String.format(Locale.US, "%.1f", state.portraitAperture)}"
        state.mode == CameraMode.PRO -> if (state.settings.hdrNatural) "PRO · HDR" else "PRO"
        else -> "HDR"
    }

    val isHighlighted = state.isLiveCapturingPulse ||
        (state.mode == CameraMode.PHOTO && state.isLivePhotoEnabled) ||
        (state.mode.isVideoMode && state.settings.stabilization != StabilizationLevel.OFF)

    LiquidGlassPill(
        onClick = onClick,
        active = state.isLiveCapturingPulse,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.graphicsLayer {
                if (state.isLiveCapturingPulse) {
                    scaleX = pulseScale
                    scaleY = pulseScale
                }
            }
        ) {
            if (state.mode == CameraMode.PHOTO) {
                IOSCamIcons.LivePhoto(
                    tint = if (state.isLivePhotoEnabled) CameraGold else TitaniumGrey,
                    active = state.isLivePhotoEnabled,
                    size = 15.dp
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = if (isHighlighted) CameraGold else TitaniumWhite.copy(alpha = 0.9f)
            )
        }
    }
}

@Composable
private fun RecordingTimerPill(elapsedMs: Long) {
    val totalSec = (elapsedMs / 1000L).toInt()
    val min = totalSec / 60
    val sec = totalSec % 60
    val formatted = String.format(Locale.US, "%02d:%02d", min, sec)

    LiquidGlassSurface(
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(RecordRed, CircleShape)
            )
            Text(
                text = formatted,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = TitaniumWhite
            )
        }
    }
}

@Composable
private fun PortraitAperturePill(
    aperture: Float,
    onApertureChange: (Float) -> Unit
) {
    LiquidGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 36.dp),
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IOSCamIcons.Aperture(tint = CameraGold, size = 18.dp)
            Text(
                text = "f/${String.format(Locale.US, "%.1f", aperture)}",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = CameraGold,
                modifier = Modifier.width(44.dp)
            )
            Slider(
                value = aperture,
                onValueChange = onApertureChange,
                valueRange = 1.4f..16f,
                colors = SliderDefaults.colors(
                    thumbColor = TitaniumWhite,
                    activeTrackColor = CameraGold,
                    inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                ),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ZoomSelectorRow(
    zoomRange: Pair<Float, Float>,
    currentZoom: Float,
    onSelectZoom: (Float) -> Unit
) {
    val stops = remember(zoomRange) {
        buildList {
            if (zoomRange.first < 0.85f) add(0.5f)
            add(1.0f)
            if (zoomRange.second >= 2.0f) add(2.0f)
            if (zoomRange.second >= 3.0f) add(3.0f)
        }
    }

    LiquidGlassSurface(
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            stops.forEach { stop ->
                val isClosest = stops.minByOrNull { kotlin.math.abs(it - currentZoom) } == stop
                val label = if (isClosest && kotlin.math.abs(currentZoom - stop) > 0.12f) {
                    String.format(Locale.US, "%.1fx", currentZoom)
                } else if (stop < 1f) {
                    "0.5"
                } else {
                    "${stop.toInt()}" + if (isClosest) "x" else ""
                }
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 34.dp, minHeight = 32.dp)
                        .clip(CircleShape)
                        .background(
                            if (isClosest) Color.White.copy(alpha = 0.20f) else Color.Transparent,
                            CircleShape
                        )
                        .clickable { onSelectZoom(stop) }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = if (isClosest) CameraGold else TitaniumWhite
                    )
                }
            }
        }
    }
}

@Composable
private fun ShutterDockRow(
    state: CameraUiState,
    onOpenGallery: () -> Unit,
    onShutterClick: () -> Unit,
    onToggleTools: () -> Unit,
    onFlipCamera: () -> Unit
) {
    val isVideo = state.mode.isVideoMode
    val innerCorner by animateDpAsState(
        targetValue = if (state.isRecording) 10.dp else 32.dp,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "shutter_corner"
    )
    val innerSize by animateDpAsState(
        targetValue = if (state.isRecording) 30.dp else 62.dp,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "shutter_size"
    )
    val innerColor by animateColorAsState(
        targetValue = if (isVideo) RecordRed else TitaniumWhite,
        label = "shutter_color"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Gallery thumbnail button
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(StudioElevated, RoundedCornerShape(14.dp))
                .border(1.dp, Color.White.copy(alpha = 0.30f), RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenGallery)
                .testTag("gallery_button"),
            contentAlignment = Alignment.Center
        ) {
            val thumbPath = state.latestMedia?.thumbnailPath
            if (thumbPath != null && File(thumbPath).exists()) {
                Image(
                    painter = rememberAsyncImagePainter(File(thumbPath)),
                    contentDescription = "Buka Galeri",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.PhotoLibrary,
                    contentDescription = "Buka Galeri",
                    tint = TitaniumGrey,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Center: Iconic iOS Shutter Button
        Box(
            modifier = Modifier
                .size(80.dp)
                .clip(CircleShape)
                .clickable(onClick = onShutterClick)
                .testTag("shutter_button"),
            contentAlignment = Alignment.Center
        ) {
            // Outer white ring
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .border(
                        width = 3.5.dp,
                        color = if (state.isLiveCapturingPulse) CameraGold else TitaniumWhite,
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(innerSize)
                        .background(innerColor, RoundedCornerShape(innerCorner))
                )
            }

            if (state.isProcessingCapture && !state.isLiveCapturingPulse) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    color = if (isVideo) TitaniumWhite else Color.Black,
                    strokeWidth = 2.5.dp
                )
            }
        }

        // Right: Tools drawer + Flip camera (matching attached iOS reference layout)
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiquidGlassCircleButton(
                onClick = onToggleTools,
                visualSize = 42.dp,
                active = state.showToolsDrawer,
                modifier = Modifier.testTag("tools_button")
            ) {
                IOSCamIcons.ToolsDots(
                    tint = if (state.showToolsDrawer) CameraGold else TitaniumWhite,
                    size = 18.dp
                )
            }
            LiquidGlassCircleButton(
                onClick = onFlipCamera,
                visualSize = 44.dp,
                modifier = Modifier.testTag("flip_camera_button")
            ) {
                IOSCamIcons.FlipCamera(tint = TitaniumWhite, size = 20.dp)
            }
        }
    }
}
