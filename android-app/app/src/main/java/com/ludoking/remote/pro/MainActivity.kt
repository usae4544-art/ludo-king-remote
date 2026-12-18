package com.ludoking.remote.pro

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.core.content.ContextCompat
import com.ludoking.remote.pro.ui.GameScreen
import com.ludoking.remote.pro.ui.HomeScreen
import com.ludoking.remote.pro.ui.OnlineRoomScreen
import com.ludoking.remote.pro.ui.RemoteScreen
import com.ludoking.remote.pro.viewmodel.AppRoute
import com.ludoking.remote.pro.viewmodel.LudoViewModel

class MainActivity : ComponentActivity() {

    private val vm: LudoViewModel by viewModels()

    private val avPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val mic = result[Manifest.permission.RECORD_AUDIO]
            ?: (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        val cam = result[Manifest.permission.CAMERA]
            ?: (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
        vm.onAvPermissionsResult(micGranted = mic, camGranted = cam)
    }

    private fun requestAvPermissions() {
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val hasCam = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (hasMic && hasCam) {
            vm.onAvPermissionsResult(micGranted = true, camGranted = true)
        } else {
            avPermissionLauncher.launch(
                arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
            )
        }
    }

    private fun shareOnlineInvite() {
        val shareText = vm.buildShareInviteText()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Ludo King Online Room Invite")
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        startActivity(Intent.createChooser(intent, "Share Room Link"))
    }

    private fun handleDeepLink(intent: Intent?) {
        val roomParam = intent?.data?.getQueryParameter("room")?.filter { it.isDigit() }
        if (!roomParam.isNullOrEmpty() && roomParam.length == 6) {
            vm.openOnlineRoomWithCode(roomParam)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLink(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleDeepLink(intent)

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
            val localTrack by vm.localVideoTrack.collectAsState()
            val remoteTracks by vm.remoteVideoTracks.collectAsState()

            MaterialTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    when (state.route) {
                        AppRoute.HOME -> HomeScreen(
                            state = state,
                            onEditProfile = vm::updateProfile,
                            onUploadAvatarPhoto = vm::uploadAvatarPhoto,
                            onRemoveAvatarPhoto = vm::removeAvatarPhoto,
                            onSelectTheme = vm::selectTheme,
                            onSelectPawnModel = vm::selectPawnModel,
                            onToggleSound = vm::toggleSound,
                            onPrepareSetup = vm::prepareSetupForMode,
                            onSelectSetupPreset = vm::selectSetupPreset,
                            onCycleSeatRole = vm::cycleSeatRole,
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
                            localVideoTrack = localTrack,
                            remoteVideoTracks = remoteTracks,
                            eglBase = vm.getRtcEglBase(),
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
                            onToggleMic = vm::toggleOnlineMic,
                            onToggleCam = vm::toggleOnlineCam,
                            onFlipCam = vm::flipOnlineCamera,
                            onRequestAvPermissions = { requestAvPermissions() },
                            onOpenChat = vm::openChatSheet,
                            onCloseChat = vm::closeChatSheet,
                            onSendChat = vm::sendOnlineChat,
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
                            localVideoTrack = localTrack,
                            remoteVideoTracks = remoteTracks,
                            eglBase = vm.getRtcEglBase(),
                            inviteUrl = vm.getOnlineRoomInviteUrl(),
                            onBack = vm::closeOnlineRoomScreen,
                            onUpdateUi = vm::updateOnlineUi,
                            onCreateRoom = vm::createOnlineRoom,
                            onJoinRoom = vm::joinOnlineRoom,
                            onStartMatch = vm::startOnlineMatch,
                            onCopyCode = vm::copyCode,
                            onCopyInviteLink = { vm.copyCode(vm.getOnlineRoomInviteUrl()) },
                            onShareInviteLink = { shareOnlineInvite() },
                            onRequestAvPermissions = { requestAvPermissions() },
                            onToggleMic = vm::toggleOnlineMic,
                            onToggleCam = vm::toggleOnlineCam,
                            onOpenChat = vm::openChatSheet,
                            onCloseChat = vm::closeChatSheet,
                            onSendChat = vm::sendOnlineChat,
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
