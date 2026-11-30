package io.github.qwertyklave.readmc.player

import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory lookup table mapping opaque Media3 `mediaId` strings to ReadMC folder/book/track IDs
 * so that external MediaMetadata never carries internal database paths or SAF URIs.
 */
class PlaybackMediaRegistry {
    data class TrackTarget(
        val mediaId: String,
        val folderId: Long,
        val folderName: String,
        val bookId: Long,
        val bookTitle: String,
        val bookAuthor: String?,
        val coverCacheKey: String?,
        val trackIndex: Int,
        val trackCount: Int,
        val trackId: Long,
        val trackTitle: String,
        val trackDurationMs: Long,
        val sourceUri: String
    )

    private val entries = ConcurrentHashMap<String, TrackTarget>()

    fun clearAndRegister(targets: List<TrackTarget>) {
        entries.clear()
        targets.forEach { entries[it.mediaId] = it }
    }

    fun resolve(mediaId: String?): TrackTarget? {
        if (mediaId.isNullOrBlank()) return null
        return entries[mediaId]
    }

    fun allTargets(): List<TrackTarget> = entries.values.toList()

    companion object {
        fun buildMediaId(folderId: Long, bookId: Long, trackIndex: Int, trackId: Long): String =
            "readmc:$folderId:$bookId:$trackIndex:$trackId"
    }
}
