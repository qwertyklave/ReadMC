package io.github.qwertyklave.readmc

import android.app.Application
import io.github.qwertyklave.readmc.di.AppContainer

/**
 * Application entry point for ReadMC.
 * Holds the manual dependency container to avoid reflection/code-gen overhead.
 */
class ReadMcApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
