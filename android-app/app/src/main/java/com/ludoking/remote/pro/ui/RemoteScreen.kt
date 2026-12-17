package com.ludoking.remote.pro.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ludoking.remote.pro.model.BoardTheme
import com.ludoking.remote.pro.model.PlayerColor
import com.ludoking.remote.pro.model.TurnPhase
import com.ludoking.remote.pro.network.MatchJsonCodec
import com.ludoking.remote.pro.viewmodel.RemoteUiState

private val REMOTE_SQUARES_ORDER = listOf(
    PlayerColor.RED,
    PlayerColor.GREEN,
    PlayerColor.BLUE,
    PlayerColor.YELLOW
)

@Composable
fun RemoteScreen(
    state: RemoteUiState,
    theme: BoardTheme,
    onBack: () -> Unit,
    onCodeChanged: (String) -> Unit,
    onConnect: (String?) -> Unit,
    onDisconnect: () -> Unit,
    onToggleColorFilter: (PlayerColor) -> Unit,
    onClearColorFilter: () -> Unit,
    onToggleMapExpanded: () -> Unit,
    onSendDice: (Int) -> Unit,
    formatCode: (String) -> String
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF131B2E), Color(0xFF070A12), Color(0xFF030509)))
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        if (!state.connected) {
            RemotePairView(
                state = state,
                onBack = onBack,
                onCodeChanged = onCodeChanged,
                onConnect = onConnect,
                formatCode = formatCode
            )
        } else {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn() + scaleIn(
                    initialScale = 0.92f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
                )
            ) {
                RemoteControllerPadView(
                    state = state,
                    theme = theme,
                    onDisconnect = onDisconnect,
                    onToggleColorFilter = onToggleColorFilter,
                    onClearColorFilter = onClearColorFilter,
                    onToggleMapExpanded = onToggleMapExpanded,
                    onSendDice = onSendDice
                )
            }
        }
    }
}

@Composable
private fun RemotePairView(
    state: RemoteUiState,
    onBack: () -> Unit,
    onCodeChanged: (String) -> Unit,
    onConnect: (String?) -> Unit,
    formatCode: (String) -> String
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = onBack, shape = RoundedCornerShape(10.dp)) {
                Text("← Back", color = Color.White, fontWeight = FontWeight.Bold)
            }
            Text(
                "PHONE 2 REMOTE",
                color = Color(0xFF38BDF8),
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.2.sp
            )
        }

        Spacer(Modifier.weight(1f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xE60F172A))
                .border(1.dp, Color(0x4494A3B8), RoundedCornerShape(22.dp))
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ConnectRadarAnimation(
                connecting = state.connecting,
                connected = state.connected,
                accentColor = Color(0xFF38BDF8),
                size = 86.dp
            )

            Text(
                if (state.connecting) "Pairing with Phone 1..." else "Remote Controller",
                color = Color.White,
                fontSize = 21.sp,
                fontWeight = FontWeight.Black
            )
            Text(
                "Phone 1 par dikh raha 6-digit Pairing Code daalein.\nSame Wi-Fi / Hotspot (Offline) aur Internet dono par chalta hai.",
                color = Color(0xFF94A3B8),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                lineHeight = 17.sp
            )

            OutlinedTextField(
                value = state.inputCode,
                onValueChange = onCodeChanged,
                singleLine = true,
                placeholder = {
                    Text(
                        "492817",
                        color = Color(0xFF475569),
                        fontSize = 26.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 6.sp,
                    textAlign = TextAlign.Center
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { onConnect(null) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF38BDF8),
                    unfocusedBorderColor = Color(0xFF334155),
                    focusedContainerColor = Color(0xFF020617),
                    unfocusedContainerColor = Color(0xFF020617)
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(0.84f)
            )

            if (state.recentCode.length == 6) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x330E7490))
                        .border(1.dp, Color(0x8838BDF8), RoundedCornerShape(10.dp))
                        .clickable { onConnect(state.recentCode) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        "Last Code: ${formatCode(state.recentCode)} (Tap to Connect)",
                        color = Color(0xFFBAE6FD),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (state.errorMsg.isNotEmpty()) {
                Text(
                    state.errorMsg,
                    color = Color(0xFFF87171),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
            }

            Button(
                onClick = { onConnect(null) },
                enabled = !state.connecting,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF38BDF8),
                    contentColor = Color(0xFF031524)
                ),
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .height(50.dp)
            ) {
                Text(
                    if (state.connecting) "Searching & Connecting..." else "Connect",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }

        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun RemoteControllerPadView(
    state: RemoteUiState,
    theme: BoardTheme,
    onDisconnect: () -> Unit,
    onToggleColorFilter: (PlayerColor) -> Unit,
    onClearColorFilter: () -> Unit,
    onToggleMapExpanded: () -> Unit,
    onSendDice: (Int) -> Unit
) {
    val hs = state.syncState
    val activeColors = hs.activeColors
    val transportBadge = state.relayStatus.transports.firstOrNull() ?: "Connected"

    val subStatusText = when {
        !hs.inMatch -> "[Lobby - Match start hone ka wait]"
        state.filterColor != null -> "[single: ${state.filterColor.name.lowercase()} - ${activeColors.size} players]"
        else -> "[all - ${activeColors.size} players]"
    }

    val isMyFilteredTurn = state.filterColor == null || state.filterColor == hs.currentColor
    val isRollReady = hs.inMatch &&
        (hs.phase == TurnPhase.ROLL || hs.phase == TurnPhase.ROLLING) &&
        isMyFilteredTurn

    val selectedVal = if (state.queuedTurnId == hs.turnId) state.queuedValue else hs.riggedValue

    val turnReadout = when {
        !hs.inMatch -> "Waiting for Match..."
        hs.phase == TurnPhase.FINISHED -> "Match Over"
        !isRollReady -> "Wait"
        else -> "[${hs.currentColor.title}] [${selectedVal?.toString() ?: "NOW"}]"
    }

    val mapDp by animateFloatAsState(
        targetValue = if (state.mapExpanded) 300f else 156f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy),
        label = "mini_map_size"
    )

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top Status Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xCC1E293B))
                    .border(1.dp, Color(0x5594A3B8), RoundedCornerShape(10.dp))
                    .clickable { onDisconnect() }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text("Disconnect", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF22C55E))
                    )
                    Spacer(Modifier.width(5.dp))
                    Text("Connected • $transportBadge", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                }
                Text(subStatusText, color = Color(0xFFCBD5E1), fontSize = 11.sp)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (state.mapExpanded) Color(0xFF0E7490) else Color(0xCC1E293B))
                        .border(1.dp, Color(0x8838BDF8), RoundedCornerShape(10.dp))
                        .clickable { onToggleMapExpanded() }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text(
                        if (state.mapExpanded) "⤡ Pad" else "🗺️ Map",
                        color = Color(0xFFE0F2FE),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (state.filterColor == null) Color(0xFF0C4A6E) else Color(0xCC1E293B))
                        .border(
                            1.dp,
                            if (state.filterColor == null) Color(0xFF38BDF8) else Color(0x5594A3B8),
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onClearColorFilter() }
                        .padding(horizontal = 9.dp, vertical = 6.dp)
                ) {
                    Text(
                        "All",
                        color = if (state.filterColor == null) Color(0xFF7DD3FC) else Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // LIVE MINI LUDO BOARD MAP (Mirrors Phone 1 live pawns in real time!)
        if (hs.inMatch) {
            val mirrorMatch = MatchJsonCodec.toMirrorMatchState(hs)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(mapDp.dp)
                        .clickable { onToggleMapExpanded() }
                ) {
                    LudoBoardCanvas(
                        match = mirrorMatch,
                        theme = theme,
                        legalMoves = emptyList(),
                        animatingPawn = null,
                        burst = null,
                        onPawnTapped = { _, _ -> },
                        modifier = Modifier.fillMaxSize(),
                        readOnlyMirror = true
                    )
                }
                if (hs.statusMessage.isNotEmpty()) {
                    Text(
                        "Live: ${hs.statusMessage}" + (hs.diceValue?.let { " (🎲 $it)" } ?: ""),
                        color = Color(0xFF93C5FD),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0x660F172A))
                    .border(1.dp, Color(0x3338BDF8), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ConnectRadarAnimation(connecting = false, connected = true, size = 54.dp)
                    Text(
                        "Phone 1 par Match start hote hi Live Map yahan dikhega",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                }
            }
        }

        // 4 Color Squares Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            for (color in REMOTE_SQUARES_ORDER) {
                val isActive = hs.inMatch && activeColors.contains(color)
                val isTurn = isActive && hs.currentColor == color && hs.phase != TurnPhase.FINISHED
                val isLocked = state.filterColor == color

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .scale(if (isTurn) 1.07f else 1f)
                        .alpha(if (isActive) 1f else 0.44f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (isActive) Color(color.primaryHex) else Color(0xFF6B7280))
                        .border(
                            width = if (isTurn) 2.5.dp else 0.dp,
                            color = if (isTurn) Color.White else Color.Transparent,
                            shape = RoundedCornerShape(9.dp)
                        )
                        .clickable(enabled = isActive) { onToggleColorFilter(color) }
                ) {
                    if (isLocked) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                    }
                }
            }
        }

        // Turn & Value Readout
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .shadow(10.dp, RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
                .background(if (isRollReady) Color(0xFFE2E8F0) else Color(0xFF334155))
                .then(
                    if (isRollReady) {
                        Modifier.border(2.5.dp, Color(hs.currentColor.primaryHex), RoundedCornerShape(10.dp))
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 24.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                turnReadout,
                color = if (isRollReady) Color(0xFF0F172A) else Color(0xFFCBD5E1),
                fontSize = 18.sp,
                fontWeight = FontWeight.Black
            )
        }

        // Keypad: 2x3 when Map is compact, 1x6 compact strip when Map is expanded!
        if (!state.mapExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val rows = listOf(listOf(1, 2), listOf(3, 4), listOf(5, 6))
                for (pair in rows) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        for (num in pair) {
                            RemoteNumberButton(
                                num = num,
                                enabled = isRollReady,
                                selected = isRollReady && selectedVal == num,
                                onClick = { onSendDice(num) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(58.dp)
                            )
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (num in 1..6) {
                    RemoteNumberButton(
                        num = num,
                        enabled = isRollReady,
                        selected = isRollReady && selectedVal == num,
                        onClick = { onSendDice(num) },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RemoteNumberButton(
    num: Int,
    enabled: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.38f)
            .shadow(6.dp, RoundedCornerShape(13.dp))
            .clip(RoundedCornerShape(13.dp))
            .background(
                if (selected) {
                    Brush.verticalGradient(listOf(Color(0xFF2563EB), Color(0xFF1D4ED8)))
                } else {
                    Brush.verticalGradient(listOf(Color(0xFF52739E), Color(0xFF3D5B82)))
                }
            )
            .border(
                width = if (selected) 2.5.dp else 1.2.dp,
                color = if (selected) Color(0xFFFDE047) else Color(0x5594A3B8),
                shape = RoundedCornerShape(13.dp)
            )
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            num.toString(),
            color = Color.White,
            fontSize = 24.sp,
            fontWeight = FontWeight.Black
        )
    }
}
