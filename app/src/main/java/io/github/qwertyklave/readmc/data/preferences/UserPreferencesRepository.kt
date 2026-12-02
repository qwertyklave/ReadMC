package io.github.qwertyklave.readmc.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.readMcDataStore: DataStore<Preferences> by preferencesDataStore(name = "readmc_prefs")

enum class ImportMode(val wireValue: String) {
    SAF_LINK("SAF_LINK"),
    APP_COPY("APP_COPY");

    companion object {
        fun fromWire(value: String?): ImportMode =
            entries.firstOrNull { it.wireValue == value } ?: SAF_LINK
    }
}

enum class ReaderThemeMode(val wireValue: String) {
    NIGHT_GREEN("NIGHT_GREEN"),
    BLACK("BLACK"),
    SEPIA("SEPIA"),
    WHITE("WHITE");

    companion object {
        fun fromWire(value: String?): ReaderThemeMode =
            entries.firstOrNull { it.wireValue == value } ?: NIGHT_GREEN
    }
}

enum class ReaderFontType(val wireValue: String) {
    SANS("SANS"),
    SERIF("SERIF");

    companion object {
        fun fromWire(value: String?): ReaderFontType =
            entries.firstOrNull { it.wireValue == value } ?: SERIF
    }
}

data class UserPreferences(
    val schemaVersion: Int = CURRENT_PREFS_SCHEMA_VERSION,
    val rewindSeconds: Int = 15,
    val forwardSeconds: Int = 30,
    val defaultPlaybackSpeed: Float = 1.0f,
    val volumeBoostPercent: Int = 0,
    val autoPlayNextBook: Boolean = true,
    val smartRewindOnResumeSeconds: Int = 3,
    val continueOnTaskRemoved: Boolean = false,
    val defaultImportMode: ImportMode = ImportMode.SAF_LINK,
    val readerTheme: ReaderThemeMode = ReaderThemeMode.NIGHT_GREEN,
    val readerFontType: ReaderFontType = ReaderFontType.SERIF,
    val readerFontSizeSp: Int = 18,
    val readerLineHeightMultiplier: Float = 1.6f,
    val readerMarginDp: Int = 20,
    val readerContinuousScroll: Boolean = false,
    val readerBrightness: Float = -1f, // -1 = system default
    val lastActiveFolderId: Long? = null,
    val notificationPromptShown: Boolean = false
) {
    companion object {
        const val CURRENT_PREFS_SCHEMA_VERSION = 1
    }
}

/**
 * Versioned DataStore preferences repository.
 * Unknown keys from future or custom versions are NEVER deleted during updates.
 */
class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val PREFS_SCHEMA_VERSION = intPreferencesKey("prefs_schema_version")
        val REWIND_SECONDS = intPreferencesKey("rewind_seconds")
        val FORWARD_SECONDS = intPreferencesKey("forward_seconds")
        val DEFAULT_SPEED = floatPreferencesKey("default_playback_speed")
        val VOLUME_BOOST_PERCENT = intPreferencesKey("volume_boost_percent")
        val AUTO_PLAY_NEXT_BOOK = booleanPreferencesKey("auto_play_next_book")
        val SMART_REWIND_SECONDS = intPreferencesKey("smart_rewind_seconds")
        val CONTINUE_ON_TASK_REMOVED = booleanPreferencesKey("continue_on_task_removed")
        val DEFAULT_IMPORT_MODE = stringPreferencesKey("default_import_mode")

        val READER_THEME = stringPreferencesKey("reader_theme")
        val READER_FONT_TYPE = stringPreferencesKey("reader_font_type")
        val READER_FONT_SIZE_SP = intPreferencesKey("reader_font_size_sp")
        val READER_LINE_HEIGHT = floatPreferencesKey("reader_line_height")
        val READER_MARGIN_DP = intPreferencesKey("reader_margin_dp")
        val READER_CONTINUOUS_SCROLL = booleanPreferencesKey("reader_continuous_scroll")
        val READER_BRIGHTNESS = floatPreferencesKey("reader_brightness")

        val LAST_ACTIVE_FOLDER_ID = longPreferencesKey("last_active_folder_id")
        val NOTIFICATION_PROMPT_SHOWN = booleanPreferencesKey("notification_prompt_shown")
    }

    val preferencesFlow: Flow<UserPreferences> = context.readMcDataStore.data.map { prefs ->
        mapPreferences(prefs)
    }

    suspend fun getSnapshot(): UserPreferences = preferencesFlow.first()

    /**
     * Runs additive versioned migrations while preserving all existing and unknown keys.
     */
    suspend fun ensureMigrated() {
        context.readMcDataStore.edit { prefs ->
            val current = prefs[Keys.PREFS_SCHEMA_VERSION] ?: 0
            if (current < UserPreferences.CURRENT_PREFS_SCHEMA_VERSION) {
                prefs[Keys.PREFS_SCHEMA_VERSION] = UserPreferences.CURRENT_PREFS_SCHEMA_VERSION
            }
        }
    }

    suspend fun setRewindSeconds(seconds: Int) {
        context.readMcDataStore.edit { it[Keys.REWIND_SECONDS] = seconds.coerceIn(5, 60) }
    }

    suspend fun setForwardSeconds(seconds: Int) {
        context.readMcDataStore.edit { it[Keys.FORWARD_SECONDS] = seconds.coerceIn(5, 60) }
    }

    suspend fun setDefaultSpeed(speed: Float) {
        context.readMcDataStore.edit { it[Keys.DEFAULT_SPEED] = speed.coerceIn(0.5f, 3.0f) }
    }

    suspend fun setVolumeBoostPercent(percent: Int) {
        val snapped = ((percent.coerceIn(0, 50) + 5) / 10) * 10
        context.readMcDataStore.edit { it[Keys.VOLUME_BOOST_PERCENT] = snapped }
    }

    suspend fun setAutoPlayNextBook(enabled: Boolean) {
        context.readMcDataStore.edit { it[Keys.AUTO_PLAY_NEXT_BOOK] = enabled }
    }

    suspend fun setSmartRewindSeconds(seconds: Int) {
        context.readMcDataStore.edit { it[Keys.SMART_REWIND_SECONDS] = seconds.coerceIn(0, 15) }
    }

    suspend fun setContinueOnTaskRemoved(continuePlayback: Boolean) {
        context.readMcDataStore.edit { it[Keys.CONTINUE_ON_TASK_REMOVED] = continuePlayback }
    }

    suspend fun setDefaultImportMode(mode: ImportMode) {
        context.readMcDataStore.edit { it[Keys.DEFAULT_IMPORT_MODE] = mode.wireValue }
    }

    suspend fun setReaderTheme(theme: ReaderThemeMode) {
        context.readMcDataStore.edit { it[Keys.READER_THEME] = theme.wireValue }
    }

    suspend fun setReaderFontType(fontType: ReaderFontType) {
        context.readMcDataStore.edit { it[Keys.READER_FONT_TYPE] = fontType.wireValue }
    }

    suspend fun setReaderFontSizeSp(sizeSp: Int) {
        context.readMcDataStore.edit { it[Keys.READER_FONT_SIZE_SP] = sizeSp.coerceIn(12, 32) }
    }

    suspend fun setReaderLineHeight(multiplier: Float) {
        context.readMcDataStore.edit { it[Keys.READER_LINE_HEIGHT] = multiplier.coerceIn(1.2f, 2.2f) }
    }

    suspend fun setReaderMarginDp(marginDp: Int) {
        context.readMcDataStore.edit { it[Keys.READER_MARGIN_DP] = marginDp.coerceIn(8, 40) }
    }

    suspend fun setReaderContinuousScroll(continuous: Boolean) {
        context.readMcDataStore.edit { it[Keys.READER_CONTINUOUS_SCROLL] = continuous }
    }

    suspend fun setReaderBrightness(brightness: Float) {
        context.readMcDataStore.edit { it[Keys.READER_BRIGHTNESS] = brightness }
    }

    suspend fun setLastActiveFolderId(folderId: Long?) {
        context.readMcDataStore.edit { prefs ->
            if (folderId == null) prefs.remove(Keys.LAST_ACTIVE_FOLDER_ID)
            else prefs[Keys.LAST_ACTIVE_FOLDER_ID] = folderId
        }
    }

    suspend fun markNotificationPromptShown() {
        context.readMcDataStore.edit { it[Keys.NOTIFICATION_PROMPT_SHOWN] = true }
    }

    suspend fun applyFromBackup(prefs: UserPreferences) {
        context.readMcDataStore.edit { mutable ->
            mutable[Keys.PREFS_SCHEMA_VERSION] = UserPreferences.CURRENT_PREFS_SCHEMA_VERSION
            mutable[Keys.REWIND_SECONDS] = prefs.rewindSeconds.coerceIn(5, 60)
            mutable[Keys.FORWARD_SECONDS] = prefs.forwardSeconds.coerceIn(5, 60)
            mutable[Keys.DEFAULT_SPEED] = prefs.defaultPlaybackSpeed.coerceIn(0.5f, 3.0f)
            mutable[Keys.VOLUME_BOOST_PERCENT] = ((prefs.volumeBoostPercent.coerceIn(0, 50) + 5) / 10) * 10
            mutable[Keys.AUTO_PLAY_NEXT_BOOK] = prefs.autoPlayNextBook
            mutable[Keys.SMART_REWIND_SECONDS] = prefs.smartRewindOnResumeSeconds.coerceIn(0, 15)
            mutable[Keys.CONTINUE_ON_TASK_REMOVED] = prefs.continueOnTaskRemoved
            mutable[Keys.DEFAULT_IMPORT_MODE] = prefs.defaultImportMode.wireValue
            mutable[Keys.READER_THEME] = prefs.readerTheme.wireValue
            mutable[Keys.READER_FONT_TYPE] = prefs.readerFontType.wireValue
            mutable[Keys.READER_FONT_SIZE_SP] = prefs.readerFontSizeSp.coerceIn(12, 32)
            mutable[Keys.READER_LINE_HEIGHT] = prefs.readerLineHeightMultiplier.coerceIn(1.2f, 2.2f)
            mutable[Keys.READER_MARGIN_DP] = prefs.readerMarginDp.coerceIn(8, 40)
            mutable[Keys.READER_CONTINUOUS_SCROLL] = prefs.readerContinuousScroll
            mutable[Keys.READER_BRIGHTNESS] = prefs.readerBrightness
        }
    }

    private fun mapPreferences(prefs: Preferences): UserPreferences {
        return UserPreferences(
            schemaVersion = prefs[Keys.PREFS_SCHEMA_VERSION] ?: UserPreferences.CURRENT_PREFS_SCHEMA_VERSION,
            rewindSeconds = prefs[Keys.REWIND_SECONDS] ?: 15,
            forwardSeconds = prefs[Keys.FORWARD_SECONDS] ?: 30,
            defaultPlaybackSpeed = prefs[Keys.DEFAULT_SPEED] ?: 1.0f,
            volumeBoostPercent = (((prefs[Keys.VOLUME_BOOST_PERCENT] ?: 0).coerceIn(0, 50) + 5) / 10) * 10,
            autoPlayNextBook = prefs[Keys.AUTO_PLAY_NEXT_BOOK] ?: true,
            smartRewindOnResumeSeconds = prefs[Keys.SMART_REWIND_SECONDS] ?: 3,
            continueOnTaskRemoved = prefs[Keys.CONTINUE_ON_TASK_REMOVED] ?: false,
            defaultImportMode = ImportMode.fromWire(prefs[Keys.DEFAULT_IMPORT_MODE]),
            readerTheme = ReaderThemeMode.fromWire(prefs[Keys.READER_THEME]),
            readerFontType = ReaderFontType.fromWire(prefs[Keys.READER_FONT_TYPE]),
            readerFontSizeSp = prefs[Keys.READER_FONT_SIZE_SP] ?: 18,
            readerLineHeightMultiplier = prefs[Keys.READER_LINE_HEIGHT] ?: 1.6f,
            readerMarginDp = prefs[Keys.READER_MARGIN_DP] ?: 20,
            readerContinuousScroll = prefs[Keys.READER_CONTINUOUS_SCROLL] ?: false,
            readerBrightness = prefs[Keys.READER_BRIGHTNESS] ?: -1f,
            lastActiveFolderId = prefs[Keys.LAST_ACTIVE_FOLDER_ID],
            notificationPromptShown = prefs[Keys.NOTIFICATION_PROMPT_SHOWN] ?: false
        )
    }
}
