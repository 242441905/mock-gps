package com.dsh.mockgps

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs

/**
 * 常驻悬浮窗。
 *
 * 视频台式的单行数据面板：状态灯、频率、坐标、速度、自愈次数。
 * 可拖动到任意位置，点「停止」直接结束模拟，点「打开」回到主界面。
 */
class FloatWindow(private val context: Context) {

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var root: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var shown = false

    private lateinit var dot: View
    private lateinit var tvStatus: TextView
    private lateinit var tvCoord: TextView
    private lateinit var tvMeta: TextView

    var onStop: (() -> Unit)? = null
    var onOpen: (() -> Unit)? = null

    private fun dp(v: Float): Int =
        (v * context.resources.displayMetrics.density + 0.5f).toInt()

    private fun rounded(color: Int, radius: Float, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radius).toFloat()
            setColor(color)
            stroke?.let { setStroke(dp(1f), it) }
        }

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (shown) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            !android.provider.Settings.canDrawOverlays(context)
        ) return

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(0xF00A0D15.toInt(), 20f, 0x33FFFFFF)
            setPadding(dp(14f), dp(11f), dp(14f), dp(11f))
            elevation = dp(12f).toFloat()
        }

        // 第一行：状态灯 + 状态文字 + 频率
        val row1 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        dot = View(context).apply {
            background = rounded(0xFF00F5D4.toInt(), 4f)
        }
        row1.addView(dot, LinearLayout.LayoutParams(dp(7f), dp(7f)).apply {
            marginEnd = dp(7f)
        })
        tvStatus = TextView(context).apply {
            text = "模拟中"
            setTextColor(0xFFF4F6FB.toInt())
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
        }
        row1.addView(tvStatus)
        tvCoord = TextView(context).apply {
            text = "10 Hz"
            setTextColor(0xFF8A90A8.toInt())
            textSize = 10f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.END
        }
        row1.addView(tvCoord, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        // 第二行：坐标
        tvMeta = TextView(context).apply {
            text = "0.000000, 0.000000"
            setTextColor(0xFFB8BED0.toInt())
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(6f), 0, 0)
        }

        // 第三行：速度 / 自愈 + 操作
        val row3 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(9f), 0, 0)
        }
        val speedView = TextView(context).apply {
            text = "0 km/h · 自愈 0"
            setTextColor(0xFF8A90A8.toInt())
            textSize = 10f
            typeface = Typeface.MONOSPACE
            tag = "speed"
        }
        row3.addView(speedView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val btnStop = TextView(context).apply {
            text = "停止"
            setTextColor(0xFFFF5470.toInt())
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(dp(12f), dp(5f), dp(12f), dp(5f))
            background = rounded(0x33FF5470, 10f, 0x55FF5470)
            setOnClickListener { onStop?.invoke() }
        }
        row3.addView(btnStop)

        val btnOpen = TextView(context).apply {
            text = "打开"
            setTextColor(0xFF5B8CFF.toInt())
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(dp(12f), dp(5f), dp(12f), dp(5f))
            background = rounded(0x335B8CFF, 10f, 0x555B8CFF)
            setOnClickListener { onOpen?.invoke() }
        }
        row3.addView(btnOpen, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(7f) })

        card.addView(row1)
        card.addView(tvMeta)
        card.addView(row3)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16f)
            y = dp(120f)
        }

        // 拖动
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragged = false
        card.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = lp.x; startY = lp.y
                    dragged = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (abs(dx) > dp(4f) || abs(dy) > dp(4f)) dragged = true
                    if (dragged) {
                        lp.x = startX + dx.toInt()
                        lp.y = startY + dy.toInt()
                        runCatching { wm.updateViewLayout(card, lp) }
                    }
                    dragged
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(card, lp)
            root = card
            params = lp
            shown = true
        }
    }

    fun hide() {
        if (!shown) return
        runCatching { root?.let { wm.removeView(it) } }
        root = null
        shown = false
    }

    /** 刷新面板数据 */
    fun update(
        lat: Double,
        lng: Double,
        speedKmh: Double,
        healthy: Boolean,
        restarts: Int,
        providerCount: Int
    ) {
        if (!shown) return
        (root?.findViewWithTag<TextView>("speed"))?.text =
            String.format(Locale.ROOT, "%.0f km/h · %d 源 · 自愈 %d", speedKmh, providerCount, restarts)

        tvCoord.text = if (healthy) "LIVE" else "RECOVER"
        tvCoord.setTextColor(if (healthy) 0xFF8A90A8.toInt() else 0xFFFFB020.toInt())
        tvMeta.text = String.format(Locale.ROOT, "%.6f, %.6f", lat, lng)
        tvStatus.text = if (healthy) "模拟中" else "正在自愈"
        dot.setBackgroundColor(if (healthy) 0xFF00F5D4.toInt() else 0xFFFFB020.toInt())
    }
}
