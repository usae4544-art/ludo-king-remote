package com.ludoking.remote.pro.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ludoking.remote.pro.BuildConfig
import com.ludoking.remote.pro.engine.BoardGeometry
import com.ludoking.remote.pro.model.BoardTheme
import com.ludoking.remote.pro.model.BotDifficulty
import com.ludoking.remote.pro.model.CharacterStyle
import com.ludoking.remote.pro.model.GameMode
import com.ludoking.remote.pro.model.PlayerColor
import com.ludoking.remote.pro.viewmodel.AppUiState
import com.ludoking.remote.pro.viewmodel.MatchSetupConfig

private val AVATAR_EMOJIS = listOf("👑", "🦁", "🐯", "🦅", "💎", "🔥")

@Composable
fun HomeScreen(
    state: AppUiState,
    onEditProfile: (String, Int, CharacterStyle) -> Unit,
    onUploadAvatarPhoto: (Uri) -> Unit,
    onRemoveAvatarPhoto: () -> Unit,
    onSelectTheme: (BoardTheme) -> Unit,
    onToggleSound: () -> Unit,
    onUpdateSetup: ((MatchSetupConfig) -> MatchSetupConfig) -> Unit,
    onStartMatch: (MatchSetupConfig) -> Unit,
    onOpenOnlineRoom: () -> Unit,
    onOpenRemote: () -> Unit,
    onToggleLobbyCode: () -> Unit,
    onCopyCode: () -> Unit,
    onCheckUpdate: () -> Unit,
    onStartApkUpdate: () -> Unit,
    onDismissUpdate: () -> Unit,
    formatCode: (String) -> String
) {
    var showProfileDialog by remember { mutableStateOf(false) }
    var activeSetupMode by remember { mutableStateOf<GameMode?>(null) }

    val theme = state.profile.selectedTheme
    val inf = rememberInfiniteTransition(label = "home_crown")
    val crownScale by inf.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(tween(1450), RepeatMode.Reverse),
        label = "crown_breathe"
    )
    val jewelFloat by inf.animateFloat(
        initialValue = -4f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
        label = "jewel_float"
    )
    val raySpin by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(24000, easing = LinearEasing), RepeatMode.Restart),
        label = "ray_spin"
    )
    val orbPhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(7000, easing = LinearEasing), RepeatMode.Restart),
        label = "orb_phase"
    )

    val entryPop = remember { Animatable(0.86f) }
    LaunchedEffect(Unit) {
        entryPop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(theme.bgTop), Color(0xFF0B296E), Color(theme.bgBottom))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Animated Arena Sunburst + Floating Ludo Jewel Particles
        Canvas(modifier = Modifier.fillMaxSize()) {
            val rayCenter = Offset(size.width / 2f, size.height * 0.22f)
            rotate(raySpin, pivot = rayCenter) {
                for (i in 0 until 12) {
                    rotate(i * 30f, pivot = rayCenter) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                listOf(Color(0x16FACC15), Color.Transparent),
                                startY = rayCenter.y,
                                endY = rayCenter.y + size.width * 0.85f
                            ),
                            topLeft = Offset(rayCenter.x - 28f, rayCenter.y),
                            size = Size(56f, size.width * 0.85f)
                        )
                    }
                }
            }

            val gemColors = listOf(
                Color(0x30E11D2E),
                Color(0x3000A651),
                Color(0x300088EE),
                Color(0x30FACC15)
            )
            for (idx in 0 until 10) {
                val col = gemColors[idx % gemColors.size]
                val baseX = ((idx * 97 + 41) % 100) / 100f * size.width
                val yProgress = (orbPhase + idx * 0.13f) % 1f
                val y = size.height * (1.05f - yProgress * 1.15f)
                val rad = (14f + (idx % 4) * 7f)
                drawCircle(color = col, radius = rad, center = Offset(baseX, y))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Profile + Sound Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x88061230))
                        .border(1.5.dp, Color(0x99FACC15), RoundedCornerShape(50))
                        .clickable { showProfileDialog = true }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Character3DAvatar(
                        photoBitmap = state.avatarBitmap,
                        fallbackEmoji = AVATAR_EMOJIS[state.profile.avatarIndex % AVATAR_EMOJIS.size],
                        style = state.profile.characterStyle,
                        size = 42.dp
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            state.profile.name,
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "🏆 ${state.profile.wins} Wins • 🪙 ${state.profile.coins}",
                            color = Color(0xFFFDE047),
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(
                        onClick = onCheckUpdate,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xAA091944))
                            .border(1.5.dp, Color(0x8838BDF8), RoundedCornerShape(14.dp))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = "Check Updates",
                            tint = Color(0xFF7DD3FC)
                        )
                    }

                    IconButton(
                        onClick = onToggleSound,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xAA091944))
                            .border(1.5.dp, Color(0x88FACC15), RoundedCornerShape(14.dp))
                    ) {
                        Icon(
                            imageVector = if (state.profile.soundEnabled) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                            contentDescription = "Sound",
                            tint = Color(0xFFFDE047)
                        )
                    }
                }
            }

            // Royal Crown Banner with Floating Pawn Jewels
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = entryPop.value
                        scaleY = entryPop.value
                    }
                    .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .scale(crownScale)
                        .shadow(18.dp, RoundedCornerShape(26.dp))
                        .clip(RoundedCornerShape(26.dp))
                        .background(Color(0xFFB45309))
                        .padding(bottom = 4.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.linearGradient(listOf(Color(0xFF2563EB), Color(0xFF1D4ED8), Color(0xFF0A1D52)))
                        )
                        .border(2.2.dp, Color(0xFFFDE047), RoundedCornerShape(24.dp))
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .graphicsLayer { translationY = jewelFloat }
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFE11D2E))
                                    .border(1.5.dp, Color.White, CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .graphicsLayer { translationY = -jewelFloat }
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF00A651))
                                    .border(1.5.dp, Color.White, CircleShape)
                            )
                            Text("👑", fontSize = 36.sp)
                            Box(
                                modifier = Modifier
                                    .graphicsLayer { translationY = -jewelFloat }
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF0088EE))
                                    .border(1.5.dp, Color.White, CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .graphicsLayer { translationY = jewelFloat }
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFACC15))
                                    .border(1.5.dp, Color.White, CircleShape)
                            )
                        }
                        Text(
                            "LUDO KING",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 2.2.sp,
                            color = Color(0xFFFACC15)
                        )
                        Text(
                            "v${BuildConfig.VERSION_NAME} • OFFLINE & ONLINE • NO ADS",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.4.sp,
                            color = Color(0xFFBFDBFE)
                        )
                    }
                }
            }

            // Online Friends Room Hero Tile ("Online wala")
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp)
                    .graphicsLayer {
                        scaleX = entryPop.value
                        scaleY = entryPop.value
                    }
                    .shadow(14.dp, RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFFB45309))
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF7C3AED), Color(0xFF2563EB), Color(0xFF0284C7))))
                    .border(2.dp, Color(0xFFFDE047), RoundedCornerShape(18.dp))
                    .clickable { onOpenOnlineRoom() }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(Color(0x38FFFFFF))
                                .border(1.dp, Color(0x88FDE047), RoundedCornerShape(13.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Public, contentDescription = "Online", tint = Color(0xFFFDE047), modifier = Modifier.size(26.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    "PLAY ONLINE",
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Black
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color(0xFF16A34A))
                                        .border(1.dp, Color(0xFF86EFAC), RoundedCornerShape(50))
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                ) {
                                    Text("LIVE CAM+MIC", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Black)
                                }
                            }
                            Text(
                                "Link share karein • Video Call, Voice & Chat",
                                color = Color(0xFFFEF08A),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text("→", color = Color(0xFFFDE047), fontSize = 22.sp, fontWeight = FontWeight.Black)
                }
            }

            // 2x2 Glossy Mode Grid
            Text(
                "CHOOSE GAME MODE",
                color = Color(0xFFFDE047),
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.4.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ModeTileCard(
                    title = "PASS & PLAY",
                    subtitle = "Friends Offline",
                    icon = Icons.Rounded.Groups,
                    topColor = Color(0xFF2563EB),
                    bottomColor = Color(0xFF1E3A8A),
                    borderColor = Color(0xFFFACC15),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onUpdateSetup { it.copy(mode = GameMode.PASS_AND_PLAY) }
                        activeSetupMode = GameMode.PASS_AND_PLAY
                    }
                )
                ModeTileCard(
                    title = "VS COMPUTER",
                    subtitle = "Smart AI Bots",
                    icon = Icons.Rounded.Computer,
                    topColor = Color(0xFF059669),
                    bottomColor = Color(0xFF064E3B),
                    borderColor = Color(0xFFFACC15),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onUpdateSetup { it.copy(mode = GameMode.VS_COMPUTER) }
                        activeSetupMode = GameMode.VS_COMPUTER
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ModeTileCard(
                    title = "QUICK LUDO",
                    subtitle = "Fast 1-Pawn Win",
                    icon = Icons.Rounded.Bolt,
                    topColor = Color(0xFFDC2626),
                    bottomColor = Color(0xFF7F1D1D),
                    borderColor = Color(0xFFFACC15),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onUpdateSetup { it.copy(mode = GameMode.QUICK_LUDO) }
                        activeSetupMode = GameMode.QUICK_LUDO
                    }
                )
                ModeTileCard(
                    title = "REMOTE PAD",
                    subtitle = "Phone 2 Control",
                    icon = Icons.Rounded.SettingsRemote,
                    topColor = Color(0xFF1E293B),
                    bottomColor = Color(0xFF090D16),
                    borderColor = Color(0xFF38BDF8),
                    modifier = Modifier.weight(1f),
                    onClick = onOpenRemote
                )
            }

            // Board Themes Carousel
            Text(
                "BOARD THEME (FREE)",
                color = Color(0xFFFDE047),
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.4.sp
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (t in BoardTheme.entries) {
                    val selected = t == state.profile.selectedTheme
                    Column(
                        modifier = Modifier
                            .width(106.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Brush.verticalGradient(listOf(Color(t.bgTop), Color(t.bgBottom))))
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) Color(0xFFFACC15) else Color(0x44FFFFFF),
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelectTheme(t) }
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(t.trackFill))
                                .border(2.dp, Color(t.boardBorder), RoundedCornerShape(6.dp))
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            t.title,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }

            // Discreet Pairing Strip
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xCC060E24))
                    .border(1.dp, Color(0x3394A3B8), RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val dotColor = when {
                            state.remotePeerConnected -> Color(0xFF22C55E)
                            state.hostRelayStatus.online -> Color(0xFF38BDF8)
                            else -> Color(0xFFF59E0B)
                        }
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when {
                                state.remotePeerConnected -> "Remote Connected (${state.remoteTransportLabel})"
                                state.hostRelayStatus.online -> "Offline LAN + Online Ready"
                                else -> "Offline LAN Ready"
                            },
                            color = Color(0xFFE2E8F0),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (state.showLobbyCode) formatCode(state.hostPairingCode) else "••• •••",
                            color = Color(0xFFFDE047),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp
                        )
                        IconButton(onClick = onToggleLobbyCode, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = if (state.showLobbyCode) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle Code",
                                tint = Color(0xFFCBD5E1),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = onCopyCode, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy Code",
                                tint = Color(0xFFCBD5E1),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }

                Text(
                    "Tip: Match ke dauran Pairing Code dekhne ke liye Settings ⚙️ ko 1 sec dabaye rakhein ya Crown 👑 par 3 baar tap karein.",
                    color = Color(0xFF93C5FD),
                    fontSize = 11.sp,
                    lineHeight = 14.sp
                )
            }
        }
    }

    if (showProfileDialog) {
        ProfileEditDialog(
            currentName = state.profile.name,
            currentAvatar = state.profile.avatarIndex,
            currentStyle = state.profile.characterStyle,
            avatarBitmap = state.avatarBitmap,
            onUploadPhoto = onUploadAvatarPhoto,
            onRemovePhoto = onRemoveAvatarPhoto,
            onDismiss = { showProfileDialog = false },
            onSave = { name, av, style ->
                onEditProfile(name, av, style)
                showProfileDialog = false
            }
        )
    }

    val setupMode = activeSetupMode
    if (setupMode != null) {
        MatchSetupDialog(
            setup = state.setup.copy(mode = setupMode),
            onUpdate = onUpdateSetup,
            onDismiss = { activeSetupMode = null },
            onPlay = { finalCfg ->
                activeSetupMode = null
                onStartMatch(finalCfg)
            }
        )
    }

    val updateInfo = state.updateState.info
    if (updateInfo != null && updateInfo.hasUpdate) {
        AlertDialog(
            onDismissRequest = { if (!state.updateState.downloading) onDismissUpdate() },
            containerColor = Color(0xFF0E245C),
            titleContentColor = Color(0xFFFACC15),
            title = { Text("New Update ${updateInfo.versionTag}", fontWeight = FontWeight.Black) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        updateInfo.notes.ifEmpty { "Naya version available hai! Sabhi naye features aur improvements ke liye update karein." },
                        color = Color.White,
                        fontSize = 13.sp
                    )
                    if (state.updateState.downloading) {
                        LinearProgressIndicator(
                            progress = { state.updateState.progress / 100f },
                            modifier = Modifier.fillMaxWidth(),
                            color = Color(0xFFFACC15)
                        )
                        Text(state.updateState.statusText, color = Color(0xFF7DD3FC), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = onStartApkUpdate,
                    enabled = !state.updateState.downloading,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFACC15), contentColor = Color(0xFF1E1B08))
                ) {
                    Text(if (state.updateState.downloading) "Downloading..." else "Update Now", fontWeight = FontWeight.Black)
                }
            },
            dismissButton = {
                if (!state.updateState.downloading) {
                    TextButton(onClick = onDismissUpdate) {
                        Text("Later", color = Color.White)
                    }
                }
            }
        )
    }
}

@Composable
private fun ModeTileCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    topColor: Color,
    bottomColor: Color,
    borderColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(118.dp)
            .shadow(14.dp, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .background(bottomColor)
            .padding(bottom = 4.5.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
            .border(2.dp, borderColor, RoundedCornerShape(20.dp))
            .clickable { onClick() }
            .padding(13.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(62.dp)
                .alpha(0.14f)
                .graphicsLayer { rotationZ = -14f }
        )
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x38FFFFFF))
                    .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Column {
                Text(
                    title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp
                )
                Text(
                    subtitle,
                    color = Color(0xFFE2E8F0),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ProfileEditDialog(
    currentName: String,
    currentAvatar: Int,
    currentStyle: CharacterStyle,
    avatarBitmap: ImageBitmap?,
    onUploadPhoto: (Uri) -> Unit,
    onRemovePhoto: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, Int, CharacterStyle) -> Unit
) {
    var name by remember { mutableStateOf(currentName) }
    var avatar by remember { mutableIntStateOf(currentAvatar) }
    var style by remember { mutableStateOf(currentStyle) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) onUploadPhoto(uri)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0E245C),
        titleContentColor = Color(0xFFFACC15),
        title = { Text("3D Character & Profile", fontWeight = FontWeight.Black) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Character3DAvatar(
                    photoBitmap = avatarBitmap,
                    fallbackEmoji = AVATAR_EMOJIS[avatar % AVATAR_EMOJIS.size],
                    style = style,
                    size = 86.dp
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { photoPicker.launch("image/*") },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                    ) {
                        Text("📷 Apni Photo Dalein", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    if (avatarBitmap != null) {
                        TextButton(onClick = onRemovePhoto) {
                            Text("Remove", color = Color(0xFFF87171), fontSize = 12.sp)
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 14) name = it },
                    label = { Text("Your Name") },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontWeight = FontWeight.Bold),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFFFACC15),
                        unfocusedBorderColor = Color(0x8894A3B8),
                        focusedLabelColor = Color(0xFFFACC15),
                        unfocusedLabelColor = Color(0xFFCBD5E1)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("3D COSTUME STYLE", color = Color(0xFFFDE047), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CharacterStyle.entries.forEach { st ->
                        val sel = st == style
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) Color(st.bodyHex) else Color(0xFF091538))
                                .border(
                                    1.5.dp,
                                    if (sel) Color(0xFFFACC15) else Color(0x44FFFFFF),
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { style = st }
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(st.emoji, fontSize = 16.sp)
                            Text(st.title, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }

                if (avatarBitmap == null) {
                    Text("Fallback Emoji", color = Color(0xFFCBD5E1), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AVATAR_EMOJIS.forEachIndexed { idx, emoji ->
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(if (avatar == idx) Color(0xFFFACC15) else Color(0xFF1E3A8A))
                                    .clickable { avatar = idx },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(emoji, fontSize = 18.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, avatar, style) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFACC15), contentColor = Color(0xFF1E1B08))
            ) {
                Text("Save", fontWeight = FontWeight.Black)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.White)
            }
        }
    )
}

@Composable
private fun MatchSetupDialog(
    setup: MatchSetupConfig,
    onUpdate: ((MatchSetupConfig) -> MatchSetupConfig) -> Unit,
    onDismiss: () -> Unit,
    onPlay: (MatchSetupConfig) -> Unit
) {
    val activeColors = BoardGeometry.defaultActiveColors(setup.playerCount)
    val usesBots = setup.mode == GameMode.VS_COMPUTER || (setup.mode == GameMode.QUICK_LUDO && setup.quickWithBots)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0E245C),
        titleContentColor = Color(0xFFFACC15),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = Color(0xFFFACC15))
                Spacer(Modifier.width(8.dp))
                Text(setup.mode.title, fontWeight = FontWeight.Black)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("PLAYERS", color = Color(0xFFFDE047), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(2, 3, 4).forEach { count ->
                        val active = setup.playerCount == count
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) Color(0xFF2563EB) else Color(0xFF091538))
                                .border(1.5.dp, if (active) Color(0xFFFACC15) else Color(0x44FFFFFF), RoundedCornerShape(10.dp))
                                .clickable { onUpdate { it.copy(playerCount = count) } },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${count}P", color = Color.White, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }

                if (setup.mode == GameMode.QUICK_LUDO) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Play vs Computer AI", color = Color.White, fontSize = 13.sp)
                        Switch(
                            checked = setup.quickWithBots,
                            onCheckedChange = { v -> onUpdate { it.copy(quickWithBots = v) } }
                        )
                    }
                }

                if (usesBots) {
                    Text("AI DIFFICULTY", color = Color(0xFFFDE047), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BotDifficulty.entries.forEach { diff ->
                            val sel = setup.difficulty == diff
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) Color(0xFF059669) else Color(0xFF091538))
                                    .border(1.dp, if (sel) Color(0xFFFACC15) else Color(0x44FFFFFF), RoundedCornerShape(10.dp))
                                    .clickable { onUpdate { it.copy(difficulty = diff) } },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(diff.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Text("YOUR COLOR", color = Color(0xFFFDE047), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        activeColors.forEach { c ->
                            val sel = setup.humanColor == c
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(c.primaryHex))
                                    .border(2.dp, if (sel) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
                                    .clickable { onUpdate { it.copy(humanColor = c) } },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(c.title.take(1), color = Color.White, fontWeight = FontWeight.Black, fontSize = 12.sp)
                            }
                        }
                    }
                }

                // Player names
                Text("PLAYER NAMES", color = Color(0xFFFDE047), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                activeColors.forEach { c ->
                    val isBot = usesBots && c != setup.humanColor
                    val curVal = if (isBot) "Bot ${c.title.lowercase().replaceFirstChar { it.uppercase() }}" else (setup.names[c] ?: "")
                    OutlinedTextField(
                        value = curVal,
                        enabled = !isBot,
                        singleLine = true,
                        onValueChange = { txt ->
                            if (txt.length <= 14) {
                                onUpdate {
                                    val nextMap = it.names.toMutableMap()
                                    nextMap[c] = txt
                                    it.copy(names = nextMap)
                                }
                            }
                        },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Color(c.primaryHex))
                            )
                        },
                        label = { Text(c.title, fontSize = 11.sp) },
                        textStyle = TextStyle(color = Color.White, fontWeight = FontWeight.SemiBold),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFFFACC15),
                            unfocusedBorderColor = Color(0x6694A3B8),
                            focusedLabelColor = Color(0xFFFACC15),
                            unfocusedLabelColor = Color(0xFFCBD5E1),
                            disabledTextColor = Color(0xFF94A3B8),
                            disabledBorderColor = Color(0x3394A3B8),
                            disabledLabelColor = Color(0xFF64748B)
                        )
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("3 Consecutive Sixes Rule", color = Color(0xFFE2E8F0), fontSize = 12.sp)
                    Switch(
                        checked = setup.threeSixesRule,
                        onCheckedChange = { v -> onUpdate { it.copy(threeSixesRule = v) } }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onPlay(setup) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFACC15), contentColor = Color(0xFF1E1B08))
            ) {
                Text("PLAY NOW", fontWeight = FontWeight.Black)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.White, textAlign = TextAlign.Center)
            }
        }
    )
}
