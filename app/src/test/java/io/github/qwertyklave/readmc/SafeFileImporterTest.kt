package io.github.qwertyklave.readmc

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import io.github.qwertyklave.readmc.core.security.SafeFileImporter
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SafeFileImporterTest {

    @Test
    fun sanitizeDisplayName_stripsTraversalAndNullBytes() {
        val malicious = "../../etc/passwd\u0000.mp3"
        val sanitized = SafeFileImporter.sanitizeDisplayName(malicious)
        assertFalse(sanitized.contains("/"))
        assertFalse(sanitized.contains("\\"))
        assertFalse(sanitized.contains(".."))
        assertFalse(sanitized.contains("\u0000"))
    }

    @Test
    fun copyFromSaf_usesUuidFilenameAndDeletesOnlyOwnedFiles() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val importer = SafeFileImporter(context) { 512L * 1024L * 1024L }

        // Create a temporary source file to read via file:// URI in Robolectric ContentResolver
        val srcFile = File(context.cacheDir, "source_audio.mp3").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6))
        }
        val copied = importer.copyFromSaf(
            sourceUri = Uri.fromFile(srcFile),
            rawDisplayName = "../../evil/name.mp3",
            expectedSizeBytes = 6L,
            category = SafeFileImporter.TargetCategory.AUDIO
        )

        val destFile = File(copied.absolutePath)
        assertTrue(destFile.exists())
        assertFalse(destFile.name.contains("evil"))
        assertTrue(destFile.name.endsWith(".mp3"))
        assertEquals(6L, copied.bytesCopied)

        // Deleting an unrelated path outside app import dirs must return false
        assertFalse(importer.deleteInternalCopyIfOwned(Uri.fromFile(srcFile).toString()))
        assertTrue(srcFile.exists())

        // Deleting the owned internal copy succeeds
        assertTrue(importer.deleteInternalCopyIfOwned(copied.fileUri))
        assertFalse(destFile.exists())
    }
}
