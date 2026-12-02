package io.github.qwertyklave.readmc.di

import android.content.Context
import io.github.qwertyklave.readmc.core.security.PersistableUriManager
import io.github.qwertyklave.readmc.core.security.SafeFileImporter
import io.github.qwertyklave.readmc.data.backup.LibraryBackupManager
import io.github.qwertyklave.readmc.data.db.PreMigrationBackupManager
import io.github.qwertyklave.readmc.data.db.ReadMcDatabase
import io.github.qwertyklave.readmc.data.db.ReadMcDatabaseProvider
import io.github.qwertyklave.readmc.data.media.LocalCoverCache
import io.github.qwertyklave.readmc.data.preferences.UserPreferencesRepository
import io.github.qwertyklave.readmc.data.repository.AudiobookRepository
import io.github.qwertyklave.readmc.data.repository.EbookRepository
import io.github.qwertyklave.readmc.player.PlaybackMediaRegistry
import io.github.qwertyklave.readmc.player.ReadMcPlayerController
import io.github.qwertyklave.readmc.player.SafeVolumeBoostAudioProcessor
import io.github.qwertyklave.readmc.player.SleepTimerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Manual dependency container for ReadMC.
 */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val uriManager = PersistableUriManager(appContext)
    val fileImporter = SafeFileImporter(appContext)
    val coverCache = LocalCoverCache(appContext)
    val preMigrationBackupManager = PreMigrationBackupManager(appContext)
    val userPreferencesRepository = UserPreferencesRepository(appContext)

    private val dbOpenResult = ReadMcDatabaseProvider.openSafeDatabase(appContext)
    val database: ReadMcDatabase = dbOpenResult.database
    val migrationRecoveryNotice: String? = dbOpenResult.recoveryNotice

    val audiobookRepository = AudiobookRepository(
        folderDao = database.folderDao(),
        audiobookDao = database.audiobookDao(),
        uriManager = uriManager,
        fileImporter = fileImporter,
        coverCache = coverCache
    )

    val ebookRepository = EbookRepository(
        context = appContext,
        ebookDao = database.ebookDao(),
        uriManager = uriManager,
        fileImporter = fileImporter,
        coverCache = coverCache
    )

    val libraryBackupManager = LibraryBackupManager(
        context = appContext,
        database = database,
        preferencesRepository = userPreferencesRepository,
        uriManager = uriManager,
        fileImporter = fileImporter
    )

    val playbackMediaRegistry = PlaybackMediaRegistry()
    val volumeBoostProcessor = SafeVolumeBoostAudioProcessor()
    lateinit var playerController: ReadMcPlayerController
        private set

    val sleepTimerManager = SleepTimerManager(appScope) {
        if (::playerController.isInitialized) {
            playerController.pauseFromSleepTimer()
        }
    }

    init {
        playerController = ReadMcPlayerController(
            context = appContext,
            scope = appScope,
            audiobookRepository = audiobookRepository,
            preferencesRepository = userPreferencesRepository,
            uriManager = uriManager,
            coverCache = coverCache,
            registry = playbackMediaRegistry,
            volumeBoostProcessor = volumeBoostProcessor,
            sleepTimerManager = sleepTimerManager
        )
        appScope.launch {
            userPreferencesRepository.ensureMigrated()
        }
    }
}
