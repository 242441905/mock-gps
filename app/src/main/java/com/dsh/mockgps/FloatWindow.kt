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
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

/**
 * 黑客风悬浮监视器。
 *
 * 三种形态：
 *  GHOST  14dp 的呼吸光点，几乎不可见，仍在后台监控
 *  MINI   150×34 的窄条，只显示状态与速度
 *  FULL   246×206 的 HUD 面板，完整遥测
 *
 * 单击切换形态，拖动移动位置，长按直接回到 GHOST。
 */
class FloatWindow(private val context: Context) {

    enum class Mode { GHOST, MINI, FULL }

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = context.resources.displayMetrics.density

    private var view: HudView? = null
    private var params: WindowManager.LayoutParams? = null
    private var shown = false

    var onStop: (() -> Unit)? = null
    var onOpen: (() -> Unit)? = null
    var onModeChanged: ((Mode) -> Unit)? = null

    var mode: Mode = Mode.MINI
        set(v) {
            field = v
            view?.apply { mode = v; requestLayout(); invalidate() }
            onModeChanged?.invoke(v)
        }

    private fun dp(v: Float): Int = (v * density + 0.5f).toInt()

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (shown) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            !android.provider.Settings.canDrawOverlays(context)
        ) return

        val v = HudView(context).apply {
            mode = this@FloatWindow.mode
            onToggleMode = {
                mode = when (mode) {
                    Mode.GHOST -> Mode.MINI
                    Mode.MINI -> Mode.FULL
                    Mode.FULL -> Mode.MINI
                }
            }
            onGhost = { mode = Mode.GHOST }
            onStopClick = { onStop?.invoke() }
            onOpenClick = { onOpen?.invoke() }
        }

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
            x = dp(14f)
            y = dp(120f)
        }

        v.onDrag = { dx, dy ->
            lp.x += dx
            lp.y += dy
            runCatching { wm.updateViewLayout(v, lp) }
        }

        runCatching {
            wm.addView(v, lp)
            view = v
            params = lp
            shown = true
        }
    }

    fun hide() {
        if (!shown) return
        runCatching { view?.let { wm.removeView(it) } }
        view = null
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
        view?.apply {
            this.lat = lat
            this.lng = lng
            this.speed = speedKmh
            this.healthy = healthy
            this.restarts = restarts
            this.providers = providerCount
            invalidate()
        }
    }

    // ================= 自绘 View =================

    private inner class HudView(ctx: Context) : View(ctx) {

        var mode: Mode = Mode.MINI
        var lat = 0.0
        var lng = 0.0
        var speed = 0.0
        var healthy = true
        var restarts = 0
        var providers = 0

        var onToggleMode: (() -> Unit)? = null
        var onGhost: (() -> Unit)? = null
        var onStopClick: (() -> Unit)? = null
        var onOpenClick: (() -> Unit)? = null
        var onDrag: ((Int, Int) -> Unit)? = null

        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            isSubpixelText = true
        }
        private val path = Path()
        private var phase = 0f

        private val cyan = 0xFF00F5D4.toInt()
        private val blue = 0xFF5B8CFF.toInt()
        private val amber = 0xFFFFB020.toInt()
        private val white = 0xFFF4F6FB.toInt()
        private val dim = 0xFF7A8196.toInt()
        private val danger = 0xFFFF5470.toInt()

        private val ticker = object : Runnable {
            override fun run() {
                phase = (phase + 0.018f) % 1f
                invalidate()
                postDelayed(this, 33)
            }
        }

        init {
            setLayerType(LAYER_TYPE_HARDWARE, null)
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            post(ticker)
        }

        override fun onDetachedFromWindow() {
            removeCallbacks(ticker)
            super.onDetachedFromWindow()
        }

        override fun onMeasure(w: Int, h: Int) {
            val (mw, mh) = when (mode) {
                Mode.GHOST -> dp(16f) to dp(16f)
                Mode.MINI -> dp(148f) to dp(34f)
                Mode.FULL -> dp(248f) to dp(208f)
            }
            setMeasuredDimension(mw, mh)
        }

        // ---------- 交互 ----------
        private var downX = 0f
        private var downY = 0f
        private var lastX = 0f
        private var lastY = 0f
        private var dragging = false

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    lastX = downX; lastY = downY
                    dragging = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - lastX
                    val dy = e.rawY - lastY
                    if (!dragging && (abs(e.rawX - downX) > dp(6f) || abs(e.rawY - downY) > dp(6f))) {
                        dragging = true
                    }
                    if (dragging) {
                        onDrag?.invoke(dx.toInt(), dy.toInt())
                        lastX = e.rawX; lastY = e.rawY
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) handleTap(e.x, e.y)
                    return true
                }
            }
            return super.onTouchEvent(e)
        }

        private fun handleTap(x: Float, y: Float) {
            when (mode) {
                Mode.GHOST -> onToggleMode?.invoke()
                Mode.MINI -> onToggleMode?.invoke()
                Mode.FULL -> {
                    val h = height.toFloat()
                    val btnTop = h - dp(46f)
                    if (y >= btnTop) {
                        val half = width / 2f
                        if (x < half) onStopClick?.invoke() else onOpenClick?.invoke()
                        return
                    }
                    // 右上角「−」折叠
                    if (x > width - dp(34f) && y < dp(34f)) {
                        onToggleMode?.invoke()
                        return
                    }
                    // 左上角「◦」幽灵
                    if (x < dp(34f) && y < dp(34f)) {
                        onGhost?.invoke()
                    }
                }
            }
        }

        // ---------- 绘制 ----------
        override fun onDraw(canvas: Canvas) {
            when (mode) {
                Mode.GHOST -> drawGhost(canvas)
                Mode.MINI -> drawMini(canvas)
                Mode.FULL -> drawFull(canvas)
            }
        }

        private fun accent() = if (healthy) cyan else amber

        private fun drawGhost(canvas: Canvas) {
            val c = width / 2f
            val r = width * 0.16f
            val pulse = 0.55f + 0.45f * (sin(phase * Math.PI * 2).toFloat())
            p.shader = RadialGradient(
                c, c, width * 0.5f,
                intArrayOf((accent() and 0x00FFFFFF) or 0x66000000, 0x00000000),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(c, c, width * 0.5f, p)
            p.shader = null
            p.color = (accent() and 0x00FFFFFF) or (0x99 * pulse).toInt().shl(24)
            canvas.drawCircle(c, c, r, p)
        }

        private fun drawMini(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val r = h / 2f

            // 胶囊底
            p.shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(0xFF12161F.toInt(), 0xFF07090F.toInt()),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(RectF(0f, 0f, w, h), r, r, p)
            p.shader = null

            // 边框
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(1f).toFloat()
            p.color = (accent() and 0x00FFFFFF) or 0x55000000
            canvas.drawRoundRect(RectF(0f, 0f, w, h), r, r, p)
            p.style = Paint.Style.FILL

            // 呼吸点
            val pulse = 0.5f + 0.5f * (sin(phase * Math.PI * 2).toFloat())
            p.color = (accent() and 0x00FFFFFF) or (0x80 * pulse).toInt().shl(24)
            canvas.drawCircle(dp(15f).toFloat(), h / 2f, dp(3.4f).toFloat(), p)

            // 文字
            txt.color = white
            txt.textSize = dp(10f).toFloat()
            canvas.drawText(
                if (healthy) "LIVE" else "RECOV",
                dp(24f).toFloat(), h / 2f + dp(3.6f), txt
            )
            txt.color = accent()
            txt.textAlign = Paint.Align.RIGHT
            canvas.drawText(
                String.format(Locale.ROOT, "%.0f", speed),
                w - dp(10f).toFloat(), h / 2f + dp(3.6f), txt
            )
            txt.textAlign = Paint.Align.LEFT
        }

        private fun drawFull(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val r = dp(16f).toFloat()

            path.reset()
            path.addRoundRect(RectF(0f, 0f, w, h), r, r, Path.Direction.CW)

            canvas.save()
            canvas.clipPath(path)

            // 底色
            p.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(0xFF141A26.toInt(), 0xFF090C13.toInt(), 0xFF05070B.toInt()),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, p)
            p.shader = null

            // 点阵
            p.color = 0x10FFFFFF
            val step = dp(9f).toFloat()
            var yy = step
            while (yy < h) {
                var xx = step
                while (xx < w) {
                    canvas.drawCircle(xx, yy, 0.9f, p)
                    xx += step
                }
                yy += step
            }

            // 扫描线
            val scanY = (phase * (h + 120f)) - 60f
            p.shader = LinearGradient(
                0f, scanY - 30f, 0f, scanY + 30f,
                intArrayOf(0x0000F5D4, 0x2200F5D4, 0x0000F5D4),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, scanY - 30f, w, scanY + 30f, p)
            p.shader = null

            // 顶部光晕
            p.shader = RadialGradient(
                w * 0.15f, 0f, h * 0.7f,
                intArrayOf((accent() and 0x00FFFFFF) or 0x33000000, 0x00000000),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, p)
            p.shader = null

            canvas.restore()

            // 描边
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(1f).toFloat()
            p.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf((accent() and 0x00FFFFFF) or 0x66000000, 0x1AFFFFFF, 0x33000000),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawPath(path, p)
            p.shader = null
            p.style = Paint.Style.FILL

            // ---- 标题栏 ----
            txt.textSize = dp(9.5f).toFloat()
            txt.color = accent()
            canvas.drawText("▸ MOCK ENGINE", dp(12f).toFloat(), dp(18f).toFloat(), txt)

            txt.textAlign = Paint.Align.RIGHT
            txt.color = if (healthy) white else amber
            canvas.drawText(
                if (healthy) "[ LIVE ]" else "[ RECOVER ]",
                w - dp(36f), dp(18f).toFloat(), txt
            )
            txt.textAlign = Paint.Align.LEFT

            // 幽灵按钮 ◦
            txt.color = dim
            txt.textSize = dp(12f).toFloat()
            canvas.drawText("◦", w - dp(26f), dp(19f).toFloat(), txt)
            // 折叠按钮 −
            canvas.drawText("−", w - dp(13f), dp(19f).toFloat(), txt)

            // 分隔线
            p.color = 0x22FFFFFF
            canvas.drawRect(dp(12f).toFloat(), dp(25f).toFloat(), w - dp(12f), dp(25f).toFloat() + 1f, p)

            // ---- 数据区 ----
            var y = dp(42f).toFloat()
            dataRow(canvas, "LAT", String.format(Locale.ROOT, "%+.6f", lat), y)
            y += dp(17f)
            dataRow(canvas, "LNG", String.format(Locale.ROOT, "%+.6f", lng), y)
            y += dp(17f)
            dataRow(canvas, "SPD", String.format(Locale.ROOT, "%.1f km/h", speed), y)
            y += dp(15f)

            // 速度条
            val barX = dp(46f).toFloat()
            val barW = w - barX - dp(12f)
            val barH = dp(4f).toFloat()
            p.color = 0x1FFFFFFF
            canvas.drawRoundRect(RectF(barX, y, barX + barW, y + barH), 2f, 2f, p)
            if (speed > 0) {
                val fillW = barW * (speed.coerceIn(0.0, 200.0) / 200.0).toFloat()
                p.shader = LinearGradient(
                    barX, y, barX + fillW, y,
                    intArrayOf(blue, accent()),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(RectF(barX, y, barX + fillW, y + barH), 2f, 2f, p)
                p.shader = null
            }
            y += dp(22f)

            // 指标行
            txt.textSize = dp(9f).toFloat()
            txt.color = dim
            canvas.drawText(
                String.format(
                    Locale.ROOT,
                    "SIG %d/4    SELF %02d    %s",
                    providers, restarts,
                    if (healthy) "OK" else "FAULT"
                ),
                dp(12f).toFloat(), y, txt
            )

            // 分隔线
            p.color = 0x22FFFFFF
            val lineY = h - dp(52f)
            canvas.drawRect(dp(12f).toFloat(), lineY, w - dp(12f), lineY + 1f, p)

            // ---- 按钮 ----
            val btnY = h - dp(40f)
            val btnH = dp(28f).toFloat()
            button(canvas, dp(12f).toFloat(), btnY, w / 2 - dp(18f), btnH, "STOP", danger)
            button(canvas, w / 2 + dp(6f), btnY, w - dp(12f), btnH, "OPEN", blue)
        }

        private fun dataRow(canvas: Canvas, label: String, value: String, y: Float) {
            txt.textSize = dp(9f).toFloat()
            txt.color = dim
            canvas.drawText(label, dp(12f).toFloat(), y, txt)
            txt.textSize = dp(11f).toFloat()
            txt.color = white
            canvas.drawText(value, dp(46f).toFloat(), y, txt)
        }

        private fun button(
            canvas: Canvas,
            left: Float, top: Float, right: Float, bottom: Float,
            label: String, color: Int
        ) {
            val rr = dp(8f).toFloat()
            p.color = (color and 0x00FFFFFF) or 0x22000000
            canvas.drawRoundRect(RectF(left, top, right, top + bottom), rr, rr, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(1f).toFloat()
            p.color = (color and 0x00FFFFFF) or 0x66000000
            canvas.drawRoundRect(RectF(left, top, right, top + bottom), rr, rr, p)
            p.style = Paint.Style.FILL

            txt.textAlign = Paint.Align.CENTER
            txt.textSize = dp(10.5f).toFloat()
            txt.color = color
            canvas.drawText(label, (left + right) / 2f, top + bottom / 2f + dp(3.6f), txt)
            txt.textAlign = Paint.Align.LEFT
        }
    }
}
