package com.dsh.mockgps

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 深空 + 冷光，科技感配色 */
object Palette {
    val Bg = Color(0xFF05060A)
    val BgDeep = Color(0xFF02030A)
    val Surface = Color(0xFF0C0F18)
    val Glass = Color(0x16FFFFFF)
    val GlassStrong = Color(0x26FFFFFF)
    val Primary = Color(0xFF5B8CFF)
    val Cyan = Color(0xFF00F5D4)
    val Violet = Color(0xFF7B61FF)
    val Danger = Color(0xFFFF5470)
    val Text = Color(0xFFF4F6FB)
    val Muted = Color(0xFF8A90A8)
    val Line = Color(0x1FFFFFFF)
}

val MonoStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 11.sp,
    letterSpacing = 0.6.sp
)

// ---------------- 液态玻璃 ----------------

/**
 * 参考 liquidClass.js 的视觉语言：
 * 半透明填充 + 双向渐变边框（左上亮、右下暗）+ 外阴影 + 顶部内高光。
 * 用 Compose 原生绘制，不引入 WebView，避免每帧截图导致的卡顿。
 */
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(26.dp),
    tint: Color = Palette.Glass,
    glow: Color = Palette.Primary,
    elevation: Dp = 18.dp
): Modifier = this
    .shadow(
        elevation = elevation,
        shape = shape,
        ambientColor = glow.copy(alpha = 0.35f),
        spotColor = Color.Black.copy(alpha = 0.6f)
    )
    .clip(shape)
    .background(
        Brush.linearGradient(
            colors = listOf(
                tint.copy(alpha = tint.alpha * 1.35f),
                tint.copy(alpha = tint.alpha * 0.55f)
            ),
            start = Offset.Zero,
            end = Offset.Infinite
        )
    )
    .border(
        width = 1.dp,
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.55f),
                Color.White.copy(alpha = 0.10f),
                Color.White.copy(alpha = 0.02f)
            ),
            start = Offset.Zero,
            end = Offset.Infinite
        ),
        shape = shape
    )

/** 玻璃面板：顶部高光条 + 内容 */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(26.dp),
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier
            .liquidGlass(shape)
            .graphicsLayer { }
    ) {
        // 顶部内高光
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.10f), Color.Transparent),
                    startY = 0f,
                    endY = 26.dp.toPx()
                ),
                size = Size(size.width, 26.dp.toPx())
            )
        }
        Box(content = content)
    }
}

// ---------------- 自绘图标 ----------------

enum class Glyph { Pin, Layers, Star, Search, Close, Play, Stop, Crosshair, Sliders, Satellite, Target }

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
            Glyph.Target -> drawCrosshair(color, s)
        }
    }
}

private fun DrawScope.drawPin(color: Color, s: Float) {
    val p = Path().apply {
        moveTo(s * 0.5f, s * 0.96f)
        cubicTo(s * 0.10f, s * 0.52f, s * 0.16f, s * 0.02f, s * 0.5f, s * 0.02f)
        cubicTo(s * 0.84f, s * 0.02f, s * 0.90f, s * 0.52f, s * 0.5f, s * 0.96f)
        close()
    }
    drawPath(p, color)
    drawCircle(Palette.Bg, radius = s * 0.145f, center = Offset(s * 0.5f, s * 0.36f))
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
        drawPath(p, color.copy(alpha = 0.4f + i * 0.28f), style = Stroke(width = s * 0.055f))
    }
}

private fun DrawScope.drawStar(color: Color, s: Float) {
    val c = s / 2
    val r1 = s * 0.44f
    val r2 = s * 0.17f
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
    drawCircle(color, s * 0.27f, Offset(s * 0.42f, s * 0.42f), style = Stroke(s * 0.09f))
    drawLine(color, Offset(s * 0.62f, s * 0.62f), Offset(s * 0.88f, s * 0.88f), s * 0.1f, StrokeCap.Round)
}

private fun DrawScope.drawClose(color: Color, s: Float) {
    drawLine(color, Offset(s * 0.26f, s * 0.26f), Offset(s * 0.74f, s * 0.74f), s * 0.1f, StrokeCap.Round)
    drawLine(color, Offset(s * 0.74f, s * 0.26f), Offset(s * 0.26f, s * 0.74f), s * 0.1f, StrokeCap.Round)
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
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.07f)
    )
}

private fun DrawScope.drawCrosshair(color: Color, s: Float) {
    val c = s / 2
    drawCircle(color, s * 0.29f, Offset(c, c), style = Stroke(s * 0.075f))
    drawCircle(color, s * 0.05f, Offset(c, c))
    val l = s * 0.13f
    drawLine(color, Offset(c, s * 0.02f), Offset(c, s * 0.02f + l), s * 0.07f, StrokeCap.Round)
    drawLine(color, Offset(c, s * 0.98f - l), Offset(c, s * 0.98f), s * 0.07f, StrokeCap.Round)
    drawLine(color, Offset(s * 0.02f, c), Offset(s * 0.02f + l, c), s * 0.07f, StrokeCap.Round)
    drawLine(color, Offset(s * 0.98f - l, c), Offset(s * 0.98f, c), s * 0.07f, StrokeCap.Round)
}

private fun DrawScope.drawSliders(color: Color, s: Float) {
    val ys = listOf(0.28f, 0.5f, 0.72f)
    val xs = listOf(0.35f, 0.65f, 0.45f)
    ys.forEachIndexed { i, y ->
        drawLine(color.copy(alpha = 0.45f), Offset(s * 0.14f, s * y), Offset(s * 0.86f, s * y), s * 0.055f, StrokeCap.Round)
        drawCircle(color, s * 0.095f, Offset(s * xs[i], s * y))
    }
}

private fun DrawScope.drawSatellite(color: Color, s: Float) {
    val c = s / 2
    drawCircle(color, s * 0.19f, Offset(c, c), style = Stroke(s * 0.07f))
    drawCircle(color, s * 0.33f, Offset(c, c), style = Stroke(s * 0.045f))
    drawLine(color, Offset(c, s * 0.02f), Offset(c, s * 0.27f), s * 0.07f, StrokeCap.Round)
}

// ---------------- 交互组件 ----------------

/** 玻璃质感圆形按钮，按压有 3D 下沉 + 光晕 */
@Composable
fun GlassButton(
    glyph: Glyph,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    tint: Color = Palette.Text,
    active: Boolean = false,
    glow: Color = Palette.Primary,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, tween(110), label = "s")
    val tilt by animateFloatAsState(if (pressed) 8f else 0f, tween(140), label = "t")

    Box(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationX = tilt
                cameraDistance = 20f * density
            }
            .shadow(
                elevation = if (active) 14.dp else 8.dp,
                shape = CircleShape,
                ambientColor = if (active) glow.copy(alpha = 0.6f) else Color.Transparent,
                spotColor = Color.Black.copy(alpha = 0.5f)
            )
            .size(size)
            .clip(CircleShape)
            .background(
                if (active) {
                    Brush.radialGradient(
                        listOf(glow.copy(alpha = 0.45f), glow.copy(alpha = 0.16f))
                    )
                } else {
                    Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0.05f))
                    )
                }
            )
            .border(
                1.dp,
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.5f), Color.White.copy(alpha = 0.06f))
                ),
                CircleShape
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        GlyphIcon(glyph, if (active) Color.White else tint, size * 0.42f)
    }
}

/** 三点跳动 */
@Composable
fun DotsLoading(color: Color = Palette.Primary, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "d")
    val phase by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "p"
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
                    .background(color.copy(alpha = 0.4f + lift / 12f))
            )
        }
    }
}

/** HUD 角标：四角 L 形，带扫描线 */
@Composable
fun HudFrame(
    modifier: Modifier = Modifier,
    color: Color = Palette.Cyan,
    scanning: Boolean = true
) {
    val t = rememberInfiniteTransition(label = "hud")
    val sweep by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Reverse),
        label = "sw"
    )
    Canvas(modifier) {
        val len = 18.dp.toPx()
        val stroke = 1.2.dp.toPx()
        val inset = 0f
        // 四角
        listOf(
            Offset(inset, inset) to Offset(1f, 1f),
            Offset(size.width - inset, inset) to Offset(-1f, 1f),
            Offset(inset, size.height - inset) to Offset(1f, -1f),
            Offset(size.width - inset, size.height - inset) to Offset(-1f, -1f)
        ).forEach { (o, dir) ->
            drawLine(color.copy(alpha = 0.55f), o, Offset(o.x + dir.x * len, o.y), stroke, StrokeCap.Round)
            drawLine(color.copy(alpha = 0.55f), o, Offset(o.x, o.y + dir.y * len), stroke, StrokeCap.Round)
        }
        if (scanning) {
            val y = size.height * sweep
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color.Transparent, color.copy(alpha = 0.10f), Color.Transparent),
                    startY = y - 20f,
                    endY = y + 20f
                ),
                size = Size(size.width, 40f),
                topLeft = Offset(0f, y - 20f)
            )
        }
    }
}

/** 目标点位脉冲环 */
@Composable
fun PulseMarker(modifier: Modifier = Modifier, color: Color = Palette.Cyan) {
    val t = rememberInfiniteTransition(label = "pulse")
    val p by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
        label = "pp"
    )
    Canvas(modifier) {
        val r0 = size.minDimension * 0.16f
        for (i in 0..2) {
            val prog = ((p + i / 3f) % 1f)
            drawCircle(
                color = color.copy(alpha = (1f - prog) * 0.5f),
                radius = r0 + size.minDimension * 0.34f * prog,
                style = Stroke(width = 1.5.dp.toPx())
            )
        }
        drawCircle(color.copy(alpha = 0.9f), r0 * 0.34f)
        drawCircle(color.copy(alpha = 0.35f), r0 * 0.7f, style = Stroke(1.dp.toPx()))
    }
}

// ---------------- 启动动画 ----------------

/**
 * 液态玻璃启动页：
 * 圆形图标 + 旋转光带 + 双层脉冲波纹 + 字标。
 * 所有动画都走 graphicsLayer，不触发重组。
 */
@Composable
fun SplashScreen(onFinish: () -> Unit) {
    val t = rememberInfiniteTransition(label = "splash")
    val wave by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
        label = "w"
    )
    val sheen by t.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart),
        label = "sheen"
    )

    val enter = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        enter.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
        glow.animateTo(1f, tween(500))
        delay(900)
        onFinish()
    }

    Box(
        Modifier.fillMaxSize().background(
            Brush.radialGradient(
                colors = listOf(Color(0xFF0B1024), Palette.BgDeep),
                radius = 1400f
            )
        ),
        contentAlignment = Alignment.Center
    ) {
        // 脉冲波纹
        Canvas(Modifier.size(280.dp)) {
            val base = size.minDimension * 0.30f
            for (i in 0..2) {
                val prog = ((wave + i / 3f) % 1f)
                drawCircle(
                    color = Palette.Primary.copy(alpha = (1f - prog) * 0.35f * enter.value),
                    radius = base + size.minDimension * 0.22f * prog,
                    style = Stroke(1.4.dp.toPx())
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .graphicsLayer {
                        val s = 0.75f + 0.25f * enter.value
                        scaleX = s
                        scaleY = s
                        alpha = enter.value
                    }
                    .size(112.dp)
                    .shadow(
                        elevation = 26.dp,
                        shape = CircleShape,
                        ambientColor = Palette.Primary.copy(alpha = 0.7f),
                        spotColor = Palette.Primary
                    )
                    .clip(CircleShape)
            ) {
                Image(
                    painter = painterResource(R.mipmap.ic_launcher_foreground),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                )
                // 液态光泽扫过
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.30f * glow.value),
                                Color.Transparent
                            ),
                            center = center
                        ),
                        radius = size.minDimension / 2,
                        alpha = 0.9f
                    )
                }
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.4f * glow.value),
                        radius = size.minDimension / 2,
                        style = Stroke(1.5.dp.toPx())
                    )
                }
            }

            Spacer(Modifier.height(30.dp))

            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = Palette.Text, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)) {
                        append("MY")
                    }
                    withStyle(SpanStyle(color = Palette.Primary, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)) {
                        append(" DINGWEI")
                    }
                },
                style = TextStyle(fontSize = 18.sp),
                modifier = Modifier.graphicsLayer { alpha = enter.value }
            )

            Spacer(Modifier.height(12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.graphicsLayer { alpha = enter.value * 0.85f }
            ) {
                Box(Modifier.size(4.dp).clip(CircleShape).background(Palette.Cyan))
                Spacer(Modifier.width(7.dp))
                Text(
                    "GLOBAL POSITION ENGINE",
                    color = Palette.Muted,
                    fontSize = 9.5.sp,
                    letterSpacing = 3.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}


/** 上次启动崩溃时显示堆栈，方便定位问题 */
@Composable
fun CrashScreen(text: String, onDismiss: () -> Unit) {
    val scroll = androidx.compose.foundation.rememberScrollState()
    Box(Modifier.fillMaxSize().background(Palette.Bg)) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(20.dp)
        ) {
            Text(
                "上次启动崩溃",
                color = Palette.Danger,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "把下面的内容发给我即可定位",
                color = Palette.Muted,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .liquidGlass(RoundedCornerShape(16.dp), tint = Color(0x0EFFFFFF), elevation = 4.dp)
                    .padding(12.dp)
            ) {
                Text(
                    text,
                    color = Palette.Text.copy(alpha = 0.85f),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.verticalScroll(scroll)
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center) {
                Box(
                    Modifier
                        .liquidGlass(RoundedCornerShape(24.dp), tint = Color(0x1AFFFFFF))
                        .clickable { onDismiss() }
                        .padding(horizontal = 28.dp, vertical = 13.dp)
                ) {
                    Text("清除并继续", color = Palette.Text, fontSize = 14.sp)
                }
            }
        }
    }
}
