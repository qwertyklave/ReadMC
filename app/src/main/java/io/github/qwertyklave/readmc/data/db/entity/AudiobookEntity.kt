package io.github.qwertyklave.readmc.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Audiobook belonging strictly to a [FolderEntity].
 * `folderId` is non-nullable and cascades on folder record deletion.
 */
@Entity(
    tableName = "audiobooks",
    foreignKeys = [
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["folderId", "sortOrder"])
    ]
)
data class AudiobookEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val uuid: String,
    val folderId: Long,
    val title: String,
    val author: String? = null,
    val sortOrder: Int,
    val totalDurationMs: Long = 0L,
    val currentTrackIndex: Int = 0,
    val currentPositionMs: Long = 0L,
    val isCompleted: Boolean = false,
    val coverCacheKey: String? = null,
    val addedAt: Long,
    val lastPlayedAt: Long? = null,
    val isMissingFile: Boolean = false
)
