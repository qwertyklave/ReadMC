package io.github.qwertyklave.readmc.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object ReadMcMigrations {
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE folders ADD COLUMN description TEXT")
        }
    }

    val ALL_MIGRATIONS: Array<Migration> = arrayOf(
        MIGRATION_1_2
    )
}

object ReadMcDatabaseProvider {

    data class OpenResult(
        val database: ReadMcDatabase,
        val recoveryNotice: String?
    )

    fun openSafeDatabase(context: Context): OpenResult {
        val backupManager = PreMigrationBackupManager(context)
        val snapshot = backupManager.prepareSnapshotIfMigrationNeeded(targetVersion = 2)

        return try {
            val db = buildRoomDb(context)
            // Force open/migration now so any migration exception is caught and recovered safely.
            db.openHelper.writableDatabase
            OpenResult(database = db, recoveryNotice = null)
        } catch (migrationError: Throwable) {
            val report = if (snapshot != null || backupManager.backupDir().listFiles()?.isNotEmpty() == true) {
                backupManager.restoreLatestSnapshot()
            } else {
                PreMigrationBackupManager.RecoveryReport(
                    restoredFromBackup = false,
                    message = "Veritabanı açılırken hata oluştu: ${migrationError.message ?: "Bilinmeyen hata"}"
                )
            }
            val recoveredDb = buildRoomDb(context)
            OpenResult(database = recoveredDb, recoveryNotice = report.message)
        }
    }

    private fun buildRoomDb(context: Context): ReadMcDatabase {
        return Room.databaseBuilder(
            context.applicationContext,
            ReadMcDatabase::class.java,
            ReadMcDatabase.DB_NAME
        )
            .addMigrations(*ReadMcMigrations.ALL_MIGRATIONS)
            .build()
    }
}
