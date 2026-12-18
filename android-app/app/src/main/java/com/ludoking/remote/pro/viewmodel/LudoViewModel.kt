package com.ludoking.remote.pro.viewmodel

import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ludoking.remote.pro.audio.SoundEngine
import com.ludoking.remote.pro.data.ProfileStore
import com.ludoking.remote.pro.engine.BoardGeometry
import com.ludoking.remote.pro.engine.BoardPoint
import com.ludoking.remote.pro.engine.LudoEngine
import com.ludoking.remote.pro.model.ActiveChatBubble
import com.ludoking.remote.pro.model.BoardTheme
import com.ludoking.remote.pro.model.BotDifficulty
import com.ludoking.remote.pro.model.CharacterStyle
import com.ludoking.remote.pro.model.ChatMessage
import com.ludoking.remote.pro.model.GameMode
import com.ludoking.remote.pro.model.LegalMove
import com.ludoking.remote.pro.model.MatchState
import com.ludoking.remote.pro.model.MoveKind
import com.ludoking.remote.pro.model.OnlineMember
import com.ludoking.remote.pro.model.OnlineRoomUiState
import com.ludoking.remote.pro.model.PawnModel
import com.ludoking.remote.pro.model.PeerMediaState
import com.ludoking.remote.pro.model.PlayerColor
import com.ludoking.remote.pro.model.PlayerProfile
import com.ludoking.remote.pro.model.RemoteSyncState
import com.ludoking.remote.pro.model.SeatRole
import com.ludoking.remote.pro.model.TurnPhase
import com.ludoking.remote.pro.network.AppUpdateInfo
import com.ludoking.remote.pro.network.HybridRelayClient
import com.ludoking.remote.pro.network.MatchJsonCodec
import com.ludoking.remote.pro.network.RelayChannelConfig
import com.ludoking.remote.pro.network.RelayRole
import com.ludoking.remote.pro.network.RelayStatus
import com.ludoking.remote.pro.network.RtcMeshManager
import com.ludoking.remote.pro.network.UpdateManager
import org.webrtc.EglBase
import org.webrtc.VideoTrack
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.sin

enum class AppRoute {
    HOME,
    GAME,
    REMOTE,
    ONLINE_ROOM
}

data class MatchSetupConfig(
    val mode: GameMode = GameMode.PASS_AND_PLAY,
    val playerCount: Int = 2,
    val difficulty: BotDifficulty = BotDifficulty.SMART,
    val humanColor: PlayerColor = PlayerColor.BLUE,
    val threeSixesRule: Boolean = true,
    val quickWithBots: Boolean = true,
    val quickRules: Boolean = false,
    val seatRoles: Map<PlayerColor, SeatRole> = mapOf(
        PlayerColor.BLUE to SeatRole.HUMAN,
        PlayerColor.RED to SeatRole.OFF,
        PlayerColor.GREEN to SeatRole.AI,
        PlayerColor.YELLOW to SeatRole.OFF
    ),
    val names: Map<PlayerColor, String> = mapOf(
        PlayerColor.BLUE to "Player 1",
        PlayerColor.RED to "Robo Red",
        PlayerColor.GREEN to "Robo Green",
        PlayerColor.YELLOW to "Robo Yellow"
    )
)

data class AnimatingPawn(
    val color: PlayerColor,
    val tokenIdx: Int,
    val point: BoardPoint,
    val hopScale: Float
)

data class BoardBurst(
    val point: BoardPoint,
    val color: PlayerColor,
    val isCapture: Boolean,
    val label: String = "",
    val id: Long
)

data class RemoteUiState(
    val inputCode: String = "",
    val recentCode: String = "",
    val connecting: Boolean = false,
    val connected: Boolean = false,
    val errorMsg: String = "",
    val relayStatus: RelayStatus = RelayStatus(),
    val syncState: RemoteSyncState = RemoteSyncState(),
    val filterColor: PlayerColor? = null,
    val queuedTurnId: Int? = null,
    val queuedValue: Int? = null,
    val mapExpanded: Boolean = false
)

data class UpdateDialogState(
    val info: AppUpdateInfo? = null,
    val checking: Boolean = false,
    val downloading: Boolean = false,
    val progress: Int = 0,
    val statusText: String = ""
)

data class AppUiState(
    val route: AppRoute = AppRoute.HOME,
    val profile: PlayerProfile = PlayerProfile(),
    val avatarBitmap: ImageBitmap? = null,
    val setup: MatchSetupConfig = MatchSetupConfig(),
    val match: MatchState? = null,
    val legalMoves: List<LegalMove> = emptyList(),
    val rollingFace: Int? = null,
    val animatingPawn: AnimatingPawn? = null,
    val trailPoints: List<BoardPoint> = emptyList(),
    val returningPawn: AnimatingPawn? = null,
    val burst: BoardBurst? = null,
    val hostPairingCode: String = "492817",
    val hostRelayStatus: RelayStatus = RelayStatus(),
    val remotePeerConnected: Boolean = false,
    val remoteTransportLabel: String = "",
    val showLobbyCode: Boolean = false,
    val showSettingsDialog: Boolean = false,
    val showPairingDialog: Boolean = false,
    val remoteUi: RemoteUiState = RemoteUiState(),
    val onlineUi: OnlineRoomUiState = OnlineRoomUiState(),
    val updateState: UpdateDialogState = UpdateDialogState(),
    val toastMessage: String? = null
)

class LudoViewModel(application: Application) : AndroidViewModel(application) {

    private val store = ProfileStore(application)
    private val sound = SoundEngine(application)

    private val _ui = MutableStateFlow(
        AppUiState(
            profile = store.loadProfile(),
            avatarBitmap = store.loadAvatarBitmap()?.asImageBitmap(),
            hostPairingCode = store.loadOrGenerateHostCode(),
            remoteUi = RemoteUiState(recentCode = store.loadLastRemoteCode())
        )
    )
    val ui: StateFlow<AppUiState> = _ui.asStateFlow()

    private var hostRelay: HybridRelayClient? = null
    private var remoteRelay: HybridRelayClient? = null
    private var onlineRelay: HybridRelayClient? = null
    private var remotePeerSeenAt: Long = 0L
    private val seenChatIds = LinkedHashSet<String>()

    private val rtcMesh = RtcMeshManager(application) { toPeerId, signalKind, payload ->
        val relay = onlineRelay ?: return@RtcMeshManager
        relay.send(
            JSONObject()
                .put("type", "RTC_SIGNAL")
                .put("fromPeerId", relay.selfId)
                .put("toPeerId", toPeerId)
                .put("signalKind", signalKind)
                .put("payload", payload)
        )
    }

    val localVideoTrack: StateFlow<VideoTrack?> = rtcMesh.localVideoTrack
    val remoteVideoTracks: StateFlow<Map<String, VideoTrack>> = rtcMesh.remoteVideoTracks
    fun getRtcEglBase(): EglBase? = rtcMesh.eglBase

    private var turnJob: Job? = null
    private var remoteConnectJob: Job? = null
    private var onlineConnectJob: Job? = null
    private var toastJob: Job? = null

    init {
        val prof = _ui.value.profile
        sound.soundEnabled = prof.soundEnabled
        sound.hapticEnabled = prof.hapticEnabled
        updateSetupHumanName(prof.name)
        startHostRelay(_ui.value.hostPairingCode)
        startHeartbeatLoop()
        checkForUpdates(manual = false)
    }

    private fun updateSetupHumanName(name: String) {
        _ui.update { cur ->
            val updated = cur.setup.names.toMutableMap()
            updated[cur.setup.humanColor] = name.ifBlank { "Player 1" }
            cur.copy(setup = cur.setup.copy(names = updated))
        }
    }

    private fun startHeartbeatLoop() {
        viewModelScope.launch {
            while (true) {
                delay(4000)
                val seen = remotePeerSeenAt
                val alive = seen > 0L && (System.currentTimeMillis() - seen < 35_000L)
                if (_ui.value.remotePeerConnected != alive) {
                    _ui.update { it.copy(remotePeerConnected = alive) }
                }
                if (seen > 0L && System.currentTimeMillis() - seen < 90_000L) {
                    broadcastHostState()
                }
            }
        }
    }

    // ================= IN-APP AUTO-UPDATER =================

    fun checkForUpdates(manual: Boolean) {
        if (manual) {
            _ui.update { it.copy(updateState = it.updateState.copy(checking = true)) }
        }
        UpdateManager.checkLatestRelease { info ->
            viewModelScope.launch {
                _ui.update { cur ->
                    cur.copy(
                        updateState = cur.updateState.copy(
                            checking = false,
                            info = if (info.hasUpdate) info else null
                        )
                    )
                }
                if (manual && !info.hasUpdate) {
                    showToast(info.message)
                }
            }
        }
    }

    fun dismissUpdateDialog() {
        _ui.update {
            it.copy(updateState = UpdateDialogState())
        }
    }

    fun startApkUpdate(activity: Activity) {
        val info = _ui.value.updateState.info ?: return
        _ui.update {
            it.copy(
                updateState = it.updateState.copy(
                    downloading = true,
                    progress = 0,
                    statusText = "Starting download..."
                )
            )
        }
        UpdateManager.downloadAndInstallApk(
            activity = activity,
            apkUrl = info.downloadUrl,
            versionTag = info.versionTag,
            onProgress = { pct, msg ->
                _ui.update {
                    it.copy(
                        updateState = it.updateState.copy(
                            downloading = pct < 100,
                            progress = pct,
                            statusText = msg
                        )
                    )
                }
            },
            onError = { err ->
                viewModelScope.launch {
                    _ui.update {
                        it.copy(
                            updateState = it.updateState.copy(
                                downloading = false,
                                statusText = err
                            )
                        )
                    }
                    showToast(err)
                }
            }
        )
    }

    // ================= PROFILE & SETTINGS =================

    fun updateProfile(name: String, avatarIndex: Int, style: CharacterStyle = _ui.value.profile.characterStyle) {
        val cleanName = name.trim().ifEmpty { "King" }.take(14)
        val next = _ui.value.profile.copy(
            name = cleanName,
            avatarIndex = avatarIndex,
            characterStyle = style
        )
        store.saveProfile(next)
        _ui.update { it.copy(profile = next) }
        updateSetupHumanName(cleanName)
        showToast("3D Profile saved")
    }

    fun uploadAvatarPhoto(uri: Uri) {
        viewModelScope.launch {
            val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                store.saveAvatarFromUri(uri)
            }
            if (bmp != null) {
                val next = _ui.value.profile.copy(hasCustomPhoto = true)
                store.saveProfile(next)
                _ui.update { it.copy(profile = next, avatarBitmap = bmp.asImageBitmap()) }
                showToast("3D Character photo updated!")
            } else {
                showToast("Photo load nahi ho payi")
            }
        }
    }

    fun removeAvatarPhoto() {
        store.clearAvatarPhoto()
        val next = _ui.value.profile.copy(hasCustomPhoto = false)
        store.saveProfile(next)
        _ui.update { it.copy(profile = next, avatarBitmap = null) }
        showToast("Photo removed")
    }

    fun selectTheme(theme: BoardTheme) {
        val next = _ui.value.profile.copy(selectedTheme = theme)
        store.saveProfile(next)
        _ui.update { it.copy(profile = next) }
    }

    fun selectPawnModel(model: PawnModel) {
        val next = _ui.value.profile.copy(selectedPawnModel = model)
        store.saveProfile(next)
        _ui.update { it.copy(profile = next) }
    }

    fun toggleSound() {
        val next = _ui.value.profile.copy(soundEnabled = !_ui.value.profile.soundEnabled)
        sound.soundEnabled = next.soundEnabled
        store.saveProfile(next)
        _ui.update { it.copy(profile = next) }
    }

    fun toggleLobbyCodeVisibility() {
        _ui.update { it.copy(showLobbyCode = !it.showLobbyCode) }
    }

    fun openSettingsDialog() {
        _ui.update { it.copy(showSettingsDialog = true) }
    }

    fun closeSettingsDialog() {
        _ui.update { it.copy(showSettingsDialog = false) }
    }

    fun openPairingDialog() {
        _ui.update { it.copy(showSettingsDialog = false, showPairingDialog = true) }
    }

    fun closePairingDialog() {
        _ui.update { it.copy(showPairingDialog = false) }
    }

    fun copyCode(code: String) {
        val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Code", code))
        showToast("Code copied: ${formatCode(code)}")
    }

    fun rotateHostCode() {
        val fresh = store.generatePairingCode()
        store.saveHostCode(fresh)
        remotePeerSeenAt = 0L
        _ui.update {
            it.copy(
                hostPairingCode = fresh,
                remotePeerConnected = false,
                remoteTransportLabel = ""
            )
        }
        startHostRelay(fresh)
        showToast("New pairing code: ${formatCode(fresh)}")
    }

    fun showToast(msg: String) {
        toastJob?.cancel()
        _ui.update { it.copy(toastMessage = msg) }
        toastJob = viewModelScope.launch {
            delay(2500)
            _ui.update { it.copy(toastMessage = null) }
        }
    }

    // ================= SETUP & OFFLINE/ONLINE GAME FLOW =================

    fun prepareSetupForMode(mode: GameMode, defaultCount: Int = 2) {
        val profileName = _ui.value.profile.name.trim().ifEmpty { "You" }
        _ui.update { cur ->
            val withMode = applyPresetToConfig(
                cfg = cur.setup.copy(mode = mode, quickRules = (mode == GameMode.QUICK_LUDO)),
                count = defaultCount.coerceIn(2, 4),
                humanDisplayName = profileName
            )
            cur.copy(setup = withMode)
        }
    }

    fun selectSetupPreset(count: Int) {
        val profileName = _ui.value.profile.name.trim().ifEmpty { "You" }
        _ui.update { cur ->
            cur.copy(setup = applyPresetToConfig(cur.setup, count.coerceIn(2, 4), profileName))
        }
    }

    fun cycleSeatRole(color: PlayerColor) {
        val profileName = _ui.value.profile.name.trim().ifEmpty { "You" }
        _ui.update { cur ->
            val cfg = cur.setup
            val roles = cfg.seatRoles.toMutableMap()
            val names = cfg.names.toMutableMap()
            val currentRole = roles[color] ?: SeatRole.OFF
            val allowAi = cfg.mode != GameMode.PASS_AND_PLAY || cfg.seatRoles.values.any { it == SeatRole.AI }

            val candidateOrder = if (cfg.mode == GameMode.VS_COMPUTER || cfg.mode == GameMode.QUICK_LUDO || allowAi) {
                listOf(SeatRole.HUMAN, SeatRole.AI, SeatRole.OFF)
            } else {
                listOf(SeatRole.HUMAN, SeatRole.OFF)
            }

            var nextRole = currentRole
            val startIdx = candidateOrder.indexOf(currentRole).coerceAtLeast(0)
            for (step in 1..candidateOrder.size) {
                val cand = candidateOrder[(startIdx + step) % candidateOrder.size]
                roles[color] = cand
                val activeCount = PlayerColor.entries.count { (roles[it] ?: SeatRole.OFF) != SeatRole.OFF }
                val humanCount = PlayerColor.entries.count { roles[it] == SeatRole.HUMAN }
                if (activeCount >= 2 && humanCount >= 1) {
                    nextRole = cand
                    break
                }
            }
            roles[color] = nextRole

            // Update default placeholder label cleanly while preserving custom user-typed names
            val curName = names[color].orEmpty().trim()
            val isDefaultPlaceholder = curName.isEmpty() ||
                curName == "You" ||
                curName == profileName ||
                curName.startsWith("Player ") ||
                curName.startsWith("Robo ") ||
                curName.startsWith("Bot ")
            if (isDefaultPlaceholder) {
                val totalHumans = roles.count { it.value == SeatRole.HUMAN }
                val niceColor = color.title.lowercase().replaceFirstChar { it.uppercase() }
                names[color] = when (nextRole) {
                    SeatRole.HUMAN -> if (totalHumans == 1) profileName else "Player ${BoardGeometry.defaultActiveColors(4).indexOf(color) + 1}"
                    SeatRole.AI -> "Robo $niceColor"
                    SeatRole.OFF -> curName.ifEmpty { "Robo $niceColor" }
                }
            }

            val orderedActive = BoardGeometry.defaultActiveColors(4).filter { (roles[it] ?: SeatRole.OFF) != SeatRole.OFF }
            val safeHuman = orderedActive.firstOrNull { roles[it] == SeatRole.HUMAN } ?: cfg.humanColor
            val hasAi = orderedActive.any { roles[it] == SeatRole.AI }
            cur.copy(
                setup = cfg.copy(
                    seatRoles = roles,
                    names = names,
                    playerCount = orderedActive.size.coerceIn(2, 4),
                    humanColor = safeHuman,
                    quickWithBots = if (cfg.mode == GameMode.QUICK_LUDO) hasAi else cfg.quickWithBots
                )
            )
        }
    }

    private fun applyPresetToConfig(
        cfg: MatchSetupConfig,
        count: Int,
        humanDisplayName: String
    ): MatchSetupConfig {
        val activeColors = BoardGeometry.defaultActiveColors(count)
        val useBots = cfg.mode == GameMode.VS_COMPUTER || (cfg.mode == GameMode.QUICK_LUDO && cfg.quickWithBots)
        val primaryHuman = if (activeColors.contains(cfg.humanColor)) cfg.humanColor else activeColors.first()
        val roles = mutableMapOf<PlayerColor, SeatRole>()
        val names = cfg.names.toMutableMap()
        var humanSlotNum = 1

        for (color in BoardGeometry.defaultActiveColors(4)) {
            val role = when {
                !activeColors.contains(color) -> SeatRole.OFF
                useBots && color != primaryHuman -> SeatRole.AI
                else -> SeatRole.HUMAN
            }
            roles[color] = role
            val curName = names[color].orEmpty().trim()
            val isDefaultPlaceholder = curName.isEmpty() ||
                curName == "You" ||
                curName == humanDisplayName ||
                curName.startsWith("Player ") ||
                curName.startsWith("Robo ") ||
                curName.startsWith("Bot ")
            if (isDefaultPlaceholder && role != SeatRole.OFF) {
                val niceColor = color.title.lowercase().replaceFirstChar { it.uppercase() }
                names[color] = when (role) {
                    SeatRole.HUMAN -> if (useBots || humanSlotNum == 1) humanDisplayName else "Player $humanSlotNum"
                    SeatRole.AI -> "Robo $niceColor"
                    SeatRole.OFF -> curName
                }
            }
            if (role == SeatRole.HUMAN) humanSlotNum++
        }
        return cfg.copy(
            playerCount = activeColors.size,
            humanColor = primaryHuman,
            seatRoles = roles,
            names = names
        )
    }

    fun updateSetup(transform: (MatchSetupConfig) -> MatchSetupConfig) {
        _ui.update { cur ->
            val next = transform(cur.setup)
            val orderedActive = BoardGeometry.defaultActiveColors(4).filter { (next.seatRoles[it] ?: SeatRole.OFF) != SeatRole.OFF }
            val validColors = if (orderedActive.size >= 2) orderedActive else BoardGeometry.defaultActiveColors(next.playerCount)
            val safeHuman = validColors.firstOrNull { next.seatRoles[it] == SeatRole.HUMAN }
                ?: if (validColors.contains(next.humanColor)) next.humanColor else validColors.first()
            cur.copy(setup = next.copy(playerCount = validColors.size, humanColor = safeHuman))
        }
    }

    fun startMatch(setupOverride: MatchSetupConfig? = null) {
        turnJob?.cancel()
        leaveOnlineRoom()
        val cfg = setupOverride ?: _ui.value.setup
        val customActive = BoardGeometry.defaultActiveColors(4).filter { (cfg.seatRoles[it] ?: SeatRole.OFF) != SeatRole.OFF }
        val activeColors = if (customActive.size >= 2) customActive else BoardGeometry.defaultActiveColors(cfg.playerCount)
        val aiColors = activeColors.filter { cfg.seatRoles[it] == SeatRole.AI }.toSet()
        val resolvedHuman = activeColors.firstOrNull { !aiColors.contains(it) } ?: cfg.humanColor
        val match = LudoEngine.createMatch(
            playerCount = activeColors.size,
            mode = cfg.mode,
            difficulty = cfg.difficulty,
            activeColors = activeColors,
            humanColor = resolvedHuman,
            customNames = cfg.names,
            threeSixesRule = cfg.threeSixesRule,
            quickWithBots = aiColors.isNotEmpty() || cfg.quickWithBots,
            aiColors = if (aiColors.isNotEmpty() || cfg.seatRoles.isNotEmpty()) aiColors else null,
            quickRules = cfg.quickRules || cfg.mode == GameMode.QUICK_LUDO
        )

        _ui.update {
            it.copy(
                route = AppRoute.GAME,
                setup = cfg,
                match = match,
                legalMoves = emptyList(),
                rollingFace = null,
                animatingPawn = null,
                burst = null,
                showSettingsDialog = false,
                showPairingDialog = false
            )
        }
        broadcastHostState()
        scheduleAiTurnIfNeeded()
    }

    fun restartMatch() {
        val cur = _ui.value.match
        if (cur?.mode == GameMode.ONLINE_ROOM) {
            if (_ui.value.onlineUi.isHost) {
                startOnlineMatch()
            } else {
                showToast("Sirf Room Host match restart kar sakta hai.")
            }
            return
        }
        startMatch(_ui.value.setup)
    }

    fun exitMatchToHome() {
        turnJob?.cancel()
        leaveOnlineRoom()
        _ui.update {
            it.copy(
                route = AppRoute.HOME,
                match = null,
                legalMoves = emptyList(),
                rollingFace = null,
                animatingPawn = null,
                burst = null,
                showSettingsDialog = false,
                showPairingDialog = false
            )
        }
        broadcastHostState()
    }

    fun onDiceTapped(color: PlayerColor) {
        val m = _ui.value.match ?: return
        if (m.phase != TurnPhase.ROLL) return
        if (m.currentColor != color) return
        if (m.players[color]?.isAi == true) return

        if (m.mode == GameMode.ONLINE_ROOM) {
            val online = _ui.value.onlineUi
            if (color != online.myColor) return
            if (!online.isHost) {
                sound.playDiceRoll()
                sound.haptic(15)
                _ui.update { cur ->
                    cur.copy(
                        match = cur.match?.copy(
                            phase = TurnPhase.ROLLING,
                            statusMessage = "${m.players[color]?.name} rolling..."
                        ),
                        rollingFace = (1..6).random()
                    )
                }
                onlineRelay?.send(
                    JSONObject()
                        .put("type", "ONLINE_ROLL")
                        .put("turnId", m.turnId)
                        .put("color", color.name.lowercase())
                )
                return
            }
        }
        executeRoll(color)
    }

    private fun executeRoll(color: PlayerColor) {
        val current = _ui.value.match ?: return
        if (current.phase != TurnPhase.ROLL || current.currentColor != color) return

        turnJob?.cancel()
        turnJob = viewModelScope.launch {
            _ui.update {
                it.copy(
                    match = it.match?.copy(
                        phase = TurnPhase.ROLLING,
                        statusMessage = "${current.players[color]?.name} rolling..."
                    ),
                    legalMoves = emptyList()
                )
            }
            broadcastHostState()
            broadcastOnlineMatchState()
            sound.playDiceRoll()
            sound.haptic(15)

            repeat(8) { idx ->
                _ui.update { it.copy(rollingFace = 1 + ((idx * 2 + (0..4).random()) % 6)) }
                delay(65)
            }

            val latest = _ui.value.match ?: return@launch
            if (latest.phase != TurnPhase.ROLLING) return@launch
            val outcome = LudoEngine.resolveDiceRoll(latest)

            _ui.update {
                it.copy(
                    match = outcome.state,
                    legalMoves = outcome.legalMoves,
                    rollingFace = null
                )
            }
            broadcastHostState()
            broadcastOnlineMatchState()

            if (outcome.threeSixesForfeit || outcome.legalMoves.isEmpty()) {
                delay(480)
                scheduleAiTurnIfNeeded()
                return@launch
            }

            val seat = outcome.state.players[color]
            if (seat?.isAi == true) {
                val aiPick = LudoEngine.chooseAiMove(outcome.state, color, outcome.roll, outcome.state.difficulty)
                if (aiPick != null) {
                    delay(380)
                    animateAndCommitMove(color, aiPick)
                }
            } else if (LudoEngine.hasSingleDistinctMove(outcome.legalMoves)) {
                // Show rolled face cleanly for a moment before auto-moving single option
                delay(420)
                animateAndCommitMove(color, outcome.legalMoves.first())
            }
        }
    }

    fun onBoardPawnTapped(color: PlayerColor, tokenIdx: Int) {
        val m = _ui.value.match ?: return
        if (m.phase != TurnPhase.SELECT) return
        if (m.currentColor != color || m.players[color]?.isAi == true) return
        val move = _ui.value.legalMoves.firstOrNull { it.tokenIdx == tokenIdx } ?: return

        if (m.mode == GameMode.ONLINE_ROOM) {
            val online = _ui.value.onlineUi
            if (color != online.myColor) return
            if (!online.isHost) {
                onlineRelay?.send(
                    JSONObject()
                        .put("type", "ONLINE_MOVE")
                        .put("turnId", m.turnId)
                        .put("color", color.name.lowercase())
                        .put("tokenIdx", tokenIdx)
                )
                return
            }
        }

        turnJob?.cancel()
        turnJob = viewModelScope.launch {
            animateAndCommitMove(color, move)
        }
    }

    private suspend fun animateAndCommitMove(color: PlayerColor, move: LegalMove) {
        val before = _ui.value.match ?: return
        _ui.update {
            it.copy(
                match = before.copy(phase = TurnPhase.MOVING),
                legalMoves = emptyList()
            )
        }
        broadcastHostState()
        broadcastOnlineMatchState()

        if (move.kind == MoveKind.UNLOCK) {
            sound.playUnlock()
            val startPt = BoardGeometry.getTokenCoords(color, move.tokenIdx, -1)
            val endPt = BoardGeometry.getTokenCoords(color, move.tokenIdx, 0)
            interpolatePawnStep(color, move.tokenIdx, startPt, endPt, durationMs = 240L, baseScale = 1.15f)
        } else {
            val totalSteps = move.toProgress - move.fromProgress
            val trail = mutableListOf<BoardPoint>()
            for (s in 1..totalSteps) {
                val fromP = move.fromProgress + s - 1
                val toP = move.fromProgress + s
                val p1 = BoardGeometry.getTokenCoords(color, move.tokenIdx, fromP)
                val p2 = BoardGeometry.getTokenCoords(color, move.tokenIdx, toP)
                trail.add(p1)
                if (trail.size > 4) trail.removeAt(0)
                _ui.update { it.copy(trailPoints = trail.toList()) }
                sound.playHop(s - 1)
                interpolatePawnStep(color, move.tokenIdx, p1, p2, durationMs = 150L)
            }
        }
        _ui.update { it.copy(trailPoints = emptyList()) }

        val currentBeforeCommit = _ui.value.match ?: return
        val committed = LudoEngine.commitTokenMove(currentBeforeCommit, move.tokenIdx)

        var burst: BoardBurst? = null
        if (committed.lastCaptures.isNotEmpty()) {
            sound.playCapture()
            sound.haptic(45)
            val cutPt = BoardGeometry.getTokenCoords(color, move.tokenIdx, move.toProgress)
            burst = BoardBurst(
                point = cutPt,
                color = color,
                isCapture = true,
                label = "CUT! 💥",
                id = System.currentTimeMillis()
            )
            // Keep attacking pawn planted visually on the cut cell while captured pawn flies back
            _ui.update { cur ->
                val curMatch = cur.match
                val updatedTokens = curMatch?.tokens?.toMutableMap()?.apply {
                    val list = get(color).orEmpty().toMutableList()
                    if (move.tokenIdx in list.indices) {
                        list[move.tokenIdx] = move.toProgress
                        put(color, list)
                    }
                }
                cur.copy(
                    match = if (curMatch != null && updatedTokens != null) curMatch.copy(tokens = updatedTokens) else curMatch,
                    burst = burst,
                    animatingPawn = null
                )
            }

            // Rewind captured opponent pawn step-by-step back along its exact track path to its Yard!
            val firstCap = committed.lastCaptures.first()
            val capStartProg = (currentBeforeCommit.tokens[firstCap.color]?.getOrNull(firstCap.tokenIdx) ?: 0).coerceIn(0, 50)
            val stepDelayMs = if (capStartProg > 0) (560L / (capStartProg + 2)).coerceIn(14L, 38L) else 45L
            val reverseTrail = mutableListOf<BoardPoint>()
            for (p in capStartProg downTo 0) {
                val pt = BoardGeometry.getTokenCoords(firstCap.color, firstCap.tokenIdx, p)
                reverseTrail.add(pt)
                if (reverseTrail.size > 5) reverseTrail.removeAt(0)
                val hopBounce = if (p % 2 == 0) 1.18f else 0.98f
                _ui.update {
                    it.copy(
                        trailPoints = reverseTrail.toList(),
                        returningPawn = AnimatingPawn(
                            color = firstCap.color,
                            tokenIdx = firstCap.tokenIdx,
                            point = pt,
                            hopScale = hopBounce
                        )
                    )
                }
                if (p % 5 == 0) sound.playHop(0)
                delay(stepDelayMs)
            }
            val startTrackPt = BoardGeometry.getTokenCoords(firstCap.color, firstCap.tokenIdx, 0)
            val yardPt = BoardGeometry.getTokenCoords(firstCap.color, firstCap.tokenIdx, -1)
            for (f in 1..4) {
                val t = f.toFloat() / 4f
                val arc = sin(t * PI).toFloat()
                _ui.update {
                    it.copy(
                        trailPoints = emptyList(),
                        returningPawn = AnimatingPawn(
                            color = firstCap.color,
                            tokenIdx = firstCap.tokenIdx,
                            point = BoardPoint(
                                startTrackPt.x + (yardPt.x - startTrackPt.x) * t,
                                startTrackPt.y + (yardPt.y - startTrackPt.y) * t - 0.65f * arc
                            ),
                            hopScale = 1f + 0.25f * arc
                        )
                    )
                }
                delay(30)
            }
            _ui.update { it.copy(trailPoints = emptyList()) }
        } else if (committed.lastReachedHome) {
            sound.playHome()
            sound.haptic(30)
            burst = BoardBurst(
                point = BoardGeometry.getTokenCoords(color, move.tokenIdx, move.toProgress),
                color = color,
                isCapture = false,
                label = "HOME! 👑",
                id = System.currentTimeMillis()
            )
        } else if (move.kind == MoveKind.UNLOCK) {
            burst = BoardBurst(
                point = BoardGeometry.getTokenCoords(color, move.tokenIdx, 0),
                color = color,
                isCapture = false,
                label = "OUT!",
                id = System.currentTimeMillis()
            )
        }

        _ui.update {
            it.copy(
                match = committed,
                animatingPawn = null,
                returningPawn = null,
                burst = burst
            )
        }
        broadcastHostState()
        broadcastOnlineMatchState()

        if (burst != null) {
            viewModelScope.launch {
                delay(650)
                if (_ui.value.burst?.id == burst.id) {
                    _ui.update { it.copy(burst = null) }
                }
            }
        }

        if (committed.phase == TurnPhase.FINISHED) {
            sound.playVictory()
            recordMatchFinished(committed)
            return
        }

        scheduleAiTurnIfNeeded()
    }

    private suspend fun interpolatePawnStep(
        color: PlayerColor,
        tokenIdx: Int,
        from: BoardPoint,
        to: BoardPoint,
        durationMs: Long,
        baseScale: Float = 1f
    ) {
        val frames = 6
        val frameDelay = (durationMs / frames).coerceAtLeast(16L)
        for (f in 1..frames) {
            val t = f.toFloat() / frames
            val x = from.x + (to.x - from.x) * t
            val y = from.y + (to.y - from.y) * t
            val arc = sin(t * PI).toFloat()
            val hopScale = baseScale + 0.30f * arc
            _ui.update {
                it.copy(
                    animatingPawn = AnimatingPawn(
                        color = color,
                        tokenIdx = tokenIdx,
                        point = BoardPoint(x, y - 0.25f * arc),
                        hopScale = hopScale
                    )
                )
            }
            delay(frameDelay)
        }
    }

    private fun scheduleAiTurnIfNeeded() {
        val m = _ui.value.match ?: return
        if (m.phase != TurnPhase.ROLL) return
        val col = m.currentColor
        if (m.players[col]?.isAi != true) return

        turnJob?.cancel()
        turnJob = viewModelScope.launch {
            val waitMs = if (_ui.value.remotePeerConnected) 1300L else 720L
            delay(waitMs)
            val latest = _ui.value.match ?: return@launch
            if (latest.phase == TurnPhase.ROLL && latest.currentColor == col) {
                executeRoll(col)
            }
        }
    }

    private fun recordMatchFinished(finished: MatchState) {
        val cur = _ui.value.profile
        val winner = finished.winners.firstOrNull()
        val humanWon = if (finished.mode == GameMode.ONLINE_ROOM) {
            winner == _ui.value.onlineUi.myColor
        } else {
            winner != null && finished.players[winner]?.isAi == false
        }
        val next = cur.copy(
            gamesPlayed = cur.gamesPlayed + 1,
            wins = cur.wins + (if (humanWon) 1 else 0),
            coins = cur.coins + (if (humanWon) 150 else 35)
        )
        store.saveProfile(next)
        _ui.update { it.copy(profile = next) }
    }

    // ================= ONLINE MULTIPLAYER ROOM MODE =================

    fun openOnlineRoomScreen() {
        val profName = _ui.value.profile.name
        _ui.update {
            it.copy(
                route = AppRoute.ONLINE_ROOM,
                onlineUi = OnlineRoomUiState(playerName = profName)
            )
        }
    }

    fun openOnlineRoomWithCode(rawCode: String) {
        val clean = rawCode.filter { it.isDigit() }.take(6)
        val profName = _ui.value.profile.name
        _ui.update {
            it.copy(
                route = AppRoute.ONLINE_ROOM,
                onlineUi = OnlineRoomUiState(
                    playerName = profName,
                    joinCodeInput = clean
                )
            )
        }
        if (clean.length == 6) {
            joinOnlineRoom()
        }
    }

    fun getOnlineRoomInviteUrl(): String {
        val code = _ui.value.onlineUi.roomCode
        return "https://usae4544-art.github.io/ludo-king-remote/?room=$code"
    }

    fun buildShareInviteText(): String {
        val code = _ui.value.onlineUi.roomCode
        return "Aao mere saath Ludo King khelo! 👑🎲\nRoom Code: $code\nDirect Play Link (App na ho tab bhi browser me chalega): ${getOnlineRoomInviteUrl()}"
    }

    fun closeOnlineRoomScreen() {
        leaveOnlineRoom()
        _ui.update { it.copy(route = AppRoute.HOME) }
    }

    fun updateOnlineUi(transform: (OnlineRoomUiState) -> OnlineRoomUiState) {
        _ui.update { it.copy(onlineUi = transform(it.onlineUi)) }
    }

    fun createOnlineRoom() {
        leaveOnlineRoom()
        val code = store.generatePairingCode()
        val myName = _ui.value.onlineUi.playerName.trim().ifEmpty { _ui.value.profile.name }
        val targetCount = _ui.value.onlineUi.targetPlayerCount
        val quick = _ui.value.onlineUi.quickMode
        val firstColor = BoardGeometry.defaultActiveColors(targetCount).first()

        val relay = HybridRelayClient(
            context = getApplication(),
            role = RelayRole.HOST,
            pairingCode = code,
            channelConfig = RelayChannelConfig.ONLINE_ROOM,
            onMessage = { msg, _ -> handleOnlineHostMessage(msg) },
            onStatusChange = {}
        )
        onlineRelay = relay

        val hostMember = OnlineMember(
            peerId = relay.selfId,
            name = myName,
            color = firstColor,
            isHost = true
        )

        _ui.update {
            it.copy(
                onlineUi = it.onlineUi.copy(
                    isHost = true,
                    roomCode = code,
                    inRoom = true,
                    connecting = false,
                    myColor = firstColor,
                    members = listOf(hostMember),
                    statusMessage = "Room ready! Doston ko code $code share karein.",
                    errorMsg = ""
                )
            )
        }
        relay.send(MatchJsonCodec.encodeOnlineLobby(code, targetCount, quick, listOf(hostMember)))
    }

    fun joinOnlineRoom() {
        val raw = _ui.value.onlineUi.joinCodeInput.filter { it.isDigit() }.take(6)
        if (raw.length != 6) {
            updateOnlineUi { it.copy(errorMsg = "6 digits ka sahi Room Code daalein.") }
            return
        }
        leaveOnlineRoom()
        val myName = _ui.value.onlineUi.playerName.trim().ifEmpty { _ui.value.profile.name }

        _ui.update {
            it.copy(
                onlineUi = it.onlineUi.copy(
                    isHost = false,
                    roomCode = raw,
                    connecting = true,
                    inRoom = false,
                    errorMsg = "",
                    statusMessage = "Room $raw me connect ho raha hai..."
                )
            )
        }

        val relay = HybridRelayClient(
            context = getApplication(),
            role = RelayRole.REMOTE,
            pairingCode = raw,
            channelConfig = RelayChannelConfig.ONLINE_ROOM,
            onMessage = { msg, _ -> handleOnlineGuestMessage(msg) },
            onStatusChange = { status ->
                if (status.online && !_ui.value.onlineUi.inRoom) {
                    sendOnlineJoinPacket(myName)
                }
            }
        )
        onlineRelay = relay

        onlineConnectJob = viewModelScope.launch {
            repeat(9) {
                if (_ui.value.onlineUi.inRoom) return@launch
                sendOnlineJoinPacket(myName)
                delay(1100)
            }
            if (!_ui.value.onlineUi.inRoom) {
                leaveOnlineRoom()
                updateOnlineUi {
                    it.copy(
                        connecting = false,
                        errorMsg = "Room nahi mila! Check karein ki Host ne yahi Room Code banaya hai."
                    )
                }
            }
        }
    }

    private fun sendOnlineJoinPacket(name: String) {
        onlineRelay?.send(
            JSONObject()
                .put("type", "ONLINE_JOIN")
                .put("name", name)
        )
    }

    private fun handleOnlineHostMessage(msg: JSONObject) {
        val type = msg.optString("type")
        val senderId = msg.optString("senderId", "")
        if (senderId.isEmpty()) return

        if (type == "ONLINE_JOIN") {
            val oui = _ui.value.onlineUi
            if (!oui.inRoom || !oui.isHost) return
            val existing = oui.members.firstOrNull { it.peerId == senderId }
            if (existing != null) {
                onlineRelay?.send(
                    MatchJsonCodec.encodeOnlineLobby(oui.roomCode, oui.targetPlayerCount, oui.quickMode, oui.members)
                )
                broadcastMyMediaState()
                ensureRtcMeshActive()
                _ui.value.match?.let { m ->
                    if (m.mode == GameMode.ONLINE_ROOM) {
                        onlineRelay?.send(MatchJsonCodec.encodeOnlineMatch(m))
                    }
                }
                return
            }

            val allowedColors = BoardGeometry.defaultActiveColors(oui.targetPlayerCount)
            val taken = oui.members.map { it.color }.toSet()
            val freeColor = allowedColors.firstOrNull { !taken.contains(it) } ?: return
            val guestName = msg.optString("name", "Friend").trim().ifEmpty { "Friend" }.take(14)

            val updatedMembers = oui.members + OnlineMember(
                peerId = senderId,
                name = guestName,
                color = freeColor,
                isHost = false
            )
            _ui.update {
                it.copy(
                    onlineUi = it.onlineUi.copy(
                        members = updatedMembers,
                        statusMessage = "$guestName (${freeColor.title}) joined!"
                    )
                )
            }
            onlineRelay?.send(
                MatchJsonCodec.encodeOnlineLobby(oui.roomCode, oui.targetPlayerCount, oui.quickMode, updatedMembers)
            )
            broadcastMyMediaState()
            ensureRtcMeshActive()
            return
        }

        val m = _ui.value.match
        if (type == "ONLINE_CHAT") {
            handleIncomingChat(msg)
            // Forward guest chat to all guests
            onlineRelay?.send(msg)
            return
        }

        if (type == "ONLINE_MEDIA_STATE") {
            val col = PlayerColor.fromKey(msg.optString("color")) ?: return
            val micOn = msg.optBoolean("micOn", true)
            val camOn = msg.optBoolean("camOn", true)
            if (col != _ui.value.onlineUi.myColor) {
                updatePeerMedia(col, micOn, camOn)
            }
            onlineRelay?.send(msg)
            return
        }

        if (type == "RTC_SIGNAL") {
            val toPeerId = msg.optString("toPeerId", "")
            val fromPeerId = msg.optString("fromPeerId", senderId)
            val myId = onlineRelay?.selfId.orEmpty()
            if (toPeerId == myId) {
                val kind = msg.optString("signalKind", "")
                val payload = msg.optJSONObject("payload") ?: return
                rtcMesh.handleSignal(fromPeerId, kind, payload)
            } else if (toPeerId.isNotEmpty()) {
                // Relay signaling packet to target Guest
                onlineRelay?.send(msg)
            }
            return
        }

        if (m == null || m.mode != GameMode.ONLINE_ROOM) return

        if (type == "ONLINE_ROLL") {
            val turnId = msg.optInt("turnId", -1)
            val color = PlayerColor.fromKey(msg.optString("color")) ?: return
            if (m.turnId == turnId && m.phase == TurnPhase.ROLL && m.currentColor == color) {
                executeRoll(color)
            }
        } else if (type == "ONLINE_MOVE") {
            val turnId = msg.optInt("turnId", -1)
            val color = PlayerColor.fromKey(msg.optString("color")) ?: return
            val tokenIdx = msg.optInt("tokenIdx", -1)
            if (m.turnId == turnId && m.phase == TurnPhase.SELECT && m.currentColor == color) {
                val move = LudoEngine.getLegalMoves(m, color, m.diceValue ?: 0)
                    .firstOrNull { it.tokenIdx == tokenIdx } ?: return
                turnJob?.cancel()
                turnJob = viewModelScope.launch {
                    animateAndCommitMove(color, move)
                }
            }
        }
    }

    private fun handleOnlineGuestMessage(msg: JSONObject) {
        val type = msg.optString("type")
        if (type == "ONLINE_LOBBY") {
            val members = MatchJsonCodec.decodeOnlineLobbyMembers(msg)
            val selfId = onlineRelay?.selfId.orEmpty()
            val mine = members.firstOrNull { it.peerId == selfId }
            _ui.update { cur ->
                cur.copy(
                    onlineUi = cur.onlineUi.copy(
                        connecting = false,
                        inRoom = mine != null || members.isNotEmpty(),
                        myColor = mine?.color ?: cur.onlineUi.myColor,
                        targetPlayerCount = msg.optInt("targetCount", cur.onlineUi.targetPlayerCount),
                        quickMode = msg.optBoolean("quickMode", cur.onlineUi.quickMode),
                        members = members,
                        statusMessage = "Connected to room ${cur.onlineUi.roomCode} • Host ke start karne ka wait karein",
                        errorMsg = ""
                    )
                )
            }
            ensureRtcMeshActive()
            return
        }

        if (type == "ONLINE_CHAT") {
            handleIncomingChat(msg)
            return
        }

        if (type == "ONLINE_MEDIA_STATE") {
            val col = PlayerColor.fromKey(msg.optString("color")) ?: return
            val micOn = msg.optBoolean("micOn", true)
            val camOn = msg.optBoolean("camOn", true)
            if (col != _ui.value.onlineUi.myColor) {
                updatePeerMedia(col, micOn, camOn)
            }
            return
        }

        if (type == "RTC_SIGNAL") {
            val toPeerId = msg.optString("toPeerId", "")
            val fromPeerId = msg.optString("fromPeerId", "")
            val myId = onlineRelay?.selfId.orEmpty()
            if (toPeerId == myId && fromPeerId.isNotEmpty()) {
                val kind = msg.optString("signalKind", "")
                val payload = msg.optJSONObject("payload") ?: return
                rtcMesh.handleSignal(fromPeerId, kind, payload)
            }
            return
        }

        if (type == "ONLINE_MATCH_STATE") {
            val myColor = _ui.value.onlineUi.myColor
            val decoded = MatchJsonCodec.decodeOnlineMatch(msg, myColor) ?: return
            val prev = _ui.value.match
            val isMySelectTurn = decoded.phase == TurnPhase.SELECT && decoded.currentColor == myColor
            val legal = if (isMySelectTurn && decoded.diceValue != null) {
                LudoEngine.getLegalMoves(decoded, myColor, decoded.diceValue)
            } else {
                emptyList()
            }

            // Play subtle local feedback on Guest for state transitions
            if (prev != null) {
                if (prev.phase != TurnPhase.ROLLING && decoded.phase == TurnPhase.ROLLING) {
                    sound.playDiceRoll()
                } else if (decoded.lastReachedHome && !prev.lastReachedHome) {
                    sound.playHome()
                } else if (decoded.phase == TurnPhase.FINISHED && prev.phase != TurnPhase.FINISHED) {
                    sound.playVictory()
                    recordMatchFinished(decoded)
                }
            }

            _ui.update { cur ->
                cur.copy(
                    route = AppRoute.GAME,
                    match = decoded,
                    legalMoves = legal,
                    rollingFace = if (decoded.phase == TurnPhase.ROLLING) (1..6).random() else null,
                    onlineUi = cur.onlineUi.copy(connecting = false, inRoom = true)
                )
            }
            ensureRtcMeshActive()
        }
    }

    fun startOnlineMatch() {
        val oui = _ui.value.onlineUi
        if (!oui.isHost || oui.members.size < 2) {
            showToast("Kam se kam 2 players room me join hone chahiye.")
            return
        }

        val activeColors = oui.members.map { it.color }
        val namesMap = oui.members.associate { it.color to it.name }

        val match = LudoEngine.createMatch(
            playerCount = activeColors.size,
            mode = GameMode.ONLINE_ROOM,
            activeColors = activeColors,
            humanColor = oui.myColor,
            customNames = namesMap,
            threeSixesRule = _ui.value.setup.threeSixesRule,
            quickRules = oui.quickMode
        )

        _ui.update {
            it.copy(
                route = AppRoute.GAME,
                match = match,
                legalMoves = emptyList(),
                rollingFace = null,
                animatingPawn = null,
                burst = null
            )
        }
        broadcastOnlineMatchState()
        broadcastHostState()
        ensureRtcMeshActive()
    }

    // ================= ONLINE CAMERA / MIC / IN-GAME CHAT =================

    fun onAvPermissionsResult(micGranted: Boolean, camGranted: Boolean) {
        _ui.update { cur ->
            val myCol = cur.onlineUi.myColor
            val nextMedia = cur.onlineUi.peerMedia + (myCol to PeerMediaState(micGranted, camGranted))
            cur.copy(
                onlineUi = cur.onlineUi.copy(
                    hasAvPermissions = micGranted || camGranted,
                    micEnabled = micGranted,
                    camEnabled = camGranted,
                    peerMedia = nextMedia
                )
            )
        }
        if (_ui.value.onlineUi.inRoom || _ui.value.match?.mode == GameMode.ONLINE_ROOM) {
            ensureRtcMeshActive()
            broadcastMyMediaState()
        }
    }

    private fun ensureRtcMeshActive() {
        val relay = onlineRelay ?: return
        val oui = _ui.value.onlineUi
        val peerIds = oui.members.map { it.peerId }
        if (peerIds.size < 2) return
        rtcMesh.start(
            selfPeerId = relay.selfId,
            peerIds = peerIds,
            micOn = oui.micEnabled,
            camOn = oui.camEnabled
        )
        broadcastMyMediaState()
    }

    fun toggleOnlineMic() {
        val next = !_ui.value.onlineUi.micEnabled
        sound.haptic(12)
        _ui.update { cur ->
            val col = cur.onlineUi.myColor
            val curPeer = cur.onlineUi.peerMedia[col] ?: PeerMediaState()
            cur.copy(
                onlineUi = cur.onlineUi.copy(
                    micEnabled = next,
                    peerMedia = cur.onlineUi.peerMedia + (col to curPeer.copy(micOn = next))
                )
            )
        }
        rtcMesh.setMicEnabled(next)
        broadcastMyMediaState()
    }

    fun toggleOnlineCam() {
        val next = !_ui.value.onlineUi.camEnabled
        sound.haptic(12)
        _ui.update { cur ->
            val col = cur.onlineUi.myColor
            val curPeer = cur.onlineUi.peerMedia[col] ?: PeerMediaState()
            cur.copy(
                onlineUi = cur.onlineUi.copy(
                    camEnabled = next,
                    peerMedia = cur.onlineUi.peerMedia + (col to curPeer.copy(camOn = next))
                )
            )
        }
        rtcMesh.setCamEnabled(next)
        broadcastMyMediaState()
    }

    fun flipOnlineCamera() {
        sound.haptic(10)
        _ui.update { cur ->
            cur.copy(onlineUi = cur.onlineUi.copy(frontCamera = !cur.onlineUi.frontCamera))
        }
        rtcMesh.flipCamera()
    }

    private fun broadcastMyMediaState() {
        val oui = _ui.value.onlineUi
        onlineRelay?.send(
            JSONObject()
                .put("type", "ONLINE_MEDIA_STATE")
                .put("color", oui.myColor.name.lowercase())
                .put("micOn", oui.micEnabled)
                .put("camOn", oui.camEnabled)
        )
    }

    private fun updatePeerMedia(color: PlayerColor, micOn: Boolean, camOn: Boolean) {
        _ui.update { cur ->
            cur.copy(
                onlineUi = cur.onlineUi.copy(
                    peerMedia = cur.onlineUi.peerMedia + (color to PeerMediaState(micOn, camOn))
                )
            )
        }
    }

    fun openChatSheet() {
        _ui.update {
            it.copy(onlineUi = it.onlineUi.copy(chatOpen = true, unreadChatCount = 0))
        }
    }

    fun closeChatSheet() {
        _ui.update {
            it.copy(onlineUi = it.onlineUi.copy(chatOpen = false, unreadChatCount = 0))
        }
    }

    fun sendOnlineChat(rawText: String) {
        val text = rawText.trim().take(120)
        if (text.isEmpty()) return
        val relay = onlineRelay ?: return
        val oui = _ui.value.onlineUi
        val myName = oui.playerName.ifBlank { _ui.value.profile.name }
        val msgId = "chat_${relay.selfId}_${System.currentTimeMillis().toString(36)}"
        val payload = JSONObject()
            .put("type", "ONLINE_CHAT")
            .put("chatId", msgId)
            .put("senderPeerId", relay.selfId)
            .put("senderName", myName)
            .put("senderColor", oui.myColor.name.lowercase())
            .put("text", text)
            .put("chatTs", System.currentTimeMillis())

        handleIncomingChat(payload)
        relay.send(payload)
    }

    private fun handleIncomingChat(msg: JSONObject) {
        val chatId = msg.optString("chatId", "")
        if (chatId.isEmpty()) return
        if (seenChatIds.contains(chatId)) return
        seenChatIds.add(chatId)
        if (seenChatIds.size > 200) {
            seenChatIds.remove(seenChatIds.first())
        }

        val senderColor = PlayerColor.fromKey(msg.optString("senderColor")) ?: PlayerColor.BLUE
        val senderName = msg.optString("senderName", senderColor.title).take(14)
        val text = msg.optString("text", "").take(120)
        if (text.isEmpty()) return

        val entry = ChatMessage(
            id = chatId,
            senderPeerId = msg.optString("senderPeerId", ""),
            senderName = senderName,
            senderColor = senderColor,
            text = text,
            timestamp = msg.optLong("chatTs", System.currentTimeMillis())
        )

        val bubble = ActiveChatBubble(
            messageId = chatId,
            color = senderColor,
            senderName = senderName,
            text = text
        )

        _ui.update { cur ->
            val updatedList = (cur.onlineUi.chatMessages + entry).takeLast(60)
            val incUnread = if (cur.onlineUi.chatOpen) 0 else cur.onlineUi.unreadChatCount + 1
            cur.copy(
                onlineUi = cur.onlineUi.copy(
                    chatMessages = updatedList,
                    unreadChatCount = incUnread,
                    activeBubbles = cur.onlineUi.activeBubbles + (senderColor to bubble)
                )
            )
        }

        if (! _ui.value.onlineUi.chatOpen) {
            sound.playRemoteTap()
        }

        viewModelScope.launch {
            delay(3400)
            _ui.update { cur ->
                val curBubble = cur.onlineUi.activeBubbles[senderColor]
                if (curBubble?.messageId == chatId) {
                    cur.copy(
                        onlineUi = cur.onlineUi.copy(
                            activeBubbles = cur.onlineUi.activeBubbles - senderColor
                        )
                    )
                } else {
                    cur
                }
            }
        }
    }

    private fun broadcastOnlineMatchState() {
        val m = _ui.value.match ?: return
        if (m.mode != GameMode.ONLINE_ROOM || !_ui.value.onlineUi.isHost) return
        onlineRelay?.send(MatchJsonCodec.encodeOnlineMatch(m))
    }

    fun leaveOnlineRoom() {
        onlineConnectJob?.cancel()
        onlineRelay?.close()
        onlineRelay = null
        rtcMesh.stop()
        seenChatIds.clear()
        _ui.update { cur ->
            cur.copy(
                onlineUi = OnlineRoomUiState(playerName = cur.profile.name)
            )
        }
    }

    // ================= HOST REMOTE RELAY (PHONE 1) =================

    private fun startHostRelay(code: String) {
        hostRelay?.close()
        hostRelay = HybridRelayClient(
            context = getApplication(),
            role = RelayRole.HOST,
            pairingCode = code,
            channelConfig = RelayChannelConfig.REMOTE_CONTROL,
            onMessage = { msg, transport -> handleHostMessage(msg, transport) },
            onStatusChange = { status ->
                _ui.update { it.copy(hostRelayStatus = status) }
            }
        )
    }

    private fun handleHostMessage(msg: JSONObject, transport: String) {
        val type = msg.optString("type")
        if (type == "HELLO" || type == "PING") {
            remotePeerSeenAt = System.currentTimeMillis()
            _ui.update {
                it.copy(remotePeerConnected = true, remoteTransportLabel = transport)
            }
            broadcastHostState()
            return
        }

        if (type == "SET_DICE") {
            remotePeerSeenAt = System.currentTimeMillis()
            _ui.update {
                it.copy(remotePeerConnected = true, remoteTransportLabel = transport)
            }
            val currentMatch = _ui.value.match ?: return
            val turnId = msg.optInt("turnId", -1)
            val value = msg.optInt("value", -1)
            val expectedColor = PlayerColor.fromKey(msg.optString("color"))
            val res = LudoEngine.applyRemoteDiceOverride(currentMatch, turnId, value, expectedColor)
            if (res.accepted) {
                _ui.update { it.copy(match = res.state) }
                broadcastHostState()
            }
        }
    }

    private fun broadcastHostState() {
        val relay = hostRelay ?: return
        relay.send(MatchJsonCodec.encodeRemoteSync(_ui.value.match))
    }

    // ================= REMOTE CONTROLLER (PHONE 2) =================

    fun openRemoteMode() {
        _ui.update { it.copy(route = AppRoute.REMOTE) }
    }

    fun closeRemoteMode() {
        disconnectRemote()
        _ui.update { it.copy(route = AppRoute.HOME) }
    }

    fun updateRemoteCodeInput(raw: String) {
        val digits = raw.filter { it.isDigit() }.take(6)
        _ui.update {
            it.copy(remoteUi = it.remoteUi.copy(inputCode = digits, errorMsg = ""))
        }
    }

    fun toggleRemoteMapExpanded() {
        _ui.update {
            it.copy(remoteUi = it.remoteUi.copy(mapExpanded = !it.remoteUi.mapExpanded))
        }
    }

    fun connectRemote(codeOverride: String? = null) {
        val clean = (codeOverride ?: _ui.value.remoteUi.inputCode).filter { it.isDigit() }.take(6)
        if (clean.length != 6) {
            _ui.update {
                it.copy(remoteUi = it.remoteUi.copy(errorMsg = "6 digits ka sahi Pairing Code daalein."))
            }
            return
        }

        disconnectRemote(resetInput = false)
        _ui.update {
            it.copy(
                remoteUi = it.remoteUi.copy(
                    inputCode = clean,
                    connecting = true,
                    connected = false,
                    errorMsg = ""
                )
            )
        }

        remoteRelay = HybridRelayClient(
            context = getApplication(),
            role = RelayRole.REMOTE,
            pairingCode = clean,
            channelConfig = RelayChannelConfig.REMOTE_CONTROL,
            onMessage = { msg, _ -> handleRemoteMessage(clean, msg) },
            onStatusChange = { status ->
                _ui.update { it.copy(remoteUi = it.remoteUi.copy(relayStatus = status)) }
                if (status.online && !_ui.value.remoteUi.connected) {
                    remoteRelay?.send(JSONObject().put("type", "HELLO"))
                }
            }
        )

        remoteConnectJob = viewModelScope.launch {
            repeat(9) {
                if (_ui.value.remoteUi.connected) return@launch
                remoteRelay?.send(JSONObject().put("type", "HELLO"))
                delay(1100)
            }
            if (!_ui.value.remoteUi.connected) {
                disconnectRemote(resetInput = false)
                _ui.update {
                    it.copy(
                        remoteUi = it.remoteUi.copy(
                            connecting = false,
                            errorMsg = "Host nahi mila! Check karein ki Phone 1 par yahi 6-digit code active hai."
                        )
                    )
                }
            }
        }
    }

    private fun handleRemoteMessage(code: String, msg: JSONObject) {
        if (msg.optString("type") != "SYNC_STATE") return
        val sync = MatchJsonCodec.decodeRemoteSync(msg)
        store.saveLastRemoteCode(code)

        _ui.update { cur ->
            val prevTurn = cur.remoteUi.syncState.turnId
            val sameTurn = prevTurn == sync.turnId
            val nextFilter = if (cur.remoteUi.filterColor != null && !sync.activeColors.contains(cur.remoteUi.filterColor)) {
                null
            } else {
                cur.remoteUi.filterColor
            }
            cur.copy(
                remoteUi = cur.remoteUi.copy(
                    recentCode = code,
                    connecting = false,
                    connected = true,
                    errorMsg = "",
                    syncState = sync,
                    filterColor = nextFilter,
                    queuedTurnId = if (sync.riggedValue != null) sync.turnId else if (sameTurn) cur.remoteUi.queuedTurnId else null,
                    queuedValue = sync.riggedValue ?: if (sameTurn) cur.remoteUi.queuedValue else null
                )
            )
        }
    }

    fun toggleRemoteColorFilter(color: PlayerColor) {
        val active = _ui.value.remoteUi.syncState.activeColors
        if (!active.contains(color)) return
        sound.haptic(12)
        _ui.update { cur ->
            val next = if (cur.remoteUi.filterColor == color) null else color
            cur.copy(remoteUi = cur.remoteUi.copy(filterColor = next))
        }
    }

    fun clearRemoteColorFilter() {
        sound.haptic(12)
        _ui.update { cur ->
            cur.copy(remoteUi = cur.remoteUi.copy(filterColor = null))
        }
    }

    fun sendRemoteDiceNumber(value: Int) {
        val rui = _ui.value.remoteUi
        val hs = rui.syncState
        if (!rui.connected || !hs.inMatch) return
        val canControl = (hs.phase == TurnPhase.ROLL || hs.phase == TurnPhase.ROLLING) &&
            (rui.filterColor == null || rui.filterColor == hs.currentColor)
        if (!canControl) return

        sound.playRemoteTap()
        sound.haptic(20)

        _ui.update {
            it.copy(
                remoteUi = it.remoteUi.copy(
                    queuedTurnId = hs.turnId,
                    queuedValue = value
                )
            )
        }

        remoteRelay?.send(
            JSONObject()
                .put("type", "SET_DICE")
                .put("turnId", hs.turnId)
                .put("color", hs.currentColor.name.lowercase())
                .put("value", value)
        )
    }

    fun disconnectRemote(resetInput: Boolean = false) {
        remoteConnectJob?.cancel()
        remoteRelay?.close()
        remoteRelay = null
        _ui.update { cur ->
            cur.copy(
                remoteUi = RemoteUiState(
                    inputCode = if (resetInput) "" else cur.remoteUi.inputCode,
                    recentCode = cur.remoteUi.recentCode
                )
            )
        }
    }

    fun handleBackPressed(): Boolean {
        val state = _ui.value
        if (state.onlineUi.chatOpen) {
            closeChatSheet()
            return true
        }
        if (state.showPairingDialog) {
            closePairingDialog()
            return true
        }
        if (state.showSettingsDialog) {
            closeSettingsDialog()
            return true
        }
        return when (state.route) {
            AppRoute.GAME -> {
                if (state.match?.phase == TurnPhase.FINISHED) {
                    exitMatchToHome()
                } else {
                    openSettingsDialog()
                }
                true
            }
            AppRoute.REMOTE -> {
                closeRemoteMode()
                true
            }
            AppRoute.ONLINE_ROOM -> {
                closeOnlineRoomScreen()
                true
            }
            AppRoute.HOME -> false
        }
    }

    fun formatCode(code: String): String {
        val d = code.filter { it.isDigit() }
        return if (d.length > 3) "${d.take(3)} ${d.drop(3)}" else d
    }

    override fun onCleared() {
        super.onCleared()
        hostRelay?.close()
        remoteRelay?.close()
        onlineRelay?.close()
        rtcMesh.stop()
        sound.release()
    }
}
