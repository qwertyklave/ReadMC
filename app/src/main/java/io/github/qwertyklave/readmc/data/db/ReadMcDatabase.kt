package io.github.qwertyklave.readmc.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import io.github.qwertyklave.readmc.data.db.dao.AudiobookDao
import io.github.qwertyklave.readmc.data.db.dao.EbookDao
import io.github.qwertyklave.readmc.data.db.dao.FolderDao
import io.github.qwertyklave.readmc.data.db.entity.AudiobookBookmarkEntity
import io.github.qwertyklave.readmc.data.db.entity.AudiobookEntity
import io.github.qwertyklave.readmc.data.db.entity.AudiobookTrackEntity
import io.github.qwertyklave.readmc.data.db.entity.EbookBookmarkEntity
import io.github.qwertyklave.readmc.data.db.entity.EbookEntity
import io.github.qwertyklave.readmc.data.db.entity.FolderEntity

/**
 * Primary persistent database for ReadMC.
 * `exportSchema = true` is enforced; schemas live in `app/schemas/` and MUST NEVER use
 * destructive migration.
 */
@Database(
    entities = [
        FolderEntity::class,
        AudiobookEntity::class,
        AudiobookTrackEntity::class,
        AudiobookBookmarkEntity::class,
        EbookEntity::class,
        EbookBookmarkEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class ReadMcDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun audiobookDao(): AudiobookDao
    abstract fun ebookDao(): EbookDao

    companion object {
        const val DB_NAME = "readmc_library.db"
    }
}
