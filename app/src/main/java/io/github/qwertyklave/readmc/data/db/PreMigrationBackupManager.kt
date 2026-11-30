package io.github.qwertyklave.readmc.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Safeguards user library data across schema upgrades:
 * - Before Room opens, checks `PRAGMA user_version` of the existing SQLite database.
 * - If a schema migration will occur (`0 < currentVersion < targetVersion`), creates a snapshot
 *   backup in `filesDir/db_migration_backups/` and retains strictly the latest 2 snapshots.
 * - If opening/migrating the DB throws, restores the latest pre-migration backup rather than
 *   allowing silent data loss, and surfaces a recovery notice flag to the UI.
 */
class PreMigrationBackupManager(
    private val context: Context,
    private val dbName: String = ReadMcDatabase.DB_NAME
) {
    data class RecoveryReport(
        val restoredFromBackup: Boolean,
        val message: String
    )

    fun backupDir(): File {
        return File(context.filesDir, "db_migration_backups").apply {
            if (!exists()) mkdirs()
        }
    }

    fun readExistingDatabaseVersion(): Int {
        val dbFile = context.getDatabasePath(dbName)
        if (!dbFile.exists() || dbFile.length() == 0L) return 0
        return try {
            SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { db ->
                db.version
            }
        } catch (_: Exception) {
            -1
        }
    }

    fun prepareSnapshotIfMigrationNeeded(targetVersion: Int): File? {
        val currentVersion = readExistingDatabaseVersion()
        if (currentVersion <= 0 || currentVersion >= targetVersion) {
            return null
        }
        return createSnapshot(tag = "v${currentVersion}_to_v$targetVersion")
    }

    fun createSnapshot(tag: String = "manual"): File? {
        val dbFile = context.getDatabasePath(dbName)
        if (!dbFile.exists()) return null

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val snapshotFolder = File(backupDir(), "backup_${timestamp}_$tag").apply { mkdirs() }

        listOf("", "-wal", "-shm").forEach { suffix ->
            val src = File(dbFile.absolutePath + suffix)
            if (src.exists() && src.isFile) {
                src.copyTo(File(snapshotFolder, dbName + suffix), overwrite = true)
            }
        }

        pruneOldBackups(maxToKeep = MAX_BACKUP_SNAPSHOTS)
        return snapshotFolder
    }

    fun restoreLatestSnapshot(): RecoveryReport {
        val latest = backupDir()
            .listFiles { file -> file.isDirectory && file.name.startsWith("backup_") }
            ?.maxByOrNull { it.lastModified() }
            ?: return RecoveryReport(
                restoredFromBackup = false,
                message = "Veritabanı geçişi sırasında hata oluştu ve geri yüklenecek önceki yedek bulunamadı."
            )

        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        listOf("", "-wal", "-shm").forEach { suffix ->
            val target = File(dbFile.absolutePath + suffix)
            val backupPart = File(latest, dbName + suffix)
            if (backupPart.exists()) {
                backupPart.copyTo(target, overwrite = true)
            } else if (target.exists()) {
                target.delete()
            }
        }

        return RecoveryReport(
            restoredFromBackup = true,
            message = "Veritabanı güncellemesi başarısız olduğu için kitaplığınız otomatik yedekten güvenli biçimde geri yüklendi."
        )
    }

    fun pruneOldBackups(maxToKeep: Int = MAX_BACKUP_SNAPSHOTS) {
        val dirs = backupDir()
            .listFiles { file -> file.isDirectory && file.name.startsWith("backup_") }
            ?.sortedByDescending { it.lastModified() }
            ?: return

        dirs.drop(maxToKeep).forEach { oldDir ->
            oldDir.deleteRecursively()
        }
    }

    companion object {
        const val MAX_BACKUP_SNAPSHOTS = 2
    }
}
