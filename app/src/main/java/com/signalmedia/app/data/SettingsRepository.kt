package com.signalmedia.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "signal_media_settings")

/** アプリの全設定。デフォルト値は信号待ち検知の実用的な初期値。 */
data class AppSettings(
    val enabled: Boolean = false,
    /** 停車判定の速度閾値 [m/s]。これ未満が継続すると停車候補。 */
    val speedThresholdMps: Float = 1.5f,
    /** 停車確定までの継続時間 [秒]。 */
    val stopDurationSec: Int = 3,
    /** 制御対象メディアアプリのパッケージ名許可リスト。空 = 全セッション対象。 */
    val allowedPackages: Set<String> = emptySet(),
)

class SettingsRepository(private val context: Context) {

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            enabled = p[KEY_ENABLED] ?: false,
            speedThresholdMps = p[KEY_SPEED] ?: 1.5f,
            stopDurationSec = p[KEY_STOP_SEC] ?: 3,
            allowedPackages = p[KEY_PACKAGES] ?: emptySet(),
        )
    }

    suspend fun setEnabled(value: Boolean) {
        context.dataStore.edit { it[KEY_ENABLED] = value }
    }

    suspend fun setSpeedThresholdMps(value: Float) {
        context.dataStore.edit { it[KEY_SPEED] = value }
    }

    suspend fun setStopDurationSec(value: Int) {
        context.dataStore.edit { it[KEY_STOP_SEC] = value }
    }

    suspend fun setAllowedPackages(value: Set<String>) {
        context.dataStore.edit { it[KEY_PACKAGES] = value }
    }

    companion object {
        private val KEY_ENABLED = booleanPreferencesKey("enabled")
        private val KEY_SPEED = floatPreferencesKey("speed_threshold_mps")
        private val KEY_STOP_SEC = intPreferencesKey("stop_duration_sec")
        private val KEY_PACKAGES = stringSetPreferencesKey("allowed_packages")
    }
}
