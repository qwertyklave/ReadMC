package io.github.qwertyklave.readmc

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.qwertyklave.readmc.core.designsystem.ReadMcTheme
import io.github.qwertyklave.readmc.ui.ReadMcAppShell

/**
 * Single-activity host for ReadMC.
 * Uses edge-to-edge dark Nocturne bars matching Stitch D1-D11.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            ReadMcTheme {
                ReadMcAppShell()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        (application as? ReadMcApplication)?.container?.playerController?.flushOnBackground()
    }
}
