package com.ludoking.remote.pro.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ludoking.remote.pro.model.CharacterStyle

/**
 * Renders a 3D-styled character avatar with floating costume emblem, 3D torso pedestal,
 * glossy rim-light frame, and the user's cropped photo (or fallback emoji) inside.
 */
@Composable
fun Character3DAvatar(
    photoBitmap: ImageBitmap?,
    fallbackEmoji: String,
    style: CharacterStyle,
    size: Dp = 56.dp,
    animateFloat: Boolean = true,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "char_3d")
    val bob by inf.animateFloat(
        initialValue = -1.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(tween(1300), RepeatMode.Reverse),
        label = "char_bob"
    )
    val dy = if (animateFloat) bob.dp else 0.dp
    val headSize = size * 0.68f

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        // 3D Base Shadow & Character Shoulders/Armor Pedestal
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height

            // Ground pedestal shadow
            drawOval(
                color = Color.Black.copy(alpha = 0.42f),
                topLeft = Offset(w * 0.14f, h * 0.84f),
                size = Size(w * 0.72f, h * 0.14f)
            )

            // Stylized 3D character torso/cape
            drawOval(
                brush = Brush.verticalGradient(
                    listOf(Color(style.rimHex), Color(style.bodyHex))
                ),
                topLeft = Offset(w * 0.18f, h * 0.58f),
                size = Size(w * 0.64f, h * 0.34f)
            )
            drawOval(
                color = Color.White.copy(alpha = 0.55f),
                topLeft = Offset(w * 0.18f, h * 0.58f),
                size = Size(w * 0.64f, h * 0.34f),
                style = Stroke(width = 2f)
            )
        }

        // 3D Head Sphere (Photo or Stylized Emoji) + Specular Rim Light
        Column(
            modifier = Modifier.offset(y = dy - (size * 0.06f)),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(headSize)
                    .shadow(8.dp, CircleShape)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(Color.White, Color(style.rimHex), Color(style.bodyHex))
                        )
                    )
                    .border(2.2.dp, Color(style.rimHex), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (photoBitmap != null) {
                    Image(
                        bitmap = photoBitmap,
                        contentDescription = "3D Character Avatar",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                } else {
                    Text(
                        fallbackEmoji,
                        fontSize = (headSize.value * 0.52f).sp
                    )
                }

                // Glossy top-left 3D glass highlight
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cw = this.size.width
                    val ch = this.size.height
                    drawArc(
                        brush = Brush.linearGradient(
                            listOf(Color.White.copy(alpha = 0.48f), Color.Transparent)
                        ),
                        startAngle = 200f,
                        sweepAngle = 110f,
                        useCenter = false,
                        topLeft = Offset(cw * 0.08f, ch * 0.08f),
                        size = Size(cw * 0.84f, ch * 0.45f),
                        style = Stroke(width = 3f)
                    )
                }
            }
            Spacer(Modifier.height(size * 0.08f))
        }

        // Floating 3D Costume Badge / Crown on Top
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = dy - 3.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xCC061230))
                .border(1.dp, Color(style.rimHex), RoundedCornerShape(50))
                .padding(horizontal = 4.dp, vertical = 1.dp)
        ) {
            Text(style.emoji, fontSize = (size.value * 0.22f).sp)
        }
    }
}
