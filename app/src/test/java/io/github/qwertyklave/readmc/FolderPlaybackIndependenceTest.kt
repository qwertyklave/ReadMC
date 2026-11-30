package io.github.qwertyklave.readmc

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.qwertyklave.readmc.data.db.ReadMcDatabase
import io.github.qwertyklave.readmc.data.db.entity.AudiobookEntity
import io.github.qwertyklave.readmc.data.db.entity.AudiobookTrackEntity
import io.github.qwertyklave.readmc.data.db.entity.FileSourceType
import io.github.qwertyklave.readmc.data.db.entity.FolderEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FolderPlaybackIndependenceTest {

    private lateinit var db: ReadMcDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ReadMcDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun playingInOneFolder_neverOverwritesOtherFoldersPlaybackStateOrOrder() = runBlocking {
        val folderDao = db.folderDao()
        val bookDao = db.audiobookDao()

        val hpFolderId = folderDao.insertFolder(
            FolderEntity(uuid = "hp", name = "Harry Potter", sortOrder = 0, createdAt = 1L, updatedAt = 1L)
        )
        val meFolderId = folderDao.insertFolder(
            FolderEntity(uuid = "me", name = "Orta Dünya", sortOrder = 1, createdAt = 2L, updatedAt = 2L)
        )

        val hpBook5Id = bookDao.insertBook(
            AudiobookEntity(
                uuid = "hp5",
                folderId = hpFolderId,
                title = "Zümrüdüanka Yoldaşlığı",
                sortOrder = 0,
                totalDurationMs = 20_000_000L,
                addedAt = 10L
            )
        )
        val meBook1Id = bookDao.insertBook(
            AudiobookEntity(
                uuid = "me1",
                folderId = meFolderId,
                title = "Hobbit",
                sortOrder = 0,
                totalDurationMs = 10_000_000L,
                addedAt = 11L
            )
        )
        val meBook2Id = bookDao.insertBook(
            AudiobookEntity(
                uuid = "me2",
                folderId = meFolderId,
                title = "İki Kule",
                sortOrder = 1,
                totalDurationMs = 15_000_000L,
                addedAt = 12L
            )
        )

        // Multi-track book in HP folder
        bookDao.insertTracks(
            listOf(
                AudiobookTrackEntity(
                    audiobookId = hpBook5Id,
                    title = "Bölüm 1",
                    trackOrder = 0,
                    sourceType = FileSourceType.SAF_LINK,
                    sourceUri = "content://test/hp5_1.mp3",
                    displayFileName = "hp5_1.mp3",
                    fileSizeBytes = 1000L,
                    durationMs = 5_000_000L
                ),
                AudiobookTrackEntity(
                    audiobookId = hpBook5Id,
                    title = "Bölüm 2",
                    trackOrder = 1,
                    sourceType = FileSourceType.SAF_LINK,
                    sourceUri = "content://test/hp5_2.mp3",
                    displayFileName = "hp5_2.mp3",
                    fileSizeBytes = 1000L,
                    durationMs = 5_000_000L
                )
            )
        )

        // Listen to Harry Potter Book 5 -> stop at 03:12:08 (11_528_000 ms), track 1
        bookDao.savePlaybackPosition(
            folderId = hpFolderId,
            bookId = hpBook5Id,
            trackIndex = 1,
            positionMs = 11_528_000L,
            isCompleted = false,
            playedAt = 1000L
        )

        // Switch to Middle-earth folder -> listen to Two Towers -> stop at 01:05:32 (3_932_000 ms), track 0
        bookDao.savePlaybackPosition(
            folderId = meFolderId,
            bookId = meBook2Id,
            trackIndex = 0,
            positionMs = 3_932_000L,
            isCompleted = false,
            playedAt = 2000L
        )

        // Reorder Middle-earth books: put İki Kule before Hobbit
        bookDao.reorderBooksInFolder(meFolderId, listOf(meBook2Id, meBook1Id))

        // Verify HP folder state is completely intact
        val hpFolder = folderDao.getFolderById(hpFolderId)!!
        assertEquals(hpBook5Id, hpFolder.lastPlayedBookId)
        assertEquals(1, hpFolder.lastPlayedTrackIndex)
        assertEquals(11_528_000L, hpFolder.lastPositionMs)

        // Verify Middle-earth folder state & order
        val meFolder = folderDao.getFolderById(meFolderId)!!
        assertEquals(meBook2Id, meFolder.lastPlayedBookId)
        assertEquals(0, meFolder.lastPlayedTrackIndex)
        assertEquals(3_932_000L, meFolder.lastPositionMs)

        val meBooks = bookDao.getBooksInFolder(meFolderId)
        assertEquals(listOf(meBook2Id, meBook1Id), meBooks.map { it.book.id })
    }
}
