package com.fuckshuike.assistant

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.fuckshuike.assistant.data.Course
import com.fuckshuike.assistant.data.CourseRepository
import com.fuckshuike.assistant.data.CheckInRecord
import com.fuckshuike.assistant.ui.screens.DashboardScreen
import com.fuckshuike.assistant.ui.theme.FuckShuiKeTheme
import com.fuckshuike.assistant.KeepAliveService

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        KeepAliveService.start(this)
        setContent {
            FuckShuiKeTheme {
                MainScreen(
                    onOpenSettings = {
                        startActivity(Intent(this, SettingsActivity::class.java))
                    },
                    onCheckIn = { course ->
                        CourseRepository.addCheckInRecord(
                            CheckInRecord(
                                courseId = course.id,
                                courseName = course.name,
                                timestamp = System.currentTimeMillis(),
                                method = "手动签到",
                                success = true
                            )
                        )
                        Toast.makeText(this, "${course.name} 签到成功！", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        KeepAliveService.stop(this)
    }
}

@Composable
fun MainScreen(
    onOpenSettings: () -> Unit,
    onCheckIn: (Course) -> Unit,
) {
    DashboardScreen(
        onOpenSettings = onOpenSettings,
        onCheckIn = onCheckIn,
    )
}
