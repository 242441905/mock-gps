package com.dsh.mockgps

import android.Manifest
import android.app.AlertDialog
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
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

    /** 三种图层，gcj 标记该图层坐标系是否为 GCJ-02 */
    enum class Layer(val title: String, val gcj: Boolean) {
        GAODE("高德 · 国内", true),
        ESRI_STREET("全球街道", false),
        ESRI_SAT("全球卫星", false)
    }

    private lateinit var b: ActivityMainBinding
    private val ui = Handler(Looper.getMainLooper())
    private var layer = Layer.GAODE
    private var marker: Marker? = null
    private var speedKmh = 0.0

    /** 内部统一用 WGS84 保存目标点，显示时按图层转换 */
    private var targetWgs: GeoPoint? = null
    private var targetLabel: String = ""

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    private val shizukuListener =
        Shizuku.OnRequestPermissionResultListener { _, grantResult ->
            if (grantResult == PackageManager.PERMISSION_GRANTED) doAllowMock()
            else toast("Shizuku 授权被拒绝，可改用开发者选项")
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

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            b.searchContainer.setPadding(dp(12), bars.top + dp(10), dp(12), 0)
            val lp = b.panel.layoutParams as FrameLayout.LayoutParams
            lp.bottomMargin = bars.bottom + dp(12)
            b.panel.layoutParams = lp
            insets
        }
    }

    // ---------------- 地图 ----------------

    private fun setupMap() {
        b.map.setMultiTouchControls(true)
        b.map.setTilesScaledToDpi(true)
        b.map.controller.setZoom(15.0)
        b.map.controller.setCenter(GeoPoint(39.9087, 116.3975))
        applyLayer()

        val receiver = object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                hideResults()
                setTargetFromLayer(p, "地图选点")
                return true
            }

            override fun longPressHelper(p: GeoPoint): Boolean {
                hideResults()
                setTargetFromLayer(p, "移动终点")
                if (speedKmh <= 0.0) {
                    speedKmh = 30.0
                    b.seekSpeed.progress = 30
                    b.tvSpeed.text = speedLabel(speedKmh)
                }
                toast("终点已设，速度 ${speedKmh.toInt()} km/h")
                return true
            }
        }
        b.map.overlays.add(MapEventsOverlay(receiver))
    }

    private fun applyLayer() {
        b.map.setTileSource(
            when (layer) {
                Layer.GAODE -> GaodeTileSource()
                Layer.ESRI_STREET -> ArcGisTileSource(false)
                Layer.ESRI_SAT -> ArcGisTileSource(true)
            }
        )
        targetWgs?.let { w ->
            val d = toLayer(w.latitude, w.longitude)
            marker?.position = d
            b.map.invalidate()
        }
        refreshUi()
    }

    /** WGS84 → 当前图层坐标系 */
    private fun toLayer(lat: Double, lng: Double): GeoPoint =
        if (layer.gcj) {
            val g = CoordTransform.wgs84ToGcj02(lat, lng)
            GeoPoint(g[0], g[1])
        } else {
            GeoPoint(lat, lng)
        }

    /** 当前图层坐标系 → WGS84 */
    private fun fromLayer(p: GeoPoint): DoubleArray =
        if (layer.gcj) CoordTransform.gcj02ToWgs84(p.latitude, p.longitude)
        else doubleArrayOf(p.latitude, p.longitude)

    private fun setTargetFromLayer(p: GeoPoint, label: String) {
        val w = fromLayer(p)
        setTargetWgs(w[0], w[1], label)
        marker?.position = p
        b.map.invalidate()
    }

    private fun setTargetWgs(lat: Double, lng: Double, label: String) {
        targetWgs = GeoPoint(lat, lng)
        targetLabel = label

        if (marker == null) {
            marker = Marker(b.map).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                icon = ContextCompat.getDrawable(this@MainActivity, R.drawable.ic_fg)
            }
            b.map.overlays.add(marker)
        }
        marker?.title = label
        marker?.position = toLayer(lat, lng)

        if (MockService.running) {
            startService(
                Intent(this, MockService::class.java).apply {
                    action = MockService.ACTION_TARGET
                    putExtra(MockService.EXTRA_LAT, lat)
                    putExtra(MockService.EXTRA_LNG, lng)
                }
            )
        }
        refreshUi()
    }

    // ---------------- 搜索 ----------------

    private fun setupControls() {
        b.seekSpeed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                speedKmh = progress.toDouble()
                b.tvSpeed.text = speedLabel(speedKmh)
                if (MockService.running) MockService.speedKmh = speedKmh
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        b.tvSpeed.text = speedLabel(0.0)

        b.btnSearch.setOnClickListener { doSearch() }
        b.etSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                doSearch()
                true
            } else false
        }

        b.fabLayer.setOnClickListener { showLayerPicker() }
        b.fabFav.setOnClickListener { showFavorites() }
        b.fabDiag.setOnClickListener { showDiagnostics() }

        b.btnFav.setOnClickListener { favoriteCurrent() }
        b.btnGrant.setOnClickListener { onGrantClick() }
        b.btnStart.setOnClickListener { onStartClick() }
    }

    private fun doSearch() {
        val q = b.etSearch.text?.toString()?.trim().orEmpty()
        if (q.isBlank()) {
            toast("输入地名再搜")
            return
        }
        b.btnSearch.isEnabled = false
        b.btnSearch.text = "…"

        Thread {
            val results = PhotonSearch.search(q)
            ui.post {
                b.btnSearch.isEnabled = true
                b.btnSearch.text = "搜索"
                renderResults(results)
            }
        }.start()
    }

    private fun renderResults(list: List<PhotonSearch.Result>) {
        b.llResults.removeAllViews()
        if (list.isEmpty()) {
            toast("没搜到，换个关键词试试")
            b.svResults.visibility = View.GONE
            return
        }
        for (r in list) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                isClickable = true
                setOnClickListener {
                    hideResults()
                    b.etSearch.setText(r.name)
                    b.etSearch.clearFocus()
                    setTargetWgs(r.lat, r.lng, r.name)
                    b.map.controller.animateTo(toLayer(r.lat, r.lng))
                    b.map.controller.setZoom(16.0)
                }
            }
            row.addView(TextView(this).apply {
                text = r.name
                setTextColor(0xFF16161A.toInt())
                textSize = 14.5f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            if (r.detail.isNotBlank()) {
                row.addView(TextView(this).apply {
                    text = r.detail
                    setTextColor(0xFF8A8A96.toInt())
                    textSize = 11.5f
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                })
            }
            b.llResults.addView(row)

            b.llResults.addView(View(this).apply {
                setBackgroundColor(0x14000000)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
                )
            })
        }
        b.svResults.visibility = View.VISIBLE
    }

    private fun hideResults() {
        b.svResults.visibility = View.GONE
    }

    // ---------------- 图层 / 收藏 / 诊断 ----------------

    private fun showLayerPicker() {
        val items = Layer.values().map { it.title }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("地图图层")
            .setSingleChoiceItems(items, layer.ordinal) { d, which ->
                layer = Layer.values()[which]
                applyLayer()
                d.dismiss()
            }
            .show()
    }

    private fun favoriteCurrent() {
        val t = targetWgs ?: run {
            toast("先在地图上选个点")
            return
        }
        val input = EditText(this).apply {
            hint = "给这个位置起个名"
            inputType = InputType.TYPE_CLASS_TEXT
            setText(targetLabel)
        }
        AlertDialog.Builder(this)
            .setTitle("收藏位置")
            .setView(input)
            .setPositiveButton("保存") { _, _ ->
                val name = input.text?.toString()?.trim().orEmpty()
                    .ifBlank { targetLabel.ifBlank { "未命名" } }
                Favorites.add(this, Favorites.Fav(name, t.latitude, t.longitude, false))
                toast("已收藏：$name")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showFavorites() {
        val list = Favorites.load(this)
        if (list.isEmpty()) {
            toast("还没有收藏，先选个点试试 ⭐")
            return
        }
        val names = list.map { "${it.name}\n%.5f, %.5f".format(Locale.ROOT, it.lat, it.lng) }
            .toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("收藏位置（${list.size}）")
            .setItems(names) { _, which ->
                val f = list[which]
                setTargetWgs(f.lat, f.lng, f.name)
                b.map.controller.animateTo(toLayer(f.lat, f.lng))
                b.map.controller.setZoom(16.0)
                toast("已跳到：${f.name}")
            }
            .setNeutralButton("清空全部") { _, _ ->
                Favorites.save(this, emptyList())
                toast("已清空收藏")
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun showDiagnostics() {
        toast("正在查询出口 IP…")
        Thread {
            val ip = IpCheck.query(true)
            ui.post { renderDiagnostics(ip) }
        }.start()
    }

    private fun renderDiagnostics(ip: IpCheck.Info?) {
        val sb = StringBuilder()
        sb.append("模拟位置权限：").append(if (mockAllowed()) "✅ 已允许" else "❌ 未允许").append("\n")
        sb.append("Shizuku：").append(if (ShizukuHelper.isRunning()) "✅ 已连接" else "❌ 未运行").append("\n")
        sb.append("服务：").append(if (MockService.running) "✅ 运行中" else "⏸ 已停止").append("\n")
        sb.append("注入 provider：").append(MockService.activeProviders.ifBlank { "（未启动）" }).append("\n")
        MockService.lastError?.let { sb.append("最近错误：").append(it).append("\n") }

        sb.append("\n──── 出口 IP ────\n")
        if (ip == null) {
            sb.append("查询失败，检查网络\n")
        } else {
            sb.append(ip.ip).append("\n")
            sb.append(ip.summary()).append("\n")
            sb.append(String.format(Locale.ROOT, "IP 归属坐标：%.4f, %.4f\n", ip.lat, ip.lng))
        }

        sb.append("\n──── 系统定位实况 ────\n")
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            for (p in lm.getProviders(true)) {
                val loc = lm.getLastKnownLocation(p)
                sb.append("\n• ").append(p).append("\n")
                if (loc == null) {
                    sb.append("   无数据\n")
                    continue
                }
                sb.append(String.format(Locale.ROOT, "   %.6f, %.6f\n", loc.latitude, loc.longitude))
                val mocked = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) loc.isMock
                else {
                    @Suppress("DEPRECATION")
                    loc.isFromMockProvider
                }
                sb.append("   mock=").append(if (mocked) "是 ⚠️" else "否")
                sb.append("  精度 ").append(loc.accuracy.toInt()).append("m")
                sb.append("  龄期 ").append((System.currentTimeMillis() - loc.time) / 1000).append("s\n")
            }
        } catch (t: Throwable) {
            sb.append("读取失败：").append(t.message).append("\n")
        }

        sb.append("\n──── 属地判断 ────\n")
        val t = targetWgs
        if (t != null) {
            sb.append(String.format(Locale.ROOT, "GPS 模拟：%.4f, %.4f\n", t.latitude, t.longitude))
            if (ip != null) {
                val km = distance(t.latitude, t.longitude, ip.lat, ip.lng) / 1000
                sb.append(String.format(Locale.ROOT, "IP 归属：%.4f, %.4f\n", ip.lat, ip.lng))
                sb.append(String.format(Locale.ROOT, "两者相距：%.0f km\n", km))
                if (km > 50) {
                    sb.append("⚠️ 抖音 IP 属地会显示「").append(ip.place()).append("」\n")
                    sb.append("要改属地必须换出口 IP（走代理）")
                } else {
                    sb.append("✅ GPS 与 IP 基本一致，属地不会露馅")
                }
            }
        } else {
            sb.append("还没选点")
        }

        val tv = TextView(this).apply {
            text = sb.toString()
            setTextColor(0xFF202028.toInt())
            textSize = 12f
            setPadding(dp(16), dp(12), dp(16), dp(12))
            typeface = android.graphics.Typeface.MONOSPACE
        }
        val sv = android.widget.ScrollView(this).apply { addView(tv) }

        AlertDialog.Builder(this)
            .setTitle("自检")
            .setView(sv)
            .setPositiveButton("关闭", null)
            .setNeutralButton("刷新") { _, _ -> showDiagnostics() }
            .show()
    }

    // ---------------- Shizuku ----------------

    private fun onGrantClick() {
        when {
            !ShizukuHelper.isRunning() -> {
                toast("Shizuku 未运行")
                try {
                    val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                    if (i != null) startActivity(i) else toast("未安装 Shizuku")
                } catch (_: Exception) {
                }
            }
            !ShizukuHelper.hasPermission() -> Shizuku.requestPermission(REQ_SHIZUKU)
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
                toast("Shizuku 失败：${it.message}\n改用开发者选项")
                openDevSettings()
            }
    }

    private fun mockAllowed(): Boolean = try {
        val aom = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            aom.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), packageName
            )
        } else {
            @Suppress("DEPRECATION")
            aom.checkOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), packageName)
        }
        mode == AppOpsManager.MODE_ALLOWED
    } catch (t: Throwable) {
        false
    }

    // ---------------- 启停 ----------------

    private fun onStartClick() {
        if (MockService.running) {
            startService(
                Intent(this, MockService::class.java).apply { action = MockService.ACTION_STOP }
            )
            ui.postDelayed({ refreshUi() }, 300)
            return
        }

        val t = targetWgs ?: run {
            toast("先点一下地图选个位置")
            return
        }

        if (!mockAllowed()) {
            if (ShizukuHelper.isRunning() && ShizukuHelper.hasPermission()) {
                doAllowMock()
                ui.postDelayed({
                    if (mockAllowed()) startMock(t) else toast("模拟位置权限未生效")
                }, 900)
            } else {
                toast("需要先设为「模拟位置信息应用」")
                openDevSettings()
            }
            return
        }
        startMock(t)
    }

    private fun startMock(t: GeoPoint) {
        val i = Intent(this, MockService::class.java).apply {
            action = MockService.ACTION_START
            putExtra(MockService.EXTRA_LAT, t.latitude)
            putExtra(MockService.EXTRA_LNG, t.longitude)
            putExtra(MockService.EXTRA_SPEED, speedKmh)
        }
        ContextCompat.startForegroundService(this, i)
        toast("开始模拟 · 频率 10Hz")
        ui.postDelayed({ refreshUi() }, 600)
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

    // ---------------- UI ----------------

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

    private fun refreshUi() {
        val running = MockService.running
        b.btnStart.text = if (running) "停止模拟" else "开始模拟"

        val allowed = mockAllowed()
        val shizuku = ShizukuHelper.isRunning()
        b.btnGrant.text = when {
            !shizuku -> "连接 Shizuku"
            !ShizukuHelper.hasPermission() -> "授权 Shizuku"
            !allowed -> "放开权限"
            else -> "已就绪"
        }

        b.tvStatus.text = when {
            running -> "● 模拟中 · ${layer.title} · 10Hz"
            allowed -> "● 就绪 · ${layer.title}"
            shizuku -> "○ Shizuku 已连 · 点「放开权限」"
            else -> "○ 未授权 · 用 Shizuku 或开发者选项"
        }
        b.tvStatus.setTextColor(
            when {
                running -> 0xFF3DDC84.toInt()
                allowed -> 0xFF7FB0FF.toInt()
                else -> 0xFFB0B0BA.toInt()
            }
        )

        val t = targetWgs
        b.tvCoord.text = when {
            running && t != null -> {
                val d = distance(
                    MockService.curLat, MockService.curLng,
                    MockService.tgtLat, MockService.tgtLng
                )
                String.format(
                    Locale.ROOT,
                    "当前 %.6f, %.6f\n目标 %.6f, %.6f\n剩余 %.0f m · %s",
                    MockService.curLat, MockService.curLng,
                    MockService.tgtLat, MockService.tgtLng, d,
                    MockService.activeProviders
                )
            }
            t != null -> String.format(
                Locale.ROOT,
                "已选：%s\nWGS84 %.6f, %.6f",
                targetLabel, t.latitude, t.longitude
            )
            else -> "点击地图选点\n长按设为移动终点"
        }

        if (MockService.running) {
            val g = toLayer(MockService.curLat, MockService.curLng)
            b.map.controller.setCenter(g)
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
