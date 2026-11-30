package io.github.qwertyklave.readmc.player

/**
 * Enforces MediaSession controller access policy:
 * Allows only ReadMC itself, trusted system/notification/Bluetooth/Auto controllers,
 * and explicit Samsung/Android system media hosts. Rejects arbitrary 3rd-party apps.
 */
object PlaybackSecurityPolicy {

    private val ALLOWED_SYSTEM_PACKAGES = setOf(
        "android",
        "com.android.systemui",
        "com.android.bluetooth",
        "com.android.car",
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
