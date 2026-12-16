package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.CameraSettings
import com.example.model.CustomLutConfig
import com.example.model.LutPreset
import com.example.model.StabilizationLevel
import com.example.model.VideoFps
import com.example.model.VideoResolution
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "ioscam_settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val RESOLUTION = stringPreferencesKey("resolution")
        val FPS = intPreferencesKey("fps")
        val HDR_NATURAL = booleanPreferencesKey("hdr_natural")
        val STABILIZATION = stringPreferencesKey("stabilization")
        val GRID = booleanPreferencesKey("grid")
        val LEVEL = booleanPreferencesKey("level")
        val MIRROR_FRONT = booleanPreferencesKey("mirror_front")
        val SHUTTER_SOUND = booleanPreferencesKey("shutter_sound")
        val AUTO_SAVE_DEVICE = booleanPreferencesKey("auto_save_device")
        val TIMELAPSE_INTERVAL = longPreferencesKey("timelapse_interval")
        val LUT_PRESET = stringPreferencesKey("lut_preset")
        val LUT_INTENSITY = floatPreferencesKey("lut_intensity")
        val LUT_CONTRAST = floatPreferencesKey("lut_contrast")
        val LUT_SATURATION = floatPreferencesKey("lut_saturation")
        val LUT_WARMTH = floatPreferencesKey("lut_warmth")
        val LUT_HIGHLIGHT = floatPreferencesKey("lut_highlight")
        val LUT_SHADOW = floatPreferencesKey("lut_shadow")
    }

    val settingsFlow: Flow<CameraSettings> = context.dataStore.data.map { prefs ->
        CameraSettings(
            resolution = prefs[Keys.RESOLUTION]?.let {
                runCatching { VideoResolution.valueOf(it) }.getOrNull()
            } ?: VideoResolution.FHD_1080P,
            fps = prefs[Keys.FPS]?.let { f ->
                VideoFps.entries.firstOrNull { it.fps == f }
            } ?: VideoFps.FPS_30,
            hdrNatural = prefs[Keys.HDR_NATURAL] ?: true,
            stabilization = prefs[Keys.STABILIZATION]?.let {
                runCatching { StabilizationLevel.valueOf(it) }.getOrNull()
            } ?: StabilizationLevel.STANDARD,
            gridEnabled = prefs[Keys.GRID] ?: true,
            levelEnabled = prefs[Keys.LEVEL] ?: true,
            mirrorFrontCamera = prefs[Keys.MIRROR_FRONT] ?: true,
            shutterSound = prefs[Keys.SHUTTER_SOUND] ?: true,
            autoSaveToDeviceGallery = prefs[Keys.AUTO_SAVE_DEVICE] ?: false,
            timeLapseIntervalMs = prefs[Keys.TIMELAPSE_INTERVAL] ?: 1000L
        )
    }

    val lutConfigFlow: Flow<CustomLutConfig> = context.dataStore.data.map { prefs ->
        val presetId = prefs[Keys.LUT_PRESET] ?: LutPreset.NATURAL.id
        CustomLutConfig(
            preset = LutPreset.entries.firstOrNull { it.id == presetId } ?: LutPreset.NATURAL,
            intensity = prefs[Keys.LUT_INTENSITY] ?: 1.0f,
            contrastOffset = prefs[Keys.LUT_CONTRAST] ?: 0.0f,
            saturationOffset = prefs[Keys.LUT_SATURATION] ?: 0.0f,
            warmthOffset = prefs[Keys.LUT_WARMTH] ?: 0.0f,
            highlightLift = prefs[Keys.LUT_HIGHLIGHT] ?: 0.0f,
            shadowLift = prefs[Keys.LUT_SHADOW] ?: 0.0f
        )
    }

    suspend fun updateSettings(settings: CameraSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.RESOLUTION] = settings.resolution.name
            prefs[Keys.FPS] = settings.fps.fps
            prefs[Keys.HDR_NATURAL] = settings.hdrNatural
            prefs[Keys.STABILIZATION] = settings.stabilization.name
            prefs[Keys.GRID] = settings.gridEnabled
            prefs[Keys.LEVEL] = settings.levelEnabled
            prefs[Keys.MIRROR_FRONT] = settings.mirrorFrontCamera
            prefs[Keys.SHUTTER_SOUND] = settings.shutterSound
            prefs[Keys.AUTO_SAVE_DEVICE] = settings.autoSaveToDeviceGallery
            prefs[Keys.TIMELAPSE_INTERVAL] = settings.timeLapseIntervalMs
        }
    }

    suspend fun updateLutConfig(lut: CustomLutConfig) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LUT_PRESET] = lut.preset.id
            prefs[Keys.LUT_INTENSITY] = lut.intensity
            prefs[Keys.LUT_CONTRAST] = lut.contrastOffset
            prefs[Keys.LUT_SATURATION] = lut.saturationOffset
            prefs[Keys.LUT_WARMTH] = lut.warmthOffset
            prefs[Keys.LUT_HIGHLIGHT] = lut.highlightLift
            prefs[Keys.LUT_SHADOW] = lut.shadowLift
        }
    }
}
