package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.CompanionAnimationState
import com.example.core.model.CompanionPersona
import com.example.ui.components.Companion3DAvatar
import com.example.ui.components.OfflineAiBanner
import com.example.ui.theme.CoralFlare
import kotlin.math.abs

@Composable
fun LiveCallOverlay(
    persona: CompanionPersona,
    isMicMuted: Boolean,
    lastSpeech: String,
    onToggleMute: () -> Unit,
    onTriggerVoice: () -> Unit,
    onEndCall: () -> Unit,
) {
    BackHandler { onEndCall() }

    val infinite = rememberInfiniteTransition(label = "call_wave")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bar_pulse",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF04070E),
                        persona.accentColor.copy(alpha = 0.14f),
                        Color(0xFF060B15),
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.voice_call_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = persona.accentColor,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = persona.displayName,
                    style = MaterialTheme.typography.displaySmall,
                    color = Color.White,
                )
                Text(
                    text = if (isMicMuted) "Microphone muted" else "Listening • Tap Mic to speak",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFA8B9D1),
                )
                Spacer(modifier = Modifier.height(14.dp))
                OfflineAiBanner()
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Companion3DAvatar(
                    persona = persona,
                    animationState = if (isMicMuted) CompanionAnimationState.IDLE else CompanionAnimationState.LISTEN,
                    modifier = Modifier.size(260.dp),
                )
                Spacer(modifier = Modifier.height(16.dp))
                // Equalizer bars
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.height(44.dp),
                ) {
                    val heights = listOf(0.4f, 0.7f, 1.0f, 0.65f, 0.9f, 0.55f, 0.35f)
                    heights.forEachIndexed { idx, base ->
                        val factor = if (isMicMuted) 0.18f else {
                            (0.35f + abs(phase - (idx * 0.14f)) * 0.65f).coerceIn(0.25f, 1f) * base
                        }
                        Box(
                            modifier = Modifier
                                .width(6.dp)
                                .height((40 * factor).dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(persona.accentColor),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = lastSpeech.ifBlank { persona.greeting },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFDDE8F7),
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isMicMuted) Color(0xFF3A2430) else Color(0xFF1A2840),
                    modifier = Modifier.size(64.dp),
                    onClick = onToggleMute,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isMicMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                            contentDescription = stringResource(R.string.cd_toggle_mute),
                            tint = Color.White,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }

                FloatingActionButton(
                    onClick = onEndCall,
                    containerColor = CoralFlare,
                    contentColor = Color.White,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(72.dp)
                        .testTag("end_call_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.CallEnd,
                        contentDescription = stringResource(R.string.cd_end_call),
                        modifier = Modifier.size(30.dp),
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = persona.accentColor.copy(alpha = 0.24f),
                    modifier = Modifier.size(64.dp),
                    onClick = onTriggerVoice,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = stringResource(R.string.cd_mic_button),
                            tint = persona.accentColor,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
            }
        }
    }
}
