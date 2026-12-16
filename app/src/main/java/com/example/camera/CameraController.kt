package com.example.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PointF
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.media.MediaActionSound
import android.os.Build
import android.util.Range
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraEffect
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalSessionConfig
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.ExperimentalHighSpeedVideo
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.HighSpeedVideoSessionConfig
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.example.model.AspectRatioOption
import com.example.model.CameraMode
import com.example.model.CameraSettings
import com.example.model.CustomLutConfig
import com.example.model.FlashMode
import com.example.model.ProSettings
import com.example.model.StabilizationLevel
import com.example.model.VideoFps
import com.example.model.VideoResolution
import com.example.model.WhiteBalanceMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Central CameraX Controller managing:
 * - Photo / Live Photo / Portrait / Pro sessions (Preview + ImageCapture + ImageAnalysis)
 * - Video / Cinematic / Slow-Mo sessions (Preview + VideoCapture + OpenGL EIS/LUT CameraEffect)
 * - Hardware + OpenGL Gimbal Stabilization, Tap-to-Focus, Zoom, Flash/Torch, Pro Camera2Interop
 * - Universal fallback safety for Android 8.0+ (e.g. Oppo A3S) devices
 */
class CameraController(
    private val context: Context,
    val stabilizerSensor: StabilizerSensorManager,
    val livePhotoEngine: LivePhotoEngine,
    val timeLapseRecorder: TimeLapseRecorder
) {
    private val cameraExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainExecutor = ContextCompat.getMainExecutor(context)

    private var cameraProvider: ProcessCameraProvider? = null
    private var boundCamera: Camera? = null
    private var preview: Preview? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var imageAnalysis: ImageAnalysis? = null
    private var activeRecording: Recording? = null
    private var glProcessor: GlCameraProcessor? = null
    private var previewView: PreviewView? = null
    private var lifecycleOwner: LifecycleOwner? = null

    private val shutterSound = MediaActionSound().apply {
        load(MediaActionSound.SHUTTER_CLICK)
        load(MediaActionSound.START_VIDEO_RECORDING)
        load(MediaActionSound.STOP_VIDEO_RECORDING)
    }

    private val _zoomRange = MutableStateFlow(1f to 4f)
    val zoomRange: StateFlow<Pair<Float, Float>> = _zoomRange.asStateFlow()

    private val _currentZoom = MutableStateFlow(1f)
    val currentZoom: StateFlow<Float> = _currentZoom.asStateFlow()

    private val _exposureRange = MutableStateFlow(-4 to 4)
    val exposureRange: StateFlow<Pair<Int, Int>> = _exposureRange.asStateFlow()

    private val _hasFlash = MutableStateFlow(true)
    val hasFlash: StateFlow<Boolean> = _hasFlash.asStateFlow()

    private var currentLensFacing = CameraSelector.LENS_FACING_BACK
    private var currentMode = CameraMode.PHOTO
    private var currentSettings = CameraSettings()
    private var currentAspect = AspectRatioOption.RATIO_4_3
    private var currentFlash = FlashMode.AUTO
    private var currentLut = CustomLutConfig()
    private var currentPro = ProSettings()
    private var currentPortraitAperture = 2.8f

    fun bind(
        owner: LifecycleOwner,
        view: PreviewView,
        mode: CameraMode,
        lensFacing: Int,
        settings: CameraSettings,
        aspect: AspectRatioOption,
        flash: FlashMode,
        lut: CustomLutConfig,
        pro: ProSettings,
        portraitAperture: Float
    ) {
        lifecycleOwner = owner
        previewView = view
        currentMode = mode
        currentLensFacing = lensFacing
        currentSettings = settings
        currentAspect = aspect
        currentFlash = flash
        currentLut = lut
        currentPro = pro
        currentPortraitAperture = portraitAperture

        stabilizerSensor.start()
        syncShaderParameters()

        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            cameraProvider = future.get()
            rebindSession()
        }, mainExecutor)
    }

    fun updateLiveParameters(
        settings: CameraSettings,
        lut: CustomLutConfig,
        pro: ProSettings,
        aspect: AspectRatioOption,
        flash: FlashMode,
        portraitAperture: Float
    ) {
        currentSettings = settings
        currentLut = lut
        currentPro = pro
        currentAspect = aspect
        currentFlash = flash
        currentPortraitAperture = portraitAperture

        syncShaderParameters()
        applyFlashMode(flash)
        applyProControls(pro)
    }

    private fun syncShaderParameters() {
        val isPortrait = currentMode == CameraMode.PORTRAIT
        val isCinematic = currentMode == CameraMode.CINEMATIC
        val portraitStrength = when {
            isPortrait -> ((16f - currentPortraitAperture) / 14.6f).coerceIn(0.15f, 1f)
            isCinematic -> 0.42f
            else -> 0f
        }
        val stabLevel = if (isCinematic && currentSettings.stabilization == StabilizationLevel.OFF) {
            StabilizationLevel.STANDARD
        } else {
            currentSettings.stabilization
        }
        stabilizerSensor.stabilizationStrength = if (currentMode.isVideoMode) stabLevel.strength else 0.25f

        glProcessor?.apply {
            lutConfig = currentLut
            hdrNaturalEnabled = currentSettings.hdrNatural
            stabilizationEnabled = currentMode.isVideoMode && stabLevel != StabilizationLevel.OFF
            overscanScale = if (currentMode.isVideoMode) stabLevel.overscanScale else 1.0f
            portraitBlurStrength = portraitStrength
            whiteBalance = if (currentMode == CameraMode.PRO) currentPro.whiteBalance else WhiteBalanceMode.AUTO
        }

        livePhotoEngine.lutConfig = currentLut
        livePhotoEngine.hdrNatural = currentSettings.hdrNatural
        livePhotoEngine.aspectRatio = currentAspect
        livePhotoEngine.mirrorFront = (currentLensFacing == CameraSelector.LENS_FACING_FRONT) && currentSettings.mirrorFrontCamera
        livePhotoEngine.whiteBalance = if (currentMode == CameraMode.PRO) currentPro.whiteBalance else WhiteBalanceMode.AUTO
    }

    fun rebindSession() {
        val provider = cameraProvider ?: return
        val owner = lifecycleOwner ?: return
        val view = previewView ?: return

        provider.unbindAll()
        glProcessor?.release()
        glProcessor = null

        val selector = CameraSelector.Builder()
            .requireLensFacing(currentLensFacing)
            .build()

        val resolutionSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(
                if (currentAspect == AspectRatioOption.RATIO_16_9 || currentAspect == AspectRatioOption.RATIO_CINEMA) {
                    AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
                } else {
                    AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
                }
            )
            .build()

        val previewBuilder = Preview.Builder()
            .setResolutionSelector(resolutionSelector)

        if (currentMode.isVideoMode && currentSettings.stabilization != StabilizationLevel.OFF) {
            runCatching { previewBuilder.setPreviewStabilizationEnabled(true) }
        }

        val builtPreview = previewBuilder.build().also {
            it.surfaceProvider = view.surfaceProvider
        }
        preview = builtPreview

        val processor = GlCameraProcessor(stabilizerSensor)
        glProcessor = processor
        syncShaderParameters()

        if (currentMode == CameraMode.TIME_LAPSE) {
            // Time-Lapse uses Preview + ImageAnalysis (2 streams, 100% compatible)
            val analysis = buildImageAnalysis(resolutionSelector)
            imageAnalysis = analysis
            videoCapture = null
            imageCapture = null

            val group = UseCaseGroup.Builder()
                .addUseCase(builtPreview)
                .addUseCase(analysis)
                .apply {
                    runCatching {
                        addEffect(processor.createCameraEffect(CameraEffect.PREVIEW))
                    }
                }
                .build()

            bindWithFallback(provider, owner, selector, group, listOf(builtPreview, analysis))
        } else if (currentMode.isVideoMode) {
            bindVideoSession(provider, owner, selector, builtPreview, processor)
        } else {
            // Still Modes: PHOTO, PORTRAIT, PRO -> Preview + ImageCapture + ImageAnalysis
            val ic = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setResolutionSelector(resolutionSelector)
                .setFlashMode(mapFlashMode(currentFlash))
                .build()
            val analysis = buildImageAnalysis(resolutionSelector)
            imageCapture = ic
            imageAnalysis = analysis
            videoCapture = null

            val group = UseCaseGroup.Builder()
                .addUseCase(builtPreview)
                .addUseCase(ic)
                .addUseCase(analysis)
                .apply {
                    runCatching {
                        addEffect(processor.createCameraEffect(CameraEffect.PREVIEW))
                    }
                }
                .build()

            bindWithFallback(provider, owner, selector, group, listOf(builtPreview, ic, analysis))
        }
    }

    private fun bindVideoSession(
        provider: ProcessCameraProvider,
        owner: LifecycleOwner,
        selector: CameraSelector,
        builtPreview: Preview,
        processor: GlCameraProcessor
    ) {
        val targetQuality = when (currentSettings.resolution) {
            VideoResolution.FHD_1080P -> Quality.FHD
            VideoResolution.HD_720P -> Quality.HD
        }
        val qualitySelector = QualitySelector.fromOrderedList(
            listOf(targetQuality, Quality.HD, Quality.SD),
            FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
        )

        val recorder = Recorder.Builder()
            .setQualitySelector(qualitySelector)
            .build()

        val vcBuilder = VideoCapture.Builder(recorder)
        if (currentSettings.stabilization != StabilizationLevel.OFF) {
            runCatching { vcBuilder.setVideoStabilizationEnabled(true) }
        }
        if (currentMode == CameraMode.CINEMATIC) {
            vcBuilder.setTargetFrameRate(Range(24, 30))
        } else if (currentSettings.fps == VideoFps.FPS_60) {
            vcBuilder.setTargetFrameRate(Range(30, 60))
        }

        val builtVc = vcBuilder.build()
        videoCapture = builtVc
        imageCapture = null
        imageAnalysis = null

        // Check hardware High-Speed Slow-Mo if in SLOW_MO mode
        if (currentMode == CameraMode.SLOW_MO) {
            val boundHighSpeed = tryBindHardwareSlowMo(provider, owner, selector, builtPreview, builtVc)
            if (boundHighSpeed) return
        }

        val group = UseCaseGroup.Builder()
            .addUseCase(builtPreview)
            .addUseCase(builtVc)
            .apply {
                runCatching {
                    addEffect(processor.createCameraEffect(CameraEffect.PREVIEW or CameraEffect.VIDEO_CAPTURE))
                }
            }
            .build()

        bindWithFallback(provider, owner, selector, group, listOf(builtPreview, builtVc))
    }

    @OptIn(ExperimentalHighSpeedVideo::class, ExperimentalSessionConfig::class)
    private fun tryBindHardwareSlowMo(
        provider: ProcessCameraProvider,
        owner: LifecycleOwner,
        selector: CameraSelector,
        builtPreview: Preview,
        builtVc: VideoCapture<Recorder>
    ): Boolean {
        return try {
            val info = provider.getCameraInfo(selector)
            val hsCaps = Recorder.getHighSpeedVideoCapabilities(info) ?: return false
            val hsQualities = hsCaps.getSupportedQualities(androidx.camera.core.DynamicRange.SDR)
            if (hsQualities.isEmpty()) return false

            val hsRecorder = Recorder.Builder()
                .setQualitySelector(QualitySelector.from(hsQualities.first()))
                .build()
            val hsVc = VideoCapture.withOutput(hsRecorder)
            val cfgBuilder = HighSpeedVideoSessionConfig.Builder(hsVc)
                .setPreview(builtPreview)
                .setSlowMotionEnabled(true)
            val ranges = info.getSupportedFrameRateRanges(cfgBuilder.build())
            if (ranges.isEmpty()) return false
            cfgBuilder.setFrameRateRange(ranges.first())

            videoCapture = hsVc
            val cam = provider.bindToLifecycle(owner, selector, cfgBuilder.build())
            onCameraBound(cam)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun buildImageAnalysis(resolutionSelector: ResolutionSelector): ImageAnalysis {
        return ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build().also { analysis ->
                analysis.setAnalyzer(analysisExecutor) { image ->
                    try {
                        if (currentMode == CameraMode.TIME_LAPSE && timeLapseRecorder.isRecording) {
                            timeLapseRecorder.onAnalysisFrame(image)
                        } else if (currentMode == CameraMode.PHOTO && livePhotoEngine.isBufferingEnabled) {
                            livePhotoEngine.onAnalysisFrame(image)
                        }
                    } finally {
                        image.close()
                    }
                }
            }
    }

    private fun bindWithFallback(
        provider: ProcessCameraProvider,
        owner: LifecycleOwner,
        selector: CameraSelector,
        group: UseCaseGroup,
        rawUseCases: List<androidx.camera.core.UseCase>
    ) {
        val cam = try {
            provider.bindToLifecycle(owner, selector, group)
        } catch (_: Throwable) {
            // Fallback without CameraEffect on legacy drivers
            try {
                provider.unbindAll()
                provider.bindToLifecycle(owner, selector, *rawUseCases.toTypedArray())
            } catch (_: Throwable) {
                null
            }
        }
        cam?.let { onCameraBound(it) }
    }

    private fun onCameraBound(cam: Camera) {
        boundCamera = cam
        val info = cam.cameraInfo
        _hasFlash.value = info.hasFlashUnit()

        val zoomState = info.zoomState.value
        if (zoomState != null) {
            _zoomRange.value = zoomState.minZoomRatio to zoomState.maxZoomRatio
            _currentZoom.value = zoomState.zoomRatio
        }

        val expState = info.exposureState
        if (expState.isExposureCompensationSupported) {
            val r = expState.exposureCompensationRange
            _exposureRange.value = r.lower to r.upper
        }

        applyFlashMode(currentFlash)
        applyProControls(currentPro)
    }

    fun setZoomRatio(ratio: Float) {
        val cam = boundCamera ?: return
        val (minZ, maxZ) = _zoomRange.value
        val clamped = ratio.coerceIn(minZ, maxZ)
        cam.cameraControl.setZoomRatio(clamped)
        _currentZoom.value = clamped
    }

    fun tapToFocus(x: Float, y: Float, viewWidth: Float, viewHeight: Float) {
        val cam = boundCamera ?: return
        val view = previewView ?: return
        if (viewWidth <= 0f || viewHeight <= 0f) return

        glProcessor?.focusPointX = (x / viewWidth).coerceIn(0.05f, 0.95f)
        glProcessor?.focusPointY = (y / viewHeight).coerceIn(0.05f, 0.95f)

        val factory = view.meteringPointFactory
        val point = factory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(4, TimeUnit.SECONDS)
            .build()
        cam.cameraControl.startFocusAndMetering(action)
    }

    fun setExposureNormalized(ev: Float) {
        val cam = boundCamera ?: return
        val state = cam.cameraInfo.exposureState
        if (!state.isExposureCompensationSupported) return
        val range = state.exposureCompensationRange
        val step = state.exposureCompensationStep.toFloat().coerceAtLeast(0.1f)
        val targetIndex = (ev / step).toInt().coerceIn(range.lower, range.upper)
        cam.cameraControl.setExposureCompensationIndex(targetIndex)
    }

    fun applyFlashMode(flash: FlashMode) {
        currentFlash = flash
        imageCapture?.flashMode = mapFlashMode(flash)
        val cam = boundCamera ?: return
        if (currentMode.isVideoMode && cam.cameraInfo.hasFlashUnit()) {
            cam.cameraControl.enableTorch(flash == FlashMode.ON)
        } else if (!currentMode.isVideoMode && cam.cameraInfo.hasFlashUnit()) {
            cam.cameraControl.enableTorch(false)
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun applyProControls(pro: ProSettings) {
        currentPro = pro
        val cam = boundCamera ?: return
        if (currentMode != CameraMode.PRO) {
            setExposureNormalized(pro.exposureEv)
            return
        }
        try {
            val cam2 = Camera2CameraControl.from(cam.cameraControl)
            val opts = CaptureRequestOptions.Builder()

            if (!pro.autoIso || !pro.autoShutter) {
                opts.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
                if (!pro.autoIso) {
                    opts.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, pro.iso)
                }
                if (!pro.autoShutter) {
                    opts.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, pro.shutterDurationNs())
                }
            } else {
                opts.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
                setExposureNormalized(pro.exposureEv)
            }

            opts.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, pro.whiteBalance.awbValue)

            if (!pro.autoFocus) {
                opts.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
                opts.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, pro.focusDistanceNorm * 10f)
            } else {
                opts.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            }

            cam2.setCaptureRequestOptions(opts.build())
        } catch (_: Throwable) {
            setExposureNormalized(pro.exposureEv)
        }
    }

    fun capturePhoto(
        rawTempFile: File,
        onCaptured: (Result<File>) -> Unit
    ) {
        val ic = imageCapture ?: run {
            onCaptured(Result.failure(IllegalStateException("Kamera belum siap")))
            return
        }
        if (currentSettings.shutterSound) {
            runCatching { shutterSound.play(MediaActionSound.SHUTTER_CLICK) }
        }
        val outputOptions = ImageCapture.OutputFileOptions.Builder(rawTempFile).build()
        ic.takePicture(
            outputOptions,
            cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    onCaptured(Result.success(rawTempFile))
                }

                override fun onError(exception: ImageCaptureException) {
                    onCaptured(Result.failure(exception))
                }
            }
        )
    }

    @SuppressLint("MissingPermission")
    fun startVideoRecording(
        destFile: File,
        hasAudioPermission: Boolean,
        onStarted: () -> Unit,
        onFinalized: (Result<File>) -> Unit
    ) {
        val vc = videoCapture ?: run {
            onFinalized(Result.failure(IllegalStateException("Perekam video belum siap")))
            return
        }
        if (currentSettings.shutterSound) {
            runCatching { shutterSound.play(MediaActionSound.START_VIDEO_RECORDING) }
        }
        val outputOptions = FileOutputOptions.Builder(destFile).build()
        var pending = vc.output.prepareRecording(context, outputOptions)
        if (hasAudioPermission && currentMode != CameraMode.SLOW_MO) {
            pending = pending.withAudioEnabled()
        }
        activeRecording = pending.start(mainExecutor) { event ->
            when (event) {
                is VideoRecordEvent.Start -> onStarted()
                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    if (currentSettings.shutterSound) {
                        runCatching { shutterSound.play(MediaActionSound.STOP_VIDEO_RECORDING) }
                    }
                    if (event.hasError()) {
                        onFinalized(Result.failure(IllegalStateException("Gagal menyimpan video (${event.error})")))
                    } else {
                        onFinalized(Result.success(destFile))
                    }
                }
            }
        }
    }

    fun stopVideoRecording() {
        activeRecording?.stop()
        activeRecording = null
    }

    fun focusPointNormalized(): PointF {
        val gp = glProcessor
        return if (gp != null) PointF(gp.focusPointX, gp.focusPointY) else PointF(0.5f, 0.5f)
    }

    fun release() {
        activeRecording?.stop()
        activeRecording = null
        timeLapseRecorder.stop()
        stabilizerSensor.stop()
        glProcessor?.release()
        glProcessor = null
        cameraProvider?.unbindAll()
        runCatching { shutterSound.release() }
        cameraExecutor.shutdown()
        analysisExecutor.shutdown()
    }

    private fun mapFlashMode(flash: FlashMode): Int = when (flash) {
        FlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
        FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
        FlashMode.ON -> ImageCapture.FLASH_MODE_ON
    }
}
