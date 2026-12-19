package org.cqutosp.hydros.ui

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp
import org.cqutosp.hydros.ui.components.*
import kotlin.math.*

// Inspired by Kyant0/AndroidLiquidGlass (Backdrop): blur the recorded layer before lensing.
// One smooth union supplies both the coverage and the surface normal, including at the neck.
private const val glassProgram = """
uniform shader scene;
uniform float2 extent;
uniform float2 shift;
uniform float unitPx;
uniform float night;
uniform float press;
uniform float3 accent;
float2 distances(float2 p) {
    float2 q = p - float2(extent.x - 44.0, extent.y * 0.5);
    float tab = length(float2(q.x - clamp(q.x, 86.0 - extent.x, -66.0), q.y)) - 26.0;
    return float2(tab, length(q - shift) - 26.0 - press * 1.1);
}
float surface(float2 p) {
    float2 d = distances(p);
    float k = 0.01 + 19.99 * smoothstep(0.0, 10.0, -shift.x);
    float h = max(k - abs(d.x - d.y), 0.0);
    return min(d.x,d.y) - h*h/(4.0*k);
}
half4 main(float2 coord) {
    float2 p = coord / unitPx;
    float sd = surface(p);
    if (sd > 12.0) return half4(0.0);
    float2 a = float2(0.5,0.0);
    float2 g = float2(surface(p+a)-surface(p-a),surface(p+a.yx)-surface(p-a.yx));
    float2 n = g / max(length(g),0.001);
    float depth = max(-sd,0.0);
    float bevel = 1.0 - smoothstep(0.0,10.0,depth);
    float2 uv = coord - n * (bevel*bevel*8.0*unitPx);
    // AGSL inputs and outputs are premultiplied. Keep missing backdrop pixels
    // transparent instead of turning the empty portion into opaque black.
    float4 sampleColor = float4(scene.eval(uv));
    float3 bg = sampleColor.rgb / max(sampleColor.a, 0.0001);
    float2 d = distances(p);
    float ball = smoothstep(-8.0,10.0,d.x-d.y);
    float3 frost = mix(float3(0.99),float3(0.085,0.09,0.11),night);
    float tint = 0.15 + 0.08*night;
    float opacity = tint + (1.0-tint)*sampleColor.a;
    float3 base = mix(bg,frost,tint/opacity);
    base = mix(base,accent,ball*(0.035+0.04*press));
    float light = dot(n,float2(-0.56,-0.828));
    float rim = 1.0-smoothstep(0.0,1.5,depth);
    base += float3((0.12+0.31*light*light)*rim + bevel*(0.075*light-0.012));
    opacity = mix(opacity,1.0,rim*0.52);
    float coverage = 1.0-smoothstep(-0.65,0.65,sd*unitPx);
    float shade = 0.042*exp(-max(sd,0.0)*0.86)*(1.0-coverage);
    float alpha = opacity*coverage;
    return half4(half3(clamp(base,0.0,1.0)*alpha),half(alpha+shade));
}
"""

@Composable
internal fun FusedDock(modifier: Modifier, backdrop: LiquidBackdropState?, dark: Boolean,
                       brand: Color, dx: Float, dy: Float, pressure: Float) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    val frame = modifier.requiredHeight(88.dp).onGloballyPositioned { origin = it.positionInWindow() }
    if (Build.VERSION.SDK_INT >= 33) {
        val shader = remember { runCatching { android.graphics.RuntimeShader(glassProgram) }.getOrNull() }
        if (shader != null) {
            Canvas(frame.graphicsLayer {
                shader.setFloatUniform("extent", size.width / density, size.height / density)
                shader.setFloatUniform("shift", dx / density, dy / density)
                shader.setFloatUniform("unitPx", density)
                shader.setFloatUniform("night", if (dark) 1f else 0f)
                shader.setFloatUniform("press", pressure)
                shader.setFloatUniform("accent", brand.red, brand.green, brand.blue)
                val blur = android.graphics.RenderEffect.createBlurEffect(8.dp.toPx(),8.dp.toPx(),android.graphics.Shader.TileMode.CLAMP)
                renderEffect = android.graphics.RenderEffect.createChainEffect(
                    android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "scene"), blur).asComposeRenderEffect()
            }) {
                drawLiquidBackdrop(backdrop, origin, capsulePath(size.width, size.height))
            }
            return
        }
    }
    // Android 12: sample the same distance field along vertical slices.
    val shape = remember { Path() }
    Canvas(frame.drawWithContent {
        val x0 = size.width - 44.dp.toPx()
        val mid = center.y
        val ball = Offset(x0+dx, mid+dy)
        shape.reset()
        val blend = (-dx / 10.dp.toPx()).coerceIn(0f,1f)
        val k = 20.dp.toPx() * blend * blend * (3f - 2f * blend)
        if (k < 0.1f) {
            val r = 26.dp.toPx()
            shape.addRoundRect(RoundRect(16.dp.toPx(),mid-r,x0-40.dp.toPx(),mid+r,CornerRadius(r)))
            shape.addOval(Rect(ball,(26f+pressure*1.1f).dp.toPx()))
        } else {
        val lower = ArrayList<Offset>()
        fun end() {
            if (lower.isEmpty()) return
            for (i in lower.indices.reversed()) shape.lineTo(lower[i].x, lower[i].y)
            shape.close()
            lower.clear()
        }
        for (i in 0..size.width.toInt()) {
            val x = i.toFloat()
            val ax = x - x.coerceIn(42.dp.toPx(),max(42.dp.toPx(),x0-66.dp.toPx()))
            fun field(y: Float): Float {
                val a = hypot(ax,y-mid) - 26.dp.toPx()
                val b = hypot(x-ball.x,y-ball.y) - (26f+pressure*1.1f).dp.toPx()
                val h = max(0f,k-abs(a-b))
                return min(a,b)-h*h/(4f*k)
            }
            val seed = if (field(mid)<field(ball.y)) mid else ball.y
            if (field(seed)>0f) { end(); continue }
            fun edge(outside: Float): Float {
                var lo=seed
                var hi=outside
                repeat(9) {
                    val y=(lo+hi)*0.5f
                    if (field(y)>0f) hi=y else lo=y
                }
                return lo
            }
            val top=edge(0f)
            if (lower.isEmpty()) shape.moveTo(x,top) else shape.lineTo(x,top)
            lower.add(Offset(x,edge(size.height)))
        }
        end()
        }
        clipPath(shape) {
            this@drawWithContent.drawContent()
            val frost = if (dark) Color(0xff17191c) else Color.White
            // Keep labels readable when the emulator renders blur as a no-op.
            drawRect(Brush.verticalGradient(listOf(
                Color.Transparent, frost.copy(alpha = 0.62f), frost.copy(alpha = 0.62f), Color.Transparent
            ), mid-26.dp.toPx(), mid+26.dp.toPx()), size = androidx.compose.ui.geometry.Size(x0-40.dp.toPx(), size.height))
            drawPath(shape, Brush.radialGradient(listOf(
                lerp(frost,brand,0.14f).copy(alpha=0.26f),
                frost.copy(alpha=0.26f), frost.copy(alpha=if (dark) 0.30f else 0.21f)
            ), ball, 37.dp.toPx()))
            drawPath(shape, Brush.verticalGradient(listOf(Color.White.copy(alpha=0.27f),
                Color.Transparent, Color.Black.copy(alpha=0.045f)), mid-26.dp.toPx(),mid+26.dp.toPx()),
                style=Stroke(4.dp.toPx()))
        }
        drawPath(shape,Brush.linearGradient(listOf(Color.White.copy(alpha=0.75f),
            Color.White.copy(alpha=0.22f),Color.White.copy(alpha=0.62f))),
            style=Stroke(0.75.dp.toPx()))
    }.blur(8.dp)) {
        drawRect((if (dark) Color(0xff19191d) else Color(0xfff1f2f6)).copy(alpha = 0.32f))
        drawLiquidBackdrop(backdrop, origin, capsulePath(size.width,size.height))
    }
}
