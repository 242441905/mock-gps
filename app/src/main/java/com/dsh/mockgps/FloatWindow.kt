package com.dsh.mockgps

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs

/**
 * 常驻悬浮窗，自绘背景：
 * 深空渐变 + 细网格 + 顶部高光 + 青色边缘光 + 速度条。
 * 支持拖拽、折叠成胶囊、一键停止/返回。
 */
class FloatWindow(private val context: Context) {

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = context.resources.displayMetrics.density

    private var root: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var shown = false
    private var collapsed = false

    private lateinit var dot: View
    private lateinit var tvState: TextView
    private lateinit var tvLive: TextView
    private lateinit var tvCoord: TextView
    private lateinit var tvSpeed: TextView
    private lateinit var tvMeta: TextView
    private lateinit var bar: ProgressBar
    private lateinit var expandBox: LinearLayout

    var onStop: (() -> Unit)? = null
    var onOpen: (() -> Unit)? = null

    private fun dp(v: Float): Int = (v * density + 0.5f).toInt()

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (shown) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            !android.provider.Settings.canDrawOverlays(context)
        ) return

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = PanelBg()
            setPadding(dp(15f), dp(12f), dp(15f), dp(12f))
            elevation = dp(14f).toFloat()
        }

        // ---- 顶部：状态灯 + 状态 + LIVE ----
        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        dot = View(context).apply {
            background = circleDrawable(0xFF00F5D4.toInt())
        }
        top.addView(dot, LinearLayout.LayoutParams(dp(8f), dp(8f)).apply { marginEnd = dp(8f) })

        tvState = TextView(context).apply {
            text = "模拟中"
            setTextColor(0xFFF4F6FB.toInt())
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
        }
        top.addView(tvState)

        tvLive = TextView(context).apply {
            text = "GPS LOCK"
            setTextColor(0xFF00F5D4.toInt())
            textSize = 8.5f
            letterSpacing = 0.18f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.END
        }
        top.addView(tvLive, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        // 折叠按钮
        val btnFold = TextView(context).apply {
            text = "−"
            setTextColor(0xFF8A90A8.toInt())
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(dp(8f), 0, 0, 0)
            setOnClickListener { toggleCollapse() }
        }
        top.addView(btnFold)

        // ---- 展开内容 ----
        expandBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8f), 0, 0)
        }

        tvCoord = TextView(context).apply {
            text = "0.000000, 0.000000"
            setTextColor(0xFFD6DAE8.toInt())
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            letterSpacing = 0.06f
        }

        tvSpeed = TextView(context).apply {
            text = "0 km/h"
            setTextColor(0xFF5B8CFF.toInt())
            textSize = 15f
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(7f), 0, dp(3f))
        }

        bar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(0xFF5B8CFF.toInt())
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0x1FFFFFFF)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(3f)
            )
        }

        tvMeta = TextView(context).apply {
            text = "源 0 · 自愈 0"
            setTextColor(0xFF8A90A8.toInt())
            textSize = 9.5f
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(6f), 0, 0)
        }

        // ---- 按钮行 ----
        val row3 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(9f), 0, 0)
            gravity = Gravity.CENTER_VERTICAL
        }
        val btnStop = chip("停止", 0xFFFF5470.toInt(), onClick = { onStop?.invoke() })
        val btnOpen = chip("打开", 0xFF5B8CFF.toInt(), onClick = { onOpen?.invoke() })
        row3.addView(btnStop, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row3.addView(View(context), LinearLayout.LayoutParams(dp(7f), 1))
        row3.addView(btnOpen, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        expandBox.addView(tvCoord)
        expandBox.addView(tvSpeed)
        expandBox.addView(bar)
        expandBox.addView(tvMeta)
        expandBox.addView(row3)

        card.addView(top)
        card.addView(expandBox)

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
            y = dp(110f)
        }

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
            startPulse()
        }
    }

    private fun chip(text: String, color: Int, onClick: () -> Unit): TextView =
        TextView(context).apply {
            this.text = text
            setTextColor(color)
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(0, dp(6f), 0, dp(6f))
            background = RoundedChip(color)
            setOnClickListener { onClick() }
        }

    private fun startPulse() {
        runCatching {
            val anim = android.animation.ObjectAnimator.ofFloat(dot, "alpha", 1f, 0.35f).apply {
                duration = 1100
                repeatMode = android.animation.ValueAnimator.REVERSE
                repeatCount = android.animation.ValueAnimator.INFINITE
            }
            anim.start()
        }
    }

    fun toggleCollapse() {
        collapsed = !collapsed
        expandBox.visibility = if (collapsed) View.GONE else View.VISIBLE
    }

    fun hide() {
        if (!shown) return
        runCatching { root?.let { wm.removeView(it) } }
        root = null
        shown = false
    }

    fun update(
        lat: Double,
        lng: Double,
        speedKmh: Double,
        healthy: Boolean,
        restarts: Int,
        providerCount: Int
    ) {
        if (!shown) return
        tvCoord.text = String.format(Locale.ROOT, "%.6f, %.6f", lat, lng)
        tvSpeed.text = String.format(Locale.ROOT, "%.0f km/h", speedKmh)
        bar.progress = (speedKmh.coerceIn(0.0, 200.0) / 200.0 * 1000).toInt()
        tvMeta.text = String.format(Locale.ROOT, "源 %d · 自愈 %d", providerCount, restarts)
        tvState.text = if (healthy) "模拟中" else "正在自愈"
        tvLive.text = if (healthy) "GPS LOCK" else "RECOVER"
        tvLive.setTextColor(if (healthy) 0xFF00F5D4.toInt() else 0xFFFFB020.toInt())
        dot.setBackgroundColor(if (healthy) 0xFF00F5D4.toInt() else 0xFFFFB020.toInt())
    }

    // ---------------- 自绘元素 ----------------

    private fun circleDrawable(color: Int): Drawable = object : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        override fun draw(canvas: Canvas) {
            canvas.drawCircle(
                bounds.width() / 2f, bounds.height() / 2f,
                bounds.width() / 2f, p
            )
        }
        override fun setAlpha(a: Int) { p.alpha = a }
        override fun setColorFilter(cf: android.graphics.ColorFilter?) { p.colorFilter = cf }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private inner class RoundedChip(private val accent: Int) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas: Canvas) {
            val r = dp(10f).toFloat()
            p.color = (accent and 0x00FFFFFF) or 0x33000000
            canvas.drawRoundRect(RectF(bounds), r, r, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(1f).toFloat()
            p.color = (accent and 0x00FFFFFF) or 0x55000000
            canvas.drawRoundRect(RectF(bounds), r, r, p)
            p.style = Paint.Style.FILL
        }
        override fun setAlpha(a: Int) { p.alpha = a }
        override fun setColorFilter(cf: android.graphics.ColorFilter?) { p.colorFilter = cf }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }

    /** 面板背景：深空渐变 + 细网格 + 顶部高光 + 青色边缘光 */
    private inner class PanelBg : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        override fun draw(canvas: Canvas) {
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            val r = dp(20f).toFloat()

            path.reset()
            path.addRoundRect(RectF(0f, 0f, w, h), r, r, Path.Direction.CW)

            canvas.save()
            canvas.clipPath(path)

            // 底色
            p.shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(0xFF161B28.toInt(), 0xFF0A0D15.toInt(), 0xFF07090F.toInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, p)
            p.shader = null

            // 细网格
            p.color = 0x0DFFFFFF
            p.strokeWidth = 1f
            val step = dp(18f).toFloat()
            var x = step
            while (x < w) { canvas.drawLine(x, 0f, x, h, p); x += step }
            var y = step
            while (y < h) { canvas.drawLine(0f, y, w, y, p); y += step }

            // 顶部高光
            p.shader = LinearGradient(
                0f, 0f, 0f, h * 0.42f,
                intArrayOf(0x26FFFFFF, 0x00FFFFFF),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h * 0.42f, p)
            p.shader = null

            // 左下角青色光晕
            p.shader = RadialGradient(
                w * 0.06f, h * 0.96f, h * 0.9f,
                intArrayOf(0x3300F5D4, 0x0000F5D4),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, p)
            p.shader = null

            // 右下角紫色光晕
            p.shader = RadialGradient(
                w * 0.98f, h * 0.04f, h * 0.85f,
                intArrayOf(0x2A7B61FF, 0x007B61FF),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, p)
            p.shader = null

            canvas.restore()

            // 描边
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(1.2f).toFloat()
            p.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(0x66FFFFFF, 0x1AFFFFFF, 0x33FFFFFF),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawPath(path, p)
            p.style = Paint.Style.FILL
            p.shader = null
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }
}
