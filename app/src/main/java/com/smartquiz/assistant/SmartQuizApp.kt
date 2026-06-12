package com.smartquiz.assistant

import android.app.Application
import com.smartquiz.assistant.config.ConfigManager

class SmartQuizApp : Application() {
    lateinit var configManager: ConfigManager
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        configManager = ConfigManager(this)
        configManager.load()
        configManager.startWatching()
    }

    override fun onTerminate() {
        configManager.stopWatching()
        super.onTerminate()
    }

    companion object {
        lateinit var instance: SmartQuizApp
            private set
    }
}
