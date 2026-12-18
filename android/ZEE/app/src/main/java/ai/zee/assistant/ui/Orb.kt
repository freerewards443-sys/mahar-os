package ai.zee.assistant.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import ai.zee.assistant.voice.OrbState
import kotlin.math.cos
import kotlin.math.sin

val ZeeCyan = Color(0xFF22D3EE)
val ZeeBlue = Color(0xFF2563EB)
val ZeeNavy = Color(0xFF020617)
val ZeePanel = Color(0xFF0B1E3A)

/**
 * ZEE holographic orb — animated central identity (theme screenshot):
 * glowing cyan/blue sphere, rotating rings, orbiting particles,
 * state-driven pulse (idle slow, listening fast, thinking spin, speaking wave).
 */
@Composable
fun ZeeOrb(state: OrbState, amplitude: Float, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "orb")
    val rotation by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(
            tween(if (state == OrbState.THINKING) 1800 else 9000, easing = LinearEasing),
            RepeatMode.Restart
        ), label = "rotation"
    )
    val pulse by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(
                when (state) {
                    OrbState.LISTENING -> 500
                    OrbState.SPEAKING -> 650
                    OrbState.THINKING -> 900
                    OrbState.IDLE -> 2200
                }, easing = LinearEasing
            ),
            RepeatMode.Reverse
        ), label = "pulse"
    )

    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val base = size.minDimension / 2f
        val ampBoost = if (state == OrbState.LISTENING || state == OrbState.SPEAKING)
            amplitude * base * 0.10f else 0f
        val coreR = base * (0.52f + pulse * 0.05f) + ampBoost

        // Outer glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(ZeeCyan.copy(alpha = 0.35f), Color.Transparent),
                center = center, radius = base
            ),
            radius = base, center = center
        )
        // Core sphere
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFE0FAFF), ZeeCyan, ZeeBlue, Color(0xFF0B1E3A)
                ),
                center = Offset(center.x - coreR * 0.35f, center.y - coreR * 0.35f),
                radius = coreR * 1.6f
            ),
            radius = coreR, center = center
        )
        // Inner dark swirl (holographic depth)
        drawArc(
            color = Color(0xFF020617).copy(alpha = 0.55f),
            startAngle = rotation, sweepAngle = 130f, useCenter = false,
            topLeft = Offset(center.x - coreR * 0.78f, center.y - coreR * 0.78f),
            size = Size(coreR * 1.56f, coreR * 1.56f),
            style = Stroke(width = coreR * 0.30f, cap = StrokeCap.Round)
        )
        // Bright rim arcs
        drawArc(
            color = ZeeCyan, startAngle = rotation * 1.0f, sweepAngle = 150f, useCenter = false,
            topLeft = Offset(center.x - coreR, center.y - coreR),
            size = Size(coreR * 2f, coreR * 2f),
            style = Stroke(width = base * 0.035f, cap = StrokeCap.Round)
        )
        drawArc(
            color = ZeeBlue, startAngle = rotation + 190f, sweepAngle = 120f, useCenter = false,
            topLeft = Offset(center.x - coreR * 1.12f, center.y - coreR * 1.12f),
            size = Size(coreR * 2.24f, coreR * 2.24f),
            style = Stroke(width = base * 0.025f, cap = StrokeCap.Round)
        )
        // Orbit ring (tilted ellipse feel via scaled arc)
        drawArc(
            color = ZeeCyan.copy(alpha = 0.45f),
            startAngle = -rotation * 0.6f, sweepAngle = 300f, useCenter = false,
            topLeft = Offset(center.x - base * 0.92f, center.y - base * 0.38f),
            size = Size(base * 1.84f, base * 0.76f),
            style = Stroke(width = base * 0.014f, cap = StrokeCap.Round)
        )
        // Particles
        for (i in 0 until 14) {
            val angle = Math.toRadians((rotation * (0.5f + i * 0.03f) + i * 25.7f).toDouble())
            val orbitR = base * (0.78f + (i % 4) * 0.06f)
            val px = center.x + (cos(angle) * orbitR).toFloat()
            val py = center.y + (sin(angle) * orbitR * 0.92f).toFloat()
            drawCircle(
                color = if (i % 3 == 0) Color.White else ZeeCyan,
                radius = base * (0.012f + (i % 3) * 0.006f),
                center = Offset(px, py),
                alpha = 0.55f + pulse * 0.45f
            )
        }
        // Highlight
        drawCircle(
            color = Color.White.copy(alpha = 0.85f),
            radius = coreR * 0.13f,
            center = Offset(center.x - coreR * 0.38f, center.y - coreR * 0.42f)
        )
    }
}

/** Voice waveform bars — listening/speaking visualization. */
@Composable
fun Waveform(state: OrbState, amplitude: Float, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "wave")
    val phase by transition.animateFloat(
        initialValue = 0f, targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            tween(if (state == OrbState.IDLE) 2400 else 700, easing = LinearEasing),
            RepeatMode.Restart
        ), label = "phase"
    )
    Canvas(modifier = modifier) {
        val bars = 36
        val barW = size.width / (bars * 1.7f)
        val gap = size.width / bars
        val midY = size.height / 2f
        val energy = when (state) {
            OrbState.IDLE -> 0.12f
            OrbState.THINKING -> 0.35f
            OrbState.LISTENING -> 0.35f + amplitude * 0.65f
            OrbState.SPEAKING -> 0.55f + amplitude * 0.3f
        }
        for (i in 0 until bars) {
            val wave = (sin(phase + i * 0.55f) * 0.5f + 0.5f)
            val h = (size.height * 0.12f) + wave * size.height * 0.8f * energy
            val x = i * gap + gap / 2f
            drawLine(
                color = if (i % 5 == 0) ZeeBlue else ZeeCyan,
                start = Offset(x, midY - h / 2f),
                end = Offset(x, midY + h / 2f),
                strokeWidth = barW,
                cap = StrokeCap.Round,
                alpha = 0.45f + wave * 0.55f
            )
        }
    }
}
