package com.example.dhanno.avatar

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dhanno.core.EmotionType
import com.example.dhanno.engines.VoiceSessionState

enum class AvatarStyle(
    val label: String,
    val primaryGlow: Color,
    val secondaryGlow: Color,
) {
    CYAN_HOLO("Aura Cyan", Color(0xFF38BDF8), Color(0xFFF59E0B)),
    WARM_GOLD("Warm Gold", Color(0xFFF59E0B), Color(0xFF2DD4BF)),
    COSMIC_VIOLET("Cosmic Violet", Color(0xFFA78BFA), Color(0xFF38BDF8)),
}

/**
 * Animated holographic feminine AI companion avatar for DHANNO AI.
 * Reacts smoothly to [VoiceSessionState] and [EmotionType] with user-selectable [AvatarStyle].
 */
@Composable
fun HolographicAvatar(
    voiceState: VoiceSessionState,
    emotion: EmotionType,
    style: AvatarStyle = AvatarStyle.CYAN_HOLO,
    size: Dp = 156.dp,
    showCaption: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "holo_avatar")
    val pulseSpeed = when (voiceState) {
        VoiceSessionState.SPEAKING -> 650
        VoiceSessionState.LISTENING -> 900
        VoiceSessionState.PROCESSING -> 1100
        else -> 2200
    }
    val pulseScale by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = if (voiceState == VoiceSessionState.SPEAKING) 1.07f else 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(pulseSpeed, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (voiceState == VoiceSessionState.PROCESSING) 4000 else 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "rotation",
    )

    val emotionAccent = when (emotion) {
        EmotionType.HAPPINESS, EmotionType.ENCOURAGEMENT -> Color(0xFF34D399)
        EmotionType.AFFECTION -> Color(0xFFF472B6)
        EmotionType.CONCERN -> Color(0xFFFBBF24)
        EmotionType.HUMOR -> Color(0xFF38BDF8)
        EmotionType.MILD_ANNOYANCE -> Color(0xFFFB7185)
        EmotionType.NEUTRAL -> style.primaryGlow
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(size),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = pulseScale
                        scaleY = pulseScale
                        rotationZ = rotation
                    },
            ) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(
                            style.primaryGlow.copy(alpha = 0.8f),
                            emotionAccent.copy(alpha = 0.25f),
                            style.secondaryGlow.copy(alpha = 0.75f),
                            style.primaryGlow.copy(alpha = 0.8f),
                        ),
                    ),
                    style = Stroke(width = 6f),
                )
                drawCircle(
                    color = emotionAccent.copy(alpha = if (voiceState == VoiceSessionState.SPEAKING) 0.35f else 0.14f),
                    radius = this.size.minDimension * 0.44f,
                )
                // Floating holographic particles orbiting the aura ring
                val particleRadiusBase = this.size.minDimension * 0.49f
                for (i in 0 until 10) {
                    val angleRad = Math.toRadians((i * 36.0) + (if (i % 2 == 0) 0.0 else 14.0))
                    val orbitOffset = if (i % 2 == 0) 0f else -this.size.minDimension * 0.055f
                    val r = particleRadiusBase + orbitOffset
                    val px = center.x + (kotlin.math.cos(angleRad) * r).toFloat()
                    val py = center.y + (kotlin.math.sin(angleRad) * r).toFloat()
                    drawCircle(
                        color = (if (i % 2 == 0) style.primaryGlow else style.secondaryGlow)
                            .copy(alpha = if (voiceState == VoiceSessionState.SPEAKING) 0.9f else 0.6f),
                        radius = if (i % 3 == 0) 4.5f else 3f,
                        center = androidx.compose.ui.geometry.Offset(px, py),
                    )
                }
            }

            Image(
                painter = painterResource(id = R.drawable.img_dhanno_holo_avatar_1797864371449),
                contentDescription = "DHANNO holographic AI companion avatar (${voiceState.name}, ${emotion.hindiLabel})",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size * 0.84f)
                    .clip(CircleShape)
                    .border(
                        width = 2.dp,
                        brush = Brush.linearGradient(listOf(style.primaryGlow, style.secondaryGlow)),
                        shape = CircleShape,
                    ),
            )
        }

        if (showCaption) {
            Spacer(Modifier.height(6.dp))
            val stateHindi = when (voiceState) {
                VoiceSessionState.IDLE -> "तैयार (Ready)"
                VoiceSessionState.LISTENING -> "सुन रही हूँ (Listening)"
                VoiceSessionState.PROCESSING -> "सोच रही हूँ (Thinking)"
                VoiceSessionState.SPEAKING -> "बोल रही हूँ (Speaking)"
                VoiceSessionState.INTERRUPTED -> "रोका गया (Interrupted)"
            }
            Text(
                text = "धन्नो • $stateHindi • ${emotion.hindiLabel}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = emotionAccent,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}
