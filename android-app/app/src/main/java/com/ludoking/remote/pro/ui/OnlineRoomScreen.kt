package com.ludoking.remote.pro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ludoking.remote.pro.model.OnlineRoomUiState
import com.ludoking.remote.pro.model.PeerMediaState
import org.webrtc.EglBase
import org.webrtc.VideoTrack

@Composable
fun OnlineRoomScreen(
    state: OnlineRoomUiState,
    localVideoTrack: VideoTrack?,
    remoteVideoTracks: Map<String, VideoTrack>,
    eglBase: EglBase?,
    inviteUrl: String,
    onBack: () -> Unit,
    onUpdateUi: ((OnlineRoomUiState) -> OnlineRoomUiState) -> Unit,
    onCreateRoom: () -> Unit,
    onJoinRoom: () -> Unit,
    onStartMatch: () -> Unit,
    onCopyCode: (String) -> Unit,
    onCopyInviteLink: () -> Unit,
    onShareInviteLink: () -> Unit,
    onRequestAvPermissions: () -> Unit,
    onToggleMic: () -> Unit,
    onToggleCam: () -> Unit,
    onOpenChat: () -> Unit,
    onCloseChat: () -> Unit,
    onSendChat: (String) -> Unit,
    formatCode: (String) -> String
) {
    var createTab by remember { mutableStateOf(state.joinCodeInput.isEmpty()) }

    LaunchedEffect(Unit) {
        onRequestAvPermissions()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF1340A8), Color(0xFF071A4D), Color(0xFF040E2B)))
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onBack, shape = RoundedCornerShape(10.dp)) {
                    Text("← Back", color = Color.White, fontWeight = FontWeight.Bold)
                }
                Text(
                    "ONLINE FRIENDS ROOM",
                    color = Color(0xFFFDE047),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp
                )
            }

            if (!state.inRoom) {
                // Mode Tabs: Create vs Join
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    listOf(true to "Create Room", false to "Join Room").forEach { (isCreate, label) ->
                        val active = createTab == isCreate
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) Color(0xFFFACC15) else Color(0x66061230))
                                .border(1.5.dp, Color(0x88FACC15), RoundedCornerShape(12.dp))
                                .clickable { createTab = isCreate },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                label,
                                color = if (active) Color(0xFF1E1B08) else Color.White,
                                fontWeight = FontWeight.Black,
                                fontSize = 14.sp
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xCC0A1C4E))
                        .border(1.5.dp, Color(0x66FACC15), RoundedCornerShape(20.dp))
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ConnectRadarAnimation(
                        connecting = state.connecting,
                        connected = false,
                        accentColor = Color(0xFFFACC15),
                        size = 76.dp
                    )

                    OutlinedTextField(
                        value = state.playerName,
                        onValueChange = { txt -> if (txt.length <= 14) onUpdateUi { it.copy(playerName = txt) } },
                        singleLine = true,
                        label = { Text("Your Name") },
                        textStyle = TextStyle(color = Color.White, fontWeight = FontWeight.Bold),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFFFACC15),
                            unfocusedBorderColor = Color(0x8894A3B8),
                            focusedLabelColor = Color(0xFFFACC15),
                            unfocusedLabelColor = Color(0xFFCBD5E1)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (createTab) {
                        Text("ROOM SIZE", color = Color(0xFFFDE047), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(2, 3, 4).forEach { count ->
                                val active = state.targetPlayerCount == count
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (active) Color(0xFF2563EB) else Color(0xFF061230))
                                        .border(1.5.dp, if (active) Color(0xFFFACC15) else Color(0x44FFFFFF), RoundedCornerShape(10.dp))
                                        .clickable { onUpdateUi { it.copy(targetPlayerCount = count) } },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("${count}P", color = Color.White, fontWeight = FontWeight.Black)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Quick Ludo Mode (1-Pawn Win)", color = Color.White, fontSize = 13.sp)
                            Switch(
                                checked = state.quickMode,
                                onCheckedChange = { v -> onUpdateUi { it.copy(quickMode = v) } }
                            )
                        }

                        Button(
                            onClick = onCreateRoom,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFACC15), contentColor = Color(0xFF1E1B08)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("CREATE ONLINE ROOM", fontWeight = FontWeight.Black, fontSize = 15.sp)
                        }
                    } else {
                        OutlinedTextField(
                            value = state.joinCodeInput,
                            onValueChange = { raw ->
                                val d = raw.filter { it.isDigit() }.take(6)
                                onUpdateUi { it.copy(joinCodeInput = d, errorMsg = "") }
                            },
                            singleLine = true,
                            label = { Text("Enter 6-Digit Room Code") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = TextStyle(
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 4.sp,
                                textAlign = TextAlign.Center
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFFFACC15),
                                unfocusedBorderColor = Color(0x8894A3B8),
                                focusedLabelColor = Color(0xFFFACC15),
                                unfocusedLabelColor = Color(0xFFCBD5E1)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (state.errorMsg.isNotEmpty()) {
                            Text(state.errorMsg, color = Color(0xFFF87171), fontSize = 12.sp, textAlign = TextAlign.Center)
                        }

                        Button(
                            onClick = onJoinRoom,
                            enabled = !state.connecting,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E), contentColor = Color(0xFF031A0B)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text(
                                if (state.connecting) "JOINING ROOM..." else "JOIN ROOM",
                                fontWeight = FontWeight.Black,
                                fontSize = 15.sp
                            )
                        }
                    }
                }
            } else {
                // Inside Active Room Lobby
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xCC0A1C4E))
                        .border(2.dp, Color(0xFFFACC15), RoundedCornerShape(20.dp))
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("ROOM CODE", color = Color(0xFFBFDBFE), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            formatCode(state.roomCode),
                            color = Color(0xFFFACC15),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Black
                        )
                        OutlinedButton(onClick = { onCopyCode(state.roomCode) }) {
                            Text("Copy", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Shareable Browser Play Link (Works even if friend doesn't have the APK!)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x99020617))
                            .border(1.dp, Color(0x6638BDF8), RoundedCornerShape(14.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "DIRECT WEB LINK (App na ho tab bhi browser me khulega)",
                            color = Color(0xFF7DD3FC),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            inviteUrl,
                            color = Color(0xFFE0F2FE),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onShareInviteLink,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E), contentColor = Color(0xFF031A0B)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("📤 Share Link", fontSize = 12.sp, fontWeight = FontWeight.Black)
                            }
                            OutlinedButton(
                                onClick = onCopyInviteLink,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("🔗 Copy Link", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Text(
                        state.statusMessage,
                        color = Color(0xFFE0F2FE),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        "PLAYERS (${state.members.size}/${state.targetPlayerCount})",
                        color = Color(0xFFFDE047),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.members.forEach { member ->
                            val isSelf = member.color == state.myColor
                            val mState = if (isSelf) {
                                PeerMediaState(micOn = state.micEnabled, camOn = state.camEnabled)
                            } else {
                                state.peerMedia[member.color] ?: PeerMediaState(micOn = true, camOn = true)
                            }
                            val vTrack = if (isSelf) localVideoTrack else remoteVideoTracks[member.peerId]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0x88040E2B))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RtcVideoPipBox(
                                    color = member.color,
                                    rankText = member.name.take(1).uppercase(),
                                    videoTrack = vTrack,
                                    eglBase = eglBase,
                                    camOn = mState.camOn && vTrack != null,
                                    micOn = mState.micOn,
                                    mirror = isSelf && state.frontCamera,
                                    showMediaBadges = true,
                                    modifier = Modifier.size(38.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    member.name,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    if (member.isHost) "${member.color.title} • HOST" else member.color.title,
                                    color = Color(0xFFFDE047),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onToggleMic,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                if (state.micEnabled) "🎤 Mic ON" else "🔇 Mic OFF",
                                color = if (state.micEnabled) Color(0xFF4ADE80) else Color(0xFFF87171),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(
                            onClick = onToggleCam,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                if (state.camEnabled) "📷 Cam ON" else "📷 Cam OFF",
                                color = if (state.camEnabled) Color(0xFF60A5FA) else Color(0xFF94A3B8),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenChat,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                if (state.unreadChatCount > 0) "💬 (${state.unreadChatCount})" else "💬 Chat",
                                color = Color(0xFFFDE047),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (state.isHost) {
                        Button(
                            onClick = onStartMatch,
                            enabled = state.members.size >= 2,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFACC15), contentColor = Color(0xFF1E1B08)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text(
                                if (state.members.size >= 2) "START ONLINE MATCH" else "WAITING FOR FRIENDS...",
                                fontWeight = FontWeight.Black,
                                fontSize = 15.sp
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.chatOpen) {
        OnlineChatDialog(
            messages = state.chatMessages,
            myColor = state.myColor,
            onSend = onSendChat,
            onDismiss = onCloseChat
        )
    }
}
