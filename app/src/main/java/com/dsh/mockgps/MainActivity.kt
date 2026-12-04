package com.dsh.mockgps

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Switch
import java.io.File
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import rikka.shizuku.Shizuku
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class MainActivity : ComponentActivity() {

    enum class MapLayer(val title: String, val gcj: Boolean) {
        STREET("全球街道", false),
        SATELLITE("全球卫星", false),
        GAODE("高德 · 国内", true)
    }

    // ---- Compose 可见状态 ----
    private var running by mutableStateOf(false)
    private var curLat by mutableStateOf(0.0)
    private var curLng by mutableStateOf(0.0)
    private var targetLat by mutableStateOf<Double?>(null)
    private var targetLng by mutableStateOf<Double?>(null)
    private var targetLabel by mutableStateOf("")
    private var speed by mutableStateOf(0.0)
    private var layer by mutableStateOf(MapLayer.STREET)
    private var authorized by mutableStateOf(false)
    private var statusText by mutableStateOf("未授权")
    private var providersText by mutableStateOf("")

    private var mapView: MapView? = null
    private var marker: Marker? = null
    private var splashDone by mutableStateOf(false)
    private var searchOpen by mutableStateOf(false)
    private var panelExpanded by mutableStateOf(false)
    private var showFavDialog by mutableStateOf(false)
    private var showDiagDialog by mutableStateOf(false)
    private var showLayerDialog by mutableStateOf(false)
    private var floatMode by mutableStateOf(2)
    private var diagText by mutableStateOf("正在读取…")
    private var crashText by mutableStateOf<String?>(null)

    private val favList = mutableStateListOf<Favorites.Fav>()

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    private val shizukuListener =
        Shizuku.OnRequestPermissionResultListener { _, grant ->
            if (grant == PackageManager.PERMISSION_GRANTED) doAllowMock()
            else toast("Shizuku 授权被拒绝")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installCrashGuard()
        crashText = readCrash()
        WindowCompat.setDecorFitsSystemWindows(window, false)

        Configuration.getInstance().userAgentValue = packageName
        Configuration.getInstance().load(
            applicationContext, getSharedPreferences("osmdroid", MODE_PRIVATE)
        )
        Configuration.getInstance().tileFileSystemCacheMaxBytes = 120L * 1024 * 1024
        Configuration.getInstance().tileFileSystemCacheTrimBytes = 100L * 1024 * 1024

        val map = MapView(this).apply {
            setMultiTouchControls(true)
            setTilesScaledToDpi(true)
            setUseDataConnection(true)
            minZoomLevel = 3.0
            maxZoomLevel = 19.0
            controller.setZoom(15.0)
            controller.setCenter(GeoPoint(39.9087, 116.3975))
        }
        mapView = map
        applyLayerInternal()
        installTapHandler()

        // 打开就有位置，别让地图空着
        val init = lastKnownLocation()
        if (init != null) {
            map.controller.setCenter(init)
            setTargetWgs(init.latitude, init.longitude, "我的位置")
        } else {
            map.controller.setCenter(GeoPoint(39.9087, 116.3975))
            setTargetWgs(39.9087, 116.3975, "默认位置 · 北京")
        }

        favList.clear()
        favList.addAll(Favorites.load(this))

        floatMode = Prefs.floatMode(this)
        runCatching { Shizuku.addRequestPermissionResultListener(shizukuListener) }
        requestRuntimePermissions()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Palette.Primary,
                    onPrimary = Color.White,
                    secondary = Palette.Cyan,
                    background = Palette.Bg,
                    surface = Palette.Surface,
                    onBackground = Palette.Text,
                    onSurface = Palette.Text
                )
            ) {
                AppRoot()
            }
        }
    }

    private fun installCrashGuard() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                File(filesDir, "last_crash.txt").writeText(
                    "time=" + System.currentTimeMillis() + "\n" +
                            android.util.Log.getStackTraceString(e)
                )
            }
            prev?.uncaughtException(t, e)
        }
    }

    private fun readCrash(): String? = runCatching {
        val f = File(filesDir, "last_crash.txt")
        if (f.exists()) f.readText() else null
    }.getOrNull()

    @Composable
    private fun AppRoot() {
        LaunchedEffect(Unit) {
            while (true) {
                running = MockService.running
                curLat = MockService.curLat
                curLng = MockService.curLng
                providersText = MockService.activeProviders
                authorized = mockAllowed()
                statusText = when {
                    running -> "模拟中 · 10Hz"
                    authorized -> "就绪 · ${layer.title}"
                    ShizukuHelper.isRunning() -> "Shizuku 已连接 · 点右侧放开权限"
                    else -> "未授权 · Shizuku 或开发者选项"
                }
                delay(300)
            }
        }

        val crash = crashText
        if (crash != null) {
            CrashScreen(crash) {
                runCatching { File(filesDir, "last_crash.txt").delete() }
                crashText = null
            }
            return
        }

        Box(Modifier.fillMaxSize().background(Palette.Bg)) {
            if (!splashDone) {
                SplashScreen { splashDone = true }
            } else {
                MainScreen()
            }
        }
    }

    // ---------------- 地图 ----------------

    /** 读设备最后已知位置（WGS84），没有权限或没数据就返回 null */
    private fun lastKnownLocation(): GeoPoint? = runCatching {
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        lm.getProviders(true)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
            ?.let { GeoPoint(it.latitude, it.longitude) }
    }.getOrNull()

    private fun installTapHandler() {
        val map = mapView ?: return
        val receiver = object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                setTargetFromLayer(p, "地图选点")
                return true
            }

            override fun longPressHelper(p: GeoPoint): Boolean {
                setTargetFromLayer(p, "移动终点")
                if (speed <= 0.0) speed = 30.0
                toast("终点已设 · ${speed.toInt()} km/h")
                return true
            }
        }
        map.overlays.add(MapEventsOverlay(receiver))
    }

    private fun applyLayerInternal() {
        mapView?.setTileSource(
            when (layer) {
                MapLayer.GAODE -> GaodeTileSource()
                MapLayer.SATELLITE -> ArcGisTileSource(true)
                MapLayer.STREET -> ArcGisTileSource(false)
            }
        )
        mapView?.invalidate()
    }

    private fun toLayer(lat: Double, lng: Double): GeoPoint =
        if (layer.gcj) {
            val g = CoordTransform.wgs84ToGcj02(lat, lng)
            GeoPoint(g[0], g[1])
        } else GeoPoint(lat, lng)

    private fun fromLayer(p: GeoPoint): DoubleArray =
        if (layer.gcj) CoordTransform.gcj02ToWgs84(p.latitude, p.longitude)
        else doubleArrayOf(p.latitude, p.longitude)

    private fun setTargetFromLayer(p: GeoPoint, label: String) {
        val w = fromLayer(p)
        setTargetWgs(w[0], w[1], label)
    }

    private fun setTargetWgs(lat: Double, lng: Double, label: String) {
        targetLat = lat
        targetLng = lng
        targetLabel = label

        val map = mapView ?: return
        if (marker == null) {
            marker = Marker(map).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                icon = ContextCompat.getDrawable(this@MainActivity, R.drawable.ic_fg)
            }
            map.overlays.add(marker)
        }
        marker?.title = label
        marker?.position = toLayer(lat, lng)
        map.invalidate()

        if (MockService.running) {
            startService(
                Intent(this, MockService::class.java).apply {
                    action = MockService.ACTION_TARGET
                    putExtra(MockService.EXTRA_LAT, lat)
                    putExtra(MockService.EXTRA_LNG, lng)
                }
            )
        }
    }

    // ---------------- 业务 ----------------

    private fun doSearch(q: String, onResult: (List<PhotonSearch.Result>) -> Unit) {
        Thread {
            val r = PhotonSearch.search(q)
            runOnUiThread { onResult(r) }
        }.start()
    }

    private fun onGrantClick() {
        when {
            !ShizukuHelper.isRunning() -> {
                toast("Shizuku 未运行")
                try {
                    packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                        ?.let { startActivity(it) }
                } catch (_: Exception) {
                }
            }
            !ShizukuHelper.hasPermission() -> Shizuku.requestPermission(REQ_SHIZUKU)
            else -> doAllowMock()
        }
    }

    private fun doAllowMock() {
        ShizukuHelper.allowMock(packageName)
            .onSuccess { toast("已放开模拟位置权限") }
            .onFailure {
                toast("Shizuku 失败：${it.message}")
                openDevSettings()
            }
    }

    private fun mockAllowed(): Boolean = try {
        val aom = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            aom.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), packageName)
        } else {
            @Suppress("DEPRECATION")
            aom.checkOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), packageName)
        }
        mode == AppOpsManager.MODE_ALLOWED
    } catch (t: Throwable) {
        false
    }

    private fun toggleMock() {
        if (MockService.running) {
            startService(
                Intent(this, MockService::class.java).apply { action = MockService.ACTION_STOP }
            )
            return
        }
        val lat = targetLat
        val lng = targetLng
        if (lat == null || lng == null) {
            toast("先在地图上点一个位置")
            return
        }
        if (!mockAllowed()) {
            if (ShizukuHelper.isRunning() && ShizukuHelper.hasPermission()) {
                doAllowMock()
                android.os.Handler(mainLooper).postDelayed({
                    if (mockAllowed()) startMock(lat, lng) else toast("权限未生效")
                }, 900)
            } else {
                toast("需要先设为「模拟位置信息应用」")
                openDevSettings()
            }
            return
        }
        startMock(lat, lng)
    }

    private fun startMock(lat: Double, lng: Double) {
        if (!canOverlay()) {
            toast("开启悬浮窗权限后可在退出 App 后继续监控")
            requestOverlay()
        }

        ContextCompat.startForegroundService(
            this,
            Intent(this, MockService::class.java).apply {
                action = MockService.ACTION_START
                putExtra(MockService.EXTRA_LAT, lat)
                putExtra(MockService.EXTRA_LNG, lng)
                putExtra(MockService.EXTRA_SPEED, speed)
            }
        )
        toast("开始模拟")
    }

    private fun favoriteCurrent() {
        val lat = targetLat ?: run { toast("先选个点"); return }
        val lng = targetLng ?: return
        val name = targetLabel.ifBlank { "未命名" }
        Favorites.add(this, Favorites.Fav(name, lat, lng, false))
        favList.clear()
        favList.addAll(Favorites.load(this))
        toast("已收藏：$name")
    }

    private fun applyFloatMode(m: Int) {
        floatMode = m
        Prefs.setFloatMode(this, m)
        if (m != 0 && !canOverlay()) requestOverlay()
        startService(
            Intent(this, MockService::class.java).apply {
                action = MockService.ACTION_FLOAT
            }
        )
    }

    private fun canOverlay(): Boolean = runCatching {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)
    }.getOrDefault(false)

    private fun requestOverlay() {
        runCatching {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        }
    }

    private fun openDevSettings() {
        try {
            startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        } catch (_: Exception) {
            toast("请手动打开 开发者选项")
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

    private fun buildDiag(): String {
        val sb = StringBuilder()
        sb.append("权限：").append(if (mockAllowed()) "已允许" else "未允许").append('\n')
        sb.append("Shizuku：").append(if (ShizukuHelper.isRunning()) "已连接" else "未运行").append('\n')
        sb.append("服务：").append(if (MockService.running) "运行中" else "已停止").append('\n')
        sb.append("provider：").append(MockService.activeProviders.ifBlank { "-" }).append('\n')
        sb.append("注入源：").append(MockService.providerCount).append(" 个").append('\n')
        sb.append("健康：")
            .append(if (MockService.healthy) "正常" else "异常 · ${MockService.healthReason}")
            .append('\n')
        sb.append("自愈次数：").append(MockService.restartCount).append('\n')
        sb.append("最后注入：")
            .append(
                if (MockService.lastInjectAt == 0L) "-"
                else (System.currentTimeMillis() - MockService.lastInjectAt).toString() + " ms 前"
            )
            .append('\n')
        sb.append("悬浮窗：").append(if (canOverlay()) "已授权" else "未授权").append('\n')
        sb.append("目标：").append(targetLabel).append('\n')
        sb.append("\n系统定位：\n")
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            for (p in lm.getProviders(true)) {
                val loc = lm.getLastKnownLocation(p)
                sb.append("· ").append(p).append('\n')
                if (loc == null) {
                    sb.append("  无数据\n")
                    continue
                }
                sb.append(String.format(Locale.ROOT, "  %.5f, %.5f\n", loc.latitude, loc.longitude))
                val mocked = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) loc.isMock
                else {
                    @Suppress("DEPRECATION")
                    loc.isFromMockProvider
                }
                sb.append("  mock=").append(if (mocked) "是" else "否")
                sb.append(" 精度").append(loc.accuracy.toInt()).append("m\n")
            }
        } catch (t: Throwable) {
            sb.append("读取失败：").append(t.message).append('\n')
        }
        return sb.toString()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onResume() {
        super.onResume()
        mapView?.onResume()
    }

    override fun onPause() {
        super.onPause()
        mapView?.onPause()
    }

    override fun onDestroy() {
        runCatching { Shizuku.removeRequestPermissionResultListener(shizukuListener) }
        super.onDestroy()
    }

    companion object {
        private const val REQ_SHIZUKU = 4213
    }

    // ================= Compose 界面 =================

    @Composable
    private fun MainScreen() {
        val insets = WindowInsets.systemBars.asPaddingValues()
        val map = mapView

        Box(Modifier.fillMaxSize().background(Palette.Bg)) {
            if (map != null) {
                AndroidView(factory = { map }, modifier = Modifier.fillMaxSize())
            }

            // HUD 四角 + 扫描线
            HudFrame(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp)
                    .padding(
                        top = insets.calculateTopPadding() + 116.dp,
                        bottom = insets.calculateBottomPadding() + 178.dp
                    ),
                scanning = running
            )

            // 模拟中：屏幕中心脉冲环
            if (running) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    PulseMarker(Modifier.size(180.dp))
                }
            }

            // 顶部：状态 + 搜索
            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = insets.calculateTopPadding() + 10.dp)
                    .padding(horizontal = 14.dp)
                    .fillMaxWidth()
            ) {
                StatusChip()
                Spacer(Modifier.height(10.dp))
                SearchEntry()
            }

            // 右侧悬浮
            Column(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassButton(Glyph.Layers, active = true) { showLayerDialog = true }
                GlassButton(Glyph.Star) { showFavDialog = true }
                GlassButton(Glyph.Sliders) {
                    diagText = buildDiag()
                    showDiagDialog = true
                }
            }

            ControlPanel(Modifier.align(Alignment.BottomCenter))

            if (searchOpen) SearchOverlay()
        }

        if (showFavDialog) {
            AlertDialog(
                onDismissRequest = { showFavDialog = false },
                title = { Text("收藏位置", color = Palette.Text) },
                text = {
                    if (favList.isEmpty()) {
                        Text("还没有收藏", color = Palette.Muted)
                    } else {
                        LazyColumn {
                            items(favList) { f ->
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            setTargetWgs(f.lat, f.lng, f.name)
                                            mapView?.controller?.animateTo(toLayer(f.lat, f.lng))
                                            showFavDialog = false
                                        }
                                        .padding(vertical = 10.dp)
                                ) {
                                    Text(f.name, color = Palette.Text, fontSize = 15.sp)
                                    Text(
                                        String.format(Locale.ROOT, "%.5f, %.5f", f.lat, f.lng),
                                        color = Palette.Muted, fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showFavDialog = false }) {
                        Text("关闭", color = Palette.Primary)
                    }
                },
                containerColor = Palette.Surface
            )
        }

        if (showLayerDialog) {
            AlertDialog(
                onDismissRequest = { showLayerDialog = false },
                title = { Text("地图图层", color = Palette.Text) },
                text = {
                    Column {
                        MapLayer.values().forEach { l ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        layer = l
                                        applyLayerInternal()
                                        targetLat?.let { la ->
                                            targetLng?.let { ln ->
                                                marker?.position = toLayer(la, ln)
                                                mapView?.controller?.animateTo(toLayer(la, ln))
                                            }
                                        }
                                        mapView?.invalidate()
                                        showLayerDialog = false
                                    }
                                    .padding(vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (layer == l) Palette.Cyan else Palette.Muted.copy(alpha = 0.4f))
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    l.title,
                                    color = if (layer == l) Palette.Text else Palette.Muted,
                                    fontSize = 15.sp
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showLayerDialog = false }) {
                        Text("关闭", color = Palette.Primary)
                    }
                },
                containerColor = Palette.Surface
            )
        }

        if (showDiagDialog) {
            AlertDialog(
                onDismissRequest = { showDiagDialog = false },
                title = { Text("系统自检", color = Palette.Text) },
                text = {
                    Text(
                        diagText,
                        color = Palette.Text.copy(alpha = 0.85f),
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                },
                confirmButton = {
                    TextButton(onClick = { showDiagDialog = false }) {
                        Text("关闭", color = Palette.Primary)
                    }
                },
                containerColor = Palette.Surface
            )
        }
    }

    @Composable
    private fun StatusChip() {
        val dot = if (running) Palette.Cyan else if (authorized) Palette.Primary else Palette.Muted
        val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "dot")
            .animateFloat(
                0.35f, 1f,
                androidx.compose.animation.core.infiniteRepeatable(
                    androidx.compose.animation.core.tween(1200),
                    androidx.compose.animation.core.RepeatMode.Reverse
                ),
                label = "dp"
            )
        Row(
            Modifier
                .liquidGlass(RoundedCornerShape(22.dp), tint = Color(0x14FFFFFF), elevation = 10.dp)
                .padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .graphicsLayer { alpha = if (running) pulse else 1f }
                    .clip(CircleShape)
                    .background(dot)
            )
            Spacer(Modifier.width(8.dp))
            Text(statusText, color = Palette.Text.copy(alpha = 0.92f), fontSize = 11.sp)
        }
    }

    @Composable
    private fun SearchEntry() {
        Row(
            Modifier
                .fillMaxWidth()
                .liquidGlass(RoundedCornerShape(20.dp), tint = Color(0x12FFFFFF), elevation = 12.dp)
                .clickable { searchOpen = true }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlyphIcon(Glyph.Search, Palette.Cyan, 16.dp)
            Spacer(Modifier.width(10.dp))
            Text("搜索全球地点", color = Palette.Muted, fontSize = 14.sp)
            Spacer(Modifier.weight(1f))
            Text("⌘K", color = Palette.Muted.copy(alpha = 0.5f), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
        }
    }

    private fun cycleLayer() {
        layer = when (layer) {
            MapLayer.STREET -> MapLayer.SATELLITE
            MapLayer.SATELLITE -> MapLayer.GAODE
            MapLayer.GAODE -> MapLayer.STREET
        }
        applyLayerInternal()
        targetLat?.let { la ->
            targetLng?.let { ln -> marker?.position = toLayer(la, ln) }
        }
        mapView?.invalidate()
        toast(layer.title)
    }

    @Composable
    private fun ControlPanel(modifier: Modifier = Modifier) {
        val insets = WindowInsets.systemBars.asPaddingValues()

        // 3D：按住时轻微前倾，松开回弹
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val tiltX by animateFloatAsState(
            targetValue = if (pressed) -2.5f else 0f,
            animationSpec = tween(220), label = "tilt"
        )

        Column(
            modifier
                .padding(horizontal = 12.dp)
                .padding(bottom = insets.calculateBottomPadding() + 12.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    rotationX = tiltX
                    cameraDistance = 24f * density
                }
                .liquidGlass(RoundedCornerShape(28.dp), tint = Color(0x1CFFFFFF), elevation = 24.dp)
                .clickable(interactionSource = interaction, indication = null) {}
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 36.dp, height = 3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.25f))
            )

            Spacer(Modifier.height(14.dp))

            val la = targetLat
            val ln = targetLng
            if (la != null && ln != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlyphIcon(Glyph.Pin, Palette.Cyan, 15.dp)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            targetLabel.ifBlank { "已选位置" },
                            color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            String.format(Locale.ROOT, "%.6f, %.6f", la, ln),
                            color = Palette.Muted, style = MonoStyle
                        )
                    }
                }
            } else {
                Text("点地图选位置 · 长按设终点", color = Palette.Muted, fontSize = 13.sp)
            }

            Spacer(Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    String.format(Locale.ROOT, "%03.0f", speed),
                    color = Palette.Cyan, fontSize = 17.sp, fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
                Text(" km/h", color = Palette.Muted, fontSize = 10.sp)
                Spacer(Modifier.width(12.dp))
                Slider(
                    value = speed.toFloat(),
                    onValueChange = {
                        speed = it.toDouble()
                        if (MockService.running) MockService.speedKmh = speed
                    },
                    valueRange = 0f..200f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Palette.Cyan,
                        activeTrackColor = Palette.Primary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.12f)
                    )
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlyphIcon(Glyph.Satellite, Palette.Muted, 13.dp)
                Spacer(Modifier.width(7.dp))
                Text("悬浮监视器", color = Palette.Muted, fontSize = 11.5.sp)
                Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(7.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "关", 1 to "幽灵", 2 to "迷你", 3 to "HUD").forEach { (m, label) ->
                    val on = floatMode == m
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(11.dp))
                            .background(
                                if (on) Palette.Primary.copy(alpha = 0.22f)
                                else Color.White.copy(alpha = 0.045f)
                            )
                            .border(
                                1.dp,
                                if (on) Palette.Primary.copy(alpha = 0.55f)
                                else Color.White.copy(alpha = 0.07f),
                                RoundedCornerShape(11.dp)
                            )
                            .clickable { applyFloatMode(m) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            color = if (on) Palette.Text else Palette.Muted,
                            fontSize = 11.sp,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassButton(Glyph.Star, size = 44.dp, tint = Palette.Muted) { favoriteCurrent() }
                Spacer(Modifier.width(10.dp))
                GlassButton(Glyph.Crosshair, size = 44.dp, tint = Palette.Muted) { onGrantClick() }
                Spacer(Modifier.width(12.dp))

                Row(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .shadow(
                            elevation = 12.dp,
                            shape = RoundedCornerShape(24.dp),
                            ambientColor = (if (running) Palette.Danger else Palette.Primary).copy(alpha = 0.6f)
                        )
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            if (running) {
                                Brush.horizontalGradient(
                                    listOf(Palette.Danger, Palette.Danger.copy(alpha = 0.7f))
                                )
                            } else {
                                Brush.horizontalGradient(
                                    listOf(Palette.Primary, Palette.Violet)
                                )
                            }
                        )
                        .clickable { toggleMock() },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlyphIcon(if (running) Glyph.Stop else Glyph.Play, Color.White, 16.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (running) "停止模拟" else "开始模拟",
                        color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }

    @Composable
    private fun SearchOverlay() {
        var query by remember { mutableStateOf("") }
        var results by remember { mutableStateOf<List<PhotonSearch.Result>>(emptyList()) }
        var loading by remember { mutableStateOf(false) }
        val focus = LocalFocusManager.current

        Box(
            Modifier
                .fillMaxSize()
                .background(Palette.Bg.copy(alpha = 0.97f))
        ) {
            val insets = WindowInsets.systemBars.asPaddingValues()
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(top = insets.calculateTopPadding() + 12.dp)
                    .padding(horizontal = 16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier
                            .weight(1f)
                            .height(52.dp)
                            .liquidGlass(RoundedCornerShape(20.dp), tint = Color(0x16FFFFFF))
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlyphIcon(Glyph.Search, Palette.Cyan, 16.dp)
                        Spacer(Modifier.width(10.dp))
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Palette.Text, fontSize = 15.sp),
                            cursorBrush = SolidColor(Palette.Cyan),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                if (query.isNotBlank()) {
                                    loading = true
                                    focus.clearFocus()
                                    doSearch(query) { r ->
                                        results = r
                                        loading = false
                                    }
                                }
                            }),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    GlassButton(Glyph.Close, size = 44.dp) {
                        searchOpen = false
                        results = emptyList()
                    }
                }

                Spacer(Modifier.height(18.dp))

                if (loading) {
                    Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                        DotsLoading()
                    }
                }

                if (results.isNotEmpty()) {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(results) { r ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                                    .liquidGlass(RoundedCornerShape(16.dp), tint = Color(0x0EFFFFFF), elevation = 4.dp)
                                    .clickable {
                                        setTargetWgs(r.lat, r.lng, r.name)
                                        mapView?.controller?.animateTo(toLayer(r.lat, r.lng))
                                        mapView?.controller?.setZoom(16.0)
                                        searchOpen = false
                                        results = emptyList()
                                    }
                                    .padding(horizontal = 14.dp, vertical = 13.dp)
                            ) {
                                Text(
                                    r.name, color = Palette.Text, fontSize = 15.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                if (r.detail.isNotBlank()) {
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        r.detail, color = Palette.Muted, fontSize = 11.5.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                } else if (!loading) {
                    Box(Modifier.fillMaxWidth().padding(top = 70.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            GlyphIcon(Glyph.Target, Palette.Muted.copy(alpha = 0.5f), 40.dp)
                            Spacer(Modifier.height(14.dp))
                            Text("输入地名，回车搜索全球", color = Palette.Muted, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}
