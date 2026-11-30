package io.github.qwertyklave.readmc

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import io.github.qwertyklave.readmc.data.db.PreMigrationBackupManager
import io.github.qwertyklave.readmc.data.db.ReadMcDatabase
import io.github.qwertyklave.readmc.data.db.ReadMcMigrations
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoomMigrationAndPersistenceTest {

    private val testDbName = "migration_test_readmc.db"

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        ReadMcDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    fun migrate1To2_preservesFoldersBooksTracksAndPositions() {
        helper.createDatabase(testDbName, 1).apply {
            execSQL(
                """
                INSERT INTO folders (id, uuid, name, sortOrder, createdAt, updatedAt, lastPlayedBookId, lastPlayedTrackIndex, lastPositionMs, lastPlayedAt)
                VALUES (1, 'f-uuid-1', 'Harry Potter', 0, 1000, 2000, 10, 2, 187200, 3000)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO audiobooks (id, uuid, folderId, title, author, sortOrder, totalDurationMs, currentTrackIndex, currentPositionMs, isCompleted, coverCacheKey, addedAt, lastPlayedAt, isMissingFile)
                VALUES (10, 'b-uuid-10', 1, 'Zümrüdüanka Yoldaşlığı', 'J.K. Rowling', 0, 500000, 2, 187200, 0, NULL, 1500, 3000, 0)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO audiobook_tracks (id, audiobookId, title, trackOrder, sourceType, sourceUri, displayFileName, fileSizeBytes, durationMs, mimeType, isAccessible)
                VALUES (100, 10, 'Bölüm 3', 2, 'SAF_LINK', 'content://test/hp5_03.mp3', 'hp5_03.mp3', 123456, 250000, 'audio/mpeg', 1)
                """.trimIndent()
            )
            close()
        }

        val migratedDb = helper.runMigrationsAndValidate(
            testDbName,
            2,
            true,
            ReadMcMigrations.MIGRATION_1_2
        )

        migratedDb.query("SELECT name, lastPlayedBookId, lastPlayedTrackIndex, lastPositionMs, description FROM folders WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Harry Potter", c.getString(0))
            assertEquals(10L, c.getLong(1))
            assertEquals(2, c.getInt(2))
            assertEquals(187200L, c.getLong(3))
        }

        migratedDb.query("SELECT title, currentTrackIndex, currentPositionMs FROM audiobooks WHERE id = 10").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Zümrüdüanka Yoldaşlığı", c.getString(0))
            assertEquals(2, c.getInt(1))
            assertEquals(187200L, c.getLong(2))
        }
        migratedDb.close()
    }

    @Test
    fun preMigrationBackupManager_keepsMaxTwoSnapshotsAndRestoresOnFailure() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "backup_mgr_test.db"
        val backupMgr = PreMigrationBackupManager(context, dbName)
        backupMgr.backupDir().deleteRecursively()

        val db = Room.databaseBuilder(context, ReadMcDatabase::class.java, dbName)
            .addMigrations(*ReadMcMigrations.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()

        val folderId = db.folderDao().insertFolder(
            io.github.qwertyklave.readmc.data.db.entity.FolderEntity(
                uuid = "u1",
                name = "Orta Dünya",
                sortOrder = 0,
                createdAt = 100L,
                updatedAt = 100L
            )
        )
        db.close()

        // Create 3 snapshots; only 2 should be retained
        val s1 = backupMgr.createSnapshot("t1")
        Thread.sleep(15)
        backupMgr.createSnapshot("t2")
        Thread.sleep(15)
        backupMgr.createSnapshot("t3")
        assertNotNull(s1)

        val remaining = backupMgr.backupDir().listFiles()?.filter { it.isDirectory } ?: emptyList()
        assertEquals(2, remaining.size)

        // Corrupt live DB file and verify restoreLatestSnapshot recovers it
        context.getDatabasePath(dbName).writeText("corrupted")
        val report = backupMgr.restoreLatestSnapshot()
        assertTrue(report.restoredFromBackup)

        val reopened = Room.databaseBuilder(context, ReadMcDatabase::class.java, dbName)
            .addMigrations(*ReadMcMigrations.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        val restoredFolder = reopened.folderDao().getFolderById(folderId)
        assertNotNull(restoredFolder)
        assertEquals("Orta Dünya", restoredFolder?.name)
        reopened.close()
    }
}
