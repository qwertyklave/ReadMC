package io.github.qwertyklave.readmc.core.security

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile

/**
 * Manages Storage Access Framework (SAF) persistable read-only URI permissions.
 * Enforces:
 * - Read-only access (`FLAG_GRANT_READ_URI_PERMISSION`)
 * - Quota tracking (128 on Android <= 10, 512 on Android 11+)
 * - Safe release when records are deleted from the library
 * - Never logs raw URIs or filenames in release builds
 */
class PersistableUriManager(private val context: Context) {

    data class UriQuotaStatus(
        val activeCount: Int,
        val limit: Int
    ) {
        val remaining: Int get() = (limit - activeCount).coerceAtLeast(0)
        val isNearLimit: Boolean get() = activeCount >= (limit * 0.85).toInt()
        val isAtLimit: Boolean get() = activeCount >= limit
    }

    data class SafDocumentMeta(
        val uri: Uri,
        val displayName: String,
        val sizeBytes: Long,
        val mimeType: String?,
        val isCloudProvider: Boolean
    )

    fun maxPersistedUriLimit(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) 512 else 128
    }

    fun getQuotaStatus(): UriQuotaStatus {
        val count = try {
            context.contentResolver.persistedUriPermissions.count { it.isReadPermission }
        } catch (_: SecurityException) {
            0
        }
        return UriQuotaStatus(activeCount = count, limit = maxPersistedUriLimit())
    }

    fun getPersistedReadUris(): List<Uri> {
        return try {
            context.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri }
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    fun takeReadPermission(uri: Uri): Result<Unit> {
        return try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            Result.success(Unit)
        } catch (se: SecurityException) {
            Result.failure(se)
        } catch (ise: IllegalStateException) {
            Result.failure(ise)
        }
    }

    fun releaseReadPermission(uri: Uri) {
        try {
            val isPersisted = context.contentResolver.persistedUriPermissions
                .any { it.uri == uri && it.isReadPermission }
            if (isPersisted) {
                context.contentResolver.releasePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        } catch (_: SecurityException) {
            // Already revoked by system/provider
        } catch (_: IllegalArgumentException) {
            // Invalid or non-persisted URI
        }
    }

    fun releaseAllPersistedPermissions(): Int {
        var released = 0
        val uris = getPersistedReadUris()
        for (uri in uris) {
            releaseReadPermission(uri)
            released++
        }
        return released
    }

    fun isUriAccessible(uriString: String): Boolean {
        return try {
            val uri = Uri.parse(uriString)
            if (uri.scheme == ContentResolver.SCHEME_FILE) {
                val path = uri.path ?: return false
                java.io.File(path).let { it.exists() && it.canRead() }
            } else {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun inspectDocument(uri: Uri): SafDocumentMeta {
        val resolver = context.contentResolver
        var displayName = "Adsız Dosya"
        var sizeBytes = -1L

        try {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        } catch (_: Exception) {
            val docName = DocumentFile.fromSingleUri(context, uri)?.name
            if (!docName.isNullOrBlank()) displayName = docName
        }

        val mimeType = try {
            resolver.getType(uri)
        } catch (_: Exception) {
            null
        }

        val authority = uri.authority.orEmpty().lowercase()
        val isCloud = authority.contains("docs.storage") ||
            authority.contains("drive") ||
            authority.contains("dropbox") ||
            authority.contains("onedrive") ||
            authority.contains("box") ||
            authority.contains("nextcloud")

        return SafDocumentMeta(
            uri = uri,
            displayName = displayName,
            sizeBytes = sizeBytes,
            mimeType = mimeType,
            isCloudProvider = isCloud
        )
    }
}
