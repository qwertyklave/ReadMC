package io.github.qwertyklave.readmc

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.qwertyklave.readmc.core.security.PersistableUriManager
import io.github.qwertyklave.readmc.core.security.SafeFileImporter
import io.github.qwertyklave.readmc.data.backup.LibraryBackupManager
import io.github.qwertyklave.readmc.data.db.ReadMcDatabase
import io.github.qwertyklave.readmc.data.db.entity.AudiobookEntity
import io.github.qwertyklave.readmc.data.db.entity.AudiobookTrackEntity
import io.github.qwertyklave.readmc.data.db.entity.EbookEntity
import io.github.qwertyklave.readmc.data.db.entity.EbookFormat
import io.github.qwertyklave.readmc.data.db.entity.FileSourceType
import io.github.qwertyklave.readmc.data.db.entity.FolderEntity
import io.github.qwertyklave.readmc.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BackupJsonSecurityTest {

    private lateinit var context: Context
    private lateinit var db: ReadMcDatabase
    private lateinit var backupManager: LibraryBackupManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ReadMcDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        backupManager = LibraryBackupManager(
            context = context,
            database = db,
            preferencesRepository = UserPreferencesRepository(context),
            uriManager = PersistableUriManager(context),
            fileImporter = SafeFileImporter(context)
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test(expected = LibraryBackupManager.BackupValidationException::class)
    fun parseBackup_rejectsMalformedJsonWithoutCrashing() {
        backupManager.parseAndValidateBackupJson("{not valid json")
    }

    @Test(expected = LibraryBackupManager.BackupValidationException::class)
    fun parseBackup_rejectsUnsupportedSchemaVersion() {
        val futureJson = """
            {"schemaVersion":99,"exportedAtEpochMs":1,"appVersionName":"9.0","preferences":{},"folders":[],"ebooks":[]}
        """.trimIndent()
        backupManager.parseAndValidateBackupJson(futureJson)
    }

    @Test(expected = LibraryBackupManager.BackupValidationException::class)
    fun parseBackup_rejectsOversizedPayload() {
        val huge = "a".repeat(LibraryBackupManager.MAX_BACKUP_JSON_BYTES + 1024)
        backupManager.parseAndValidateBackupJson(huge)
    }

    @Test
    fun exportAndImport_roundTripsFoldersBookOrderAndPositions() = runBlocking {
        val fId = db.folderDao().insertFolder(
            FolderEntity(uuid = "f1", name = "Harry Potter", sortOrder = 0, createdAt = 1L, updatedAt = 1L)
        )
        val bId = db.audiobookDao().insertBook(
            AudiobookEntity(
                uuid = "b1",
                folderId = fId,
                title = "Ateş Kadehi",
                sortOrder = 0,
                totalDurationMs = 900_000L,
                currentTrackIndex = 1,
                currentPositionMs = 450_000L,
                addedAt = 2L
            )
        )
        db.audiobookDao().insertTracks(
            listOf(
                AudiobookTrackEntity(
                    audiobookId = bId,
                    title = "Bölüm 1",
                    trackOrder = 0,
                    sourceType = FileSourceType.SAF_LINK,
                    sourceUri = "content://missing/hp4.mp3",
                    displayFileName = "hp4.mp3",
                    fileSizeBytes = 12345L,
                    durationMs = 900_000L
                )
            )
        )
        db.audiobookDao().savePlaybackPosition(fId, bId, 1, 450_000L, false, 999L)
        db.ebookDao().insertEbook(
            EbookEntity(
                uuid = "e1",
                title = "Dune",
                format = EbookFormat.EPUB,
                sourceType = FileSourceType.SAF_LINK,
                sourceUri = "content://missing/dune.epub",
                displayFileName = "dune.epub",
                fileSizeBytes = 5555L,
                totalPagesOrChapters = 20,
                currentPageOrChapter = 7,
                progressPercent = 40f,
                addedAt = 3L
            )
        )

        val exportedJson = backupManager.exportToJsonString()

        // Restore into a fresh empty DB
        val targetDb = Room.inMemoryDatabaseBuilder(context, ReadMcDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val targetBackupMgr = LibraryBackupManager(
            context,
            targetDb,
            UserPreferencesRepository(context),
            PersistableUriManager(context),
            SafeFileImporter(context)
        )
        val summary = targetBackupMgr.importBackupJson(exportedJson)
        assertEquals(1, summary.foldersRestored)
        assertEquals(1, summary.booksRestored)
        assertEquals(1, summary.ebooksRestored)

        val restoredFolder = targetDb.folderDao().getAllFolders().single()
        assertEquals("Harry Potter", restoredFolder.name)
        assertEquals(450_000L, restoredFolder.lastPositionMs)
        assertEquals(1, restoredFolder.lastPlayedTrackIndex)

        val restoredEbook = targetDb.ebookDao().getAllEbooks().single()
        assertEquals("Dune", restoredEbook.title)
        assertEquals(7, restoredEbook.currentPageOrChapter)
        targetDb.close()
    }

    @Test
    fun pickBestMatch_flagsExactVsConfirmationRequired() {
        val selected = listOf(
            PersistableUriManager.SafDocumentMeta(
                uri = Uri.parse("content://doc/1"),
                displayName = "hp4.mp3",
                sizeBytes = 12345L,
                mimeType = "audio/mpeg",
                isCloudProvider = false
            ),
            PersistableUriManager.SafDocumentMeta(
                uri = Uri.parse("content://doc/2"),
                displayName = "renamed_book.mp3",
                sizeBytes = 99999L,
                mimeType = "audio/mpeg",
                isCloudProvider = false
            )
        )

        val exact = LibraryBackupManager.pickBestMatch("hp4.mp3", 12345L, selected)
        assertTrue(exact?.second == true)

        // Same name, different size -> requires confirmation
        val ambiguousName = LibraryBackupManager.pickBestMatch("hp4.mp3", 777L, selected)
        assertFalse(ambiguousName?.second == true)

        // Different name, unique size -> requires confirmation
        val ambiguousSize = LibraryBackupManager.pickBestMatch("other.mp3", 99999L, selected)
        assertFalse(ambiguousSize?.second == true)
    }
}
