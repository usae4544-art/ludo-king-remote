package com.ludoking.remote.pro

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ludoking.remote.pro.ui.GameScreen
import com.ludoking.remote.pro.ui.HomeScreen
import com.ludoking.remote.pro.ui.OnlineRoomScreen
import com.ludoking.remote.pro.ui.RemoteScreen
import com.ludoking.remote.pro.viewmodel.AppRoute
import com.ludoking.remote.pro.viewmodel.LudoViewModel

class MainActivity : ComponentActivity() {

    private val vm: LudoViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!vm.handleBackPressed()) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        setContent {
            val state by vm.ui.collectAsState()

            MaterialTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    when (state.route) {
                        AppRoute.HOME -> HomeScreen(
                            state = state,
                            onEditProfile = vm::updateProfile,
                            onSelectTheme = vm::selectTheme,
                            onToggleSound = vm::toggleSound,
                            onUpdateSetup = vm::updateSetup,
                            onStartMatch = vm::startMatch,
                            onOpenOnlineRoom = vm::openOnlineRoomScreen,
                            onOpenRemote = vm::openRemoteMode,
                            onToggleLobbyCode = vm::toggleLobbyCodeVisibility,
                            onCopyCode = { vm.copyCode(state.hostPairingCode) },
                            onCheckUpdate = { vm.checkForUpdates(manual = true) },
                            onStartApkUpdate = { vm.startApkUpdate(this@MainActivity) },
                            onDismissUpdate = vm::dismissUpdateDialog,
                            formatCode = vm::formatCode
                        )

                        AppRoute.GAME -> GameScreen(
                            state = state,
                            onDiceClick = vm::onDiceTapped,
                            onPawnTap = vm::onBoardPawnTapped,
                            onToggleSound = vm::toggleSound,
                            onOpenSettings = vm::openSettingsDialog,
                            onCloseSettings = vm::closeSettingsDialog,
                            onOpenPairing = vm::openPairingDialog,
                            onClosePairing = vm::closePairingDialog,
                            onCopyCode = { vm.copyCode(state.hostPairingCode) },
                            onRotateCode = vm::rotateHostCode,
                            onRestartMatch = vm::restartMatch,
                            onExitHome = vm::exitMatchToHome,
                            formatCode = vm::formatCode
                        )

                        AppRoute.REMOTE -> RemoteScreen(
                            state = state.remoteUi,
                            theme = state.profile.selectedTheme,
                            onBack = vm::closeRemoteMode,
                            onCodeChanged = vm::updateRemoteCodeInput,
                            onConnect = vm::connectRemote,
                            onDisconnect = { vm.disconnectRemote(resetInput = false) },
                            onToggleColorFilter = vm::toggleRemoteColorFilter,
                            onClearColorFilter = vm::clearRemoteColorFilter,
                            onToggleMapExpanded = vm::toggleRemoteMapExpanded,
                            onSendDice = vm::sendRemoteDiceNumber,
                            formatCode = vm::formatCode
                        )

                        AppRoute.ONLINE_ROOM -> OnlineRoomScreen(
                            state = state.onlineUi,
                            onBack = vm::closeOnlineRoomScreen,
                            onUpdateUi = vm::updateOnlineUi,
                            onCreateRoom = vm::createOnlineRoom,
                            onJoinRoom = vm::joinOnlineRoom,
                            onStartMatch = vm::startOnlineMatch,
                            onCopyCode = vm::copyCode,
                            formatCode = vm::formatCode
                        )
                    }

                    val toast = state.toastMessage
                    if (!toast.isNullOrEmpty()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 26.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xEE0F172A))
                                .border(1.dp, Color(0x99FACC15), RoundedCornerShape(50))
                                .padding(horizontal = 18.dp, vertical = 9.dp)
                        ) {
                            Text(
                                toast,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
