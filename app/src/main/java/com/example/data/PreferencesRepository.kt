package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.CaptionStyle
import com.example.model.ExportBitrate
import com.example.model.ExportFps
import com.example.model.ReframeMode
import com.example.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.clipFastDataStore by preferencesDataStore(name = "clipfast_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val DEFAULT_FPS = stringPreferencesKey("default_fps")
        val DEFAULT_BITRATE = stringPreferencesKey("default_bitrate")
        val DEFAULT_CAPTION_STYLE = stringPreferencesKey("default_caption_style")
        val DEFAULT_REFRAME_MODE = stringPreferencesKey("default_reframe_mode")
    }

    val preferencesFlow: Flow<UserPreferences> = context.clipFastDataStore.data.map { prefs ->
        UserPreferences(
            geminiApiKey = prefs[Keys.GEMINI_API_KEY].orEmpty(),
            geminiModel = prefs[Keys.GEMINI_MODEL] ?: UserPreferences.DEFAULT_GEMINI_MODEL,
            defaultFps = prefs[Keys.DEFAULT_FPS]
                ?.let { name -> ExportFps.entries.firstOrNull { it.name == name } }
                ?: ExportFps.FPS_30,
            defaultBitrate = prefs[Keys.DEFAULT_BITRATE]
                ?.let { name -> ExportBitrate.entries.firstOrNull { it.name == name } }
                ?: ExportBitrate.ULTRA,
            defaultCaptionStyle = prefs[Keys.DEFAULT_CAPTION_STYLE]
                ?.let { name -> CaptionStyle.entries.firstOrNull { it.name == name } }
                ?: CaptionStyle.BOLD_POP,
            defaultReframeMode = prefs[Keys.DEFAULT_REFRAME_MODE]
                ?.let { name -> ReframeMode.entries.firstOrNull { it.name == name } }
                ?: ReframeMode.SMART_CROP
        )
    }

    suspend fun setGeminiApiKey(apiKey: String) {
        context.clipFastDataStore.edit { it[Keys.GEMINI_API_KEY] = apiKey.trim() }
    }

    suspend fun setGeminiModel(model: String) {
        context.clipFastDataStore.edit { it[Keys.GEMINI_MODEL] = model }
    }

    suspend fun setDefaultFps(fps: ExportFps) {
        context.clipFastDataStore.edit { it[Keys.DEFAULT_FPS] = fps.name }
    }

    suspend fun setDefaultBitrate(bitrate: ExportBitrate) {
        context.clipFastDataStore.edit { it[Keys.DEFAULT_BITRATE] = bitrate.name }
    }

    suspend fun setDefaultCaptionStyle(style: CaptionStyle) {
        context.clipFastDataStore.edit { it[Keys.DEFAULT_CAPTION_STYLE] = style.name }
    }

    suspend fun setDefaultReframeMode(mode: ReframeMode) {
        context.clipFastDataStore.edit { it[Keys.DEFAULT_REFRAME_MODE] = mode.name }
    }
}
