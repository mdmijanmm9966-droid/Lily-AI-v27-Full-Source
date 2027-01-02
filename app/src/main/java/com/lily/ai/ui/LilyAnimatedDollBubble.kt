package com.lily.ai.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * লিলি যখন কথা বলবে (isSpeaking = true), তখন বাবলের ডলটির
 * হাত, চোখ ও মুখ জীবন্তভাবে নড়াচড়া করবে।
 */
@Composable
fun LilyAnimatedDollBubble(
    isSpeaking: Boolean,
    modifier: Modifier = Modifier.size(72.dp)
) {
    val infiniteTransition = rememberInfiniteTransition(label = "lily_doll")

    val mouthOpen by infiniteTransition.animateFloat(
        initialValue = 2f,
        targetValue = if (isSpeaking) 10f else 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(180, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "mouth"
    )

    val handWave by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = if (isSpeaking) -14f else 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hand"
    )

    val eyeBlink by infiniteTransition.animateFloat(
        initialValue = 6f,
        targetValue = if (isSpeaking) 4f else 6f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eyes"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // মুখমণ্ডল (Doll Head)
        drawCircle(color = Color(0xFFFFE0BD), radius = w * 0.34f, center = Offset(w * 0.5f, h * 0.45f))

        // চোখ (Blink Animation)
        drawOval(
            color = Color(0xFF1F1B24),
            topLeft = Offset(w * 0.34f, h * 0.36f),
            size = Size(w * 0.08f, eyeBlink)
        )
        drawOval(
            color = Color(0xFF1F1B24),
            topLeft = Offset(w * 0.58f, h * 0.36f),
            size = Size(w * 0.08f, eyeBlink)
        )

        // মুখ (Speaking Animation)
        drawOval(
            color = Color(0xFFE91E63),
            topLeft = Offset(w * 0.43f, h * 0.52f),
            size = Size(w * 0.14f, mouthOpen)
        )

        // বাম ও ডান হাত (Waving Animation when speaking)
        drawCircle(
            color = Color(0xFFFFE0BD),
            radius = w * 0.10f,
            center = Offset(w * 0.16f, h * 0.65f + handWave)
        )
        drawCircle(
            color = Color(0xFFFFE0BD),
            radius = w * 0.10f,
            center = Offset(w * 0.84f, h * 0.65f - handWave)
        )
    }
}
