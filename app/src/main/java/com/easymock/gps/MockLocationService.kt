package com.easymock.gps

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import kotlin.math.cos
import kotlin.random.Random

class MockLocationService : Service() {
    private lateinit var locationManager: LocationManager
    private val handler = Handler(Looper.getMainLooper())
    private var isMocking = false
    private var targetWgsLat = 0.0
    private var targetWgsLng = 0.0
    private var targetLabel = ""
    private var enableJitter = false

    private val providers: List<String> by lazy {
        buildList {
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
        }
    }
    private val enabledProviders = mutableListOf<String>()

    private val pushRunnable = object : Runnable {
        override fun run() {
            if (!isMocking) return
            pushMockLocation()
            handler.postDelayed(this, PUSH_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMocking()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                targetWgsLat = intent.getDoubleExtra(EXTRA_WGS_LAT, 0.0)
                targetWgsLng = intent.getDoubleExtra(EXTRA_WGS_LNG, 0.0)
                targetLabel = intent.getStringExtra(EXTRA_LABEL) ?: "%.6f, %.6f".format(targetWgsLat, targetWgsLng)
                enableJitter = intent.getBooleanExtra(EXTRA_JITTER, false)

                startForeground(NOTIFICATION_ID, buildNotification())
                val error = startMockingProviders()
                if (error != null) {
                    isRunning = false
                    activeLat = null
                    activeLng = null
                    activeLabel = null
                    broadcastState(error)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
                isMocking = true
                isRunning = true
                activeLat = targetWgsLat
                activeLng = targetWgsLng
                activeLabel = targetLabel
                activeProvidersText = enabledProviders.joinToString(" / ") { it.uppercase() }
                pushCount = 0
                lastPushError = null
                lastReadbackText = ""
                handler.removeCallbacks(pushRunnable)
                handler.post(pushRunnable)
                broadcastState(null)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopMocking()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startMockingProviders(): String? {
        enabledProviders.clear()
        for (provider in providers) {
            try {
                try {
                    locationManager.removeTestProvider(provider)
                } catch (_: IllegalArgumentException) {
                    // 尚未注册过，忽略
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    locationManager.addTestProvider(
                        provider,
                        false,
                        false,
                        false,
                        false,
                        true,
                        true,
                        true,
                        ProviderProperties.POWER_USAGE_LOW,
                        ProviderProperties.ACCURACY_FINE
                    )
                } else {
                    @Suppress("DEPRECATION")
                    locationManager.addTestProvider(
                        provider,
                        false,
                        false,
                        false,
                        false,
                        true,
                        true,
                        true,
                        android.location.Criteria.POWER_LOW,
                        android.location.Criteria.ACCURACY_FINE
                    )
                }
                locationManager.setTestProviderEnabled(provider, true)
                enabledProviders.add(provider)
            } catch (_: SecurityException) {
                if (provider == LocationManager.GPS_PROVIDER) {
                    return "未授权模拟定位：请先到「开发者选项 → 选择模拟位置信息应用」中选中「简定定位」"
                }
            } catch (e: Exception) {
                if (provider == LocationManager.GPS_PROVIDER) {
                    return "启动模拟定位失败：${e.message ?: "未知错误"}"
                }
            }
        }
        if (enabledProviders.isEmpty()) {
            return "无法注册模拟定位服务，请检查开发者选项设置"
        }
        return null
    }

    private fun pushMockLocation() {
        val (lat, lng) = if (enableJitter) {
            // ±3 米随机微幅漂移
            val dLat = Random.nextDouble(-3.0, 3.0) / 111_320.0
            val lngScale = 111_320.0 * cos(Math.toRadians(targetWgsLat)).coerceAtLeast(0.1)
            val dLng = Random.nextDouble(-3.0, 3.0) / lngScale
            (targetWgsLat + dLat) to (targetWgsLng + dLng)
        } else {
            targetWgsLat to targetWgsLng
        }

        val now = System.currentTimeMillis()
        val elapsedNanos = SystemClock.elapsedRealtimeNanos()
        var pushedAny = false
        var errMsg: String? = null
        for (provider in enabledProviders) {
            try {
                val loc = Location(provider).apply {
                    latitude = lat
                    longitude = lng
                    altitude = 12.0
                    accuracy = if (provider == LocationManager.GPS_PROVIDER) 3.0f else 10.0f
                    speed = 0.0f
                    bearing = 0.0f
                    time = now
                    elapsedRealtimeNanos = elapsedNanos
                    if (provider == LocationManager.GPS_PROVIDER) {
                        extras = Bundle().apply { putInt("satellites", 12) }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        verticalAccuracyMeters = 2.0f
                        speedAccuracyMetersPerSecond = 0.1f
                        bearingAccuracyDegrees = 1.0f
                    }
                }
                locationManager.setTestProviderLocation(provider, loc)
                pushedAny = true
            } catch (_: SecurityException) {
                stopMocking()
                broadcastState("模拟定位权限已失效，请重新在开发者选项中选择本应用")
                stopSelf()
                return
            } catch (e: Exception) {
                errMsg = "${provider}: ${e.javaClass.simpleName}: ${e.message ?: ""}".trim()
            }
        }
        if (pushedAny) {
            pushCount += 1
        }
        lastPushError = errMsg
        // 每隔 2 次推送做一次系统回读校验，确认 Android 实际接收了模拟坐标
        if (pushCount == 1 || pushCount % 2 == 0) {
            lastReadbackText = try {
                @Suppress("MissingPermission")
                val back = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                if (back != null) {
                    val isMock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        back.isMock
                    } else {
                        @Suppress("DEPRECATION")
                        back.isFromMockProvider
                    }
                    "系统回读: %.6f, %.6f (mock=%s)".format(back.latitude, back.longitude, isMock)
                } else {
                    "系统回读: 空（请检查定位开关/权限）"
                }
            } catch (e: Exception) {
                "系统回读异常: ${e.message ?: e.javaClass.simpleName}"
            }
            broadcastState(null)
        }
    }

    private fun stopMocking() {
        isMocking = false
        handler.removeCallbacks(pushRunnable)
        for (provider in enabledProviders) {
            try {
                locationManager.setTestProviderEnabled(provider, false)
            } catch (_: Exception) {
            }
            try {
                locationManager.removeTestProvider(provider)
            } catch (_: Exception) {
            }
        }
        enabledProviders.clear()
        isRunning = false
        activeLat = null
        activeLng = null
        activeLabel = null
        activeProvidersText = ""
        broadcastState(null)
    }

    private fun broadcastState(error: String?) {
        val intent = Intent(ACTION_STATE_CHANGED).apply {
            setPackage(packageName)
            putExtra(EXTRA_RUNNING, isRunning)
            putExtra(EXTRA_ERROR, error)
            putExtra(EXTRA_PROVIDERS, activeProvidersText)
            activeLat?.let { putExtra(EXTRA_WGS_LAT, it) }
            activeLng?.let { putExtra(EXTRA_WGS_LNG, it) }
            activeLabel?.let { putExtra(EXTRA_LABEL, it) }
        }
        sendBroadcast(intent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "模拟定位保活",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "保持模拟定位服务在后台持续运行"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MockLocationService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("正在模拟定位")
            .setContentText(targetLabel)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "停止", stopIntent)
            .build()
    }

    companion object {
        const val ACTION_START = "com.easymock.gps.ACTION_START"
        const val ACTION_STOP = "com.easymock.gps.ACTION_STOP"
        const val ACTION_STATE_CHANGED = "com.easymock.gps.STATE_CHANGED"

        const val EXTRA_WGS_LAT = "wgs_lat"
        const val EXTRA_WGS_LNG = "wgs_lng"
        const val EXTRA_LABEL = "label"
        const val EXTRA_JITTER = "jitter"
        const val EXTRA_RUNNING = "running"
        const val EXTRA_ERROR = "error"
        const val EXTRA_PROVIDERS = "providers"

        private const val CHANNEL_ID = "mock_location_channel"
        private const val NOTIFICATION_ID = 1001
        private const val PUSH_INTERVAL_MS = 500L

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var activeLat: Double? = null
            private set

        @Volatile
        var activeLng: Double? = null
            private set

        @Volatile
        var activeLabel: String? = null
            private set

        @Volatile
        var activeProvidersText: String = ""
            private set

        @Volatile
        var pushCount: Int = 0
            private set

        @Volatile
        var lastPushError: String? = null
            private set

        @Volatile
        var lastReadbackText: String = ""
            private set
    }
}
