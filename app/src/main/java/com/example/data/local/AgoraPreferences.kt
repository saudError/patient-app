package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.agoraDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "homeocare_agora_prefs"
)

data class AgoraSavedConfig(
    val appId: String = "",
    val tempToken: String = "",
    val channelOverride: String = "",
    val uidOverride: Int? = null
)

class AgoraPreferences(private val context: Context) {
    private val keyAppId = stringPreferencesKey("agora_app_id")
    private val keyTempToken = stringPreferencesKey("agora_temp_token")
    private val keyChannelOverride = stringPreferencesKey("agora_channel_override")
    private val keyUidOverride = stringPreferencesKey("agora_uid_override")

    val configFlow: Flow<AgoraSavedConfig> = context.applicationContext.agoraDataStore.data.map { prefs ->
        val buildAppId = BuildConfig.AGORA_APP_ID
            .takeIf { it.isNotBlank() && it != "YOUR_AGORA_APP_ID" }
            .orEmpty()
        val storedAppId = prefs[keyAppId]?.trim().orEmpty()
        val storedToken = AgoraTokenInspector.sanitizeToken(prefs[keyTempToken].orEmpty())
        val parsed = AgoraTokenInspector.parseToken007(storedToken)
        val healedAppId = when {
            buildAppId.isNotBlank() -> buildAppId
            parsed != null && parsed.appId.isNotBlank() -> parsed.appId
            else -> storedAppId
        }
        AgoraSavedConfig(
            appId = healedAppId,
            tempToken = storedToken,
            channelOverride = prefs[keyChannelOverride]?.trim().orEmpty(),
            uidOverride = prefs[keyUidOverride]?.trim()?.toIntOrNull()
        )
    }

    suspend fun getEffectiveConfig(): AgoraSavedConfig = configFlow.first()

    suspend fun saveConfig(
        appId: String,
        tempToken: String,
        channelOverride: String = "",
        uidOverride: Int? = null
    ) {
        context.applicationContext.agoraDataStore.edit { prefs ->
            val cleanToken = AgoraTokenInspector.sanitizeToken(tempToken)
            val parsed = AgoraTokenInspector.parseToken007(cleanToken)
            val cleanAppId = when {
                parsed != null && parsed.appId.isNotBlank() -> parsed.appId
                else -> appId.trim()
            }
            if (cleanAppId.isNotEmpty()) {
                prefs[keyAppId] = cleanAppId
            }
            prefs[keyTempToken] = cleanToken
            prefs[keyChannelOverride] = channelOverride.trim()
            if (uidOverride != null && uidOverride >= 0) {
                prefs[keyUidOverride] = uidOverride.toString()
            } else {
                prefs.remove(keyUidOverride)
            }
        }
    }
}
