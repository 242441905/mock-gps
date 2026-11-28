package com.dsh.mockgps

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.dsh.mockgps.databinding.ActivityMainBinding
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import rikka.shizuku.Shizuku
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private val ui = Handler(Looper.getMainLooper())
    private var target: GeoPoint? = null
    private var marker: Marker? = null
    private var speedKmh = 0.0

    /** 实际注入给系统的坐标（WGS84）；target 是地图上的 GCJ-02 显示点 */
    private var mockLat = 0.0
    private var mockLng = 0.0

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    private val shizukuListener =
        Shizuku.OnRequestPermissionResultListener { _, grantResult ->
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                doAllowMock()
            } else {
                toast("Shizuku 授权被拒绝")
            }
        }

    private val refresher = object : Runnable {
        override fun run() {
            refreshUi()
            ui.postDelayed(this, 400)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Configuration.getInstance().userAgentValue = packageName
        Configuration.getInstance().load(
            applicationContext,
            getSharedPreferences("osmdroid", MODE_PRIVATE)
        )

        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        applyInsets()
        setupMap()
        setupControls()
        requestRuntimePermissions()

        Shizuku.addRequestPermissionResultListener(shizukuListener)
    }

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
    }

    private fun setupMap() {
        b.map.setTileSource(GaodeTileSource())
        b.map.setMultiTouchControls(true)
        b.map.setTilesScaledToDpi(true)
        b.map.controller.setZoom(15.0)
        b.map.controller.setCenter(GeoPoint(39.9087, 116.3975)) // 天安门，默认视角

        val receiver = object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                setTarget(p)
                return true
            }

            override fun longPressHelper(p: GeoPoint): Boolean {
                setTarget(p)
                if (speedKmh <= 0.0) {
                    speedKmh = 30.0
                    b.seekSpeed.progress = speedKmh.toInt()
                    b.tvSpeed.text = speedLabel(speedKmh)
                }
                toast("设为移动终点，速度 ${speedKmh.toInt()} km/h")
                return true
            }
        }
        b.map.overlays.add(MapEventsOverlay(receiver))
    }

    private fun setupControls() {
        b.seekSpeed.max = 200
        b.seekSpeed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                speedKmh = progress.toDouble()
                b.tvSpeed.text = speedLabel(speedKmh)
                if (MockService.running) {
                    MockService.speedKmh = speedKmh
                }
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        b.tvSpeed.text = speedLabel(0.0)

        b.btnGrant.setOnClickListener { onGrantClick() }
        b.btnStart.setOnClickListener { onStartClick() }
    }

    private fun speedLabel(v: Double): String {
        val tag = when {
            v < 0.5 -> "静止"
            v < 8 -> "步行"
            v < 25 -> "骑行"
            v < 60 -> "驾车"
            v < 120 -> "快速路"
            else -> "高速"
        }
        return String.format(Locale.ROOT, "移动速度：%.0f km/h（%s）", v, tag)
    }

    private fun setTarget(p: GeoPoint) {
        target = p
        // 地图是高德瓦片（GCJ-02），注入前转成 WGS84，否则国内会偏 300~600 米
        val wgs = CoordTransform.gcj02ToWgs84(p.latitude, p.longitude)
        mockLat = wgs[0]
        mockLng = wgs[1]

        if (marker == null) {
            marker = Marker(b.map).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                title = "模拟位置"
                icon = ContextCompat.getDrawable(this@MainActivity, R.drawable.ic_fg)
            }
            b.map.overlays.add(marker)
        }
        marker?.position = p
        b.map.invalidate()

        if (MockService.running) {
            val i = Intent(this, MockService::class.java).apply {
                action = MockService.ACTION_TARGET
                putExtra(MockService.EXTRA_LAT, mockLat)
                putExtra(MockService.EXTRA_LNG, mockLng)
            }
            startService(i)
        }
        refreshUi()
    }

    // ---------- Shizuku ----------

    private fun onGrantClick() {
        when {
            !ShizukuHelper.isRunning() -> {
                toast("Shizuku 未运行：请先在 Shizuku 里启动服务")
                try {
                    val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                    if (i != null) startActivity(i) else toast("未安装 Shizuku")
                } catch (_: Exception) {
                }
            }
            !ShizukuHelper.hasPermission() -> {
                Shizuku.requestPermission(REQ_SHIZUKU)
            }
            else -> doAllowMock()
        }
    }

    private fun doAllowMock() {
        ShizukuHelper.allowMock(packageName)
            .onSuccess {
                toast("已放开模拟位置权限")
                refreshUi()
            }
            .onFailure {
                toast("Shizuku 授权失败：${it.message}\n可改用开发者选项")
                openDevSettings()
            }
    }

    private fun mockAllowed(): Boolean {
        return try {
            val aom = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                aom.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), packageName
                )
            } else {
                @Suppress("DEPRECATION")
                aom.checkOpNoThrow(
                    AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (t: Throwable) {
            false
        }
    }

    // ---------- 启停 ----------

    private fun onStartClick() {
        if (MockService.running) {
            startService(Intent(this, MockService::class.java).apply {
                action = MockService.ACTION_STOP
            })
            ui.postDelayed({ refreshUi() }, 300)
            return
        }

        val p = target
        if (p == null) {
            toast("先点一下地图选个位置")
            return
        }

        if (!mockAllowed()) {
            if (ShizukuHelper.isRunning() && ShizukuHelper.hasPermission()) {
                doAllowMock()
                ui.postDelayed({ if (mockAllowed()) startMock(p) else toast("模拟位置权限未生效") }, 900)
            } else {
                toast("需要先把本应用设为「模拟位置信息应用」")
                openDevSettings()
            }
            return
        }
        startMock(p)
    }

    private fun startMock(p: GeoPoint) {
        val i = Intent(this, MockService::class.java).apply {
            action = MockService.ACTION_START
            putExtra(MockService.EXTRA_LAT, mockLat)
            putExtra(MockService.EXTRA_LNG, mockLng)
            putExtra(MockService.EXTRA_SPEED, speedKmh)
        }
        ContextCompat.startForegroundService(this, i)
        toast("开始模拟")
        ui.postDelayed({ refreshUi() }, 500)
    }

    private fun openDevSettings() {
        try {
            startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        } catch (_: Exception) {
            toast("请手动打开 开发者选项 → 选择模拟位置信息应用")
        }
    }

    private fun requestRuntimePermissions() {
        val need = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            need += Manifest.permission.ACCESS_FINE_LOCATION
            need += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            need += Manifest.permission.POST_NOTIFICATIONS
        }
        if (need.isNotEmpty()) permLauncher.launch(need.toTypedArray())
    }

    // ---------- UI ----------

    private fun refreshUi() {
        val running = MockService.running
        b.btnStart.text = if (running) "停止模拟" else "开始模拟"

        val allowed = mockAllowed()
        val shizuku = ShizukuHelper.isRunning()

        b.tvDot.setTextColor(
            when {
                running -> 0xFF3DDC84.toInt()
                allowed -> 0xFF2F6BFF.toInt()
                else -> 0xFF66666E.toInt()
            }
        )

        b.tvStatus.text = when {
            running -> "模拟中 · 正在下发坐标"
            allowed && shizuku -> "就绪 · Shizuku 已连接"
            allowed -> "就绪 · 已设为模拟位置应用"
            shizuku -> "Shizuku 已连接，点「连接 Shizuku」授权"
            else -> "未授权 · 需 Shizuku 或开发者选项"
        }

        val p = target
        b.tvCoord.text = when {
            running && p != null -> {
                val d = distance(
                    MockService.curLat, MockService.curLng,
                    MockService.tgtLat, MockService.tgtLng
                )
                String.format(
                    Locale.ROOT,
                    "当前(WGS84) %.6f, %.6f\n目标 %.6f, %.6f · 剩余 %.0f m",
                    MockService.curLat, MockService.curLng,
                    MockService.tgtLat, MockService.tgtLng, d
                )
            }
            p != null -> String.format(
                Locale.ROOT, "已选点 %.6f, %.6f\n点「开始模拟」下发", p.latitude, p.longitude
            )
            else -> "点击地图选点 · 长按设为移动终点"
        }

        if (MockService.running) {
            // 服务里存的是 WGS84，转回 GCJ-02 才能和高德瓦片对齐
            val g = CoordTransform.wgs84ToGcj02(MockService.curLat, MockService.curLng)
            b.map.controller.setCenter(GeoPoint(g[0], g[1]))
        }
    }

    private fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = Math.toRadians(lat2 - lat1)
        val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ---------- 生命周期 ----------

    override fun onResume() {
        super.onResume()
        b.map.onResume()
        ui.post(refresher)
    }

    override fun onPause() {
        super.onPause()
        b.map.onPause()
        ui.removeCallbacks(refresher)
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(shizukuListener)
        ui.removeCallbacks(refresher)
        super.onDestroy()
    }

    companion object {
        private const val REQ_SHIZUKU = 4213
    }
}
