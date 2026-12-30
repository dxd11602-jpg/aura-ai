package com.aura.ai.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.ai.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Full-screen voice mode: a living orb that listens, thinks and speaks. */
@Composable
fun VoiceScreen(session: VoiceSession, onClose: () -> Unit, onUpgrade: () -> Unit = {}) {
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().clickable(enabled = false) {}) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Orb(session.phase, session.level)
            }
            val status = when {
                session.error.isNotEmpty() -> session.error
                session.muted && session.phase == VoicePhase.LISTENING -> stringResource(R.string.voice_muted)
                session.phase == VoicePhase.LISTENING -> stringResource(R.string.voice_listening)
                session.phase == VoicePhase.THINKING -> stringResource(R.string.voice_thinking)
                else -> stringResource(R.string.voice_speaking)
            }
            Text(status, color = if (session.error.isNotEmpty()) Color(0xFFFF8A80) else Color(0xFF9AA4B2), fontSize = 14.sp,
                textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp))
            if (session.error.contains("Plan limit reached")) {
                Button(onClick = onUpgrade) { Text(stringResource(R.string.pw_upgrade_btn)) }
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 12.dp).height(120.dp),
                contentAlignment = Alignment.TopCenter) {
                Text(session.caption, color = Color.White, fontSize = 19.sp, lineHeight = 27.sp, textAlign = TextAlign.Center,
                    maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.padding(bottom = 28.dp), horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically) {
                RoundButton(Color.White, onClose) { Text("✕", color = Color.Black, fontSize = 24.sp) }
                RoundButton(if (session.muted) Color(0xFF5A2B2B) else Color(0xFF2E2E2E), { session.toggleMute() }) {
                    Text(if (session.muted) "🔇" else "🎙", fontSize = 24.sp)
                }
            }
        }
    }
}

@Composable
private fun RoundButton(color: Color, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.size(64.dp).clip(CircleShape).background(color).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        content()
    }
}

@Composable
internal fun Orb(phase: VoicePhase, level: Float, diameter: Dp = 340.dp) {
    val reduced = rememberReducedMotion()
    val infinite = rememberInfiniteTransition(label = "orb")
    val driftAnim by infinite.animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "drift")
    val breatheAnim by infinite.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe")
    val drift = if (reduced) 0.25f else driftAnim
    val breathe = if (reduced) 0.5f else breatheAnim
    val target = when (phase) {
        VoicePhase.LISTENING -> 0.02f + level * 0.16f
        VoicePhase.SPEAKING -> 0.03f + level * 0.22f
        VoicePhase.THINKING -> 0.01f + breathe * 0.06f
    }
    val grow by animateFloatAsState(target, tween(140), label = "grow")
    val speed = if (phase == VoicePhase.THINKING) 2.2f else 1f
    Canvas(Modifier.size(diameter)) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.minDimension / 2 * 0.78f * (1f + grow)
        drawCircle(
            brush = Brush.verticalGradient(
                0f to Color(0xFF3D76EE), 0.42f to Color(0xFF6F9AF5), 0.62f to Color(0xFFEFF3FF), 1f to Color(0xFFB4C7FF),
                startY = c.y - r, endY = c.y + r,
            ),
            radius = r, center = c,
        )
        val circle = Path().apply { addOval(Rect(c, r)) }
        clipPath(circle) {
            for (k in 0..2) {
                val ph = ((drift * speed + k / 3f) % 1f) * 2f * PI.toFloat()
                val x = c.x + cos(ph) * r * 0.45f
                val y = c.y + (k - 1) * r * 0.5f + sin(ph * 2f) * r * 0.08f
                val w = r * 1.5f
                val h = r * 0.65f
                drawOval(
                    brush = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.8f), Color.Transparent), center = Offset(x, y), radius = w * 0.5f),
                    topLeft = Offset(x - w / 2, y - h / 2),
                    size = Size(w, h),
                )
            }
        }
    }
}

/** The small blue orb used as the app's logo. */
@Composable
internal fun OrbLogo(size: Dp) {
    Canvas(Modifier.size(size)) {
        drawCircle(
            brush = Brush.verticalGradient(
                0f to Color(0xFF3D76EE), 0.5f to Color(0xFF8FB0FF), 1f to Color(0xFFEFF3FF),
            ),
            radius = this.size.minDimension / 2,
        )
    }
}

/** Three softly bouncing dots shown while the AI is thinking. */
@Composable
internal fun TypingDots() {
    val reduced = rememberReducedMotion()
    val t = rememberInfiniteTransition(label = "dots")
    val thinking = androidx.compose.ui.res.stringResource(com.aura.ai.R.string.thinking)
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics { contentDescription = thinking }) {
        for (i in 0..2) {
            val animated by t.animateFloat(
                0.3f, 1f,
                infiniteRepeatable(tween(500, easing = FastOutSlowInEasing), RepeatMode.Reverse, initialStartOffset = StartOffset(i * 160)),
                label = "dot$i",
            )
            val a = if (reduced) 0.8f else animated
            Box(
                Modifier.size(8.dp)
                    .graphicsLayer { alpha = a; scaleX = 0.6f + 0.4f * a; scaleY = 0.6f + 0.4f * a }
                    .background(Color(0xFF7AB0FF), CircleShape),
            )
        }
    }
}
