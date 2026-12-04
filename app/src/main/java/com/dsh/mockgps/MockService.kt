package com.dsh.mockgps

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 模拟定位前台服务。
 *
 * 做法和影梭一致：向系统 LocationManager 强制注入 test provider 的坐标，
 * 比普通 App 的「模拟位置」更彻底，因为我们是直接改 gps / network 两个 provider，
 * 任何应用读到的都是这里下发的位置。
 */
class MockService : Service() {

    companion object {
        const val ACTION_START = "com.dsh.mockgps.START"
        const val ACTION_STOP = "com.dsh.mockgps.STOP"
        const val ACTION_TARGET = "com.dsh.mockgps.TARGET"
        const val ACTION_FLOAT = "com.dsh.mockgps.FLOAT"

        const val EXTRA_LAT = "lat"
        const val EXTRA_LNG = "lng"
        const val EXTRA_SPEED = "speed"
        const val EXTRA_LABEL = "label"

        private const val CHANNEL_ID = "mock_gps_run"
        private const val NOTIF_ID = 1001
        private const val INTERVAL_MS = 100L
        private const val TICK_SEC = 0.1

        /** UI 侧可直接读这些字段刷新界面 */
        @Volatile var running: Boolean = false
        @Volatile var curLat: Double = 0.0
        @Volatile var curLng: Double = 0.0
        @Volatile var tgtLat: Double = 0.0
        @Volatile var tgtLng: Double = 0.0
        @Volatile var speedKmh: Double = 0.0
        @Volatile var lastError: String? = null

        /** 诊断：实际注册成功的 provider 列表 */
        @Volatile var activeProviders: String = ""

        /** 健康监控 */
        @Volatile var healthy: Boolean = true
        @Volatile var healthReason: String = ""
        @Volatile var restartCount: Int = 0
        @Volatile var lastInjectAt: Long = 0L
        @Volatile var providerCount: Int = 0

        /** 要注入的 provider，按优先级；不存在的会被跳过 */
        private val PROVIDERS = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            "fused",
            LocationManager.PASSIVE_PROVIDER
        )
    }

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var lm: LocationManager
    private var wakeLock: PowerManager.WakeLock? = null
    private var providersReady = false
    private var floatWindow: FloatWindow? = null
    private var tickCount = 0L

    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            advance(TICK_SEC)
            pushLocation()

            tickCount++
            if (tickCount % 10L == 0L) {          // 每秒刷新悬浮窗
                floatWindow?.update(
                    curLat, curLng, speedKmh, healthy, restartCount, providerCount
                )
            }
            if (tickCount % 50L == 0L) {          // 每 5 秒体检
                healthCheck()
            }
            ui.postDelayed(this, INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMocking()
                return START_NOT_STICKY
            }
            ACTION_TARGET -> {
                tgtLat = intent.getDoubleExtra(EXTRA_LAT, tgtLat)
                tgtLng = intent.getDoubleExtra(EXTRA_LNG, tgtLng)
            }
            ACTION_FLOAT -> {
                val m = Prefs.floatMode(this)
                if (m == 0) {
                    floatWindow?.hide()
                } else {
                    floatWindow?.mode = modeOf(m)
                    floatWindow?.show()
                }
            }
            ACTION_START -> {
                tgtLat = intent.getDoubleExtra(EXTRA_LAT, tgtLat)
                tgtLng = intent.getDoubleExtra(EXTRA_LNG, tgtLng)
                speedKmh = intent.getDoubleExtra(EXTRA_SPEED, speedKmh)
                startMocking()
            }
            else -> {
                if (!running) return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    private fun startMocking() {
        goForeground()
        acquireWake()

        // 第一次启动：当前位置直接落在目标点，避免从 (0,0) 飞过去
        if (curLat == 0.0 && curLng == 0.0) {
            curLat = tgtLat
            curLng = tgtLng
        }

        if (!providersReady) providersReady = setupProviders()

        healthy = true
        healthReason = ""
        restartCount = 0
        lastInjectAt = 0L

        if (floatWindow == null) {
            floatWindow = FloatWindow(this).apply {
                onStop = { stopMocking() }
                onOpen = {
                    runCatching {
                        startActivity(
                            Intent(this@MockService, MainActivity::class.java).apply {
                                addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK or
                                            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                                )
                            }
                        )
                    }
                }
            }
        }
        val fm = Prefs.floatMode(this)
        if (fm != 0) {
            floatWindow?.mode = modeOf(fm)
            floatWindow?.show()
        }

        running = true
        ui.removeCallbacks(ticker)
        ui.post(ticker)
    }

    private fun stopMocking() {
        running = false
        ui.removeCallbacks(ticker)
        try {
            for (p in PROVIDERS) {
                lm.setTestProviderEnabled(p, false)
                lm.removeTestProvider(p)
            }
        } catch (_: Exception) {
        }
        providersReady = false
        activeProviders = ""
        providerCount = 0
        floatWindow?.hide()
        floatWindow = null
        releaseWake()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** 注册 test provider，返回是否成功（失败通常是没拿到 mock location 权限） */
    private fun setupProviders(): Boolean {
        var ok = false
        val active = mutableListOf<String>()
        for (p in PROVIDERS) {
            try {
                try {
                    lm.removeTestProvider(p)
                } catch (_: Exception) {
                }
                lm.addTestProvider(
                    p,
                    false,          // requiresNetwork
                    true,           // requiresSatellite
                    false,          // requiresCell
                    false,          // hasMonetaryCost
                    true,           // supportsAltitude
                    true,           // supportsSpeed
                    true,           // supportsBearing
                    Criteria.POWER_LOW,
                    Criteria.ACCURACY_FINE
                )
                lm.setTestProviderEnabled(p, true)
                ok = true
                active.add(p)
            } catch (t: Throwable) {
                lastError = "$p 注册失败：${t.javaClass.simpleName}"
            }
        }
        activeProviders = active.joinToString(",")
        return ok
    }

    private fun pushLocation() {
        val nowNanos = SystemClock.elapsedRealtimeNanos()
        val nowMs = System.currentTimeMillis()
        val brg = bearing(curLat, curLng, tgtLat, tgtLng).toFloat()
        val spd = (speedKmh / 3.6).toFloat()

        var success = 0
        for (p in PROVIDERS) {
            try {
                val loc = Location(p)
                loc.latitude = curLat
                loc.longitude = curLng
                loc.accuracy = 3.0f
                loc.altitude = 30.0
                loc.speed = spd
                loc.bearing = brg
                loc.time = nowMs
                loc.elapsedRealtimeNanos = nowNanos
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    loc.verticalAccuracyMeters = 1.0f
                    loc.speedAccuracyMetersPerSecond = 0.2f
                    loc.bearingAccuracyDegrees = 1.0f
                }
                lm.setTestProviderLocation(p, loc)
                success++
            } catch (t: Throwable) {
                lastError = "${t.javaClass.simpleName}: ${t.message}"
            }
        }

        providerCount = success
        if (success > 0) lastInjectAt = System.currentTimeMillis()
    }

    /**
     * 健康体检：每 5 秒跑一次。
     *
     * 判定失效的三种情况：
     * 1. 超过 3 秒没有一次成功注入（provider 被系统回收）
     * 2. gps / network provider 被禁用
     * 3. 系统返回的定位和注入坐标偏差 > 300m（说明被真实定位覆盖）
     *
     * 任一命中就重建 provider 并补发一次坐标，计入自愈次数。
     */
    private fun healthCheck() {
        val now = System.currentTimeMillis()
        var ok = true
        var reason = ""

        if (now - lastInjectAt > 3000L) {
            ok = false
            reason = "注入停滞"
        }

        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            val enabled = runCatching { lm.isProviderEnabled(p) }.getOrDefault(true)
            if (!enabled) {
                ok = false
                reason = "$p 被系统禁用"
            }
        }

        val sys = runCatching {
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
        }.getOrNull()
        if (sys != null) {
            val d = haversine(sys.latitude, sys.longitude, curLat, curLng)
            if (d > 300.0) {
                ok = false
                reason = "位置被真实定位覆盖 ${d.toInt()}m"
            }
        }

        if (ok) {
            healthy = true
            healthReason = ""
            return
        }

        // 自愈
        restartCount++
        healthy = false
        healthReason = reason
        providersReady = false
        val rebuilt = setupProviders()
        if (rebuilt) {
            pushLocation()
            healthy = true
            healthReason = ""
        } else {
            lastError = "自愈失败：无法重建 provider"
        }
    }

    /**
     * 朝目标点按当前速度推进。
     * speed = 0 时直接贴到目标点（瞬移/静止）。
     */
    private fun advance(dt: Double) {
        if (speedKmh <= 0.01) {
            curLat = tgtLat
            curLng = tgtLng
            return
        }
        val dist = haversine(curLat, curLng, tgtLat, tgtLng)
        val step = speedKmh / 3.6 * dt
        if (dist <= step || dist < 0.5) {
            curLat = tgtLat
            curLng = tgtLng
            return
        }
        val brg = Math.toRadians(bearing(curLat, curLng, tgtLat, tgtLng))
        val d = step / 6_371_000.0
        val lat1 = Math.toRadians(curLat)
        val lon1 = Math.toRadians(curLng)
        val lat2 = asin(sin(lat1) * cos(d) + cos(lat1) * sin(d) * cos(brg))
        val lon2 = lon1 + atan2(
            sin(brg) * sin(d) * cos(lat1),
            cos(d) - sin(lat1) * sin(lat2)
        )
        curLat = Math.toDegrees(lat2)
        curLng = Math.toDegrees(lon2)
    }

    private fun haversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = Math.toRadians(lat2 - lat1)
        val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2).let { it * it } +
                cos(p1) * cos(p2) * sin(dl / 2).let { it * it }
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }

    private fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    private fun modeOf(m: Int): FloatWindow.Mode = when (m) {
        1 -> FloatWindow.Mode.GHOST
        3 -> FloatWindow.Mode.FULL
        else -> FloatWindow.Mode.MINI
    }

    private fun goForeground() {
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText("正在向系统下发模拟坐标")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .build()

        try {
            ServiceCompat.startForeground(
                this,
                NOTIF_ID,
                notif,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                } else 0
            )
        } catch (t: Throwable) {
            lastError = "前台服务启动失败：${t.message}"
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notif_channel),
                    NotificationManager.IMPORTANCE_LOW
                )
                ch.setShowBadge(false)
                nm.createNotificationChannel(ch)
            }
        }
    }

    private fun acquireWake() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MockGps:run").apply {
                setReferenceCounted(false)
                acquire(6 * 60 * 60 * 1000L)
            }
        }
    }

    private fun releaseWake() {
        try {
            wakeLock?.takeIf { it.isHeld }?.release()
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    override fun onDestroy() {
        running = false
        ui.removeCallbacks(ticker)
        releaseWake()
        super.onDestroy()
    }
}
