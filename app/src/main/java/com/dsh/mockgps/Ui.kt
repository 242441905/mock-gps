package com.dsh.mockgps

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/** 全局配色：深空底 + 电光蓝，克制但有质感 */
object Palette {
    val Bg = Color(0xFF07080C)
    val Surface = Color(0xFF12141C)
    val SurfaceHi = Color(0xFF1B1E2A)
    val Primary = Color(0xFF5B8CFF)
    val PrimaryGlow = Color(0xFF7BA5FF)
    val Accent = Color(0xFF00E6B8)
    val Danger = Color(0xFFFF5A6E)
    val Text = Color(0xFFF3F4F8)
    val Muted = Color(0xFF8B90A5)
    val Line = Color(0x1FFFFFFF)
}

val MonoStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 11.5.sp,
    letterSpacing = 0.3.sp
)

// ---------------- 自绘图标 ----------------

enum class Glyph { Pin, Layers, Star, Search, Close, Play, Stop, Crosshair, Sliders, Satellite }

@Composable
fun GlyphIcon(
    glyph: Glyph,
    color: Color = Palette.Text,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        when (glyph) {
            Glyph.Pin -> drawPin(color, s)
            Glyph.Layers -> drawLayers(color, s)
            Glyph.Star -> drawStar(color, s)
            Glyph.Search -> drawSearch(color, s)
            Glyph.Close -> drawClose(color, s)
            Glyph.Play -> drawPlay(color, s)
            Glyph.Stop -> drawStop(color, s)
            Glyph.Crosshair -> drawCrosshair(color, s)
            Glyph.Sliders -> drawSliders(color, s)
            Glyph.Satellite -> drawSatellite(color, s)
        }
    }
}

private fun DrawScope.drawPin(color: Color, s: Float) {
    val w = s
    val h = s
    val p = Path().apply {
        moveTo(w * 0.5f, h * 0.95f)
        cubicTo(w * 0.12f, h * 0.55f, w * 0.18f, h * 0.02f, w * 0.5f, h * 0.02f)
        cubicTo(w * 0.82f, h * 0.02f, w * 0.88f, h * 0.55f, w * 0.5f, h * 0.95f)
        close()
    }
    drawPath(p, color)
    drawCircle(Color(0xFF07080C), radius = w * 0.14f, center = Offset(w * 0.5f, h * 0.36f))
}

private fun DrawScope.drawLayers(color: Color, s: Float) {
    val c = s * 0.5f
    val d = s * 0.22f
    for (i in 0..2) {
        val p = Path().apply {
            moveTo(c, c - d * 2 + i * d)
            lineTo(c + d * 1.6f, c - d + i * d)
            lineTo(c, c + i * d)
            lineTo(c - d * 1.6f, c - d + i * d)
            close()
        }
        drawPath(p, color.copy(alpha = 0.35f + i * 0.3f), style = Stroke(width = s * 0.06f))
    }
}

private fun DrawScope.drawStar(color: Color, s: Float) {
    val c = s / 2
    val r1 = s * 0.42f
    val r2 = s * 0.18f
    val p = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) r1 else r2
        val a = -PI / 2 + i * PI / 5
        val x = c + (r * cos(a)).toFloat()
        val y = c + (r * sin(a)).toFloat()
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
    drawPath(p, color)
}

private fun DrawScope.drawSearch(color: Color, s: Float) {
    drawCircle(
        color, radius = s * 0.28f, center = Offset(s * 0.42f, s * 0.42f),
        style = Stroke(width = s * 0.09f)
    )
    drawLine(
        color, Offset(s * 0.63f, s * 0.63f), Offset(s * 0.88f, s * 0.88f),
        strokeWidth = s * 0.1f, cap = StrokeCap.Round
    )
}

private fun DrawScope.drawClose(color: Color, s: Float) {
    drawLine(color, Offset(s * 0.25f, s * 0.25f), Offset(s * 0.75f, s * 0.75f), s * 0.1f, StrokeCap.Round)
    drawLine(color, Offset(s * 0.75f, s * 0.25f), Offset(s * 0.25f, s * 0.75f), s * 0.1f, StrokeCap.Round)
}

private fun DrawScope.drawPlay(color: Color, s: Float) {
    val p = Path().apply {
        moveTo(s * 0.34f, s * 0.22f)
        lineTo(s * 0.82f, s * 0.5f)
        lineTo(s * 0.34f, s * 0.78f)
        close()
    }
    drawPath(p, color)
}

private fun DrawScope.drawStop(color: Color, s: Float) {
    drawRoundRect(
        color,
        topLeft = Offset(s * 0.3f, s * 0.3f),
        size = Size(s * 0.4f, s * 0.4f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.06f)
    )
}

private fun DrawScope.drawCrosshair(color: Color, s: Float) {
    val c = s / 2
    drawCircle(color, s * 0.3f, Offset(c, c), style = Stroke(s * 0.08f))
    drawCircle(color, s * 0.06f, Offset(c, c))
    val len = s * 0.14f
    drawLine(color, Offset(c, s * 0.02f), Offset(c, s * 0.02f + len), s * 0.07f, StrokeCap.Round)
    drawLine(color, Offset(c, s * 0.98f - len), Offset(c, s * 0.98f), s * 0.07f, StrokeCap.Round)
    drawLine(color, Offset(s * 0.02f, c), Offset(s * 0.02f + len, c), s * 0.07f, StrokeCap.Round)
    drawLine(color, Offset(s * 0.98f - len, c), Offset(s * 0.98f, c), s * 0.07f, StrokeCap.Round)
}

private fun DrawScope.drawSliders(color: Color, s: Float) {
    val ys = listOf(0.28f, 0.5f, 0.72f)
    val xs = listOf(0.35f, 0.65f, 0.45f)
    ys.forEachIndexed { i, y ->
        drawLine(color.copy(alpha = 0.5f), Offset(s * 0.15f, s * y), Offset(s * 0.85f, s * y), s * 0.06f, StrokeCap.Round)
        drawCircle(color, s * 0.1f, Offset(s * xs[i], s * y))
    }
}

private fun DrawScope.drawSatellite(color: Color, s: Float) {
    val c = s / 2
    drawCircle(color, s * 0.2f, Offset(c, c), style = Stroke(s * 0.07f))
    drawCircle(color, s * 0.34f, Offset(c, c), style = Stroke(s * 0.05f))
    drawLine(color, Offset(c, s * 0.02f), Offset(c, s * 0.28f), s * 0.07f, StrokeCap.Round)
}

// ---------------- 通用组件 ----------------

/** 按压缩放的圆形按钮 */
@Composable
fun GlowIconButton(
    glyph: Glyph,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    tint: Color = Palette.Text,
    active: Boolean = false,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = tween(120),
        label = "press"
    )
    Box(
        modifier
            .scale(scale)
            .size(size)
            .clip(CircleShape)
            .background(if (active) Palette.Primary.copy(alpha = 0.22f) else Palette.Surface.copy(alpha = 0.82f))
            .border(1.dp, if (active) Palette.Primary.copy(alpha = 0.6f) else Palette.Line, CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        GlyphIcon(glyph, tint, size * 0.44f)
    }
}

/** 三个点跳动的加载动画 */
@Composable
fun DotsLoading(color: Color = Palette.Primary, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "dots")
    val phase by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "ph"
    )
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(3) { i ->
            val p = ((phase - i * 0.16f) % 1f + 1f) % 1f
            val lift = (sin(p * PI * 2).toFloat()).coerceAtLeast(0f) * 5f
            Box(
                Modifier
                    .size(7.dp)
                    .graphicsLayer { translationY = -lift }
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.35f + lift / 10f))
            )
        }
    }
}

/** 启动动画：脉冲波纹 + 定位针 + 字标 */
@Composable
fun SplashScreen(onFinish: () -> Unit) {
    val t = rememberInfiniteTransition(label = "splash")
    val wave by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(2000, easing = LinearEasing), RepeatMode.Restart),
        label = "wave"
    )
    val fadeIn = remember { Animatable(0f) }
    val pinScale = remember { Animatable(0.6f) }

    LaunchedEffect(Unit) {
        fadeIn.animateTo(1f, tween(600))
        pinScale.animateTo(1f, tween(500, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        delay(900)
        onFinish()
    }

    Box(
        Modifier.fillMaxSize().background(Palette.Bg),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(240.dp)) {
            val c = center
            val base = size.minDimension * 0.42f
            for (i in 0..2) {
                val p = ((wave + i / 3f) % 1f)
                drawCircle(
                    color = Palette.Primary.copy(alpha = (1f - p) * 0.30f * fadeIn.value),
                    radius = base * p,
                    center = c,
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .scale(pinScale.value)
                    .size(62.dp)
                    .graphicsLayer { alpha = fadeIn.value }
            ) {
                GlyphIcon(Glyph.Pin, Palette.Primary, 62.dp)
            }
            Spacer(Modifier.height(26.dp))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = Palette.Text, fontWeight = FontWeight.Bold, letterSpacing = 8.sp)) {
                        append("MOCK")
                    }
                    withStyle(SpanStyle(color = Palette.Primary, fontWeight = FontWeight.Bold, letterSpacing = 8.sp)) {
                        append(" GPS")
                    }
                },
                style = TextStyle(fontSize = 17.sp),
                modifier = Modifier.graphicsLayer { alpha = fadeIn.value }
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "全球定位引擎",
                color = Palette.Muted,
                fontSize = 11.sp,
                letterSpacing = 3.sp,
                modifier = Modifier.graphicsLayer { alpha = fadeIn.value * 0.9f }
            )
        }
    }
}
