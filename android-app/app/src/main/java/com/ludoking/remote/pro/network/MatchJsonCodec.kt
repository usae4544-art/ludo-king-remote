package com.ludoking.remote.pro.network

import com.ludoking.remote.pro.model.BotDifficulty
import com.ludoking.remote.pro.model.GameMode
import com.ludoking.remote.pro.model.MatchState
import com.ludoking.remote.pro.model.OnlineMember
import com.ludoking.remote.pro.model.PlayerColor
import com.ludoking.remote.pro.model.PlayerSeat
import com.ludoking.remote.pro.model.RemoteSyncState
import com.ludoking.remote.pro.model.TurnPhase
import org.json.JSONArray
import org.json.JSONObject

object MatchJsonCodec {

    fun encodeRemoteSync(match: MatchState?): JSONObject {
        val obj = JSONObject()
        obj.put("type", "SYNC_STATE")
        if (match == null) {
            obj.put("inMatch", false)
            return obj
        }
        obj.put("inMatch", true)
        obj.put("matchId", match.matchId)
        obj.put("mode", match.mode.title)
        obj.put("playerCount", match.playerCount)
        obj.put("activeColors", JSONArray(match.activeColors.map { it.name.lowercase() }))
        obj.put("currentColor", match.currentColor.name.lowercase())
        obj.put("phase", match.phase.name)
        obj.put("turnId", match.turnId)
        obj.put("statusMessage", match.statusMessage)
        if (match.diceValue != null) {
            obj.put("diceValue", match.diceValue)
        } else {
            obj.put("diceValue", JSONObject.NULL)
        }
        if (match.riggedDice != null) {
            obj.put("riggedValue", match.riggedDice)
        } else {
            obj.put("riggedValue", JSONObject.NULL)
        }

        val tokensObj = JSONObject()
        val namesObj = JSONObject()
        for (c in match.activeColors) {
            tokensObj.put(c.name.lowercase(), JSONArray(match.tokens[c].orEmpty()))
            namesObj.put(c.name.lowercase(), match.players[c]?.name ?: c.title)
        }
        obj.put("tokens", tokensObj)
        obj.put("playerNames", namesObj)
        return obj
    }

    fun decodeRemoteSync(msg: JSONObject): RemoteSyncState {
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

        val tokensMap = mutableMapOf<PlayerColor, List<Int>>()
        val tokensObj = msg.optJSONObject("tokens")
        val namesMap = mutableMapOf<PlayerColor, String>()
        val namesObj = msg.optJSONObject("playerNames")
        for (c in PlayerColor.entries) {
            val arr = tokensObj?.optJSONArray(c.name.lowercase())
            if (arr != null) {
                val list = mutableListOf<Int>()
                for (i in 0 until arr.length()) list.add(arr.optInt(i, -1))
                tokensMap[c] = list
            } else {
                tokensMap[c] = if (activeColors.contains(c)) listOf(-1, -1, -1, -1) else emptyList()
            }
            val nm = namesObj?.optString(c.name.lowercase(), "").orEmpty()
            if (nm.isNotEmpty()) namesMap[c] = nm
        }

        val diceVal = if (msg.isNull("diceValue")) null else msg.optInt("diceValue", -1).takeIf { it in 1..6 }
        val riggedVal = if (msg.isNull("riggedValue")) null else msg.optInt("riggedValue", -1).takeIf { it in 1..6 }

        return RemoteSyncState(
            inMatch = inMatch,
            matchId = msg.optString("matchId", ""),
            modeLabel = msg.optString("mode", ""),
            playerCount = msg.optInt("playerCount", activeColors.size),
            activeColors = activeColors,
            currentColor = currentColor,
            phase = phase,
            turnId = msg.optInt("turnId", 0),
            riggedValue = riggedVal,
            diceValue = diceVal,
            statusMessage = msg.optString("statusMessage", ""),
            tokens = tokensMap,
            playerNames = namesMap
        )
    }

    /**
     * Converts a RemoteSyncState snapshot into a renderable MatchState for the Live Mini-Board on Phone 2.
     */
    fun toMirrorMatchState(sync: RemoteSyncState): MatchState {
        val colors = if (sync.activeColors.isNotEmpty()) sync.activeColors else listOf(PlayerColor.BLUE, PlayerColor.RED)
        val curIdx = colors.indexOf(sync.currentColor).coerceAtLeast(0)
        val seats = mutableMapOf<PlayerColor, PlayerSeat>()
        val tokens = mutableMapOf<PlayerColor, List<Int>>()
        for (c in PlayerColor.entries) {
            val active = colors.contains(c)
            seats[c] = PlayerSeat(
                color = c,
                active = active,
                isAi = false,
                name = sync.playerNames[c] ?: c.title
            )
            tokens[c] = sync.tokens[c] ?: if (active) listOf(-1, -1, -1, -1) else emptyList()
        }
        return MatchState(
            matchId = sync.matchId,
            mode = GameMode.PASS_AND_PLAY,
            difficulty = BotDifficulty.SMART,
            playerCount = colors.size,
            activeColors = colors,
            humanColor = colors.first(),
            threeSixesRule = true,
            quickWinTargetCount = 4,
            players = seats,
            tokens = tokens,
            currentIdx = curIdx,
            turnId = sync.turnId,
            phase = sync.phase,
            diceValue = sync.diceValue,
            riggedDice = sync.riggedValue,
            consecutiveSixes = 0,
            winners = emptyList(),
            statusMessage = sync.statusMessage
        )
    }

    fun encodeOnlineMatch(match: MatchState): JSONObject {
        val obj = JSONObject()
        obj.put("type", "ONLINE_MATCH_STATE")
        obj.put("matchId", match.matchId)
        obj.put("quickWinTargetCount", match.quickWinTargetCount)
        obj.put("threeSixesRule", match.threeSixesRule)
        obj.put("currentIdx", match.currentIdx)
        obj.put("turnId", match.turnId)
        obj.put("phase", match.phase.name)
        obj.put("consecutiveSixes", match.consecutiveSixes)
        obj.put("statusMessage", match.statusMessage)
        obj.put("lastReachedHome", match.lastReachedHome)
        if (match.diceValue != null) obj.put("diceValue", match.diceValue) else obj.put("diceValue", JSONObject.NULL)

        obj.put("activeColors", JSONArray(match.activeColors.map { it.name.lowercase() }))
        obj.put("winners", JSONArray(match.winners.map { it.name.lowercase() }))

        val playersObj = JSONObject()
        val tokensObj = JSONObject()
        for (c in PlayerColor.entries) {
            val seat = match.players[c]
            if (seat != null) {
                val p = JSONObject()
                p.put("active", seat.active)
                p.put("isAi", seat.isAi)
                p.put("name", seat.name)
                if (seat.rank != null) p.put("rank", seat.rank) else p.put("rank", JSONObject.NULL)
                playersObj.put(c.name.lowercase(), p)
            }
            tokensObj.put(c.name.lowercase(), JSONArray(match.tokens[c].orEmpty()))
        }
        obj.put("players", playersObj)
        obj.put("tokens", tokensObj)
        return obj
    }

    fun decodeOnlineMatch(msg: JSONObject, myColor: PlayerColor): MatchState? {
        val activeArr = msg.optJSONArray("activeColors") ?: return null
        val activeColors = mutableListOf<PlayerColor>()
        for (i in 0 until activeArr.length()) {
            PlayerColor.fromKey(activeArr.optString(i))?.let { activeColors.add(it) }
        }
        if (activeColors.isEmpty()) return null

        val winnersArr = msg.optJSONArray("winners")
        val winners = mutableListOf<PlayerColor>()
        if (winnersArr != null) {
            for (i in 0 until winnersArr.length()) {
                PlayerColor.fromKey(winnersArr.optString(i))?.let { winners.add(it) }
            }
        }

        val playersObj = msg.optJSONObject("players")
        val tokensObj = msg.optJSONObject("tokens")
        val players = mutableMapOf<PlayerColor, PlayerSeat>()
        val tokens = mutableMapOf<PlayerColor, List<Int>>()

        for (c in PlayerColor.entries) {
            val pObj = playersObj?.optJSONObject(c.name.lowercase())
            val active = pObj?.optBoolean("active", activeColors.contains(c)) ?: activeColors.contains(c)
            val rank = if (pObj == null || pObj.isNull("rank")) null else pObj.optInt("rank")
            players[c] = PlayerSeat(
                color = c,
                active = active,
                isAi = pObj?.optBoolean("isAi", false) ?: false,
                name = pObj?.optString("name", c.title) ?: c.title,
                rank = rank
            )
            val tArr = tokensObj?.optJSONArray(c.name.lowercase())
            val list = mutableListOf<Int>()
            if (tArr != null) {
                for (i in 0 until tArr.length()) list.add(tArr.optInt(i, -1))
            }
            tokens[c] = list
        }

        val phase = TurnPhase.entries.firstOrNull {
            it.name.equals(msg.optString("phase"), ignoreCase = true)
        } ?: TurnPhase.ROLL

        return MatchState(
            matchId = msg.optString("matchId", "online"),
            mode = GameMode.ONLINE_ROOM,
            difficulty = BotDifficulty.SMART,
            playerCount = activeColors.size,
            activeColors = activeColors,
            humanColor = myColor,
            threeSixesRule = msg.optBoolean("threeSixesRule", true),
            quickWinTargetCount = msg.optInt("quickWinTargetCount", 4),
            players = players,
            tokens = tokens,
            currentIdx = msg.optInt("currentIdx", 0).coerceIn(0, activeColors.lastIndex),
            turnId = msg.optInt("turnId", 1),
            phase = phase,
            diceValue = if (msg.isNull("diceValue")) null else msg.optInt("diceValue", 1).takeIf { it in 1..6 },
            riggedDice = null,
            consecutiveSixes = msg.optInt("consecutiveSixes", 0),
            winners = winners,
            statusMessage = msg.optString("statusMessage", ""),
            lastReachedHome = msg.optBoolean("lastReachedHome", false)
        )
    }

    fun encodeOnlineLobby(
        roomCode: String,
        targetCount: Int,
        quickMode: Boolean,
        members: List<OnlineMember>
    ): JSONObject {
        val obj = JSONObject()
        obj.put("type", "ONLINE_LOBBY")
        obj.put("roomCode", roomCode)
        obj.put("targetCount", targetCount)
        obj.put("quickMode", quickMode)
        val arr = JSONArray()
        for (m in members) {
            arr.put(
                JSONObject()
                    .put("peerId", m.peerId)
                    .put("name", m.name)
                    .put("color", m.color.name.lowercase())
                    .put("isHost", m.isHost)
            )
        }
        obj.put("members", arr)
        return obj
    }

    fun decodeOnlineLobbyMembers(msg: JSONObject): List<OnlineMember> {
        val arr = msg.optJSONArray("members") ?: return emptyList()
        val list = mutableListOf<OnlineMember>()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val color = PlayerColor.fromKey(m.optString("color")) ?: continue
            list.add(
                OnlineMember(
                    peerId = m.optString("peerId"),
                    name = m.optString("name", "Player"),
                    color = color,
                    isHost = m.optBoolean("isHost", false)
                )
            )
        }
        return list
    }
}
