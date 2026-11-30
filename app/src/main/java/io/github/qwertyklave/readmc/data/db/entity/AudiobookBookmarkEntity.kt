package io.github.qwertyklave.readmc.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "audiobook_bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = AudiobookEntity::class,
            parentColumns = ["id"],
            childColumns = ["audiobookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["audiobookId"])]
)
data class AudiobookBookmarkEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val audiobookId: Long,
    val trackIndex: Int,
    val positionMs: Long,
    val label: String,
    val createdAt: Long
)
