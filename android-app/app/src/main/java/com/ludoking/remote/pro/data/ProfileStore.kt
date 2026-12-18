package com.ludoking.remote.pro.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import com.ludoking.remote.pro.model.BoardTheme
import com.ludoking.remote.pro.model.CharacterStyle
import com.ludoking.remote.pro.model.PawnModel
import com.ludoking.remote.pro.model.PlayerProfile
import java.io.File
import java.io.FileOutputStream
import java.security.SecureRandom
import kotlin.math.min

class ProfileStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("ludo_king_pro_prefs", Context.MODE_PRIVATE)
    private val random = SecureRandom()
    private val photoFile = File(context.filesDir, "character_avatar_3d.png")

    fun loadProfile(): PlayerProfile {
        val themeName = prefs.getString(KEY_THEME, BoardTheme.ROYAL_CLASSIC.name)
        val theme = BoardTheme.entries.firstOrNull { it.name == themeName } ?: BoardTheme.ROYAL_CLASSIC
        val styleName = prefs.getString(KEY_CHAR_STYLE, CharacterStyle.ROYAL_KING.name)
        val style = CharacterStyle.entries.firstOrNull { it.name == styleName } ?: CharacterStyle.ROYAL_KING
        val pawnName = prefs.getString(KEY_PAWN_MODEL, PawnModel.CLASSIC.name)
        val pawnModel = PawnModel.entries.firstOrNull { it.name == pawnName } ?: PawnModel.CLASSIC
        return PlayerProfile(
            name = prefs.getString(KEY_NAME, "Player 1") ?: "Player 1",
            avatarIndex = prefs.getInt(KEY_AVATAR, 0),
            characterStyle = style,
            selectedPawnModel = pawnModel,
            hasCustomPhoto = photoFile.exists() && photoFile.length() > 0,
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
            .putString(KEY_CHAR_STYLE, profile.characterStyle.name)
            .putString(KEY_PAWN_MODEL, profile.selectedPawnModel.name)
            .putInt(KEY_WINS, profile.wins)
            .putInt(KEY_GAMES, profile.gamesPlayed)
            .putInt(KEY_COINS, profile.coins)
            .putString(KEY_THEME, profile.selectedTheme.name)
            .putBoolean(KEY_SOUND, profile.soundEnabled)
            .putBoolean(KEY_HAPTIC, profile.hapticEnabled)
            .apply()
    }

    fun loadAvatarBitmap(): Bitmap? {
        if (!photoFile.exists()) return null
        return try {
            BitmapFactory.decodeFile(photoFile.absolutePath)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Loads a gallery photo, applies EXIF rotation, crops square, and enhances contrast/saturation
     * for a crisp stylized 3D character avatar look, saving locally for 100% offline use.
     */
    fun saveAvatarFromUri(uri: Uri): Bitmap? {
        return try {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val optsBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, optsBounds)

            var sample = 1
            while (optsBounds.outWidth / sample > 512 || optsBounds.outHeight / sample > 512) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts) ?: return null

            // Respect EXIF orientation
            val orientation = try {
                rawBytes.inputStream().use { ins ->
                    ExifInterface(ins).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }
            } catch (_: Throwable) {
                ExifInterface.ORIENTATION_NORMAL
            }
            val deg = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (deg != 0f) {
                val m = Matrix().apply { postRotate(deg) }
                val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                if (rotated !== bmp) bmp.recycle()
                bmp = rotated
            }

            // Center-square crop
            val side = min(bmp.width, bmp.height)
            val cropX = (bmp.width - side) / 2
            val cropY = (bmp.height - side) / 2
            val cropped = Bitmap.createBitmap(bmp, cropX, cropY, side, side)
            if (cropped !== bmp) bmp.recycle()

            val targetSize = 256
            val scaled = Bitmap.createScaledBitmap(cropped, targetSize, targetSize, true)
            if (scaled !== cropped) cropped.recycle()

            // Subtle 3D toon pop (boost saturation & contrast slightly)
            val stylized = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(stylized)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val satMatrix = ColorMatrix().apply { setSaturation(1.25f) }
            val contrast = 1.12f
            val translate = (-0.5f * contrast + 0.5f) * 255f
            val contrastMatrix = ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, translate,
                    0f, contrast, 0f, 0f, translate,
                    0f, 0f, contrast, 0f, translate,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            satMatrix.postConcat(contrastMatrix)
            paint.colorFilter = ColorMatrixColorFilter(satMatrix)
            canvas.drawBitmap(scaled, 0f, 0f, paint)
            scaled.recycle()

            FileOutputStream(photoFile).use { fos ->
                stylized.compress(Bitmap.CompressFormat.PNG, 95, fos)
            }
            stylized
        } catch (_: Throwable) {
            null
        }
    }

    fun clearAvatarPhoto() {
        try {
            if (photoFile.exists()) photoFile.delete()
        } catch (_: Throwable) {
        }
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
        private const val KEY_CHAR_STYLE = "character_style_3d"
        private const val KEY_PAWN_MODEL = "pawn_model_3d"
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
