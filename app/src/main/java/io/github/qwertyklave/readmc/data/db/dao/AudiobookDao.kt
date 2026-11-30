package io.github.qwertyklave.readmc.data.db.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import io.github.qwertyklave.readmc.data.db.entity.AudiobookBookmarkEntity
import io.github.qwertyklave.readmc.data.db.entity.AudiobookEntity
import io.github.qwertyklave.readmc.data.db.entity.AudiobookTrackEntity
import kotlinx.coroutines.flow.Flow

data class AudiobookWithTracks(
    @Embedded val book: AudiobookEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "audiobookId"
    )
    val tracks: List<AudiobookTrackEntity>
) {
    val orderedTracks: List<AudiobookTrackEntity>
        get() = tracks.sortedBy { it.trackOrder }
}

@Dao
interface AudiobookDao {

    @Transaction
    @Query("SELECT * FROM audiobooks WHERE folderId = :folderId ORDER BY sortOrder ASC, addedAt ASC")
    fun observeBooksInFolder(folderId: Long): Flow<List<AudiobookWithTracks>>

    @Transaction
    @Query("SELECT * FROM audiobooks WHERE folderId = :folderId ORDER BY sortOrder ASC, addedAt ASC")
    suspend fun getBooksInFolder(folderId: Long): List<AudiobookWithTracks>

    @Transaction
    @Query("SELECT * FROM audiobooks WHERE id = :bookId LIMIT 1")
    suspend fun getBookWithTracks(bookId: Long): AudiobookWithTracks?

    @Transaction
    @Query("SELECT * FROM audiobooks WHERE id = :bookId LIMIT 1")
    fun observeBookWithTracks(bookId: Long): Flow<AudiobookWithTracks?>

    @Query("SELECT * FROM audiobooks ORDER BY folderId ASC, sortOrder ASC")
    suspend fun getAllBooks(): List<AudiobookEntity>

    @Query("SELECT * FROM audiobooks WHERE lastPlayedAt IS NOT NULL ORDER BY lastPlayedAt DESC LIMIT 1")
    fun observeMostRecentlyPlayedBook(): Flow<AudiobookEntity?>

    @Query("SELECT * FROM audiobook_tracks ORDER BY audiobookId ASC, trackOrder ASC")
    suspend fun getAllTracks(): List<AudiobookTrackEntity>

    @Query("SELECT * FROM audiobook_tracks")
    fun observeAllTracks(): Flow<List<AudiobookTrackEntity>>

    @Query("SELECT * FROM audiobook_tracks WHERE audiobookId = :bookId ORDER BY trackOrder ASC")
    suspend fun getTracksForBook(bookId: Long): List<AudiobookTrackEntity>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM audiobooks WHERE folderId = :folderId")
    suspend fun getMaxSortOrderInFolder(folderId: Long): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBook(book: AudiobookEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTracks(tracks: List<AudiobookTrackEntity>): List<Long>

    @Update
    suspend fun updateBook(book: AudiobookEntity)

    @Update
    suspend fun updateTrack(track: AudiobookTrackEntity)

    @Query("UPDATE audiobooks SET title = :title WHERE id = :bookId")
    suspend fun renameBook(bookId: Long, title: String)

    @Query("UPDATE audiobooks SET sortOrder = :sortOrder WHERE id = :bookId AND folderId = :folderId")
    suspend fun updateBookSortOrder(folderId: Long, bookId: Long, sortOrder: Int)

    @Transaction
    suspend fun reorderBooksInFolder(folderId: Long, orderedBookIds: List<Long>) {
        orderedBookIds.forEachIndexed { index, bookId ->
            updateBookSortOrder(folderId, bookId, index)
        }
    }

    @Query(
        """
        UPDATE audiobooks
        SET currentTrackIndex = :trackIndex,
            currentPositionMs = :positionMs,
            isCompleted = :isCompleted,
            lastPlayedAt = :playedAt
        WHERE id = :bookId
        """
    )
    suspend fun updateBookProgress(
        bookId: Long,
        trackIndex: Int,
        positionMs: Long,
        isCompleted: Boolean,
        playedAt: Long
    )

    @Query(
        """
        UPDATE folders
        SET lastPlayedBookId = :bookId,
            lastPlayedTrackIndex = :trackIndex,
            lastPositionMs = :positionMs,
            lastPlayedAt = :playedAt,
            updatedAt = :playedAt
        WHERE id = :folderId
        """
    )
    suspend fun updateFolderPlaybackInternal(
        folderId: Long,
        bookId: Long,
        trackIndex: Int,
        positionMs: Long,
        playedAt: Long
    )

    /**
     * Atomically updates playback progress on the book AND its owning folder ONLY.
     * Other folders remain completely isolated.
     */
    @Transaction
    suspend fun savePlaybackPosition(
        folderId: Long,
        bookId: Long,
        trackIndex: Int,
        positionMs: Long,
        isCompleted: Boolean,
        playedAt: Long
    ) {
        updateBookProgress(bookId, trackIndex, positionMs, isCompleted, playedAt)
        updateFolderPlaybackInternal(folderId, bookId, trackIndex, positionMs, playedAt)
    }

    @Query("UPDATE audiobooks SET isMissingFile = :isMissing WHERE id = :bookId")
    suspend fun updateBookMissingFlag(bookId: Long, isMissing: Boolean)

    @Query("UPDATE audiobook_tracks SET isAccessible = :accessible, sourceUri = :newUri, sourceType = :newSourceType, displayFileName = :displayName, fileSizeBytes = :fileSize WHERE id = :trackId")
    suspend fun relinkTrack(
        trackId: Long,
        newUri: String,
        newSourceType: String,
        displayName: String,
        fileSize: Long,
        accessible: Boolean = true
    )

    @Query("UPDATE audiobook_tracks SET isAccessible = :accessible WHERE id = :trackId")
    suspend fun setTrackAccessible(trackId: Long, accessible: Boolean)

    @Query("DELETE FROM audiobooks WHERE id = :bookId")
    suspend fun deleteBookById(bookId: Long)

    @Query("SELECT COUNT(*) FROM audiobook_tracks WHERE sourceUri = :uri AND sourceType = 'SAF_LINK'")
    suspend fun countSafTracksWithUri(uri: String): Int

    // Bookmarks
    @Query("SELECT * FROM audiobook_bookmarks WHERE audiobookId = :bookId ORDER BY trackIndex ASC, positionMs ASC")
    fun observeBookmarks(bookId: Long): Flow<List<AudiobookBookmarkEntity>>

    @Query("SELECT * FROM audiobook_bookmarks ORDER BY audiobookId ASC, createdAt ASC")
    suspend fun getAllBookmarks(): List<AudiobookBookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBookmark(bookmark: AudiobookBookmarkEntity): Long

    @Query("DELETE FROM audiobook_bookmarks WHERE id = :bookmarkId")
    suspend fun deleteBookmarkById(bookmarkId: Long)
}
