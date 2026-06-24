package com.signalmedia.app.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.signalmedia.app.SignalMediaApp
import com.signalmedia.app.data.AppSettings
import com.signalmedia.app.log.AppLogger
import com.signalmedia.app.media.MediaControllerManager
import com.signalmedia.app.permission.Permissions
import com.signalmedia.app.service.ServiceStatusHolder
import com.signalmedia.app.service.SignalMediaService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PermissionState(
    val location: Boolean = false,
    val notifications: Boolean = false,
    val notificationAccess: Boolean = false,
    val batteryOptimization: Boolean = false,
) {
    /** サービス起動に必要な権限（位置・通知表示・通知アクセス）。バッテリーは推奨。 */
    val allGrantedForStart: Boolean
        get() = location && notifications && notificationAccess
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SignalMediaApp.instance.settingsRepository
    private val media = MediaControllerManager(app)

    val settings: StateFlow<AppSettings> = repo.settings.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings()
    )
    val serviceStatus = ServiceStatusHolder.status

    private val _permissions = MutableStateFlow(PermissionState())
    val permissions: StateFlow<PermissionState> = _permissions.asStateFlow()

    private val _activePackages = MutableStateFlow<List<String>>(emptyList())
    val activePackages: StateFlow<List<String>> = _activePackages.asStateFlow()

    /** onResume 等で呼び出し、権限・セッション一覧を最新化する。 */
    fun refreshState() {
        val ctx = getApplication<Application>()
        val perm = PermissionState(
            location = Permissions.hasFineLocation(ctx),
            notifications = Permissions.hasPostNotifications(ctx),
            notificationAccess = Permissions.isNotificationListenerEnabled(ctx),
            batteryOptimization = Permissions.isIgnoringBatteryOptimizations(ctx),
        )
        _permissions.value = perm
        _activePackages.value =
            if (perm.notificationAccess) media.getActivePackages() else emptyList()
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repo.setEnabled(enabled)
            val ctx = getApplication<Application>()
            if (enabled) SignalMediaService.start(ctx) else SignalMediaService.stop(ctx)
        }
    }

    fun setSpeedThreshold(value: Float) {
        viewModelScope.launch { repo.setSpeedThresholdKmh(value) }
    }

    fun setStopDuration(value: Int) {
        viewModelScope.launch { repo.setStopDurationSec(value) }
    }

    fun setAllAppsTarget(allApps: Boolean) {
        viewModelScope.launch {
            if (allApps) {
                repo.setAllowedPackages(emptySet())
            } else {
                // 「全て」を解除した場合は、現在検出中のパッケージを初期選択とする
                repo.setAllowedPackages(_activePackages.value.toSet())
            }
        }
    }

    fun togglePackage(packageName: String, allowed: Boolean) {
        viewModelScope.launch {
            val current = settings.value.allowedPackages.toMutableSet()
            if (allowed) current.add(packageName) else current.remove(packageName)
            repo.setAllowedPackages(current)
        }
    }

    fun exportAndShareLog(context: Context) {
        val file = AppLogger.export(context)
        val uri = FileProvider.getUriForFile(context, "com.signalmedia.app.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "ログの共有").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun clearLog() {
        AppLogger.clear()
    }
}
