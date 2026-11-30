package io.github.qwertyklave.readmc.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import io.github.qwertyklave.readmc.data.db.entity.EbookBookmarkEntity
import io.github.qwertyklave.readmc.data.db.entity.EbookEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface EbookDao {

    @Query("SELECT * FROM ebooks ORDER BY COALESCE(lastReadAt, addedAt) DESC")
    fun observeAllEbooks(): Flow<List<EbookEntity>>

    @Query("SELECT * FROM ebooks ORDER BY id ASC")
    suspend fun getAllEbooks(): List<EbookEntity>

    @Query("SELECT * FROM ebooks WHERE id = :ebookId LIMIT 1")
    suspend fun getEbookById(ebookId: Long): EbookEntity?

    @Query("SELECT * FROM ebooks WHERE id = :ebookId LIMIT 1")
    fun observeEbookById(ebookId: Long): Flow<EbookEntity?>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEbook(ebook: EbookEntity): Long

    @Update
    suspend fun updateEbook(ebook: EbookEntity)

    @Query(
        """
        UPDATE ebooks
        SET currentPageOrChapter = :pageOrChapter,
            currentScrollOffset = :scrollOffset,
            progressPercent = :progressPercent,
            lastReadAt = :lastReadAt
        WHERE id = :ebookId
        """
    )
    suspend fun saveReadingProgress(
        ebookId: Long,
        pageOrChapter: Int,
        scrollOffset: Int,
        progressPercent: Float,
        lastReadAt: Long
    )

    @Query("UPDATE ebooks SET isMissingFile = :isMissing WHERE id = :ebookId")
    suspend fun setMissingFlag(ebookId: Long, isMissing: Boolean)

    @Query("UPDATE ebooks SET sourceUri = :newUri, sourceType = :newSourceType, displayFileName = :displayName, fileSizeBytes = :fileSize, isMissingFile = 0 WHERE id = :ebookId")
    suspend fun relinkEbook(
        ebookId: Long,
        newUri: String,
        newSourceType: String,
        displayName: String,
        fileSize: Long
    )

    @Query("DELETE FROM ebooks WHERE id = :ebookId")
    suspend fun deleteEbookById(ebookId: Long)

    @Query("SELECT COUNT(*) FROM ebooks WHERE sourceUri = :uri AND sourceType = 'SAF_LINK'")
    suspend fun countSafEbooksWithUri(uri: String): Int

    // Bookmarks
    @Query("SELECT * FROM ebook_bookmarks WHERE ebookId = :ebookId ORDER BY chapterOrPage ASC, scrollOffset ASC")
    fun observeBookmarks(ebookId: Long): Flow<List<EbookBookmarkEntity>>

    @Query("SELECT * FROM ebook_bookmarks ORDER BY ebookId ASC, createdAt ASC")
    suspend fun getAllBookmarks(): List<EbookBookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBookmark(bookmark: EbookBookmarkEntity): Long

    @Query("DELETE FROM ebook_bookmarks WHERE id = :bookmarkId")
    suspend fun deleteBookmarkById(bookmarkId: Long)
}
