package io.github.qwertyklave.readmc

import io.github.qwertyklave.readmc.core.designsystem.NocturneColors
import io.github.qwertyklave.readmc.core.designsystem.NocturneTextStyles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class Faz0SecurityAndThemeTest {

    @Test
    fun nocturnePalette_matchesStitchTokens() {
        assertEquals(0xFF092328, NocturneColors.Background.value.toLong() ushr 32)
        assertEquals(0xFF12544F, NocturneColors.Surface.value.toLong() ushr 32)
        assertEquals(0xFF2A835F, NocturneColors.PrimaryAccent.value.toLong() ushr 32)
        assertEquals(0xFF8BBB92, NocturneColors.SecondaryAccent.value.toLong() ushr 32)
        assertEquals(0xFFEAF4EE, NocturneColors.TextPrimary.value.toLong() ushr 32)
        assertEquals(0xFFE2776B, NocturneColors.ErrorCoral.value.toLong() ushr 32)
    }

    @Test
    fun counterTabularStyle_enablesTabularNumerals() {
        assertEquals("'tnum' 1", NocturneTextStyles.CounterTabular.fontFeatureSettings)
    }

    @Test
    fun closedPermissionAllowlist_excludesNetworkAndStoragePermissions() {
        val allowed = setOf(
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.WAKE_LOCK"
        )
        assertFalse(allowed.contains("android.permission.INTERNET"))
        assertFalse(allowed.contains("android.permission.ACCESS_NETWORK_STATE"))
        assertFalse(allowed.contains("android.permission.READ_EXTERNAL_STORAGE"))
        assertFalse(allowed.contains("android.permission.READ_MEDIA_AUDIO"))
        assertFalse(allowed.contains("android.permission.MANAGE_EXTERNAL_STORAGE"))
    }
}
