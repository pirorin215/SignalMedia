package com.signalmedia.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.signalmedia.app.data.AppSettings
import com.signalmedia.app.detection.MotionState
import com.signalmedia.app.permission.Permissions
import com.signalmedia.app.service.ServiceStatus
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val settings by viewModel.settings.collectAsState()
    val status by viewModel.serviceStatus.collectAsState()
    val permissions by viewModel.permissions.collectAsState()
    val activePackages by viewModel.activePackages.collectAsState()
    val context = LocalContext.current

    val permLauncher: ActivityResultLauncher<Array<String>> = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { viewModel.refreshState() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SignalMedia", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { EnableCard(settings.enabled, status, permissions, viewModel) }
            item { StatusCard(status) }
            item {
                PermissionsCard(
                    permissions = permissions,
                    permLauncher = permLauncher,
                    vm = viewModel,
                )
            }
            item { SettingsCard(settings, activePackages, viewModel) }
            item { DebugLogCard(viewModel) }
        }
    }
}

@Composable
private fun EnableCard(
    enabled: Boolean,
    @Suppress("UNUSED_PARAMETER") status: ServiceStatus,
    permissions: PermissionState,
    vm: MainViewModel,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("メディア自動制御", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (enabled) "動作中" else "停止中",
                        color = if (enabled) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { v ->
                        // 権限が揃っている場合のみ起動可能
                        when {
                            v && permissions.allGrantedForStart -> vm.setEnabled(true)
                            !v -> vm.setEnabled(false)
                        }
                    }
                )
            }
            if (!permissions.allGrantedForStart) {
                Spacer(Modifier.size(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        "起動には位置情報・通知表示・通知アクセスの許可が必要です",
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusCard(status: ServiceStatus) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("現在の状態", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(motionColor(status.motionState))
                )
                Spacer(Modifier.size(8.dp))
                Text(motionText(status.motionState), fontWeight = FontWeight.Medium)
            }
            Text("速度: ${"%.1f".format(status.speedKmh)} km/h")
            Text("GPS 精度: ${if (status.accuracyM >= 0) "${status.accuracyM.roundToInt()} m" else "-"}")
            Text("対象アプリ: ${status.targetPackage ?: "-"}")
            Text("最終アクション: ${status.lastAction ?: "-"}")
        }
    }
}

@Composable
private fun PermissionsCard(
    permissions: PermissionState,
    permLauncher: ActivityResultLauncher<Array<String>>,
    vm: MainViewModel,
) {
    val context = LocalContext.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("権限", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            PermissionRow("位置情報", permissions.location) {
                permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
            }
            PermissionRow("通知表示", permissions.notifications) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                } else {
                    vm.refreshState()
                }
            }
            PermissionRow("通知アクセス", permissions.notificationAccess) {
                runCatching { context.startActivity(Permissions.notificationListenerSettingsIntent()) }
            }
            PermissionRow("バッテリー最適化除外", permissions.batteryOptimization) {
                runCatching { context.startActivity(Permissions.batteryOptimizationIntent(context)) }
            }
        }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, onOpen: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(
            if (granted) Icons.Filled.Check else Icons.Filled.Warning,
            contentDescription = null,
            tint = if (granted) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.size(10.dp))
        Text(label, modifier = Modifier.weight(1f))
        if (!granted) {
            TextButton(onClick = onOpen) { Text("許可") }
        }
    }
}

@Composable
private fun SettingsCard(
    settings: AppSettings,
    activePackages: List<String>,
    vm: MainViewModel,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("動作設定", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Spacer(Modifier.size(4.dp))

            // 再生停止速度（ドラッグ中はローカル、離した時に保存）
            var speed by remember(settings.speedThresholdKmh) {
                mutableStateOf(settings.speedThresholdKmh)
            }
            Text("再生停止速度: ${"%.1f".format(speed)} km/h")
            Slider(
                value = speed,
                onValueChange = { speed = it },
                onValueChangeFinished = { vm.setSpeedThreshold(speed) },
                valueRange = 0.5f..60.0f,
            )

            // 再生/一時停止 判定時間
            var duration by remember(settings.stopDurationSec) {
                mutableStateOf(settings.stopDurationSec.toFloat())
            }
            Text("再生/一時停止 判定時間: ${duration.roundToInt()} 秒")
            Slider(
                value = duration,
                onValueChange = { duration = it },
                onValueChangeFinished = { vm.setStopDuration(duration.roundToInt()) },
                valueRange = 1f..10f,
                steps = 8,
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            // 対象アプリ
            val allApps = settings.allowedPackages.isEmpty()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("すべてのメディアアプリを制御", modifier = Modifier.weight(1f))
                Switch(checked = allApps, onCheckedChange = { vm.setAllAppsTarget(it) })
            }
            if (!allApps) {
                if (activePackages.isEmpty()) {
                    Text(
                        "（検出中のメディアアプリがありません。アプリを起動して再生を開始してください）",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    activePackages.forEach { pkg ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = pkg in settings.allowedPackages,
                                onCheckedChange = { vm.togglePackage(pkg, it) }
                            )
                            Text(pkg, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

private fun motionColor(state: MotionState): Color = when (state) {
    MotionState.STOPPED -> Color(0xFF43A047)
    MotionState.MOVING -> Color(0xFFE53935)
    MotionState.UNKNOWN -> Color(0xFFFBC02D)
}

private fun motionText(state: MotionState): String = when (state) {
    MotionState.STOPPED -> "停車（メディア再生）"
    MotionState.MOVING -> "走行（メディア停止）"
    MotionState.UNKNOWN -> "待機中"
}

@Composable
private fun DebugLogCard(vm: MainViewModel) {
    val context = LocalContext.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("デバッグログ", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Text(
                "動作ログ（位置情報、速度判定、メディア制御など）を一時的に蓄積しています。検証や問題の報告にご利用ください。",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = { vm.exportAndShareLog(context) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("ログを共有")
                }
                TextButton(
                    onClick = { vm.clearLog() },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("ログをクリア", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
