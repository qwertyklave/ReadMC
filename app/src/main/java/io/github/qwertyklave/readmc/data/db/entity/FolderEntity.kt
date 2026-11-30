package io.github.qwertyklave.readmc.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Logical audiobook folder.
 * Every audiobook MUST belong to a folder (strict Folder -> Book -> Track hierarchy).
 * Stores independent playback resume state for this folder so playing in one folder
 * never alters another folder's resume position.
 */
@Entity(
    tableName = "folders",
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["sortOrder"])
    ]
)
data class FolderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val uuid: String,
    val name: String,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val lastPlayedBookId: Long? = null,
    val lastPlayedTrackIndex: Int = 0,
    val lastPositionMs: Long = 0L,
    val lastPlayedAt: Long? = null,
    val description: String? = null
)
