package io.github.qwertyklave.readmc.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object EbookFormat {
    const val EPUB = "EPUB"
    const val PDF = "PDF"
    const val TXT = "TXT"
}

/**
 * Independent e-book record (flat library, no folder hierarchy required).
 */
@Entity(
    tableName = "ebooks",
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["lastReadAt"])
    ]
)
data class EbookEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val uuid: String,
    val title: String,
    val author: String? = null,
    val format: String,
    val sourceType: String,
    val sourceUri: String,
    val displayFileName: String,
    val fileSizeBytes: Long,
    val totalPagesOrChapters: Int,
    val currentPageOrChapter: Int = 0,
    val currentScrollOffset: Int = 0,
    val progressPercent: Float = 0f,
    val coverCacheKey: String? = null,
    val addedAt: Long,
    val lastReadAt: Long? = null,
    val isMissingFile: Boolean = false
)

@Entity(
    tableName = "ebook_bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = EbookEntity::class,
            parentColumns = ["id"],
            childColumns = ["ebookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["ebookId"])]
)
data class EbookBookmarkEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val ebookId: Long,
    val chapterOrPage: Int,
    val scrollOffset: Int,
    val label: String,
    val createdAt: Long
)
