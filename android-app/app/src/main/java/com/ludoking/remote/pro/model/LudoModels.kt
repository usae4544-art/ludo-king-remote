package com.ludoking.remote.pro.model

enum class PlayerColor(
    val title: String,
    val primaryHex: Long,
    val darkHex: Long,
    val lightHex: Long,
    val startOuterIdx: Int
) {
    RED("RED", 0xFFE11D2E, 0xFF991B1B, 0xFFFECACA, 0),
    GREEN("GREEN", 0xFF00A651, 0xFF166534, 0xFFBBF7D0, 13),
    YELLOW("YELLOW", 0xFFF5B800, 0xFFB45309, 0xFFFEF08A, 26),
    BLUE("BLUE", 0xFF0088EE, 0xFF1D4ED8, 0xFFBFDBFE, 39);

    companion object {
        fun fromKey(key: String?): PlayerColor? = entries.firstOrNull {
            it.name.equals(key?.trim(), ignoreCase = true)
        }
    }
}

enum class GameMode(val title: String, val subtitle: String) {
    PASS_AND_PLAY("Pass & Play", "2–4 Friends Offline"),
    VS_COMPUTER("Vs Computer", "Play Smart AI Bots"),
    QUICK_LUDO("Quick Ludo", "Fast 1-Pawn Win"),
    ONLINE_ROOM("Online Room", "Friends via Room Code")
}

enum class BotDifficulty(val title: String) {
    EASY("Casual"),
    SMART("Pro AI")
}

enum class BoardTheme(
    val title: String,
    val bgTop: Long,
    val bgBottom: Long,
    val boardBorder: Long,
    val trackFill: Long,
    val trackStroke: Long,
    val starFill: Long
) {
    ROYAL_CLASSIC(
        title = "Royal Classic",
        bgTop = 0xFF1651C2,
        bgBottom = 0xFF051438,
        boardBorder = 0xFFFACC15,
        trackFill = 0xFFFFFFFF,
        trackStroke = 0xFF1E293B,
        starFill = 0xFFCBD5E1
    ),
    WOODEN_HERITAGE(
        title = "Teak Wood",
        bgTop = 0xFF5C3416,
        bgBottom = 0xFF281508,
        boardBorder = 0xFFE5A93C,
        trackFill = 0xFFFEF3C7,
        trackStroke = 0xFF451A03,
        starFill = 0xFFD97706
    ),
    EMERALD_PALACE(
        title = "Emerald Gold",
        bgTop = 0xFF065F46,
        bgBottom = 0xFF022C22,
        boardBorder = 0xFFFDE047,
        trackFill = 0xFFECFDF5,
        trackStroke = 0xFF064E3B,
        starFill = 0xFFA7F3D0
    ),
    NEON_NIGHT(
        title = "Midnight",
        bgTop = 0xFF1E1B4B,
        bgBottom = 0xFF090D16,
        boardBorder = 0xFF38BDF8,
        trackFill = 0xFF1E293B,
        trackStroke = 0xFF475569,
        starFill = 0xFF64748B
    )
}

enum class TurnPhase {
    ROLL,
    ROLLING,
    SELECT,
    MOVING,
    FINISHED
}

data class PlayerSeat(
    val color: PlayerColor,
    val active: Boolean,
    val isAi: Boolean,
    val name: String,
    val rank: Int? = null
)

data class CaptureTarget(
    val color: PlayerColor,
    val tokenIdx: Int
)

enum class MoveKind {
    UNLOCK,
    MOVE,
    HOME
}

data class LegalMove(
    val tokenIdx: Int,
    val fromProgress: Int,
    val toProgress: Int,
    val kind: MoveKind,
    val captures: List<CaptureTarget>
)

data class MatchState(
    val matchId: String,
    val mode: GameMode,
    val difficulty: BotDifficulty,
    val playerCount: Int,
    val activeColors: List<PlayerColor>,
    val humanColor: PlayerColor,
    val threeSixesRule: Boolean,
    val quickWinTargetCount: Int,
    val players: Map<PlayerColor, PlayerSeat>,
    val tokens: Map<PlayerColor, List<Int>>,
    val currentIdx: Int,
    val turnId: Int,
    val phase: TurnPhase,
    val diceValue: Int?,
    val riggedDice: Int?,
    val consecutiveSixes: Int,
    val winners: List<PlayerColor>,
    val statusMessage: String,
    val lastCaptures: List<CaptureTarget> = emptyList(),
    val lastReachedHome: Boolean = false
) {
    val currentColor: PlayerColor
        get() = activeColors[currentIdx]
}

enum class SeatRole(val label: String) {
    HUMAN("User"),
    AI("Computer"),
    OFF("Off")
}

enum class PawnModel(val title: String) {
    CLASSIC("Classic"),
    CROWN("Crown"),
    STAR("Star"),
    SHIELD("Knight"),
    GEM("Diamond")
}

enum class CharacterStyle(val title: String, val emoji: String, val rimHex: Long, val bodyHex: Long) {
    ROYAL_KING("Royal King", "👑", 0xFFFACC15, 0xFF1D4ED8),
    GOLDEN_KNIGHT("Knight", "🛡️", 0xFFFDE047, 0xFF047857),
    CYBER_HERO("Cyber Hero", "⚡", 0xFF38BDF8, 0xFF6D28D9),
    STAR_CHAMP("Superstar", "😎", 0xFFFB7185, 0xFFBE123C)
}

data class PlayerProfile(
    val name: String = "King",
    val avatarIndex: Int = 0,
    val characterStyle: CharacterStyle = CharacterStyle.ROYAL_KING,
    val selectedPawnModel: PawnModel = PawnModel.CLASSIC,
    val hasCustomPhoto: Boolean = false,
    val wins: Int = 0,
    val gamesPlayed: Int = 0,
    val coins: Int = 500,
    val selectedTheme: BoardTheme = BoardTheme.ROYAL_CLASSIC,
    val soundEnabled: Boolean = true,
    val hapticEnabled: Boolean = true
)

data class RemoteSyncState(
    val inMatch: Boolean = false,
    val matchId: String = "",
    val modeLabel: String = "",
    val playerCount: Int = 0,
    val activeColors: List<PlayerColor> = emptyList(),
    val currentColor: PlayerColor = PlayerColor.BLUE,
    val phase: TurnPhase = TurnPhase.ROLL,
    val turnId: Int = 0,
    val riggedValue: Int? = null,
    val diceValue: Int? = null,
    val statusMessage: String = "",
    val tokens: Map<PlayerColor, List<Int>> = emptyMap(),
    val playerNames: Map<PlayerColor, String> = emptyMap()
)

data class OnlineMember(
    val peerId: String,
    val name: String,
    val color: PlayerColor,
    val isHost: Boolean
)

data class ChatMessage(
    val id: String,
    val senderPeerId: String,
    val senderName: String,
    val senderColor: PlayerColor,
    val text: String,
    val timestamp: Long
)

data class PeerMediaState(
    val micOn: Boolean = true,
    val camOn: Boolean = true
)

data class ActiveChatBubble(
    val messageId: String,
    val color: PlayerColor,
    val senderName: String,
    val text: String
)

data class OnlineRoomUiState(
    val isHost: Boolean = true,
    val roomCode: String = "",
    val joinCodeInput: String = "",
    val playerName: String = "Player",
    val targetPlayerCount: Int = 2,
    val quickMode: Boolean = false,
    val connecting: Boolean = false,
    val inRoom: Boolean = false,
    val myColor: PlayerColor = PlayerColor.BLUE,
    val members: List<OnlineMember> = emptyList(),
    val statusMessage: String = "",
    val errorMsg: String = "",
    val micEnabled: Boolean = true,
    val camEnabled: Boolean = true,
    val frontCamera: Boolean = true,
    val hasAvPermissions: Boolean = false,
    val peerMedia: Map<PlayerColor, PeerMediaState> = emptyMap(),
    val chatMessages: List<ChatMessage> = emptyList(),
    val unreadChatCount: Int = 0,
    val chatOpen: Boolean = false,
    val activeBubbles: Map<PlayerColor, ActiveChatBubble> = emptyMap()
)
