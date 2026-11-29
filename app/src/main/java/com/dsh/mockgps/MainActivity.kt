package com.dsh.mockgps

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
    private var diagText by mutableStateOf("正在读取…")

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

        favList.clear()
        favList.addAll(Favorites.load(this))

        Shizuku.addRequestPermissionResultListener(shizukuListener)
        requestRuntimePermissions()
        setContent { AppRoot() }
    }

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

        Box(Modifier.fillMaxSize().background(Palette.Bg)) {
            if (!splashDone) {
                SplashScreen { splashDone = true }
            } else {
                MainScreen()
            }
        }
    }

    // ---------------- 地图 ----------------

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
        Shizuku.removeRequestPermissionResultListener(shizukuListener)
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

        Box(Modifier.fillMaxSize()) {
            if (map != null) {
                AndroidView(factory = { map }, modifier = Modifier.fillMaxSize())
            }

            // 顶部：状态 + 搜索入口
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

            // 右侧悬浮按钮
            Column(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlowIconButton(Glyph.Layers, active = true) { cycleLayer() }
                GlowIconButton(Glyph.Star) { showFavDialog = true }
                GlowIconButton(Glyph.Sliders) {
                    diagText = buildDiag()
                    showDiagDialog = true
                }
            }

            // 底部控制面板
            ControlPanel(Modifier.align(Alignment.BottomCenter))

            if (searchOpen) {
                SearchOverlay()
            }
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
                                        color = Palette.Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace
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

        if (showDiagDialog) {
            AlertDialog(
                onDismissRequest = { showDiagDialog = false },
                title = { Text("自检", color = Palette.Text) },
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
        val dot = if (running) Palette.Accent else if (authorized) Palette.Primary else Palette.Muted
        Row(
            Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(Palette.Surface.copy(alpha = 0.88f))
                .border(1.dp, Palette.Line, RoundedCornerShape(20.dp))
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(8.dp))
            Text(statusText, color = Palette.Text.copy(alpha = 0.9f), fontSize = 11.sp)
        }
    }

    @Composable
    private fun SearchEntry() {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Palette.Surface.copy(alpha = 0.9f))
                .border(1.dp, Palette.Line, RoundedCornerShape(18.dp))
                .clickable { searchOpen = true }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlyphIcon(Glyph.Search, Palette.Muted, 17.dp)
            Spacer(Modifier.width(10.dp))
            Text("搜索全球地点", color = Palette.Muted, fontSize = 14.sp)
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
        Column(
            modifier
                .padding(horizontal = 12.dp)
                .padding(bottom = insets.calculateBottomPadding() + 12.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Brush.verticalGradient(listOf(Palette.SurfaceHi, Palette.Surface)))
                .border(1.dp, Palette.Line, RoundedCornerShape(26.dp))
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            // 拖动条
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 34.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Palette.Line)
            )

            Spacer(Modifier.height(14.dp))

            val la = targetLat
            val ln = targetLng
            if (la != null && ln != null) {
                Column {
                    Text(
                        targetLabel.ifBlank { "已选位置" },
                        color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        String.format(Locale.ROOT, "%.6f, %.6f", la, ln),
                        color = Palette.Muted, style = MonoStyle
                    )
                }
            } else {
                Text("点地图选位置 · 长按设终点", color = Palette.Muted, fontSize = 13.sp)
            }

            Spacer(Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    String.format(Locale.ROOT, "%.0f km/h", speed),
                    color = Palette.PrimaryGlow, fontSize = 12.sp, fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.width(10.dp))
                Slider(
                    value = speed.toFloat(),
                    onValueChange = {
                        speed = it.toDouble()
                        if (MockService.running) MockService.speedKmh = speed
                    },
                    valueRange = 0f..200f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Palette.Primary,
                        activeTrackColor = Palette.Primary,
                        inactiveTrackColor = Palette.Line
                    )
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                GlowIconButton(Glyph.Star, size = 44.dp, tint = Palette.Muted) { favoriteCurrent() }
                Spacer(Modifier.width(10.dp))
                GlowIconButton(
                    Glyph.Crosshair, size = 44.dp, tint = Palette.Muted
                ) { onGrantClick() }
                Spacer(Modifier.width(12.dp))

                Row(
                    Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(23.dp))
                        .background(
                            if (running) Brush.horizontalGradient(
                                listOf(Palette.Danger.copy(alpha = 0.9f), Palette.Danger.copy(alpha = 0.65f))
                            ) else Brush.horizontalGradient(
                                listOf(Palette.Primary, Palette.Primary.copy(alpha = 0.75f))
                            )
                        )
                        .clickable { toggleMock() },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlyphIcon(if (running) Glyph.Stop else Glyph.Play, Color.White, 16.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (running) "停止" else "开始模拟",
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
                            .height(50.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Palette.Surface)
                            .border(1.dp, Palette.Line, RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlyphIcon(Glyph.Search, Palette.Muted, 16.dp)
                        Spacer(Modifier.width(10.dp))
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Palette.Text, fontSize = 15.sp),
                            cursorBrush = SolidColor(Palette.Primary),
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
                    GlowIconButton(Glyph.Close, size = 42.dp) {
                        searchOpen = false
                        results = emptyList()
                    }
                }

                Spacer(Modifier.height(16.dp))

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
                                    .clip(RoundedCornerShape(16.dp))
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
                    Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.Center) {
                        Text("输入地名后回车搜索", color = Palette.Muted, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
