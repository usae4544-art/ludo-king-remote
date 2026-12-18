package com.ludoking.remote.pro.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ludoking.remote.pro.BuildConfig
import com.ludoking.remote.pro.model.CharacterStyle
import com.ludoking.remote.pro.model.GameMode
import com.ludoking.remote.pro.model.MatchState
import com.ludoking.remote.pro.model.PeerMediaState
import com.ludoking.remote.pro.model.PlayerColor
import com.ludoking.remote.pro.model.TurnPhase
import com.ludoking.remote.pro.viewmodel.AppUiState
import org.webrtc.EglBase
import org.webrtc.VideoTrack

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GameScreen(
    state: AppUiState,
    localVideoTrack: VideoTrack?,
    remoteVideoTracks: Map<String, VideoTrack>,
    eglBase: EglBase?,
    onDiceClick: (PlayerColor) -> Unit,
    onPawnTap: (PlayerColor, Int) -> Unit,
    onToggleSound: () -> Unit,
    onOpenSettings: () -> Unit,
    onCloseSettings: () -> Unit,
    onOpenPairing: () -> Unit,
    onClosePairing: () -> Unit,
    onCopyCode: () -> Unit,
    onRotateCode: () -> Unit,
    onRestartMatch: () -> Unit,
    onExitHome: () -> Unit,
    onToggleMic: () -> Unit,
    onToggleCam: () -> Unit,
    onFlipCam: () -> Unit,
    onRequestAvPermissions: () -> Unit,
    onOpenChat: () -> Unit,
    onCloseChat: () -> Unit,
    onSendChat: (String) -> Unit,
    formatCode: (String) -> String
) {
    val match = state.match ?: return
    val theme = state.profile.selectedTheme

    var crownTaps by remember { mutableIntStateOf(0) }
    var lastCrownTapAt by remember { mutableLongStateOf(0L) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(theme.bgTop), Color(theme.bgBottom))))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Bar (discreet — no visible remote indicators!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xCC091944))
                        .border(1.5.dp, Color(0x88FACC15), RoundedCornerShape(12.dp))
                        .combinedClickable(
                            onClick = onOpenSettings,
                            onLongClick = onOpenPairing
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = Color.White)
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xCC091944))
                        .border(1.5.dp, Color(0x88FACC15), RoundedCornerShape(50))
                        .combinedClickable(
                            onClick = {
                                val now = System.currentTimeMillis()
                                crownTaps = if (now - lastCrownTapAt < 1200L) crownTaps + 1 else 1
                                lastCrownTapAt = now
                                if (crownTaps >= 3) {
                                    crownTaps = 0
                                    onOpenPairing()
                                }
                            }
                        )
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("👑", fontSize = 16.sp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "LUDO KING",
                        color = Color(0xFFFDE047),
                        fontWeight = FontWeight.Black,
                        fontSize = 15.sp,
                        letterSpacing = 1.sp
                    )
                }

                IconButton(
                    onClick = onToggleSound,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xCC091944))
                        .border(1.5.dp, Color(0x88FACC15), RoundedCornerShape(12.dp))
                ) {
                    Icon(
                        imageVector = if (state.profile.soundEnabled) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                        contentDescription = "Sound",
                        tint = Color(0xFFFDE047)
                    )
                }
            }

            // Top Corner Pods (Red & Green)
            val isOnline = match.mode == GameMode.ONLINE_ROOM
            val onlineMine = if (isOnline) state.onlineUi.myColor else null

            fun trackFor(c: PlayerColor): VideoTrack? {
                if (!isOnline) return null
                if (c == state.onlineUi.myColor) return localVideoTrack
                val pid = state.onlineUi.members.firstOrNull { it.color == c }?.peerId ?: return null
                return remoteVideoTracks[pid]
            }

            fun mediaFor(c: PlayerColor): PeerMediaState {
                if (!isOnline) return PeerMediaState(micOn = true, camOn = false)
                if (c == state.onlineUi.myColor) {
                    return PeerMediaState(state.onlineUi.micEnabled, state.onlineUi.camEnabled)
                }
                return state.onlineUi.peerMedia[c] ?: PeerMediaState(micOn = true, camOn = true)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val mRed = mediaFor(PlayerColor.RED)
                PlayerCornerPod(
                    match = match,
                    color = PlayerColor.RED,
                    alignLeft = true,
                    rollingFace = state.rollingFace,
                    onlineMyColor = onlineMine,
                    isOnlineMode = isOnline,
                    videoTrack = trackFor(PlayerColor.RED),
                    eglBase = eglBase,
                    camOn = mRed.camOn,
                    micOn = mRed.micOn,
                    mirror = isOnline && state.onlineUi.myColor == PlayerColor.RED && state.onlineUi.frontCamera,
                    avatarBitmap = if (match.humanColor == PlayerColor.RED) state.avatarBitmap else null,
                    charStyle = state.profile.characterStyle,
                    onDiceClick = onDiceClick,
                    modifier = Modifier.weight(1f)
                )
                val mGreen = mediaFor(PlayerColor.GREEN)
                PlayerCornerPod(
                    match = match,
                    color = PlayerColor.GREEN,
                    alignLeft = false,
                    rollingFace = state.rollingFace,
                    onlineMyColor = onlineMine,
                    isOnlineMode = isOnline,
                    videoTrack = trackFor(PlayerColor.GREEN),
                    eglBase = eglBase,
                    camOn = mGreen.camOn,
                    micOn = mGreen.micOn,
                    mirror = isOnline && state.onlineUi.myColor == PlayerColor.GREEN && state.onlineUi.frontCamera,
                    avatarBitmap = if (match.humanColor == PlayerColor.GREEN) state.avatarBitmap else null,
                    charStyle = state.profile.characterStyle,
                    onDiceClick = onDiceClick,
                    modifier = Modifier.weight(1f)
                )
            }

            // 15x15 Ludo Board + Floating Speech Bubbles
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                LudoBoardCanvas(
                    match = match,
                    theme = theme,
                    legalMoves = state.legalMoves,
                    animatingPawn = state.animatingPawn,
                    trailPoints = state.trailPoints,
                    returningPawn = state.returningPawn,
                    burst = state.burst,
                    avatarBitmap = state.avatarBitmap,
                    avatarColor = match.humanColor,
                    pawnModel = state.profile.selectedPawnModel,
                    onPawnTapped = onPawnTap,
                    modifier = Modifier.fillMaxWidth()
                )

                if (isOnline) {
                    FloatingChatBubble(
                        bubble = state.onlineUi.activeBubbles[PlayerColor.RED],
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                    )
                    FloatingChatBubble(
                        bubble = state.onlineUi.activeBubbles[PlayerColor.GREEN],
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                    )
                    FloatingChatBubble(
                        bubble = state.onlineUi.activeBubbles[PlayerColor.BLUE],
                        modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                    )
                    FloatingChatBubble(
                        bubble = state.onlineUi.activeBubbles[PlayerColor.YELLOW],
                        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    )
                }
            }

            // Bottom Corner Pods (Blue & Yellow)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val mBlue = mediaFor(PlayerColor.BLUE)
                PlayerCornerPod(
                    match = match,
                    color = PlayerColor.BLUE,
                    alignLeft = true,
                    rollingFace = state.rollingFace,
                    onlineMyColor = onlineMine,
                    isOnlineMode = isOnline,
                    videoTrack = trackFor(PlayerColor.BLUE),
                    eglBase = eglBase,
                    camOn = mBlue.camOn,
                    micOn = mBlue.micOn,
                    mirror = isOnline && state.onlineUi.myColor == PlayerColor.BLUE && state.onlineUi.frontCamera,
                    avatarBitmap = if (match.humanColor == PlayerColor.BLUE) state.avatarBitmap else null,
                    charStyle = state.profile.characterStyle,
                    onDiceClick = onDiceClick,
                    modifier = Modifier.weight(1f)
                )
                val mYellow = mediaFor(PlayerColor.YELLOW)
                PlayerCornerPod(
                    match = match,
                    color = PlayerColor.YELLOW,
                    alignLeft = false,
                    rollingFace = state.rollingFace,
                    onlineMyColor = onlineMine,
                    isOnlineMode = isOnline,
                    videoTrack = trackFor(PlayerColor.YELLOW),
                    eglBase = eglBase,
                    camOn = mYellow.camOn,
                    micOn = mYellow.micOn,
                    mirror = isOnline && state.onlineUi.myColor == PlayerColor.YELLOW && state.onlineUi.frontCamera,
                    avatarBitmap = if (match.humanColor == PlayerColor.YELLOW) state.avatarBitmap else null,
                    charStyle = state.profile.characterStyle,
                    onDiceClick = onDiceClick,
                    modifier = Modifier.weight(1f)
                )
            }

            // Online Camera / Mic / Quick Chat Bar
            if (isOnline) {
                OnlineMediaAndChatStrip(
                    micOn = state.onlineUi.micEnabled,
                    camOn = state.onlineUi.camEnabled,
                    unreadCount = state.onlineUi.unreadChatCount,
                    onToggleMic = {
                        if (!state.onlineUi.hasAvPermissions && !state.onlineUi.micEnabled) {
                            onRequestAvPermissions()
                        } else {
                            onToggleMic()
                        }
                    },
                    onToggleCam = {
                        if (!state.onlineUi.hasAvPermissions && !state.onlineUi.camEnabled) {
                            onRequestAvPermissions()
                        } else {
                            onToggleCam()
                        }
                    },
                    onFlipCam = onFlipCam,
                    onQuickSend = onSendChat,
                    onOpenChat = onOpenChat
                )
            }

            // Bottom Status Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.horizontalGradient(listOf(Color(0xE6061233), Color(0xE60A1E4D)))
                    )
                    .border(1.2.dp, Color(0x55FACC15), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(Color(match.currentColor.primaryHex))
                        .border(1.dp, Color.White, CircleShape)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    match.statusMessage,
                    color = Color(0xFFFEF08A),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    // Normal Settings Dialog
    if (state.showSettingsDialog) {
        var verTaps by remember { mutableIntStateOf(0) }
        var lastVerTap by remember { mutableLongStateOf(0L) }

        AlertDialog(
            onDismissRequest = onCloseSettings,
            containerColor = Color(0xFF0E245C),
            titleContentColor = Color.White,
            title = { Text("Game Settings", fontWeight = FontWeight.Black) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onToggleSound,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E40AF))
                    ) {
                        Text(if (state.profile.soundEnabled) "🔊 Sound: ON" else "🔇 Sound: OFF", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onRestartMatch,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E40AF))
                    ) {
                        Text("🔄 Restart Match", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onExitHome,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB91C1C))
                    ) {
                        Text("🏠 Exit to Lobby", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onCloseSettings,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF334155))
                    ) {
                        Text("Resume Game", fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "Ludo King • v${BuildConfig.VERSION_NAME}",
                        color = Color(0xFF93C5FD),
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {
                                    val now = System.currentTimeMillis()
                                    verTaps = if (now - lastVerTap < 1200L) verTaps + 1 else 1
                                    lastVerTap = now
                                    if (verTaps >= 3) {
                                        verTaps = 0
                                        onOpenPairing()
                                    }
                                }
                            )
                            .padding(top = 4.dp)
                    )
                }
            },
            confirmButton = {}
        )
    }

    // Discreet Secret Pairing Drawer
    if (state.showPairingDialog) {
        val relayLabel = if (state.hostRelayStatus.transports.isNotEmpty()) {
            state.hostRelayStatus.transports.joinToString(" + ")
        } else {
            "Offline LAN Ready"
        }

        AlertDialog(
            onDismissRequest = onClosePairing,
            containerColor = Color(0xFF0A0F1D),
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("📡 Remote Pairing", color = Color(0xFF7DD3FC), fontSize = 15.sp, fontWeight = FontWeight.Black)
                    Text(relayLabel, color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
            },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF020617))
                            .border(1.dp, Color(0xFF334155), RoundedCornerShape(14.dp))
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            formatCode(state.hostPairingCode),
                            color = Color(0xFFFDE047),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 34.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 4.sp
                        )
                    }
                    Text(
                        text = if (state.remotePeerConnected) {
                            "Remote Connected ✓ (${state.remoteTransportLabel})"
                        } else {
                            "Waiting for Phone 2..."
                        },
                        color = if (state.remotePeerConnected) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Phone 2 par Remote Pad kholkar ye 6-digit code daalein. Same Wi-Fi/Hotspot par bina internet bhi chalega.",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onCopyCode,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E40AF))
                        ) {
                            Text("Copy", fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = onRotateCode,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF334155))
                        ) {
                            Text("New Code", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = onClosePairing,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFACC15), contentColor = Color(0xFF1E1B08))
                ) {
                    Text("Hide", fontWeight = FontWeight.Black)
                }
            }
        )
    }

    // In-Game Chat Dialog
    if (match.mode == GameMode.ONLINE_ROOM && state.onlineUi.chatOpen) {
        OnlineChatDialog(
            messages = state.onlineUi.chatMessages,
            myColor = state.onlineUi.myColor,
            onSend = onSendChat,
            onDismiss = onCloseChat
        )
    }

    // Winner Podium Modal + Animated Confetti
    if (match.phase == TurnPhase.FINISHED) {
        VictoryConfettiOverlay()
        val medals = listOf("🥇 1st", "🥈 2nd", "🥉 3rd", "4th")
        AlertDialog(
            onDismissRequest = {},
            containerColor = Color(0xFF0E245C),
            title = {
                val champ = match.winners.firstOrNull()
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (champ != null && champ == match.humanColor) {
                        Character3DAvatar(
                            photoBitmap = state.avatarBitmap,
                            fallbackEmoji = "🏆",
                            style = state.profile.characterStyle,
                            size = 76.dp
                        )
                    } else {
                        Text("🏆", fontSize = 44.sp)
                    }
                    Text("Match Complete!", color = Color(0xFFFACC15), fontWeight = FontWeight.Black)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    match.winners.forEachIndexed { idx, col ->
                        val seat = match.players[col]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x99060E24))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(medals.getOrElse(idx) { "#${idx + 1}" }, color = Color.White, fontWeight = FontWeight.Black, modifier = Modifier.width(62.dp))
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Color(col.primaryHex))
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(seat?.name ?: col.title, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onRestartMatch,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFACC15), contentColor = Color(0xFF1E1B08))
                    ) {
                        Text("Play Again", fontWeight = FontWeight.Black)
                    }
                    Button(
                        onClick = onExitHome,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF334155))
                    ) {
                        Text("Main Menu", fontWeight = FontWeight.Bold)
                    }
                }
            }
        )
    }
}

@Composable
private fun PlayerCornerPod(
    match: MatchState,
    color: PlayerColor,
    alignLeft: Boolean,
    rollingFace: Int?,
    onlineMyColor: PlayerColor?,
    isOnlineMode: Boolean,
    videoTrack: VideoTrack?,
    eglBase: EglBase?,
    camOn: Boolean,
    micOn: Boolean,
    mirror: Boolean,
    avatarBitmap: ImageBitmap?,
    charStyle: CharacterStyle,
    onDiceClick: (PlayerColor) -> Unit,
    modifier: Modifier = Modifier
) {
    val seat = match.players[color] ?: return
    val isTurn = seat.active && match.currentColor == color && match.phase != TurnPhase.FINISHED
    val isAllowedLocal = onlineMyColor == null || onlineMyColor == color
    val canClickDice = isTurn && match.phase == TurnPhase.ROLL && !seat.isAi && isAllowedLocal
    val isRolling = isTurn && match.phase == TurnPhase.ROLLING
    val diceVal = when {
        isRolling -> rollingFace ?: 6
        isTurn -> match.diceValue ?: 6
        else -> 1
    }

    val subText = when {
        !seat.active -> ""
        seat.rank != null -> if (seat.rank == 1) "Winner 👑" else "Rank #${seat.rank}"
        isTurn && match.phase == TurnPhase.ROLL -> when {
            seat.isAi -> "Thinking..."
            !isAllowedLocal -> "Friend's Turn"
            else -> "Tap Dice!"
        }
        isTurn && match.phase == TurnPhase.SELECT -> if (seat.isAi) "Moving..." else if (isAllowedLocal) "Pick Pawn" else "Moving..."
        isTurn -> "Rolling..."
        onlineMyColor == color -> "You"
        else -> if (seat.isAi) "Bot" else "Waiting"
    }

    val podGradient = if (isTurn) {
        Brush.horizontalGradient(
            listOf(Color(color.darkHex).copy(alpha = 0.55f), Color(0xEA0B1D4E))
        )
    } else {
        Brush.horizontalGradient(
            listOf(Color(color.darkHex).copy(alpha = 0.24f), Color(0xD808173E))
        )
    }

    Row(
        modifier = modifier
            .alpha(if (seat.active) 1f else 0.30f)
            .shadow(if (isTurn) 10.dp else 4.dp, RoundedCornerShape(15.dp))
            .clip(RoundedCornerShape(15.dp))
            .background(podGradient)
            .border(
                width = if (isTurn) 2.3.dp else 1.2.dp,
                color = if (isTurn) Color(0xFFFACC15) else Color(0x5594A3B8),
                shape = RoundedCornerShape(15.dp)
            )
            .padding(horizontal = 7.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (!alignLeft) {
            LudoDiceBox(
                color = color,
                value = diceVal,
                rolling = isRolling,
                canRoll = canClickDice,
                onClick = { onDiceClick(color) }
            )
        }

        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isOnlineMode && camOn && videoTrack != null && seat.active) {
                RtcVideoPipBox(
                    color = color,
                    rankText = if (seat.rank != null) "#${seat.rank}" else null,
                    videoTrack = videoTrack,
                    eglBase = eglBase,
                    camOn = true,
                    micOn = micOn,
                    mirror = mirror,
                    showMediaBadges = seat.active
                )
            } else if (avatarBitmap != null && seat.active) {
                Character3DAvatar(
                    photoBitmap = avatarBitmap,
                    fallbackEmoji = charStyle.emoji,
                    style = charStyle,
                    size = 38.dp,
                    animateFloat = false
                )
            } else {
                RtcVideoPipBox(
                    color = color,
                    rankText = if (seat.rank != null) "#${seat.rank}" else null,
                    videoTrack = null,
                    eglBase = null,
                    camOn = false,
                    micOn = micOn,
                    mirror = mirror,
                    showMediaBadges = isOnlineMode && seat.active
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    seat.name,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subText,
                    color = if (isTurn) Color(0xFFFDE047) else Color(0xFFCBD5E1),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }

        if (alignLeft) {
            LudoDiceBox(
                color = color,
                value = diceVal,
                rolling = isRolling,
                canRoll = canClickDice,
                onClick = { onDiceClick(color) }
            )
        }
    }
}
