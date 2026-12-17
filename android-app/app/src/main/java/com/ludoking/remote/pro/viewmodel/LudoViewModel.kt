package com.ludoking.remote.pro.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ludoking.remote.pro.audio.SoundEngine
import com.ludoking.remote.pro.data.ProfileStore
import com.ludoking.remote.pro.engine.BoardGeometry
import com.ludoking.remote.pro.engine.BoardPoint
import com.ludoking.remote.pro.engine.LudoEngine
import com.ludoking.remote.pro.model.BoardTheme
import com.ludoking.remote.pro.model.BotDifficulty
import com.ludoking.remote.pro.model.GameMode
import com.ludoking.remote.pro.model.LegalMove
import com.ludoking.remote.pro.model.MatchState
import com.ludoking.remote.pro.model.MoveKind
import com.ludoking.remote.pro.model.PlayerColor
import com.ludoking.remote.pro.model.PlayerProfile
import com.ludoking.remote.pro.model.RemoteSyncState
import com.ludoking.remote.pro.model.TurnPhase
import com.ludoking.remote.pro.network.HybridRelayClient
import com.ludoking.remote.pro.network.RelayRole
import com.ludoking.remote.pro.network.RelayStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.sin

enum class AppRoute {
    HOME,
    GAME,
    REMOTE
}

data class MatchSetupConfig(
    val mode: GameMode = GameMode.PASS_AND_PLAY,
    val playerCount: Int = 3,
    val difficulty: BotDifficulty = BotDifficulty.SMART,
    val humanColor: PlayerColor = PlayerColor.BLUE,
    val threeSixesRule: Boolean = true,
    val quickWithBots: Boolean = true,
    val names: Map<PlayerColor, String> = mapOf(
        PlayerColor.BLUE to "Player 1",
        PlayerColor.RED to "Player 2",
        PlayerColor.GREEN to "Player 3",
        PlayerColor.YELLOW to "Player 4"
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
    val queuedValue: Int? = null
)

data class AppUiState(
    val route: AppRoute = AppRoute.HOME,
    val profile: PlayerProfile = PlayerProfile(),
    val setup: MatchSetupConfig = MatchSetupConfig(),
    val match: MatchState? = null,
    val legalMoves: List<LegalMove> = emptyList(),
    val rollingFace: Int? = null,
    val animatingPawn: AnimatingPawn? = null,
    val burst: BoardBurst? = null,
    val hostPairingCode: String = "492817",
    val hostRelayStatus: RelayStatus = RelayStatus(),
    val remotePeerConnected: Boolean = false,
    val remoteTransportLabel: String = "",
    val showLobbyCode: Boolean = false,
    val showSettingsDialog: Boolean = false,
    val showPairingDialog: Boolean = false,
    val remoteUi: RemoteUiState = RemoteUiState(),
    val toastMessage: String? = null
)

class LudoViewModel(application: Application) : AndroidViewModel(application) {

    private val store = ProfileStore(application)
    private val sound = SoundEngine(application)

    private val _ui = MutableStateFlow(
        AppUiState(
            profile = store.loadProfile(),
            hostPairingCode = store.loadOrGenerateHostCode(),
            remoteUi = RemoteUiState(recentCode = store.loadLastRemoteCode())
        )
    )
    val ui: StateFlow<AppUiState> = _ui.asStateFlow()

    private var hostRelay: HybridRelayClient? = null
    private var remoteRelay: HybridRelayClient? = null
    private var remotePeerSeenAt: Long = 0L

    private var turnJob: Job? = null
    private var remoteConnectJob: Job? = null
    private var toastJob: Job? = null

    init {
        val prof = _ui.value.profile
        sound.soundEnabled = prof.soundEnabled
        sound.hapticEnabled = prof.hapticEnabled
        updateSetupHumanName(prof.name)
        startHostRelay(_ui.value.hostPairingCode)
        startHeartbeatLoop()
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

    // ================= PROFILE & SETTINGS =================

    fun updateProfile(name: String, avatarIndex: Int) {
        val cleanName = name.trim().ifEmpty { "King" }.take(14)
        val next = _ui.value.profile.copy(name = cleanName, avatarIndex = avatarIndex)
        store.saveProfile(next)
        _ui.update { it.copy(profile = next) }
        updateSetupHumanName(cleanName)
        showToast("Profile saved")
    }

    fun selectTheme(theme: BoardTheme) {
        val next = _ui.value.profile.copy(selectedTheme = theme)
        store.saveProfile(next)
        _ui.update { it.copy(profile = next) }
    }

    fun toggleSound() {
        val next = _ui.value.profile.copy(soundEnabled = !_ui.value.profile.soundEnabled)
        sound.soundEnabled = next.soundEnabled
        store.saveProfile(next)
        _ui.update { it.copy(profile = next) }
    }

    fun toggleHaptic() {
        val next = _ui.value.profile.copy(hapticEnabled = !_ui.value.profile.hapticEnabled)
        sound.hapticEnabled = next.hapticEnabled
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

    fun copyHostCode() {
        val code = _ui.value.hostPairingCode
        val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Pairing Code", code))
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
            delay(2300)
            _ui.update { it.copy(toastMessage = null) }
        }
    }

    // ================= SETUP & GAME FLOW =================

    fun updateSetup(transform: (MatchSetupConfig) -> MatchSetupConfig) {
        _ui.update { cur ->
            val next = transform(cur.setup)
            val validColors = BoardGeometry.defaultActiveColors(next.playerCount)
            val safeHuman = if (validColors.contains(next.humanColor)) next.humanColor else validColors.first()
            cur.copy(setup = next.copy(humanColor = safeHuman))
        }
    }

    fun startMatch(setupOverride: MatchSetupConfig? = null) {
        turnJob?.cancel()
        val cfg = setupOverride ?: _ui.value.setup
        val activeColors = BoardGeometry.defaultActiveColors(cfg.playerCount)
        val match = LudoEngine.createMatch(
            playerCount = cfg.playerCount,
            mode = cfg.mode,
            difficulty = cfg.difficulty,
            activeColors = activeColors,
            humanColor = cfg.humanColor,
            customNames = cfg.names,
            threeSixesRule = cfg.threeSixesRule,
            quickWithBots = cfg.quickWithBots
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
        startMatch(_ui.value.setup)
    }

    fun exitMatchToHome() {
        turnJob?.cancel()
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
        executeRoll(color)
    }

    private fun executeRoll(color: PlayerColor) {
        val current = _ui.value.match ?: return
        if (current.phase != TurnPhase.ROLL || current.currentColor != color) return

        turnJob?.cancel()
        turnJob = viewModelScope.launch {
            _ui.update {
                it.copy(
                    match = it.match?.copy(phase = TurnPhase.ROLLING, statusMessage = "${current.players[color]?.name} rolling..."),
                    legalMoves = emptyList()
                )
            }
            broadcastHostState()
            sound.playDiceRoll()
            sound.haptic(15)

            // Smooth 520ms dice tumble animation
            repeat(6) { idx ->
                _ui.update { it.copy(rollingFace = 1 + ((idx * 2 + (0..4).random()) % 6)) }
                delay(85)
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
                delay(280)
                animateAndCommitMove(color, outcome.legalMoves.first())
            }
        }
    }

    fun onBoardPawnTapped(color: PlayerColor, tokenIdx: Int) {
        val m = _ui.value.match ?: return
        if (m.phase != TurnPhase.SELECT) return
        if (m.currentColor != color || m.players[color]?.isAi == true) return
        val move = _ui.value.legalMoves.firstOrNull { it.tokenIdx == tokenIdx } ?: return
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

        if (move.kind == MoveKind.UNLOCK) {
            sound.playUnlock()
            val startPt = BoardGeometry.getTokenCoords(color, move.tokenIdx, -1)
            val endPt = BoardGeometry.getTokenCoords(color, move.tokenIdx, 0)
            interpolatePawnStep(color, move.tokenIdx, startPt, endPt, durationMs = 210L)
        } else {
            val totalSteps = move.toProgress - move.fromProgress
            for (s in 1..totalSteps) {
                val fromP = move.fromProgress + s - 1
                val toP = move.fromProgress + s
                val p1 = BoardGeometry.getTokenCoords(color, move.tokenIdx, fromP)
                val p2 = BoardGeometry.getTokenCoords(color, move.tokenIdx, toP)
                sound.playHop(s - 1)
                interpolatePawnStep(color, move.tokenIdx, p1, p2, durationMs = 145L)
            }
        }

        val currentBeforeCommit = _ui.value.match ?: return
        val committed = LudoEngine.commitTokenMove(currentBeforeCommit, move.tokenIdx)

        var burst: BoardBurst? = null
        if (committed.lastCaptures.isNotEmpty()) {
            sound.playCapture()
            sound.haptic(40)
            burst = BoardBurst(
                point = BoardGeometry.getTokenCoords(color, move.tokenIdx, move.toProgress),
                color = color,
                isCapture = true,
                id = System.currentTimeMillis()
            )
        } else if (committed.lastReachedHome) {
            sound.playHome()
            sound.haptic(30)
            burst = BoardBurst(
                point = BoardGeometry.getTokenCoords(color, move.tokenIdx, move.toProgress),
                color = color,
                isCapture = false,
                id = System.currentTimeMillis()
            )
        }

        _ui.update {
            it.copy(
                match = committed,
                animatingPawn = null,
                burst = burst
            )
        }
        broadcastHostState()

        if (burst != null) {
            viewModelScope.launch {
                delay(550)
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
        durationMs: Long
    ) {
        val frames = 6
        val frameDelay = (durationMs / frames).coerceAtLeast(16L)
        for (f in 1..frames) {
            val t = f.toFloat() / frames
            val x = from.x + (to.x - from.x) * t
            val y = from.y + (to.y - from.y) * t
            val arc = sin(t * PI).toFloat()
            val hopScale = 1f + 0.28f * arc
            _ui.update {
                it.copy(
                    animatingPawn = AnimatingPawn(
                        color = color,
                        tokenIdx = tokenIdx,
                        point = BoardPoint(x, y - 0.22f * arc),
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
        val humanWon = winner != null && finished.players[winner]?.isAi == false
        val next = cur.copy(
            gamesPlayed = cur.gamesPlayed + 1,
            wins = cur.wins + (if (humanWon) 1 else 0),
            coins = cur.coins + (if (humanWon) 150 else 35)
        )
        store.saveProfile(next)
        _ui.update { it.copy(profile = next) }
    }

    // ================= HOST RELAY (PHONE 1) =================

    private fun startHostRelay(code: String) {
        hostRelay?.close()
        hostRelay = HybridRelayClient(
            context = getApplication(),
            role = RelayRole.HOST,
            pairingCode = code,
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
        val m = _ui.value.match
        val obj = JSONObject()
        obj.put("type", "SYNC_STATE")
        if (m == null) {
            obj.put("inMatch", false)
        } else {
            obj.put("inMatch", true)
            obj.put("matchId", m.matchId)
            obj.put("mode", m.mode.title)
            obj.put("playerCount", m.playerCount)
            obj.put("activeColors", JSONArray(m.activeColors.map { it.name.lowercase() }))
            obj.put("currentColor", m.currentColor.name.lowercase())
            obj.put("phase", m.phase.name)
            obj.put("turnId", m.turnId)
            if (m.riggedDice != null) {
                obj.put("riggedValue", m.riggedDice)
            } else {
                obj.put("riggedValue", JSONObject.NULL)
            }
        }
        relay.send(obj)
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
            onMessage = { msg, _ -> handleRemoteMessage(clean, msg) },
            onStatusChange = { status ->
                _ui.update { it.copy(remoteUi = it.remoteUi.copy(relayStatus = status)) }
                if (status.online && !_ui.value.remoteUi.connected) {
                    remoteRelay?.send(JSONObject().put("type", "HELLO").put("_code", clean))
                }
            }
        )

        remoteConnectJob = viewModelScope.launch {
            repeat(9) {
                if (_ui.value.remoteUi.connected) return@launch
                remoteRelay?.send(JSONObject().put("type", "HELLO").put("_code", clean))
                delay(1100)
            }
            if (!_ui.value.remoteUi.connected) {
                disconnectRemote(resetInput = false)
                _ui.update {
                    it.copy(
                        remoteUi = it.remoteUi.copy(
                            connecting = false,
                            errorMsg = "Host nahi mila! Check karein ki Phone 1 par yahi 6-digit code active hai (same Wi-Fi/Hotspot ya Internet on rakhein)."
                        )
                    )
                }
            }
        }
    }

    private fun handleRemoteMessage(code: String, msg: JSONObject) {
        if (msg.optString("type") != "SYNC_STATE") return
        val inMatch = msg.optBoolean("inMatch", false)
        val activeArr = msg.optJSONArray("activeColors")
        val activeColors = mutableListOf<PlayerColor>()
        if (activeArr != null) {
            for (i in 0 until activeArr.length()) {
                PlayerColor.fromKey(activeArr.optString(i))?.let { activeColors.add(it) }
            }
        }
        val currentColor = PlayerColor.fromKey(msg.optString("currentColor")) ?: PlayerColor.BLUE
        val phase = TurnPhase.entries.firstOrNull {
            it.name.equals(msg.optString("phase"), ignoreCase = true)
        } ?: TurnPhase.ROLL
        val turnId = msg.optInt("turnId", 0)
        val rigged = if (msg.isNull("riggedValue")) null else msg.optInt("riggedValue", -1).takeIf { it in 1..6 }

        val sync = RemoteSyncState(
            inMatch = inMatch,
            matchId = msg.optString("matchId", ""),
            modeLabel = msg.optString("mode", ""),
            playerCount = msg.optInt("playerCount", activeColors.size),
            activeColors = activeColors,
            currentColor = currentColor,
            phase = phase,
            turnId = turnId,
            riggedValue = rigged
        )

        store.saveLastRemoteCode(code)
        _ui.update { cur ->
            val prevTurn = cur.remoteUi.syncState.turnId
            val sameTurn = prevTurn == turnId
            val nextFilter = if (cur.remoteUi.filterColor != null && !activeColors.contains(cur.remoteUi.filterColor)) {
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
                    queuedTurnId = if (rigged != null) turnId else if (sameTurn) cur.remoteUi.queuedTurnId else null,
                    queuedValue = rigged ?: if (sameTurn) cur.remoteUi.queuedValue else null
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
                .put("_code", rui.inputCode)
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
        sound.release()
    }
}
