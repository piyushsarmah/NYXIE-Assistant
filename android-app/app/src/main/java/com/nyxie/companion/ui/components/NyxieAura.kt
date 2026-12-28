package com.nyxie.companion.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyxie.companion.model.NyxieState
import com.nyxie.companion.model.NyxieThemeSpec
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun NyxieAura(
    state: NyxieState,
    theme: NyxieThemeSpec,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "nyxie_aura")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    NyxieState.PROCESSING, NyxieState.EXECUTING -> 1200
                    NyxieState.LISTENING, NyxieState.SPEAKING -> 1800
                    else -> 4200
                },
                easing = LinearEasing,
            )
        ),
        label = "phase",
    )

    val stateColor = when (state) {
        NyxieState.DISCONNECTED -> Color(0xFFEF4444)
        NyxieState.CONFIRMATION_REQUIRED -> Color(0xFFF59E0B)
        NyxieState.LISTENING -> Color(0xFF34D399)
        NyxieState.PROCESSING, NyxieState.EXECUTING -> theme.primary
        NyxieState.SPEAKING -> theme.secondary
        NyxieState.IDLE -> theme.primary
    }

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp)
        ) {
            val w = size.width
            val h = size.height
            val midY = h / 2f

            // Ambient radial glow behind the waveform ribbon
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(stateColor.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(w / 2f, midY),
                    radius = w * 0.45f,
                ),
                radius = w * 0.45f,
                center = Offset(w / 2f, midY),
            )

            // Dual harmonic NYXIE ribbons
            val amp = when (state) {
                NyxieState.LISTENING, NyxieState.SPEAKING -> h * 0.30f
                NyxieState.PROCESSING, NyxieState.EXECUTING -> h * 0.22f
                NyxieState.DISCONNECTED -> h * 0.03f
                else -> h * 0.12f
            }

            listOf(1f to stateColor, -0.7f to theme.secondary.copy(alpha = 0.75f)).forEach { (mult, col) ->
                val p = Path()
                val steps = 64
                for (i in 0..steps) {
                    val t = i / steps.toFloat()
                    val x = t * w
                    val envelope = sin(t * PI).toFloat()
                    val y = midY + sin(t * 10f + phase * mult) * amp * envelope
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                drawPath(p, color = col, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        Text(
            text = "NYXIE • ${state.label.uppercase()}",
            color = stateColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.8.sp,
        )
    }
}
