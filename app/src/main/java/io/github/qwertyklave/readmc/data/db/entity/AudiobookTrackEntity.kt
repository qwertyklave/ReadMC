package io.github.qwertyklave.readmc.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object FileSourceType {
    const val SAF_LINK = "SAF_LINK"
    const val APP_COPY = "APP_COPY"
}

/**
 * Ordered audio track belonging to an [AudiobookEntity].
 * Supports both single-file audiobooks and multi-file merged audiobooks.
 */
@Entity(
    tableName = "audiobook_tracks",
    foreignKeys = [
        ForeignKey(
            entity = AudiobookEntity::class,
            parentColumns = ["id"],
            childColumns = ["audiobookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["audiobookId", "trackOrder"])
    ]
)
data class AudiobookTrackEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val audiobookId: Long,
    val title: String,
    val trackOrder: Int,
    val sourceType: String,
    val sourceUri: String,
    val displayFileName: String,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val mimeType: String? = null,
    val isAccessible: Boolean = true
)
