package io.github.qwertyklave.readmc.player

import androidx.media3.session.MediaSession

/**
 * Enforces MediaSession controller access policy:
 * Allows ReadMC itself, trusted system/notification controllers, Android 13-15 Mainline Bluetooth,
 * legacy platform hardware media key / car AVRCP controllers, Telecom/InCallUI, and Android Auto.
 * Rejects arbitrary untrusted 3rd-party apps.
 */
object PlaybackSecurityPolicy {

    private val ALLOWED_SYSTEM_PACKAGES = setOf(
        "android",
        MediaSession.ControllerInfo.LEGACY_CONTROLLER_PACKAGE_NAME, // Car AVRCP & hardware media keys ("android.media.session.MediaController")
        "com.android.systemui",
        "com.android.bluetooth",
        "com.google.android.bluetooth", // Android 13-15 Mainline Bluetooth APEX (Samsung One UI / Pixel)
        "com.samsung.android.bluetooth",
        "com.android.bluetooth.services",
        "com.android.server.telecom",
        "com.samsung.android.incallui",
        "com.android.car",
        "com.samsung.android.carlink",
        "com.google.android.projection.gearhead",
        "com.google.android.googlequicksearchbox",
        "com.samsung.android.app.soundassistant",
        "com.samsung.android.mdx"
    )

    fun isAllowedController(
        ownPackageName: String,
        controllerPackageName: String,
        isSystemTrusted: Boolean
    ): Boolean {
        if (controllerPackageName == ownPackageName) return true
        if (isSystemTrusted) return true
        return controllerPackageName in ALLOWED_SYSTEM_PACKAGES
    }
}
