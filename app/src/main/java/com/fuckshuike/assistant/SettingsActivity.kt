package com.fuckshuike.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.fuckshuike.assistant.ui.screens.SettingsScreen
import com.fuckshuike.assistant.ui.theme.FuckShuiKeTheme

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FuckShuiKeTheme {
                SettingsScreen(
                    serviceRunning = true,
                    onToggleService = { finish() },
                    onBack = { finish() }
                )
            }
        }
    }
}
