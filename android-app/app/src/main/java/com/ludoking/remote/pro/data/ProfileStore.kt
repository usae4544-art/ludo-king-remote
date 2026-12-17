package com.ludoking.remote.pro.data

import android.content.Context
import com.ludoking.remote.pro.model.BoardTheme
import com.ludoking.remote.pro.model.PlayerProfile
import java.security.SecureRandom

class ProfileStore(context: Context) {
    private val prefs = context.getSharedPreferences("ludo_king_pro_prefs", Context.MODE_PRIVATE)
    private val random = SecureRandom()

    fun loadProfile(): PlayerProfile {
        val themeName = prefs.getString(KEY_THEME, BoardTheme.ROYAL_CLASSIC.name)
        val theme = BoardTheme.entries.firstOrNull { it.name == themeName } ?: BoardTheme.ROYAL_CLASSIC
        return PlayerProfile(
            name = prefs.getString(KEY_NAME, "Player 1") ?: "Player 1",
            avatarIndex = prefs.getInt(KEY_AVATAR, 0),
            wins = prefs.getInt(KEY_WINS, 0),
            gamesPlayed = prefs.getInt(KEY_GAMES, 0),
            coins = prefs.getInt(KEY_COINS, 500),
            selectedTheme = theme,
            soundEnabled = prefs.getBoolean(KEY_SOUND, true),
            hapticEnabled = prefs.getBoolean(KEY_HAPTIC, true)
        )
    }

    fun saveProfile(profile: PlayerProfile) {
        prefs.edit()
            .putString(KEY_NAME, profile.name)
            .putInt(KEY_AVATAR, profile.avatarIndex)
            .putInt(KEY_WINS, profile.wins)
            .putInt(KEY_GAMES, profile.gamesPlayed)
            .putInt(KEY_COINS, profile.coins)
            .putString(KEY_THEME, profile.selectedTheme.name)
            .putBoolean(KEY_SOUND, profile.soundEnabled)
            .putBoolean(KEY_HAPTIC, profile.hapticEnabled)
            .apply()
    }

    fun loadOrGenerateHostCode(): String {
        val saved = prefs.getString(KEY_HOST_CODE, "").orEmpty().filter { it.isDigit() }
        if (saved.length == 6) return saved
        val fresh = generatePairingCode()
        saveHostCode(fresh)
        return fresh
    }

    fun saveHostCode(code: String) {
        prefs.edit().putString(KEY_HOST_CODE, code).apply()
    }

    fun generatePairingCode(): String {
        val blocked = setOf(
            "000000", "111111", "222222", "333333", "444444",
            "555555", "666666", "777777", "888888", "999999",
            "123456", "654321"
        )
        repeat(20) {
            val code = (100000 + random.nextInt(900000)).toString()
            if (!blocked.contains(code)) return code
        }
        return "492817"
    }

    fun loadLastRemoteCode(): String =
        prefs.getString(KEY_LAST_REMOTE_CODE, "").orEmpty().filter { it.isDigit() }

    fun saveLastRemoteCode(code: String) {
        prefs.edit().putString(KEY_LAST_REMOTE_CODE, code).apply()
    }

    companion object {
        private const val KEY_NAME = "profile_name"
        private const val KEY_AVATAR = "profile_avatar"
        private const val KEY_WINS = "profile_wins"
        private const val KEY_GAMES = "profile_games"
        private const val KEY_COINS = "profile_coins"
        private const val KEY_THEME = "board_theme"
        private const val KEY_SOUND = "sound_enabled"
        private const val KEY_HAPTIC = "haptic_enabled"
        private const val KEY_HOST_CODE = "host_pairing_code"
        private const val KEY_LAST_REMOTE_CODE = "last_remote_code"
    }
}
