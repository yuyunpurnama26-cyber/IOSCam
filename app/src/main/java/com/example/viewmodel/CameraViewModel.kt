package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.camera.core.CameraSelector
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.example.camera.CameraController
import com.example.camera.LivePhotoEngine
import com.example.camera.PhotoPostProcessor
import com.example.camera.SlowMoPostProcessor
import com.example.camera.StabilizerSensorManager
import com.example.camera.TimeLapseRecorder
import com.example.data.AppDatabase
import com.example.data.MediaEntity
import com.example.data.MediaRepository
import com.example.data.SettingsRepository
import com.example.model.AspectRatioOption
import com.example.model.CameraMode
import com.example.model.CameraSettings
import com.example.model.CustomLutConfig
import com.example.model.FlashMode
import com.example.model.FocusIndicatorState
import com.example.model.LutPreset
import com.example.model.MediaType
import com.example.model.ProSettings
import com.example.model.StabilizationLevel
import com.example.model.TimerOption
import com.example.model.WhiteBalanceMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class CameraUiState(
    val mode: CameraMode = CameraMode.PHOTO,
    val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    val flashMode: FlashMode = FlashMode.AUTO,
    val isLivePhotoEnabled: Boolean = true,
    val aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_4_3,
    val timerOption: TimerOption = TimerOption.OFF,
    val countdownSeconds: Int = 0,
    val isRecording: Boolean = false,
    val recordingElapsedMs: Long = 0L,
    val isProcessingCapture: Boolean = false,
    val isLiveCapturingPulse: Boolean = false,
    val portraitAperture: Float = 2.8f,
    val proSettings: ProSettings = ProSettings(),
    val lutConfig: CustomLutConfig = CustomLutConfig(),
    val settings: CameraSettings = CameraSettings(),
    val showToolsDrawer: Boolean = false,
    val showLutSheet: Boolean = false,
    val showSettingsSheet: Boolean = false,
    val focusIndicator: FocusIndicatorState? = null,
    val exposureSliderNormalized: Float = 0f,
    val horizonAngleDeg: Float = 0f,
    val zoomRange: Pair<Float, Float> = 1f to 4f,
    val currentZoom: Float = 1f,
    val hasFlash: Boolean = true,
    val latestMedia: MediaEntity? = null,
    val statusNotice: String? = null,
    val hasCameraPermission: Boolean = false,
    val hasAudioPermission: Boolean = false
)

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    val mediaRepository = MediaRepository(application, db.mediaDao())
    private val settingsRepository = SettingsRepository(application)

    private val stabilizerSensor = StabilizerSensorManager(application)
    private val livePhotoEngine = LivePhotoEngine()
    private val timeLapseRecorder = TimeLapseRecorder()
    val cameraController = CameraController(
        application,
        stabilizerSensor,
        livePhotoEngine,
        timeLapseRecorder
    )

    private val _localState = MutableStateFlow(CameraUiState())

    val uiState: StateFlow<CameraUiState> = combine(
        _localState,
        settingsRepository.settingsFlow,
        settingsRepository.lutConfigFlow,
        mediaRepository.latestMedia,
        stabilizerSensor.horizonAngleDeg
    ) { local, settings, lut, latest, horizon ->
        local.copy(
            settings = settings,
            lutConfig = lut,
            latestMedia = latest,
            horizonAngleDeg = horizon
        )
    }.combine(cameraController.zoomRange) { state, zr ->
        state.copy(zoomRange = zr)
    }.combine(cameraController.currentZoom) { state, cz ->
        state.copy(currentZoom = cz)
    }.combine(cameraController.hasFlash) { state, hf ->
        state.copy(hasFlash = hf)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CameraUiState()
    )

    private var timerJob: Job? = null
    private var recordingTickerJob: Job? = null
    private var activeVideoFile: File? = null
    private var noticeJob: Job? = null

    private var boundOwner: LifecycleOwner? = null
    private var boundPreviewView: PreviewView? = null

    init {
        viewModelScope.launch {
            combine(settingsRepository.settingsFlow, settingsRepository.lutConfigFlow) { s, l -> s to l }
                .collect { (settings, lut) ->
                    val current = _localState.value
                    cameraController.updateLiveParameters(
                        settings = settings,
                        lut = lut,
                        pro = current.proSettings,
                        aspect = current.aspectRatio,
                        flash = current.flashMode,
                        portraitAperture = current.portraitAperture
                    )
                }
        }
    }

    fun updatePermissions(cameraGranted: Boolean, audioGranted: Boolean) {
        _localState.update {
            it.copy(hasCameraPermission = cameraGranted, hasAudioPermission = audioGranted)
        }
    }

    fun bindCamera(owner: LifecycleOwner, previewView: PreviewView) {
        boundOwner = owner
        boundPreviewView = previewView
        val s = uiState.value
        livePhotoEngine.isBufferingEnabled = s.mode == CameraMode.PHOTO && s.isLivePhotoEnabled
        cameraController.bind(
            owner = owner,
            view = previewView,
            mode = s.mode,
            lensFacing = s.lensFacing,
            settings = s.settings,
            aspect = s.aspectRatio,
            flash = s.flashMode,
            lut = s.lutConfig,
            pro = s.proSettings,
            portraitAperture = s.portraitAperture
        )
    }

    fun selectMode(newMode: CameraMode) {
        val current = uiState.value
        if (current.isRecording || current.mode == newMode) return
        hapticTick()

        val nextAspect = when (newMode) {
            CameraMode.CINEMATIC -> AspectRatioOption.RATIO_CINEMA
            CameraMode.VIDEO, CameraMode.SLOW_MO, CameraMode.TIME_LAPSE -> AspectRatioOption.RATIO_16_9
            else -> if (current.aspectRatio == AspectRatioOption.RATIO_CINEMA) AspectRatioOption.RATIO_4_3 else current.aspectRatio
        }
        _localState.update {
            it.copy(
                mode = newMode,
                aspectRatio = nextAspect,
                showToolsDrawer = false
            )
        }
        livePhotoEngine.isBufferingEnabled = (newMode == CameraMode.PHOTO && current.isLivePhotoEnabled)
        if (!livePhotoEngine.isBufferingEnabled) livePhotoEngine.clear()

        val owner = boundOwner
        val pv = boundPreviewView
        if (owner != null && pv != null) {
            bindCamera(owner, pv)
        }
    }

    fun toggleCameraLens() {
        if (uiState.value.isRecording) return
        hapticTick()
        val nextLens = if (_localState.value.lensFacing == CameraSelector.LENS_FACING_BACK) {
            CameraSelector.LENS_FACING_FRONT
        } else {
            CameraSelector.LENS_FACING_BACK
        }
        _localState.update { it.copy(lensFacing = nextLens) }
        livePhotoEngine.clear()
        val owner = boundOwner
        val pv = boundPreviewView
        if (owner != null && pv != null) {
            bindCamera(owner, pv)
        }
    }

    fun cycleFlashMode() {
        hapticTick()
        val next = when (_localState.value.flashMode) {
            FlashMode.AUTO -> FlashMode.ON
            FlashMode.ON -> FlashMode.OFF
            FlashMode.OFF -> FlashMode.AUTO
        }
        _localState.update { it.copy(flashMode = next) }
        cameraController.applyFlashMode(next)
    }

    fun toggleLivePhoto() {
        hapticTick()
        val next = !_localState.value.isLivePhotoEnabled
        _localState.update { it.copy(isLivePhotoEnabled = next) }
        livePhotoEngine.isBufferingEnabled = next && (_localState.value.mode == CameraMode.PHOTO)
        if (!next) livePhotoEngine.clear()
        showNotice(if (next) "Live Foto Aktif" else "Live Foto Mati")
    }

    fun cycleAspectRatio() {
        hapticTick()
        val options = if (uiState.value.mode == CameraMode.CINEMATIC) {
            listOf(AspectRatioOption.RATIO_CINEMA, AspectRatioOption.RATIO_16_9)
        } else {
            listOf(AspectRatioOption.RATIO_4_3, AspectRatioOption.RATIO_16_9, AspectRatioOption.RATIO_1_1)
        }
        val idx = options.indexOf(_localState.value.aspectRatio)
        val next = options[(idx + 1) % options.size]
        _localState.update { it.copy(aspectRatio = next) }
        val owner = boundOwner
        val pv = boundPreviewView
        if (owner != null && pv != null) bindCamera(owner, pv)
    }

    fun cycleTimer() {
        hapticTick()
        val entries = TimerOption.entries
        val next = entries[(entries.indexOf(_localState.value.timerOption) + 1) % entries.size]
        _localState.update { it.copy(timerOption = next) }
    }

    fun toggleToolsDrawer() {
        _localState.update {
            it.copy(
                showToolsDrawer = !it.showToolsDrawer,
                showLutSheet = false,
                showSettingsSheet = false
            )
        }
    }

    fun setShowLutSheet(show: Boolean) {
        _localState.update {
            it.copy(showLutSheet = show, showToolsDrawer = false, showSettingsSheet = false)
        }
    }

    fun setShowSettingsSheet(show: Boolean) {
        _localState.update {
            it.copy(showSettingsSheet = show, showToolsDrawer = false, showLutSheet = false)
        }
    }

    fun dismissOverlays() {
        _localState.update {
            it.copy(showToolsDrawer = false, showLutSheet = false, showSettingsSheet = false)
        }
    }

    fun setZoom(ratio: Float) {
        cameraController.setZoomRatio(ratio)
    }

    fun onTapToFocus(x: Float, y: Float, w: Float, h: Float) {
        cameraController.tapToFocus(x, y, w, h)
        _localState.update {
            it.copy(
                focusIndicator = FocusIndicatorState(
                    xFraction = (x / w.coerceAtLeast(1f)).coerceIn(0.05f, 0.95f),
                    yFraction = (y / h.coerceAtLeast(1f)).coerceIn(0.05f, 0.95f),
                    timestampMs = System.currentTimeMillis()
                )
            )
        }
        viewModelScope.launch {
            val stamp = _localState.value.focusIndicator?.timestampMs
            delay(3000)
            if (_localState.value.focusIndicator?.timestampMs == stamp) {
                _localState.update { it.copy(focusIndicator = null) }
            }
        }
    }

    fun adjustExposureFromSwipe(deltaNormalized: Float) {
        val nextEv = (_localState.value.exposureSliderNormalized + deltaNormalized).coerceIn(-2f, 2f)
        _localState.update {
            it.copy(
                exposureSliderNormalized = nextEv,
                proSettings = it.proSettings.copy(exposureEv = nextEv)
            )
        }
        cameraController.setExposureNormalized(nextEv)
    }

    fun setPortraitAperture(fStop: Float) {
        val clamped = fStop.coerceIn(1.4f, 16f)
        _localState.update { it.copy(portraitAperture = clamped) }
        val s = uiState.value
        cameraController.updateLiveParameters(
            s.settings, s.lutConfig, s.proSettings, s.aspectRatio, s.flashMode, clamped
        )
    }

    fun updateProSettings(transform: (ProSettings) -> ProSettings) {
        val next = transform(_localState.value.proSettings)
        _localState.update { it.copy(proSettings = next) }
        cameraController.applyProControls(next)
    }

    fun selectLutPreset(preset: LutPreset) {
        hapticTick()
        viewModelScope.launch {
            val updated = uiState.value.lutConfig.copy(preset = preset)
            settingsRepository.updateLutConfig(updated)
        }
    }

    fun updateLutConfig(transform: (CustomLutConfig) -> CustomLutConfig) {
        viewModelScope.launch {
            val updated = transform(uiState.value.lutConfig)
            settingsRepository.updateLutConfig(updated)
        }
    }

    fun resetLutAdjustments() {
        viewModelScope.launch {
            val currentPreset = uiState.value.lutConfig.preset
            settingsRepository.updateLutConfig(CustomLutConfig(preset = currentPreset))
        }
    }

    fun updateSettings(rebindRequired: Boolean = false, transform: (CameraSettings) -> CameraSettings) {
        viewModelScope.launch {
            val next = transform(uiState.value.settings)
            settingsRepository.updateSettings(next)
            if (rebindRequired) {
                delay(80)
                val owner = boundOwner
                val pv = boundPreviewView
                if (owner != null && pv != null) bindCamera(owner, pv)
            }
        }
    }

    fun cycleStabilization() {
        hapticTick()
        val levels = StabilizationLevel.entries
        val curr = uiState.value.settings.stabilization
        val next = levels[(levels.indexOf(curr) + 1) % levels.size]
        updateSettings(rebindRequired = uiState.value.mode.isVideoMode) {
            it.copy(stabilization = next)
        }
        showNotice("Stabilizer: ${next.label}")
    }

    fun toggleHdr() {
        hapticTick()
        val next = !uiState.value.settings.hdrNatural
        updateSettings { it.copy(hdrNatural = next) }
        showNotice(if (next) "HDR Natural Aktif" else "HDR Natural Mati")
    }

    fun onShutterClick() {
        val state = uiState.value
        if (state.isProcessingCapture) return

        if (state.mode.isVideoMode) {
            if (state.isRecording) {
                stopRecording()
            } else {
                startRecording()
            }
            return
        }

        // Still photo modes with optional countdown timer
        val delaySec = state.timerOption.seconds
        if (delaySec > 0 && state.countdownSeconds == 0) {
            timerJob?.cancel()
            timerJob = viewModelScope.launch {
                for (sec in delaySec downTo 1) {
                    _localState.update { it.copy(countdownSeconds = sec) }
                    hapticTick()
                    delay(1000)
                }
                _localState.update { it.copy(countdownSeconds = 0) }
                executePhotoCapture()
            }
        } else if (state.countdownSeconds > 0) {
            timerJob?.cancel()
            _localState.update { it.copy(countdownSeconds = 0) }
        } else {
            executePhotoCapture()
        }
    }

    private fun executePhotoCapture() {
        val state = uiState.value
        hapticShutter()

        val isLive = state.mode == CameraMode.PHOTO && state.isLivePhotoEnabled
        val preFrames = if (isLive) livePhotoEngine.snapshotPreShutterFrames() else emptyList()

        _localState.update {
            it.copy(
                isProcessingCapture = true,
                isLiveCapturingPulse = isLive
            )
        }

        val rawTempFile = File(getApplication<Application>().cacheDir, "raw_${System.currentTimeMillis()}.jpg")
        val finalStillFile = mediaRepository.createImageFile(
            prefix = if (isLive) "LIVE" else state.mode.name
        )
        val focusPoint = cameraController.focusPointNormalized()
        val mirrorFront = state.lensFacing == CameraSelector.LENS_FACING_FRONT && state.settings.mirrorFrontCamera
        val portraitBlur = if (state.mode == CameraMode.PORTRAIT) {
            ((16f - state.portraitAperture) / 14.6f).coerceIn(0.2f, 1f)
        } else 0f

        cameraController.capturePhoto(rawTempFile) { result ->
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    result.getOrThrow()
                    val (w, h) = PhotoPostProcessor.processCapturedPhoto(
                        sourceFile = rawTempFile,
                        destFile = finalStillFile,
                        lut = state.lutConfig,
                        hdrNatural = state.settings.hdrNatural,
                        aspectRatio = state.aspectRatio,
                        mirrorHorizontally = mirrorFront,
                        portraitBlurStrength = portraitBlur,
                        focusPoint = focusPoint,
                        whiteBalance = if (state.mode == CameraMode.PRO) state.proSettings.whiteBalance else WhiteBalanceMode.AUTO
                    )
                    runCatching { rawTempFile.delete() }

                    val stillBitmap = BitmapFactory.decodeFile(finalStillFile.absolutePath)
                    val thumbFile = if (stillBitmap != null) {
                        mediaRepository.generateThumbnailFromBitmap(stillBitmap).also {
                            stillBitmap.recycle()
                        }
                    } else finalStillFile

                    var liveVideoPath: String? = null
                    var actualType = when (state.mode) {
                        CameraMode.PORTRAIT -> MediaType.PORTRAIT
                        CameraMode.PRO -> MediaType.PRO_PHOTO
                        else -> MediaType.PHOTO
                    }

                    if (isLive && preFrames.isNotEmpty()) {
                        val liveMp4 = mediaRepository.createVideoFile("LIVE")
                        val encoded = livePhotoEngine.encodeLivePhotoVideo(preFrames, finalStillFile, liveMp4)
                        if (encoded) {
                            liveVideoPath = liveMp4.absolutePath
                            actualType = MediaType.LIVE_PHOTO
                        } else {
                            runCatching { liveMp4.delete() }
                        }
                    }

                    val entry = MediaEntity(
                        type = actualType,
                        stillPath = finalStillFile.absolutePath,
                        videoPath = liveVideoPath,
                        thumbnailPath = thumbFile.absolutePath,
                        lutName = state.lutConfig.preset.label,
                        width = w,
                        height = h,
                        durationMs = if (actualType == MediaType.LIVE_PHOTO) 1600L else 0L,
                        isStabilized = false,
                        isHdr = state.settings.hdrNatural,
                        aspectLabel = state.aspectRatio.label,
                        iso = if (state.mode == CameraMode.PRO && !state.proSettings.autoIso) state.proSettings.iso else null,
                        shutterLabel = if (state.mode == CameraMode.PRO && !state.proSettings.autoShutter) "1/${state.proSettings.shutterSpeedDenom}s" else null
                    )
                    mediaRepository.saveEntry(entry)

                    if (state.settings.autoSaveToDeviceGallery) {
                        mediaRepository.exportToDeviceGallery(entry)
                    }
                } catch (t: Throwable) {
                    withContext(Dispatchers.Main) {
                        showNotice("Gagal memotret: ${t.localizedMessage ?: "Kesalahan kamera"}")
                    }
                } finally {
                    _localState.update {
                        it.copy(isProcessingCapture = false, isLiveCapturingPulse = false)
                    }
                }
            }
        }
    }

    private fun startRecording() {
        val state = uiState.value
        hapticShutter()

        if (state.mode == CameraMode.TIME_LAPSE) {
            val tlFile = mediaRepository.createVideoFile("TL")
            activeVideoFile = tlFile
            val shortSide = if (state.settings.resolution.shortLabel == "FHD") 1080 else 720
            val mirror = state.lensFacing == CameraSelector.LENS_FACING_FRONT && state.settings.mirrorFrontCamera
            try {
                timeLapseRecorder.start(
                    destFile = tlFile,
                    intervalMs = state.settings.timeLapseIntervalMs,
                    targetShortSide = shortSide,
                    aspect = state.aspectRatio,
                    lut = state.lutConfig,
                    hdr = state.settings.hdrNatural,
                    mirror = mirror,
                    wb = WhiteBalanceMode.AUTO
                )
                _localState.update { it.copy(isRecording = true, recordingElapsedMs = 0L) }
                startRecordingTicker()
            } catch (t: Throwable) {
                showNotice("Gagal memulai Selang Waktu")
            }
            return
        }

        val destFile = mediaRepository.createVideoFile(state.mode.name)
        activeVideoFile = destFile
        cameraController.startVideoRecording(
            destFile = destFile,
            hasAudioPermission = state.hasAudioPermission,
            onStarted = {
                _localState.update { it.copy(isRecording = true, recordingElapsedMs = 0L) }
                startRecordingTicker()
            },
            onFinalized = { result ->
                stopRecordingTicker()
                _localState.update { it.copy(isRecording = false, recordingElapsedMs = 0L) }
                handleVideoFinalized(result, state)
            }
        )
    }

    private fun stopRecording() {
        hapticShutter()
        val state = uiState.value
        if (state.mode == CameraMode.TIME_LAPSE) {
            stopRecordingTicker()
            _localState.update { it.copy(isRecording = false, recordingElapsedMs = 0L, isProcessingCapture = true) }
            viewModelScope.launch(Dispatchers.IO) {
                val file = timeLapseRecorder.stop()
                if (file != null) {
                    finalizeSavedVideo(file, state)
                } else {
                    withContext(Dispatchers.Main) {
                        showNotice("Durasi Selang Waktu terlalu singkat")
                    }
                }
                _localState.update { it.copy(isProcessingCapture = false) }
            }
            return
        }
        cameraController.stopVideoRecording()
    }

    private fun handleVideoFinalized(result: Result<File>, state: CameraUiState) {
        viewModelScope.launch(Dispatchers.IO) {
            _localState.update { it.copy(isProcessingCapture = true) }
            try {
                val rawVideo = result.getOrThrow()
                var finalVideo = rawVideo
                if (state.mode == CameraMode.SLOW_MO) {
                    val slowOut = mediaRepository.createVideoFile("SLOWMO")
                    val converted = SlowMoPostProcessor.convertToSlowMotion(rawVideo, slowOut, slowFactor = 3)
                    if (converted) {
                        runCatching { rawVideo.delete() }
                        finalVideo = slowOut
                    } else {
                        runCatching { slowOut.delete() }
                    }
                }
                finalizeSavedVideo(finalVideo, state)
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) {
                    showNotice(t.localizedMessage ?: "Gagal merekam video")
                }
            } finally {
                _localState.update { it.copy(isProcessingCapture = false) }
            }
        }
    }

    private suspend fun finalizeSavedVideo(videoFile: File, state: CameraUiState) {
        val (thumbFile, w, h) = mediaRepository.generateThumbnailFromVideo(videoFile)
        val duration = mediaRepository.getVideoDurationMs(videoFile)
        val mediaType = when (state.mode) {
            CameraMode.CINEMATIC -> MediaType.CINEMATIC
            CameraMode.SLOW_MO -> MediaType.SLOW_MO
            CameraMode.TIME_LAPSE -> MediaType.TIME_LAPSE
            else -> MediaType.VIDEO
        }
        val entry = MediaEntity(
            type = mediaType,
            stillPath = null,
            videoPath = videoFile.absolutePath,
            thumbnailPath = thumbFile.absolutePath,
            lutName = state.lutConfig.preset.label,
            width = w,
            height = h,
            durationMs = duration,
            isStabilized = state.settings.stabilization != StabilizationLevel.OFF || state.mode == CameraMode.CINEMATIC,
            isHdr = state.settings.hdrNatural,
            aspectLabel = state.aspectRatio.label
        )
        mediaRepository.saveEntry(entry)
        if (state.settings.autoSaveToDeviceGallery) {
            mediaRepository.exportToDeviceGallery(entry)
        }
    }

    private fun startRecordingTicker() {
        recordingTickerJob?.cancel()
        val startMs = System.currentTimeMillis()
        recordingTickerJob = viewModelScope.launch {
            while (true) {
                _localState.update { it.copy(recordingElapsedMs = System.currentTimeMillis() - startMs) }
                delay(200)
            }
        }
    }

    private fun stopRecordingTicker() {
        recordingTickerJob?.cancel()
        recordingTickerJob = null
    }

    private fun showNotice(msg: String) {
        noticeJob?.cancel()
        _localState.update { it.copy(statusNotice = msg) }
        noticeJob = viewModelScope.launch {
            delay(2000)
            _localState.update { it.copy(statusNotice = null) }
        }
    }

    private fun hapticTick() {
        performHaptic(durationMs = 14L, amplitude = 80)
    }

    private fun hapticShutter() {
        performHaptic(durationMs = 28L, amplitude = 180)
    }

    @Suppress("DEPRECATION")
    private fun performHaptic(durationMs: Long, amplitude: Int) {
        val ctx = getApplication<Application>()
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            } else {
                vibrator.vibrate(durationMs)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        cameraController.release()
    }
}
