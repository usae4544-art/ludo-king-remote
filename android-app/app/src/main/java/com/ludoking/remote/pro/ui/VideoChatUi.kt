package com.ludoking.remote.pro.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ludoking.remote.pro.model.ActiveChatBubble
import com.ludoking.remote.pro.model.ChatMessage
import com.ludoking.remote.pro.model.PlayerColor
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

@Composable
fun RtcVideoPipBox(
    color: PlayerColor,
    rankText: String?,
    videoTrack: VideoTrack?,
    eglBase: EglBase?,
    camOn: Boolean,
    micOn: Boolean,
    mirror: Boolean,
    showMediaBadges: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(color.primaryHex))
            .border(1.5.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (camOn && videoTrack != null && eglBase != null) {
            key(videoTrack) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceViewRenderer(ctx).apply {
                            init(eglBase.eglBaseContext, null)
                            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                            setZOrderMediaOverlay(false)
                            setEnableHardwareScaler(true)
                        }
                    },
                    update = { view ->
                        view.setMirror(mirror)
                        val old = view.tag as? VideoTrack
                        if (old !== videoTrack) {
                            old?.removeSink(view)
                            videoTrack.addSink(view)
                            view.tag = videoTrack
                        }
                    },
                    onRelease = { view ->
                        (view.tag as? VideoTrack)?.removeSink(view)
                        view.tag = null
                        try {
                            view.release()
                        } catch (_: Throwable) {
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else {
            Text(
                rankText ?: color.title.take(1),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Black
            )
        }

        if (showMediaBadges && !micOn) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(2.dp)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(Color(0xDDDC2626)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MicOff,
                    contentDescription = "Muted",
                    tint = Color.White,
                    modifier = Modifier.size(9.dp)
                )
            }
        } else if (showMediaBadges && !camOn) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(2.dp)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(Color(0xDD334155)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.VideocamOff,
                    contentDescription = "Cam Off",
                    tint = Color.White,
                    modifier = Modifier.size(9.dp)
                )
            }
        }
    }
}

private fun isEmojiReactionText(raw: String): Boolean {
    val t = raw.trim()
    if (t.isEmpty() || t.length > 8) return false
    return !t.any { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' }
}

@Composable
fun FloatingChatBubble(
    bubble: ActiveChatBubble?,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = bubble != null,
        enter = fadeIn() + scaleIn(initialScale = 0.65f),
        exit = fadeOut() + scaleOut(targetScale = 0.85f),
        modifier = modifier
    ) {
        if (bubble != null) {
            if (isEmojiReactionText(bubble.text)) {
                val popAnim = remember(bubble.messageId) { Animatable(0.3f) }
                val floatAnim = remember(bubble.messageId) { Animatable(0f) }
                val wobbleAnim = remember(bubble.messageId) { Animatable(-14f) }

                LaunchedEffect(bubble.messageId) {
                    popAnim.animateTo(1.25f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                    popAnim.animateTo(1f, tween(180))
                }
                LaunchedEffect(bubble.messageId) {
                    floatAnim.animateTo(1f, tween(2100, easing = LinearEasing))
                }
                LaunchedEffect(bubble.messageId) {
                    repeat(5) { idx ->
                        wobbleAnim.animateTo(if (idx % 2 == 0) 14f else -14f, tween(180, easing = FastOutSlowInEasing))
                    }
                    wobbleAnim.animateTo(0f, tween(120))
                }

                val rise = floatAnim.value
                Box(
                    modifier = Modifier.size(90.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // Rising trailing mini reaction sparkles
                    val sparkleOffsets = listOf(-24f to -14f, 22f to -18f, -12f to -30f, 16f to -32f)
                    sparkleOffsets.forEachIndexed { idx, (dx, dy) ->
                        Text(
                            text = bubble.text,
                            fontSize = (18 + (idx % 2) * 4).sp,
                            modifier = Modifier
                                .offset(x = (dx * (0.6f + rise)).dp, y = (dy * (0.5f + rise * 1.4f)).dp)
                                .alpha((1f - rise).coerceIn(0f, 1f))
                        )
                    }
                    // Hero animated reaction emoji + name tag
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = bubble.text,
                            fontSize = 38.sp,
                            modifier = Modifier.graphicsLayer {
                                scaleX = popAnim.value
                                scaleY = popAnim.value
                                rotationZ = wobbleAnim.value
                                translationY = -12f * rise
                            }
                        )
                        Text(
                            text = bubble.senderName,
                            color = Color(bubble.color.lightHex),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xCC0F172A))
                                .border(1.dp, Color(bubble.color.primaryHex), RoundedCornerShape(50))
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xF00F172A))
                        .border(1.5.dp, Color(bubble.color.primaryHex), RoundedCornerShape(14.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${bubble.senderName}: ",
                        color = Color(bubble.color.lightHex),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        bubble.text,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun OnlineMediaAndChatStrip(
    micOn: Boolean,
    camOn: Boolean,
    unreadCount: Int,
    onToggleMic: () -> Unit,
    onToggleCam: () -> Unit,
    onFlipCam: () -> Unit,
    onQuickSend: (String) -> Unit,
    onOpenChat: () -> Unit
) {
    val quickEmojis = listOf("😂", "🔥", "👏", "😮", "🥳", "🎲")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xCC06112E))
            .border(1.dp, Color(0x5538BDF8), RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Mic / Cam / Flip controls
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (micOn) Color(0xFF16A34A) else Color(0xFFDC2626))
                    .clickable { onToggleMic() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (micOn) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                    contentDescription = "Mic Toggle",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (camOn) Color(0xFF2563EB) else Color(0xFF475569))
                    .clickable { onToggleCam() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (camOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                    contentDescription = "Camera Toggle",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            if (camOn) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1E293B))
                        .clickable { onFlipCam() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cameraswitch,
                        contentDescription = "Flip Camera",
                        tint = Color(0xFF7DD3FC),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Quick reaction emojis
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
        ) {
            for (emoji in quickEmojis) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x441E3A8A))
                        .clickable { onQuickSend(emoji) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Text(emoji, fontSize = 15.sp)
                }
            }
        }

        // Open Chat button with unread badge
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF0284C7))
                .clickable { onOpenChat() }
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.ChatBubble,
                    contentDescription = "Chat",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    if (unreadCount > 0) "Chat ($unreadCount)" else "Chat",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
fun OnlineChatDialog(
    messages: List<ChatMessage>,
    myColor: PlayerColor,
    onSend: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val quickPhrases = listOf("Nice!", "Roll 6! 🎲", "Bach gaya 😂", "Oh no!", "GG! 👏")

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFA09142E))
                .border(2.dp, Color(0xFF38BDF8), RoundedCornerShape(20.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("💬 Room Chat", color = Color(0xFFFDE047), fontSize = 16.sp, fontWeight = FontWeight.Black)
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 260.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x88030816))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        Text(
                            "Abhi koi message nahi hai. Doston ko hi bhejein!",
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp
                        )
                    }
                } else {
                    items(messages, key = { it.id }) { m ->
                        val isMine = m.senderColor == myColor
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start
                        ) {
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isMine) Color(0xFF1D4ED8) else Color(0xFF1E293B)
                                    )
                                    .border(1.dp, Color(m.senderColor.primaryHex), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    m.senderName,
                                    color = Color(m.senderColor.lightHex),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(m.text, color = Color.White, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (phrase in quickPhrases) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF1E3A8A))
                            .clickable { onSend(phrase) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(phrase, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= 120) draft = it },
                    placeholder = { Text("Message likhein...", color = Color(0xFF64748B), fontSize = 13.sp) },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        if (draft.isNotBlank()) {
                            onSend(draft)
                            draft = ""
                        }
                    }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF38BDF8),
                        unfocusedBorderColor = Color(0xFF334155),
                        focusedContainerColor = Color(0xFF020617),
                        unfocusedContainerColor = Color(0xFF020617)
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )

                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFACC15))
                        .clickable {
                            if (draft.isNotBlank()) {
                                onSend(draft)
                                draft = ""
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = Color(0xFF1E1B08))
                }
            }
        }
    }
}
