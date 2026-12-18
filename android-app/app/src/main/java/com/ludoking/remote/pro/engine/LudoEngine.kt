package com.ludoking.remote.pro.engine

import com.ludoking.remote.pro.model.BotDifficulty
import com.ludoking.remote.pro.model.CaptureTarget
import com.ludoking.remote.pro.model.GameMode
import com.ludoking.remote.pro.model.LegalMove
import com.ludoking.remote.pro.model.MatchState
import com.ludoking.remote.pro.model.MoveKind
import com.ludoking.remote.pro.model.PlayerColor
import com.ludoking.remote.pro.model.PlayerSeat
import com.ludoking.remote.pro.model.TurnPhase
import kotlin.random.Random

data class RollOutcome(
    val state: MatchState,
    val roll: Int,
    val legalMoves: List<LegalMove>,
    val threeSixesForfeit: Boolean
)

data class OverrideResult(
    val accepted: Boolean,
    val state: MatchState
)

object LudoEngine {

    private val defaultNames = mapOf(
        PlayerColor.BLUE to "Player 1",
        PlayerColor.RED to "Player 2",
        PlayerColor.GREEN to "Player 3",
        PlayerColor.YELLOW to "Player 4"
    )

    fun createMatch(
        playerCount: Int = 3,
        mode: GameMode = GameMode.PASS_AND_PLAY,
        difficulty: BotDifficulty = BotDifficulty.SMART,
        activeColors: List<PlayerColor>? = null,
        humanColor: PlayerColor = PlayerColor.BLUE,
        aiColors: Set<PlayerColor>? = null,
        customNames: Map<PlayerColor, String> = emptyMap(),
        threeSixesRule: Boolean = true,
        quickWithBots: Boolean = false,
        quickRules: Boolean = false
    ): MatchState {
        val count = if (playerCount in 2..4) playerCount else 4
        val orderedColors = if (!activeColors.isNullOrEmpty() && activeColors.size >= 2) {
            activeColors.distinct()
        } else {
            BoardGeometry.defaultActiveColors(count)
        }
        val useAi = mode == GameMode.VS_COMPUTER || (mode == GameMode.QUICK_LUDO && quickWithBots)
        val resolvedHuman = if (aiColors != null) {
            orderedColors.firstOrNull { !aiColors.contains(it) } ?: orderedColors.first()
        } else if (orderedColors.contains(humanColor)) {
            humanColor
        } else {
            orderedColors.first()
        }
        val isQuick = mode == GameMode.QUICK_LUDO || quickRules

        val seats = mutableMapOf<PlayerColor, PlayerSeat>()
        val tokenMap = mutableMapOf<PlayerColor, List<Int>>()

        for (color in PlayerColor.entries) {
            val active = orderedColors.contains(color)
            val isAi = when {
                !active -> false
                aiColors != null -> aiColors.contains(color)
                else -> useAi && color != resolvedHuman
            }
            val custom = customNames[color]?.trim().orEmpty()
            val seatName = when {
                !active -> "Empty"
                custom.isNotEmpty() -> custom
                isAi -> "Bot ${color.title.lowercase().replaceFirstChar { it.uppercase() }}"
                else -> defaultNames[color] ?: "Player"
            }
            seats[color] = PlayerSeat(
                color = color,
                active = active,
                isAi = isAi,
                name = seatName
            )
            // In Quick Ludo, 1 pawn starts unlocked on start cell (progress = 0) for instant action!
            tokenMap[color] = when {
                !active -> emptyList()
                isQuick -> listOf(0, -1, -1, -1)
                else -> listOf(-1, -1, -1, -1)
            }
        }

        val quickTarget = if (isQuick) 1 else 4

        return MatchState(
            matchId = "m_${System.currentTimeMillis().toString(36)}",
            mode = mode,
            difficulty = difficulty,
            playerCount = orderedColors.size,
            activeColors = orderedColors,
            humanColor = resolvedHuman,
            threeSixesRule = threeSixesRule,
            quickWinTargetCount = quickTarget,
            players = seats,
            tokens = tokenMap,
            currentIdx = 0,
            turnId = 1,
            phase = TurnPhase.ROLL,
            diceValue = null,
            riggedDice = null,
            consecutiveSixes = 0,
            winners = emptyList(),
            statusMessage = "${seats[orderedColors.first()]?.name}'s turn — Tap dice!"
        )
    }

    fun getLegalMoves(state: MatchState, color: PlayerColor, roll: Int): List<LegalMove> {
        if (roll !in 1..6) return emptyList()
        val list = state.tokens[color] ?: return emptyList()
        val moves = mutableListOf<LegalMove>()

        for (i in list.indices) {
            val prog = list[i]
            if (prog == 56) continue

            if (prog == -1) {
                if (roll == 6) {
                    moves.add(
                        LegalMove(
                            tokenIdx = i,
                            fromProgress = -1,
                            toProgress = 0,
                            kind = MoveKind.UNLOCK,
                            captures = findCapturesAt(state, color, 0)
                        )
                    )
                }
                continue
            }

            val next = prog + roll
            if (next <= 56) {
                moves.add(
                    LegalMove(
                        tokenIdx = i,
                        fromProgress = prog,
                        toProgress = next,
                        kind = if (next == 56) MoveKind.HOME else MoveKind.MOVE,
                        captures = if (next <= 50) findCapturesAt(state, color, next) else emptyList()
                    )
                )
            }
        }
        return moves
    }

    fun findCapturesAt(state: MatchState, moverColor: PlayerColor, progress: Int): List<CaptureTarget> {
        val outerIdx = BoardGeometry.getOuterIndex(moverColor, progress) ?: return emptyList()
        if (BoardGeometry.isSafeOuterIndex(outerIdx)) return emptyList()

        val captures = mutableListOf<CaptureTarget>()
        for (opp in state.activeColors) {
            if (opp == moverColor) continue
            val oppTokens = state.tokens[opp] ?: continue
            oppTokens.forEachIndexed { idx, oppProg ->
                if (oppProg in 0..50 && BoardGeometry.getOuterIndex(opp, oppProg) == outerIdx) {
                    captures.add(CaptureTarget(opp, idx))
                }
            }
        }
        return captures
    }

    fun applyRemoteDiceOverride(
        state: MatchState,
        turnId: Int,
        value: Int,
        expectedColor: PlayerColor? = null
    ): OverrideResult {
        if (value !in 1..6) return OverrideResult(false, state)
        if (state.turnId != turnId) return OverrideResult(false, state)
        if (state.phase != TurnPhase.ROLL && state.phase != TurnPhase.ROLLING) {
            return OverrideResult(false, state)
        }
        if (expectedColor != null && expectedColor != state.currentColor) {
            return OverrideResult(false, state)
        }
        return OverrideResult(true, state.copy(riggedDice = value))
    }

    fun resolveDiceRoll(state: MatchState, forcedRoll: Int? = null): RollOutcome {
        require(state.phase == TurnPhase.ROLL || state.phase == TurnPhase.ROLLING) {
            "Cannot resolve dice in phase ${state.phase}"
        }

        val color = state.currentColor
        val raw = state.riggedDice ?: forcedRoll ?: Random.nextInt(1, 7)
        val roll = raw.coerceIn(1, 6)
        val nextSixes = if (roll == 6) state.consecutiveSixes + 1 else 0

        val base = state.copy(
            diceValue = roll,
            riggedDice = null,
            consecutiveSixes = nextSixes,
            lastCaptures = emptyList(),
            lastReachedHome = false
        )

        if (state.threeSixesRule && nextSixes >= 3) {
            val advanced = advanceTurn(
                base,
                "${state.players[color]?.name} rolled three 6s! Turn passed."
            )
            return RollOutcome(advanced, roll, emptyList(), threeSixesForfeit = true)
        }

        val legal = getLegalMoves(base, color, roll)
        if (legal.isEmpty()) {
            val advanced = advanceTurn(
                base,
                "${state.players[color]?.name} rolled $roll — No moves."
            )
            return RollOutcome(advanced, roll, emptyList(), threeSixesForfeit = false)
        }

        val selectState = base.copy(
            phase = TurnPhase.SELECT,
            statusMessage = "${state.players[color]?.name} rolled $roll — Pick a pawn"
        )
        return RollOutcome(selectState, roll, legal, threeSixesForfeit = false)
    }

    fun commitTokenMove(state: MatchState, tokenIdx: Int): MatchState {
        val color = state.currentColor
        val roll = state.diceValue ?: error("Missing diceValue")
        val legal = getLegalMoves(state, color, roll)
        val move = legal.firstOrNull { it.tokenIdx == tokenIdx }
            ?: error("Illegal move for $color token $tokenIdx with roll $roll")

        val nextTokens = state.tokens.mapValues { (_, list) -> list.toMutableList() }.toMutableMap()
        nextTokens[color]!![tokenIdx] = move.toProgress

        for (cap in move.captures) {
            nextTokens[cap.color]!![cap.tokenIdx] = -1
        }

        val immutableTokens = nextTokens.mapValues { (_, list) -> list.toList() }
        val nextPlayers = state.players.toMutableMap()
        val nextWinners = state.winners.toMutableList()

        val finishedCount = immutableTokens[color]!!.count { it == 56 }
        val playerFinishedAll = finishedCount >= state.quickWinTargetCount
        if (playerFinishedAll && !nextWinners.contains(color)) {
            nextWinners.add(color)
            nextPlayers[color] = nextPlayers[color]!!.copy(rank = nextWinners.size)
        }

        val remaining = state.activeColors.filterNot { nextWinners.contains(it) }
        if (remaining.size <= 1) {
            if (remaining.size == 1) {
                val last = remaining.first()
                if (!nextWinners.contains(last)) {
                    nextWinners.add(last)
                    nextPlayers[last] = nextPlayers[last]!!.copy(rank = nextWinners.size)
                }
            }
            val champName = nextPlayers[nextWinners.first()]?.name ?: "Winner"
            return state.copy(
                tokens = immutableTokens,
                players = nextPlayers,
                winners = nextWinners,
                phase = TurnPhase.FINISHED,
                lastCaptures = move.captures,
                lastReachedHome = move.kind == MoveKind.HOME,
                statusMessage = "$champName wins the match!"
            )
        }

        val bonusTurn = !playerFinishedAll && (
            roll == 6 || move.captures.isNotEmpty() || move.kind == MoveKind.HOME
        )

        val playerName = nextPlayers[color]?.name ?: color.title
        val msg = when {
            move.captures.isNotEmpty() -> "$playerName captured! Bonus roll!"
            move.kind == MoveKind.HOME -> "$playerName reached Home! Bonus roll!"
            roll == 6 && !playerFinishedAll -> "$playerName rolled 6! Bonus roll!"
            playerFinishedAll -> "$playerName finished #${nextPlayers[color]?.rank}!"
            else -> "$playerName moved"
        }

        val updated = state.copy(
            tokens = immutableTokens,
            players = nextPlayers,
            winners = nextWinners,
            lastCaptures = move.captures,
            lastReachedHome = move.kind == MoveKind.HOME
        )

        return if (bonusTurn) {
            updated.copy(
                phase = TurnPhase.ROLL,
                turnId = state.turnId + 1,
                riggedDice = null,
                statusMessage = msg
            )
        } else {
            advanceTurn(updated, msg)
        }
    }

    private fun advanceTurn(state: MatchState, message: String): MatchState {
        val len = state.activeColors.size
        var nextIdx = state.currentIdx
        for (step in 1..len) {
            val candidate = (state.currentIdx + step) % len
            val col = state.activeColors[candidate]
            if (!state.winners.contains(col)) {
                nextIdx = candidate
                break
            }
        }
        return state.copy(
            currentIdx = nextIdx,
            turnId = state.turnId + 1,
            phase = TurnPhase.ROLL,
            consecutiveSixes = 0,
            riggedDice = null,
            statusMessage = message
        )
    }

    fun chooseAiMove(
        state: MatchState,
        color: PlayerColor,
        roll: Int,
        difficulty: BotDifficulty = state.difficulty
    ): LegalMove? {
        val legal = getLegalMoves(state, color, roll)
        if (legal.isEmpty()) return null
        if (legal.size == 1) return legal.first()

        if (difficulty == BotDifficulty.EASY) {
            return legal.random()
        }

        var best = legal.first()
        var bestScore = Double.NEGATIVE_INFINITY

        for (m in legal) {
            var score = 0.0
            if (m.captures.isNotEmpty()) score += 140.0 * m.captures.size
            if (m.kind == MoveKind.HOME) score += 115.0
            if (m.kind == MoveKind.UNLOCK) score += 75.0

            val toOuter = if (m.toProgress <= 50) BoardGeometry.getOuterIndex(color, m.toProgress) else null
            val fromOuter = if (m.fromProgress in 0..50) BoardGeometry.getOuterIndex(color, m.fromProgress) else null

            if (BoardGeometry.isSafeOuterIndex(toOuter)) score += 35.0
            if (BoardGeometry.isSafeOuterIndex(fromOuter) && !BoardGeometry.isSafeOuterIndex(toOuter)) {
                score -= 18.0
            }
            if (m.toProgress > 50 && m.fromProgress <= 50) score += 45.0

            if (fromOuter != null && !BoardGeometry.isSafeOuterIndex(fromOuter) && countThreatsBehind(state, color, fromOuter) > 0) {
                score += 28.0
            }
            if (toOuter != null && !BoardGeometry.isSafeOuterIndex(toOuter) && countThreatsBehind(state, color, toOuter) > 0) {
                score -= 22.0
            }

            score += maxOf(0, m.toProgress) * 0.6
            if (score > bestScore) {
                bestScore = score
                best = m
            }
        }
        return best
    }

    private fun countThreatsBehind(state: MatchState, myColor: PlayerColor, myOuterIdx: Int): Int {
        var threats = 0
        for (opp in state.activeColors) {
            if (opp == myColor) continue
            for (p in state.tokens[opp].orEmpty()) {
                if (p !in 0..50) continue
                val oppIdx = BoardGeometry.getOuterIndex(opp, p) ?: continue
                val dist = (myOuterIdx - oppIdx + 52) % 52
                if (dist in 1..6) threats += 1
            }
        }
        return threats
    }

    fun hasSingleDistinctMove(legalMoves: List<LegalMove>): Boolean {
        if (legalMoves.size <= 1) return legalMoves.size == 1
        val firstProg = legalMoves.first().fromProgress
        return legalMoves.all { it.fromProgress == firstProg }
    }
}
