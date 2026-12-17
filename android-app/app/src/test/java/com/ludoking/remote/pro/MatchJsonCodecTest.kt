package com.ludoking.remote.pro

import com.ludoking.remote.pro.engine.LudoEngine
import com.ludoking.remote.pro.model.GameMode
import com.ludoking.remote.pro.model.OnlineMember
import com.ludoking.remote.pro.model.PlayerColor
import com.ludoking.remote.pro.network.MatchJsonCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchJsonCodecTest {

    @Test
    fun remoteSyncRoundTripsTokensAndDiceForLiveMiniMap() {
        val base = LudoEngine.createMatch(playerCount = 3, mode = GameMode.PASS_AND_PLAY)
        val tokens = base.tokens.toMutableMap()
        tokens[PlayerColor.BLUE] = listOf(14, 0, -1, 56)
        tokens[PlayerColor.RED] = listOf(22, -1, -1, -1)
        val state = base.copy(tokens = tokens, diceValue = 5, riggedDice = 6, statusMessage = "Player 1 rolled 5")

        val json = MatchJsonCodec.encodeRemoteSync(state)
        val decoded = MatchJsonCodec.decodeRemoteSync(json)

        assertTrue(decoded.inMatch)
        assertEquals(listOf(14, 0, -1, 56), decoded.tokens[PlayerColor.BLUE])
        assertEquals(listOf(22, -1, -1, -1), decoded.tokens[PlayerColor.RED])
        assertEquals(5, decoded.diceValue)
        assertEquals(6, decoded.riggedValue)
        assertEquals("Player 1 rolled 5", decoded.statusMessage)

        val mirror = MatchJsonCodec.toMirrorMatchState(decoded)
        assertEquals(listOf(14, 0, -1, 56), mirror.tokens[PlayerColor.BLUE])
    }

    @Test
    fun onlineMatchAndLobbyRoundTripCleanly() {
        val members = listOf(
            OnlineMember("p1", "Aman", PlayerColor.BLUE, true),
            OnlineMember("p2", "Rohan", PlayerColor.GREEN, false)
        )
        val lobbyJson = MatchJsonCodec.encodeOnlineLobby("748291", 2, true, members)
        val decodedMembers = MatchJsonCodec.decodeOnlineLobbyMembers(lobbyJson)
        assertEquals(2, decodedMembers.size)
        assertEquals("Rohan", decodedMembers[1].name)

        val match = LudoEngine.createMatch(
            playerCount = 2,
            mode = GameMode.ONLINE_ROOM,
            activeColors = listOf(PlayerColor.BLUE, PlayerColor.GREEN),
            customNames = mapOf(PlayerColor.BLUE to "Aman", PlayerColor.GREEN to "Rohan"),
            quickRules = true
        )
        val matchJson = MatchJsonCodec.encodeOnlineMatch(match)
        val decodedMatch = MatchJsonCodec.decodeOnlineMatch(matchJson, PlayerColor.GREEN)

        assertNotNull(decodedMatch)
        assertEquals(GameMode.ONLINE_ROOM, decodedMatch?.mode)
        assertEquals(PlayerColor.GREEN, decodedMatch?.humanColor)
        assertEquals("Rohan", decodedMatch?.players?.get(PlayerColor.GREEN)?.name)
        assertEquals(1, decodedMatch?.quickWinTargetCount)
    }
}
