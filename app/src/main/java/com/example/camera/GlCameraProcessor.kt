package com.example.camera

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import androidx.camera.core.CameraEffect
import androidx.camera.core.SurfaceOutput
import androidx.camera.core.SurfaceProcessor
import androidx.camera.core.SurfaceRequest
import com.example.model.CustomLutConfig
import com.example.model.WhiteBalanceMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Executor
import kotlin.math.cos
import kotlin.math.sin

/**
 * Real-time OpenGL ES 2.0 SurfaceProcessor driving both CameraX Preview and VideoCapture.
 * Applies:
 * 1. Gyro/Sensor-driven Gimbal EIS Stabilization (scale overscan + smoothed UV translation & roll)
 * 2. iOS Natural HDR highlight roll-off & shadow lift
 * 3. Custom LUT Color Grading + White Balance bias
 * 4. Portrait / Cinematic shallow depth-of-field shader blur
 */
class GlCameraProcessor(
    private val stabilizerSensor: StabilizerSensorManager,
    private val onError: (Throwable) -> Unit = {}
) : SurfaceProcessor {

    private val glThread = HandlerThread("IOSCam-GLProcessor").apply { start() }
    private val glHandler = Handler(glThread.looper)
    val glExecutor: Executor = Executor { runnable ->
        if (!glThread.isAlive) return@Executor
        glHandler.post(runnable)
    }

    // Live shader parameters updated from UI/ViewModel
    @Volatile var lutConfig: CustomLutConfig = CustomLutConfig()
    @Volatile var hdrNaturalEnabled: Boolean = true
    @Volatile var stabilizationEnabled: Boolean = true
    @Volatile var overscanScale: Float = 1.12f
    @Volatile var portraitBlurStrength: Float = 0f
    @Volatile var focusPointX: Float = 0.5f
    @Volatile var focusPointY: Float = 0.5f
    @Volatile var whiteBalance: WhiteBalanceMode = WhiteBalanceMode.AUTO

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglConfig: EGLConfig? = null
    private var pbufferSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var programId = 0
    private var oesTexId = 0
    private var inputSurfaceTexture: SurfaceTexture? = null
    private var inputSurface: Surface? = null

    private val outputSurfaces = LinkedHashMap<SurfaceOutput, OutputTarget>()

    private data class OutputTarget(
        val surfaceOutput: SurfaceOutput,
        val surface: Surface,
        val eglSurface: EGLSurface,
        val transformMatrix: FloatArray = FloatArray(16)
    )

    private val texMatrix = FloatArray(16)
    private val stabilizedMatrix = FloatArray(16)
    private val quadVertices = floatArrayOf(
        -1f, -1f, 0f, 0f,
         1f, -1f, 1f, 0f,
        -1f,  1f, 0f, 1f,
         1f,  1f, 1f, 1f
    )
    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(quadVertices.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(quadVertices)
        .apply { position(0) }

    // Shader locations
    private var aPositionLoc = -1
    private var aTexCoordLoc = -1
    private var uTexMatrixLoc = -1
    private var uTexLoc = -1
    private var uContrastLoc = -1
    private var uSaturationLoc = -1
    private var uWarmthLoc = -1
    private var uHighlightsLoc = -1
    private var uShadowsLoc = -1
    private var uSplitLoc = -1
    private var uHdrLoc = -1
    private var uBlurLoc = -1
    private var uFocusLoc = -1

    private var glInitialized = false
    private var released = false

    fun createCameraEffect(targets: Int): CameraEffect {
        return object : CameraEffect(targets, glExecutor, this, { err ->
            onError(err)
        }) {}
    }

    private fun ensureGlInitialized() {
        if (glInitialized || released) return
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
            error("EGL initialize failed")
        }

        val configAttribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0)
        eglConfig = configs[0] ?: error("No EGLConfig found")

        val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)

        val pbufAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
        pbufferSurface = EGL14.eglCreatePbufferSurface(eglDisplay, eglConfig, pbufAttribs, 0)
        EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)

        programId = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        aPositionLoc = GLES20.glGetAttribLocation(programId, "aPosition")
        aTexCoordLoc = GLES20.glGetAttribLocation(programId, "aTexCoord")
        uTexMatrixLoc = GLES20.glGetUniformLocation(programId, "uTexMatrix")
        uTexLoc = GLES20.glGetUniformLocation(programId, "uTex")
        uContrastLoc = GLES20.glGetUniformLocation(programId, "uContrast")
        uSaturationLoc = GLES20.glGetUniformLocation(programId, "uSaturation")
        uWarmthLoc = GLES20.glGetUniformLocation(programId, "uWarmth")
        uHighlightsLoc = GLES20.glGetUniformLocation(programId, "uHighlights")
        uShadowsLoc = GLES20.glGetUniformLocation(programId, "uShadows")
        uSplitLoc = GLES20.glGetUniformLocation(programId, "uSplit")
        uHdrLoc = GLES20.glGetUniformLocation(programId, "uHdr")
        uBlurLoc = GLES20.glGetUniformLocation(programId, "uBlur")
        uFocusLoc = GLES20.glGetUniformLocation(programId, "uFocus")

        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        oesTexId = texIds[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        glInitialized = true
    }

    override fun onInputSurface(surfaceRequest: SurfaceRequest) {
        if (released) {
            surfaceRequest.willNotProvideSurface()
            return
        }
        try {
            ensureGlInitialized()
            inputSurfaceTexture?.release()
            inputSurface?.release()

            val res = surfaceRequest.resolution
            val st = SurfaceTexture(oesTexId).apply {
                setDefaultBufferSize(res.width, res.height)
            }
            val surface = Surface(st)
            inputSurfaceTexture = st
            inputSurface = surface

            st.setOnFrameAvailableListener({ renderFrame() }, glHandler)
            surfaceRequest.provideSurface(surface, glExecutor) {
                st.setOnFrameAvailableListener(null)
                st.release()
                surface.release()
                if (inputSurfaceTexture === st) inputSurfaceTexture = null
                if (inputSurface === surface) inputSurface = null
            }
        } catch (t: Throwable) {
            surfaceRequest.willNotProvideSurface()
            onError(t)
        }
    }

    override fun onOutputSurface(surfaceOutput: SurfaceOutput) {
        if (released) {
            surfaceOutput.close()
            return
        }
        try {
            ensureGlInitialized()
            val surface = surfaceOutput.getSurface(glExecutor) {
                removeOutputTarget(surfaceOutput)
                surfaceOutput.close()
            }
            val winAttribs = intArrayOf(EGL14.EGL_NONE)
            val eglSurf = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, surface, winAttribs, 0)
            outputSurfaces[surfaceOutput] = OutputTarget(surfaceOutput, surface, eglSurf)
        } catch (t: Throwable) {
            surfaceOutput.close()
            onError(t)
        }
    }

    private fun removeOutputTarget(surfaceOutput: SurfaceOutput) {
        val target = outputSurfaces.remove(surfaceOutput) ?: return
        if (eglDisplay != EGL14.EGL_NO_DISPLAY && target.eglSurface != EGL14.EGL_NO_SURFACE) {
            EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)
            EGL14.eglDestroySurface(eglDisplay, target.eglSurface)
        }
    }

    private fun renderFrame() {
        val st = inputSurfaceTexture ?: return
        if (released || !glInitialized) return

        try {
            EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)
            st.updateTexImage()
            st.getTransformMatrix(texMatrix)
        } catch (_: Throwable) {
            return
        }

        val timestampNs = st.timestamp
        val lut = lutConfig
        val contrast = lut.effectiveContrast()
        val saturation = lut.effectiveSaturation()
        val warmth = lut.effectiveWarmth() + whiteBalance.warmthBias
        val highlights = lut.effectiveHighlights()
        val shadows = lut.effectiveShadows()
        val split = lut.effectiveSplit()
        val hdr = if (hdrNaturalEnabled) 1.0f else 0.0f
        val blur = portraitBlurStrength.coerceIn(0f, 1f)

        val useEis = stabilizationEnabled && overscanScale > 1.01f
        val scaleInv = if (useEis) 1f / overscanScale else 1f
        val shiftX = if (useEis) stabilizerSensor.compensationX else 0f
        val shiftY = if (useEis) stabilizerSensor.compensationY else 0f
        val roll = if (useEis) stabilizerSensor.compensationRollRad else 0f

        for (target in outputSurfaces.values) {
            try {
                EGL14.eglMakeCurrent(eglDisplay, target.eglSurface, target.eglSurface, eglContext)
                val size = target.surfaceOutput.size
                GLES20.glViewport(0, 0, size.width, size.height)

                target.surfaceOutput.updateTransformMatrix(target.transformMatrix, texMatrix)
                applyStabilizationMatrix(target.transformMatrix, stabilizedMatrix, scaleInv, shiftX, shiftY, roll)

                GLES20.glUseProgram(programId)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
                GLES20.glUniform1i(uTexLoc, 0)
                GLES20.glUniformMatrix4fv(uTexMatrixLoc, 1, false, stabilizedMatrix, 0)

                GLES20.glUniform1f(uContrastLoc, contrast)
                GLES20.glUniform1f(uSaturationLoc, saturation)
                GLES20.glUniform1f(uWarmthLoc, warmth)
                GLES20.glUniform1f(uHighlightsLoc, highlights)
                GLES20.glUniform1f(uShadowsLoc, shadows)
                GLES20.glUniform1f(uSplitLoc, split)
                GLES20.glUniform1f(uHdrLoc, hdr)
                GLES20.glUniform1f(uBlurLoc, blur)
                GLES20.glUniform2f(uFocusLoc, focusPointX, 1f - focusPointY)

                vertexBuffer.position(0)
                GLES20.glEnableVertexAttribArray(aPositionLoc)
                GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer)

                vertexBuffer.position(2)
                GLES20.glEnableVertexAttribArray(aTexCoordLoc)
                GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, 16, vertexBuffer)

                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

                EGLExt.eglPresentationTimeANDROID(eglDisplay, target.eglSurface, timestampNs)
                EGL14.eglSwapBuffers(eglDisplay, target.eglSurface)
            } catch (_: Throwable) {
                // Ignore transient surface detach during lifecycle transitions
            }
        }
    }

    private fun applyStabilizationMatrix(
        baseMatrix: FloatArray,
        outMatrix: FloatArray,
        scaleInv: Float,
        shiftX: Float,
        shiftY: Float,
        rollRad: Float
    ) {
        if (scaleInv >= 0.999f && shiftX == 0f && shiftY == 0f && rollRad == 0f) {
            System.arraycopy(baseMatrix, 0, outMatrix, 0, 16)
            return
        }
        val eis = FloatArray(16)
        Matrix.setIdentityM(eis, 0)
        Matrix.translateM(eis, 0, 0.5f + shiftX, 0.5f + shiftY, 0f)
        val c = cos(rollRad.toDouble()).toFloat()
        val s = sin(rollRad.toDouble()).toFloat()
        val rot = floatArrayOf(
            c * scaleInv, s * scaleInv, 0f, 0f,
            -s * scaleInv, c * scaleInv, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f
        )
        val temp = FloatArray(16)
        Matrix.multiplyMM(temp, 0, eis, 0, rot, 0)
        val uncenter = FloatArray(16)
        Matrix.setIdentityM(uncenter, 0)
        Matrix.translateM(uncenter, 0, -0.5f, -0.5f, 0f)
        val eisFull = FloatArray(16)
        Matrix.multiplyMM(eisFull, 0, temp, 0, uncenter, 0)
        Matrix.multiplyMM(outMatrix, 0, baseMatrix, 0, eisFull, 0)
    }

    fun release() {
        if (released) return
        released = true
        glHandler.post {
            for (target in outputSurfaces.values.toList()) {
                runCatching {
                    EGL14.eglDestroySurface(eglDisplay, target.eglSurface)
                    target.surfaceOutput.close()
                }
            }
            outputSurfaces.clear()
            inputSurfaceTexture?.release()
            inputSurface?.release()
            if (programId != 0) GLES20.glDeleteProgram(programId)
            if (oesTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(oesTexId), 0)
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (pbufferSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, pbufferSurface)
                if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglTerminate(eglDisplay)
            }
            glThread.quitSafely()
        }
    }

    private fun buildProgram(vsSource: String, fsSource: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSource)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSource)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        return shader
    }

    companion object {
        private const val EGL_RECORDABLE_ANDROID = 0x3142

        private const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec4 aTexCoord;
            uniform mat4 uTexMatrix;
            varying vec2 vTexCoord;
            varying vec2 vScreenUv;
            void main() {
                gl_Position = aPosition;
                vTexCoord = (uTexMatrix * aTexCoord).xy;
                vScreenUv = aTexCoord.xy;
            }
        """

        private const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES uTex;
            uniform float uContrast;
            uniform float uSaturation;
            uniform float uWarmth;
            uniform float uHighlights;
            uniform float uShadows;
            uniform float uSplit;
            uniform float uHdr;
            uniform float uBlur;
            uniform vec2 uFocus;
            varying vec2 vTexCoord;
            varying vec2 vScreenUv;

            vec3 sampleColor(vec2 uv) {
                return texture2D(uTex, clamp(uv, 0.002, 0.998)).rgb;
            }

            void main() {
                vec3 color = sampleColor(vTexCoord);

                // Optional smooth bokeh blur around focus point for Portrait & Cinematic
                if (uBlur > 0.02) {
                    float dist = distance(vScreenUv, uFocus);
                    float blurMask = smoothstep(0.22, 0.56, dist) * uBlur;
                    if (blurMask > 0.01) {
                        vec2 off = vec2(0.0045, 0.0045) * blurMask;
                        vec3 blurCol = (
                            sampleColor(vTexCoord + vec2(off.x, 0.0)) +
                            sampleColor(vTexCoord - vec2(off.x, 0.0)) +
                            sampleColor(vTexCoord + vec2(0.0, off.y)) +
                            sampleColor(vTexCoord - vec2(0.0, off.y)) +
                            sampleColor(vTexCoord + vec2(off.x, off.y)) +
                            sampleColor(vTexCoord - vec2(off.x, off.y))
                        ) / 6.0;
                        color = mix(color, blurCol, clamp(blurMask * 0.95, 0.0, 0.95));
                    }
                }

                // iOS Natural HDR tonal curve (highlight shoulder roll-off + gentle shadow lift)
                float luma = dot(color, vec3(0.299, 0.587, 0.114));
                if (uHdr > 0.5) {
                    float shadowMask = pow(clamp(1.0 - luma, 0.0, 1.0), 2.2);
                    color += shadowMask * 0.055;
                    float highMask = smoothstep(0.68, 1.0, luma);
                    color = mix(color, color / (0.85 + 0.30 * color), highMask * 0.55);
                }

                // Shadow & Highlight adjustments
                luma = dot(color, vec3(0.299, 0.587, 0.114));
                color += uShadows * pow(1.0 - luma, 2.0) * 0.25;
                color += uHighlights * pow(luma, 2.0) * 0.22;

                // Warmth / White balance shift
                color.r += uWarmth * 0.16;
                color.b -= uWarmth * 0.16;

                // Filmic Teal & Amber split-toning
                if (abs(uSplit) > 0.01) {
                    vec3 shadowTint = vec3(0.0, 0.06, 0.10) * uSplit;
                    vec3 highTint = vec3(0.10, 0.05, -0.04) * uSplit;
                    color += mix(shadowTint, highTint, smoothstep(0.2, 0.8, luma));
                }

                // Saturation
                float gray = dot(color, vec3(0.299, 0.587, 0.114));
                color = mix(vec3(gray), color, uSaturation);

                // Contrast around mid-grey
                color = (color - 0.5) * uContrast + 0.5;

                gl_FragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
            }
        """
    }
}
