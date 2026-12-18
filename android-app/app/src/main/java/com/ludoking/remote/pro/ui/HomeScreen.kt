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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ludoking.remote.pro.BuildConfig
import com.ludoking.remote.pro.engine.BoardGeometry
import com.ludoking.remote.pro.model.BoardTheme
import com.ludoking.remote.pro.model.BotDifficulty
import com.ludoking.remote.pro.model.CharacterStyle
import com.ludoking.remote.pro.model.GameMode
import com.ludoking.remote.pro.model.PawnModel
import com.ludoking.remote.pro.model.PlayerColor
import com.ludoking.remote.pro.model.SeatRole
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
    onSelectPawnModel: (PawnModel) -> Unit,
    onToggleSound: () -> Unit,
    onPrepareSetup: (GameMode, Int) -> Unit,
    onSelectSetupPreset: (Int) -> Unit,
    onCycleSeatRole: (PlayerColor) -> Unit,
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
                        onPrepareSetup(GameMode.PASS_AND_PLAY, 2)
                        activeSetupMode = GameMode.PASS_AND_PLAY
                    }
                )
                ModeTileCard(
                    title = "VS COMPUTER",
                    subtitle = "1v1 / Custom Bots",
                    icon = Icons.Rounded.Computer,
                    topColor = Color(0xFF059669),
                    bottomColor = Color(0xFF064E3B),
                    borderColor = Color(0xFFFACC15),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onPrepareSetup(GameMode.VS_COMPUTER, 2)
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
                        onPrepareSetup(GameMode.QUICK_LUDO, 2)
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

            // Goti Model Selector Carousel
            Text(
                "GOTI MODEL (PAWN STYLE)",
                color = Color(0xFFFDE047),
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.4.sp
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val previewColor = BoardGeometry.defaultActiveColors(4).firstOrNull() ?: PlayerColor.BLUE
                for (model in PawnModel.entries) {
                    val selected = model == state.profile.selectedPawnModel
                    Column(
                        modifier = Modifier
                            .width(74.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) Color(0xFF1D4ED8) else Color(0xAA091944))
                            .border(
                                width = if (selected) 2.2.dp else 1.dp,
                                color = if (selected) Color(0xFFFACC15) else Color(0x44FFFFFF),
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelectPawnModel(model) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        PawnPreviewBadge(
                            color = previewColor,
                            model = model,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            model.title,
                            color = if (selected) Color(0xFFFDE047) else Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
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
            setup = state.setup,
            selectedPawnModel = state.profile.selectedPawnModel,
            onSelectPawnModel = onSelectPawnModel,
            onSelectPreset = onSelectSetupPreset,
            onCycleSeatRole = onCycleSeatRole,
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
    selectedPawnModel: PawnModel,
    onSelectPawnModel: (PawnModel) -> Unit,
    onSelectPreset: (Int) -> Unit,
    onCycleSeatRole: (PlayerColor) -> Unit,
    onUpdate: ((MatchSetupConfig) -> MatchSetupConfig) -> Unit,
    onDismiss: () -> Unit,
    onPlay: (MatchSetupConfig) -> Unit
) {
    val allSeatColors = BoardGeometry.defaultActiveColors(4)
    val activeColors = allSeatColors.filter { (setup.seatRoles[it] ?: SeatRole.OFF) != SeatRole.OFF }
    val humanCount = activeColors.count { setup.seatRoles[it] == SeatRole.HUMAN }
    val aiCount = activeColors.count { setup.seatRoles[it] == SeatRole.AI }
    val usesBots = aiCount > 0 || setup.mode == GameMode.VS_COMPUTER
    val previewColor = activeColors.firstOrNull { setup.seatRoles[it] == SeatRole.HUMAN } ?: PlayerColor.BLUE

    val summaryBadge = when {
        aiCount > 0 -> "$humanCount User vs $aiCount Bot${if (aiCount > 1) "s" else ""}"
        else -> "$humanCount Friends Offline"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp)
                .shadow(24.dp, RoundedCornerShape(24.dp))
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF142E73), Color(0xFF0A1944), Color(0xFF060E27))
                    )
                )
                .border(2.dp, Color(0xFFFACC15), RoundedCornerShape(24.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFFACC15)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (usesBots) Icons.Rounded.Computer else Icons.Rounded.EmojiEvents,
                            contentDescription = null,
                            tint = Color(0xFF1E1B08),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            setup.mode.title.uppercase(),
                            color = Color(0xFFFDE047),
                            fontWeight = FontWeight.Black,
                            fontSize = 16.sp,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            summaryBadge,
                            color = Color(0xFF93C5FD),
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0x33FFFFFF))
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Quick Presets (1v1 Bot / 1v2 Bots / 1v3 Bots OR 2P / 3P / 4P)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (setup.mode == GameMode.VS_COMPUTER) "QUICK MATCH PRESET" else "PLAYER COUNT PRESET",
                        color = Color(0xFFFDE047),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.1.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val isBotPresetMode = setup.mode == GameMode.VS_COMPUTER || (setup.mode == GameMode.QUICK_LUDO && aiCount > 0)
                        listOf(2, 3, 4).forEach { count ->
                            val selected = activeColors.size == count
                            val label = if (isBotPresetMode) "1v${count - 1} Bot${if (count - 1 > 1) "s" else ""}" else "${count}P"
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (selected) Color(0xFF2563EB) else Color(0xFF0A1638)
                                    )
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) Color(0xFFFACC15) else Color(0x44FFFFFF),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onSelectPreset(count) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    label,
                                    color = if (selected) Color(0xFFFEF08A) else Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }

                // 2x2 Interactive Seat Cards: Tap Role Pill to switch User / Computer / Off + Edit Name
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "CUSTOMIZE PLAYERS & BOTS",
                            color = Color(0xFFFDE047),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.1.sp
                        )
                        Text(
                            "Tap seat pill to switch",
                            color = Color(0xFF7DD3FC),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    val rows = listOf(
                        listOf(PlayerColor.RED, PlayerColor.GREEN),
                        listOf(PlayerColor.BLUE, PlayerColor.YELLOW)
                    )
                    rows.forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { c ->
                                val role = setup.seatRoles[c] ?: SeatRole.OFF
                                val isOff = role == SeatRole.OFF
                                val isBot = role == SeatRole.AI
                                val cardBg = if (isOff) Color(0xAA081026) else Color(c.darkHex).copy(alpha = 0.28f)
                                val borderColor = if (isOff) Color(0x3394A3B8) else Color(c.primaryHex)
                                val pillBg = when (role) {
                                    SeatRole.HUMAN -> Color(0xFF2563EB)
                                    SeatRole.AI -> Color(0xFF059669)
                                    SeatRole.OFF -> Color(0xFF334155)
                                }
                                val pillText = when (role) {
                                    SeatRole.HUMAN -> "👤 User"
                                    SeatRole.AI -> "🤖 Bot"
                                    SeatRole.OFF -> "✕ Off"
                                }

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(cardBg)
                                        .border(1.5.dp, borderColor, RoundedCornerShape(14.dp))
                                        .padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .size(11.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(c.primaryHex))
                                                    .border(1.dp, Color.White, CircleShape)
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                c.title,
                                                color = if (isOff) Color(0xFF94A3B8) else Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(pillBg)
                                                .border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(50))
                                                .clickable { onCycleSeatRole(c) }
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                pillText,
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }

                                    if (isOff) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(42.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0x440F172A))
                                                .clickable { onCycleSeatRole(c) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                "+ Add ${if (setup.mode == GameMode.PASS_AND_PLAY) "Player" else "Player/Bot"}",
                                                color = Color(0xFF94A3B8),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    } else {
                                        OutlinedTextField(
                                            value = setup.names[c].orEmpty(),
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
                                            placeholder = {
                                                Text(
                                                    if (isBot) "Bot Name" else "Player Name",
                                                    fontSize = 11.sp,
                                                    color = Color(0xFF94A3B8)
                                                )
                                            },
                                            textStyle = TextStyle(
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            ),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = Color(0xFFFACC15),
                                                unfocusedBorderColor = Color(0x55FFFFFF),
                                                focusedContainerColor = Color(0x55060E27),
                                                unfocusedContainerColor = Color(0x44060E27)
                                            ),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // AI Difficulty (shown when at least 1 Bot seat is active)
                if (aiCount > 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "COMPUTER DIFFICULTY",
                            color = Color(0xFFFDE047),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.1.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BotDifficulty.entries.forEach { diff ->
                                val sel = setup.difficulty == diff
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (sel) Color(0xFF059669) else Color(0xFF0A1638))
                                        .border(
                                            1.5.dp,
                                            if (sel) Color(0xFFFACC15) else Color(0x44FFFFFF),
                                            RoundedCornerShape(10.dp)
                                        )
                                        .clickable { onUpdate { it.copy(difficulty = diff) } },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        if (diff == BotDifficulty.EASY) "😊 Casual" else "🧠 Pro Smart",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                }

                // Goti (Pawn) Model Picker right inside Setup Modal
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "GOTI MODEL (PAWN DESIGN)",
                        color = Color(0xFFFDE047),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.1.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PawnModel.entries.forEach { model ->
                            val sel = selectedPawnModel == model
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (sel) Color(0xFF1D4ED8) else Color(0xFF0A1638))
                                    .border(
                                        width = if (sel) 2.dp else 1.dp,
                                        color = if (sel) Color(0xFFFACC15) else Color(0x44FFFFFF),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onSelectPawnModel(model) }
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                PawnPreviewBadge(
                                    color = previewColor,
                                    model = model,
                                    modifier = Modifier.size(30.dp)
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    model.title,
                                    color = if (sel) Color(0xFFFDE047) else Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Rule Toggle Pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val quickActive = setup.quickRules || setup.mode == GameMode.QUICK_LUDO
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (quickActive) Color(0xFF991B1B) else Color(0xFF0A1638))
                            .border(
                                1.5.dp,
                                if (quickActive) Color(0xFFFACC15) else Color(0x44FFFFFF),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                onUpdate {
                                    if (it.mode == GameMode.QUICK_LUDO) it else it.copy(quickRules = !it.quickRules)
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (quickActive) "⚡ Quick 1-Pawn ON" else "⚡ Quick 1-Pawn OFF",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (setup.threeSixesRule) Color(0xFF1E3A8A) else Color(0xFF0A1638))
                            .border(
                                1.5.dp,
                                if (setup.threeSixesRule) Color(0xFFFACC15) else Color(0x44FFFFFF),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { onUpdate { it.copy(threeSixesRule = !it.threeSixesRule) } }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (setup.threeSixesRule) "🎲 3-Sixes Cancel ON" else "🎲 3-Sixes Cancel OFF",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }
            }

            // Bottom Action Bar
            Button(
                onClick = { onPlay(setup) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .shadow(10.dp, RoundedCornerShape(14.dp)),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFFACC15),
                    contentColor = Color(0xFF1E1B08)
                ),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                Text(
                    "▶  START MATCH NOW",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
            }
        }
    }
}
