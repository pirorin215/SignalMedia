package com.signalmedia.app.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import com.signalmedia.app.log.AppLogger

/** 1 サンプルの速度情報。 */
data class SpeedSample(
    val speedKmh: Float,
    val hasSpeed: Boolean,
    val accuracyM: Float,
    val timestampMs: Long,
)

/**
 * FusedLocationProvider で速度付き位置情報を 1Hz（既定）で取得する。
 * [samples] を購読すると到着順にサンプルが流れる。
 */
class SpeedProvider(private val context: Context) {

    private val client: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)

    private val _samples = MutableSharedFlow<SpeedSample>(extraBufferCapacity = 64)
    val samples: SharedFlow<SpeedSample> = _samples.asSharedFlow()

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            val speedKmh = loc.speed * 3.6f
            AppLogger.d(
                "Speed",
                "speed=%.1f km/h acc=%.0f m hasSpeed=%b".format(
                    speedKmh,
                    if (loc.hasAccuracy()) loc.accuracy else -1f,
                    loc.hasSpeed()
                )
            )
            _samples.tryEmit(
                SpeedSample(
                    speedKmh = speedKmh,
                    hasSpeed = loc.hasSpeed(),
                    accuracyM = if (loc.hasAccuracy()) loc.accuracy else -1f,
                    timestampMs = if (loc.elapsedRealtimeNanos > 0) {
                        loc.elapsedRealtimeNanos / 1_000_000L
                    } else {
                        loc.time
                    },
                )
            )
        }
    }

    private fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    /** 位置情報更新を開始。権限がない場合は何もしない。 */
    @SuppressLint("MissingPermission")
    fun start(intervalMs: Long = 1_000L) {
        if (!hasPermission()) return
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            // 高精度モードの収束を待たない（1Hz の応答性優先）
            .setWaitForAccurateLocation(false)
            .setMinUpdateIntervalMillis(intervalMs)
            .build()
        client.requestLocationUpdates(request, callback, Looper.getMainLooper())
    }

    fun stop() {
        client.removeLocationUpdates(callback)
    }
}
