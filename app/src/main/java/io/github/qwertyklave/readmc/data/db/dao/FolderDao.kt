package io.github.qwertyklave.readmc.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import io.github.qwertyklave.readmc.data.db.entity.FolderEntity
import kotlinx.coroutines.flow.Flow

data class FolderSummaryRow(
    val id: Long,
    val uuid: String,
    val name: String,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val lastPlayedBookId: Long?,
    val lastPlayedTrackIndex: Int,
    val lastPositionMs: Long,
    val lastPlayedAt: Long?,
    val bookCount: Int,
    val completedCount: Int,
    val totalDurationMs: Long,
    val lastPlayedBookTitle: String?,
    val lastPlayedBookDurationMs: Long?,
    val lastPlayedBookCoverKey: String?,
    val hasMissingFiles: Boolean
)

@Dao
interface FolderDao {

    @Query(
        """
        SELECT
            f.id,
            f.uuid,
            f.name,
            f.sortOrder,
            f.createdAt,
            f.updatedAt,
            f.lastPlayedBookId,
            f.lastPlayedTrackIndex,
            f.lastPositionMs,
            f.lastPlayedAt,
            (SELECT COUNT(*) FROM audiobooks a WHERE a.folderId = f.id) AS bookCount,
            (SELECT COUNT(*) FROM audiobooks a WHERE a.folderId = f.id AND a.isCompleted = 1) AS completedCount,
            COALESCE((SELECT SUM(a.totalDurationMs) FROM audiobooks a WHERE a.folderId = f.id), 0) AS totalDurationMs,
            (SELECT a.title FROM audiobooks a WHERE a.id = f.lastPlayedBookId) AS lastPlayedBookTitle,
            (SELECT a.totalDurationMs FROM audiobooks a WHERE a.id = f.lastPlayedBookId) AS lastPlayedBookDurationMs,
            (SELECT a.coverCacheKey FROM audiobooks a WHERE a.id = f.lastPlayedBookId) AS lastPlayedBookCoverKey,
            EXISTS(SELECT 1 FROM audiobooks a WHERE a.folderId = f.id AND a.isMissingFile = 1) AS hasMissingFiles
        FROM folders f
        ORDER BY f.sortOrder ASC, f.createdAt ASC
        """
    )
    fun observeFoldersWithSummary(): Flow<List<FolderSummaryRow>>

    @Query("SELECT * FROM folders ORDER BY sortOrder ASC, createdAt ASC")
    fun observeAllFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders ORDER BY sortOrder ASC, createdAt ASC")
    suspend fun getAllFolders(): List<FolderEntity>

    @Query("SELECT * FROM folders WHERE id = :folderId LIMIT 1")
    suspend fun getFolderById(folderId: Long): FolderEntity?

    @Query("SELECT * FROM folders WHERE id = :folderId LIMIT 1")
    fun observeFolderById(folderId: Long): Flow<FolderEntity?>

    @Query("SELECT * FROM folders WHERE uuid = :uuid LIMIT 1")
    suspend fun getFolderByUuid(uuid: String): FolderEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM folders")
    suspend fun getMaxSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFolder(folder: FolderEntity): Long

    @Update
    suspend fun updateFolder(folder: FolderEntity)

    @Query("UPDATE folders SET name = :newName, updatedAt = :updatedAt WHERE id = :folderId")
    suspend fun renameFolder(folderId: Long, newName: String, updatedAt: Long)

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
    suspend fun updateFolderPlaybackState(
        folderId: Long,
        bookId: Long,
        trackIndex: Int,
        positionMs: Long,
        playedAt: Long
    )

    @Query("UPDATE folders SET lastPlayedBookId = NULL, lastPlayedTrackIndex = 0, lastPositionMs = 0 WHERE id = :folderId AND lastPlayedBookId = :bookId")
    suspend fun clearFolderLastBookIfMatches(folderId: Long, bookId: Long)

    @Query("UPDATE folders SET sortOrder = :sortOrder WHERE id = :folderId")
    suspend fun updateFolderSortOrder(folderId: Long, sortOrder: Int)

    @Transaction
    suspend fun reorderFolders(orderedFolderIds: List<Long>) {
        orderedFolderIds.forEachIndexed { index, id ->
            updateFolderSortOrder(id, index)
        }
    }

    @Query("DELETE FROM folders WHERE id = :folderId")
    suspend fun deleteFolderById(folderId: Long)
}
