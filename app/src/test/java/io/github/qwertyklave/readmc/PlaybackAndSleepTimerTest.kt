package io.github.qwertyklave.readmc

import io.github.qwertyklave.readmc.player.PlaybackMediaRegistry
import io.github.qwertyklave.readmc.player.PlaybackSecurityPolicy
import io.github.qwertyklave.readmc.player.SleepTimerManager
import io.github.qwertyklave.readmc.player.SleepTimerMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackAndSleepTimerTest {

    @Test
    fun playbackSecurityPolicy_allowsOwnAndTrustedSystemControllersOnly() {
        val own = "io.github.qwertyklave.readmc"
        assertTrue(PlaybackSecurityPolicy.isAllowedController(own, own, false))
        assertTrue(PlaybackSecurityPolicy.isAllowedController(own, "com.android.systemui", false))
        assertTrue(PlaybackSecurityPolicy.isAllowedController(own, "com.android.bluetooth", false))
        assertTrue(PlaybackSecurityPolicy.isAllowedController(own, "com.any.trusted.auto", true))
        assertFalse(PlaybackSecurityPolicy.isAllowedController(own, "com.random.thirdparty.app", false))
    }

    @Test
    fun sleepTimerManager_endOfBookTriggersCallbackOnce() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var firedCount = 0
        val manager = SleepTimerManager(scope) { firedCount++ }

        manager.startEndOfBook()
        assertEquals(SleepTimerMode.END_OF_BOOK, manager.state.value.mode)
        assertTrue(manager.state.value.isActive)

        assertTrue(manager.onBookFinished())
        assertEquals(1, firedCount)
        assertFalse(manager.state.value.isActive)

        // Second finish does not re-fire
        assertFalse(manager.onBookFinished())
        assertEquals(1, firedCount)
        scope.cancel()
    }

    @Test
    fun playbackMediaRegistry_mapsOpaqueMediaIdWithoutExposingUriInId() {
        val registry = PlaybackMediaRegistry()
        val mediaId = PlaybackMediaRegistry.buildMediaId(folderId = 3L, bookId = 12L, trackIndex = 1, trackId = 99L)
        assertFalse(mediaId.contains("content://"))
        assertFalse(mediaId.contains("/storage/"))

        registry.clearAndRegister(
            listOf(
                PlaybackMediaRegistry.TrackTarget(
                    mediaId = mediaId,
                    folderId = 3L,
                    folderName = "Harry Potter",
                    bookId = 12L,
                    bookTitle = "Zümrüdüanka Yoldaşlığı",
                    bookAuthor = "J.K. Rowling",
                    coverCacheKey = null,
                    trackIndex = 1,
                    trackCount = 2,
                    trackId = 99L,
                    trackTitle = "Bölüm 2",
                    trackDurationMs = 600_000L,
                    sourceUri = "content://secret/uri/file.mp3"
                )
            )
        )
        val resolved = registry.resolve(mediaId)
        assertNotNull(resolved)
        assertEquals(3L, resolved?.folderId)
        assertEquals(12L, resolved?.bookId)
    }
}
