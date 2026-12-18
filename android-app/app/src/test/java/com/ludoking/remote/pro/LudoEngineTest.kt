package com.ludoking.remote.pro

import com.ludoking.remote.pro.engine.BoardGeometry
import com.ludoking.remote.pro.engine.LudoEngine
import com.ludoking.remote.pro.model.BotDifficulty
import com.ludoking.remote.pro.model.GameMode
import com.ludoking.remote.pro.model.PlayerColor
import com.ludoking.remote.pro.model.TurnPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LudoEngineTest {

    @Test
    fun boardGeometryHas52UniqueOuterCells() {
        assertEquals(52, BoardGeometry.OUTER_TRACK.size)
        assertEquals(52, BoardGeometry.OUTER_TRACK.toSet().size)
        assertEquals(39, BoardGeometry.getOuterIndex(PlayerColor.BLUE, 0))
        assertTrue(BoardGeometry.isSafeOuterIndex(8))
        assertFalse(BoardGeometry.isSafeOuterIndex(9))
    }

    @Test
    fun unlockOnSixAndBonusTurn() {
        val state = LudoEngine.createMatch(playerCount = 3, mode = GameMode.PASS_AND_PLAY)
        assertEquals(PlayerColor.BLUE, state.currentColor)

        val r3 = LudoEngine.resolveDiceRoll(state, forcedRoll = 3)
        assertTrue(r3.legalMoves.isEmpty())
        assertEquals(PlayerColor.RED, r3.state.currentColor)

        val r6 = LudoEngine.resolveDiceRoll(state, forcedRoll = 6)
        assertEquals(4, r6.legalMoves.size)
        val after = LudoEngine.commitTokenMove(r6.state, 0)
        assertEquals(0, after.tokens[PlayerColor.BLUE]!![0])
        assertEquals(PlayerColor.BLUE, after.currentColor)
    }

    @Test
    fun captureOpponentSendsBackToYardUnlessOnSafeStar() {
        val base = LudoEngine.createMatch(playerCount = 2, activeColors = listOf(PlayerColor.BLUE, PlayerColor.GREEN))
        val tokens = base.tokens.toMutableMap()
        tokens[PlayerColor.BLUE] = listOf(0, -1, -1, -1)
        tokens[PlayerColor.GREEN] = listOf(29, -1, -1, -1) // outer 42 (unsafe)
        val ready = base.copy(tokens = tokens, diceValue = 3, phase = TurnPhase.SELECT)

        val after = LudoEngine.commitTokenMove(ready, 0)
        assertEquals(-1, after.tokens[PlayerColor.GREEN]!![0])
        assertEquals(PlayerColor.BLUE, after.currentColor)

        // Safe star tile (outer 47): Blue 5->8, Green at 34
        val safeTokens = base.tokens.toMutableMap()
        safeTokens[PlayerColor.BLUE] = listOf(5, -1, -1, -1)
        safeTokens[PlayerColor.GREEN] = listOf(34, -1, -1, -1)
        val safeReady = base.copy(tokens = safeTokens, diceValue = 3, phase = TurnPhase.SELECT)
        val safeAfter = LudoEngine.commitTokenMove(safeReady, 0)
        assertEquals(34, safeAfter.tokens[PlayerColor.GREEN]!![0])
        assertEquals(PlayerColor.GREEN, safeAfter.currentColor)
    }

    @Test
    fun threeSixesForfeitAndRemoteOverrideGuard() {
        var state = LudoEngine.createMatch(playerCount = 2, threeSixesRule = true)
        val tokens = state.tokens.toMutableMap()
        tokens[PlayerColor.BLUE] = listOf(0, 1, 2, 3)
        state = state.copy(tokens = tokens)

        assertFalse(LudoEngine.applyRemoteDiceOverride(state, 99, 5).accepted)
        val ov = LudoEngine.applyRemoteDiceOverride(state, state.turnId, 6, PlayerColor.BLUE)
        assertTrue(ov.accepted)
        state = ov.state

        val r1 = LudoEngine.resolveDiceRoll(state, forcedRoll = 1)
        assertEquals(6, r1.roll)
        assertNull(r1.state.riggedDice)
        state = LudoEngine.commitTokenMove(r1.state, 0)

        val r2 = LudoEngine.resolveDiceRoll(state, forcedRoll = 6)
        state = LudoEngine.commitTokenMove(r2.state, 0)

        val r3 = LudoEngine.resolveDiceRoll(state, forcedRoll = 6)
        assertTrue(r3.threeSixesForfeit)
        assertEquals(PlayerColor.GREEN, r3.state.currentColor)
    }

    @Test
    fun quickLudoWinsWithOneHomeToken() {
        val base = LudoEngine.createMatch(playerCount = 2, mode = GameMode.QUICK_LUDO)
        assertEquals(1, base.quickWinTargetCount)
        assertEquals(0, base.tokens[PlayerColor.BLUE]!![0])

        val tokens = base.tokens.toMutableMap()
        tokens[PlayerColor.BLUE] = listOf(53, -1, -1, -1)
        val ready = base.copy(tokens = tokens, diceValue = 3, phase = TurnPhase.SELECT)
        val after = LudoEngine.commitTokenMove(ready, 0)
        assertEquals(TurnPhase.FINISHED, after.phase)
        assertEquals(listOf(PlayerColor.BLUE, PlayerColor.GREEN), after.winners)
    }

    @Test
    fun smartAiPrefersCaptureMove() {
        val base = LudoEngine.createMatch(playerCount = 2, mode = GameMode.VS_COMPUTER)
        val tokens = base.tokens.toMutableMap()
        tokens[PlayerColor.GREEN] = listOf(27, 2, -1, -1)
        tokens[PlayerColor.BLUE] = listOf(3, -1, -1, -1)
        val ready = base.copy(tokens = tokens)
        val pick = LudoEngine.chooseAiMove(ready, PlayerColor.GREEN, 2, BotDifficulty.SMART)
        assertEquals(0, pick?.tokenIdx)
        assertEquals(1, pick?.captures?.size)
    }

    @Test
    fun fairDiceDistributionWithoutRemoteOverride() {
        val state = LudoEngine.createMatch(playerCount = 2, mode = GameMode.PASS_AND_PLAY)
        val counts = IntArray(7)
        repeat(600) {
            val res = LudoEngine.resolveDiceRoll(state)
            counts[res.roll] += 1
        }
        for (face in 1..6) {
            assertTrue("Face $face should appear reasonably uniformly", counts[face] in 55..150)
        }
    }

    @Test
    fun customAiSeatsAndCustomNamesSupport1v1AndHybridModes() {
        val oneVone = LudoEngine.createMatch(
            playerCount = 2,
            mode = GameMode.VS_COMPUTER,
            activeColors = listOf(PlayerColor.RED, PlayerColor.YELLOW),
            aiColors = setOf(PlayerColor.YELLOW),
            customNames = mapOf(
                PlayerColor.RED to "Aarav",
                PlayerColor.YELLOW to "JARVIS"
            )
        )
        assertEquals(listOf(PlayerColor.RED, PlayerColor.YELLOW), oneVone.activeColors)
        assertEquals(PlayerColor.RED, oneVone.humanColor)
        assertFalse(oneVone.players[PlayerColor.RED]!!.isAi)
        assertTrue(oneVone.players[PlayerColor.YELLOW]!!.isAi)
        assertEquals("Aarav", oneVone.players[PlayerColor.RED]!!.name)
        assertEquals("JARVIS", oneVone.players[PlayerColor.YELLOW]!!.name)

        // Two human friends + 1 computer bot in custom Pass & Play / Vs Computer mix
        val hybrid = LudoEngine.createMatch(
            playerCount = 3,
            mode = GameMode.VS_COMPUTER,
            activeColors = listOf(PlayerColor.BLUE, PlayerColor.RED, PlayerColor.GREEN),
            aiColors = setOf(PlayerColor.GREEN),
            quickRules = true
        )
        assertFalse(hybrid.players[PlayerColor.BLUE]!!.isAi)
        assertFalse(hybrid.players[PlayerColor.RED]!!.isAi)
        assertTrue(hybrid.players[PlayerColor.GREEN]!!.isAi)
        assertEquals(1, hybrid.quickWinTargetCount)
    }
}
