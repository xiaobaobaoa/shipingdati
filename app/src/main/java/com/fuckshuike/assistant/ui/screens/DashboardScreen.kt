package com.fuckshuike.assistant.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fuckshuike.assistant.data.Course
import com.fuckshuike.assistant.data.CourseRepository
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onOpenSettings: () -> Unit,
    onCheckIn: (Course) -> Unit,
) {
    val courses by CourseRepository.courses.collectAsState()
    val now = Calendar.getInstance()
    val dayOfWeek = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7
    val currentMinute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
    val dayNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    val todayCourses = courses.filter { it.dayOfWeek == dayOfWeek && it.enabled }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Fuck水课", fontWeight = FontWeight.Bold)
                        Text(dayNames.getOrElse(dayOfWeek) { "未知" }, fontSize = 12.sp, color = Color.Gray)
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "设置")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item { NowCourseCard(todayCourses, currentMinute) }

            item {
                Text(
                    "今日课程",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            if (todayCourses.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.FreeCancellation, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(48.dp))
                                Spacer(Modifier.height(8.dp))
                                Text("今天没课，尽情玩耍！", color = Color.Gray)
                            }
                        }
                    }
                }
            }

            items(todayCourses) { course ->
                CourseCard(
                    course = course,
                    currentMinute = currentMinute,
                    onCheckIn = { onCheckIn(course) }
                )
            }
        }
    }
}

@Composable
fun NowCourseCard(courses: List<Course>, currentMinute: Int) {
    val currentCourse = courses.firstOrNull { c ->
        val start = c.startHour * 60 + c.startMinute
        val end = start + c.durationMinutes
        currentMinute in start..end
    }

    val nextCourse = if (currentCourse == null) {
        courses.firstOrNull { c ->
            val start = c.startHour * 60 + c.startMinute
            currentMinute < start
        }
    } else null

    if (currentCourse != null) {
        val start = currentCourse.startHour * 60 + currentCourse.startMinute
        val end = start + currentCourse.durationMinutes
        val remaining = end - currentMinute
        val remainingText = if (remaining > 0) {
            "${remaining / 60}小时${remaining % 60}分钟" 
        } else "即将结束"

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("正在上课", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                Spacer(Modifier.height(12.dp))
                Text(currentCourse.name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("${currentCourse.teacher} | ${currentCourse.location}", color = Color.Gray)
                Spacer(Modifier.height(4.dp))
                Text("时间: ${currentCourse.timeRange}", color = Color.Gray)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("剩余: ", color = Color.Gray)
                    Text(remainingText, color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
        }
    } else if (nextCourse != null) {
        val start = nextCourse.startHour * 60 + nextCourse.startMinute
        val waitMinutes = start - currentMinute

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(8.dp))
                    Text("下一节课", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                Spacer(Modifier.height(12.dp))
                Text(nextCourse.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("${nextCourse.teacher} | ${nextCourse.location}", color = Color.Gray)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("距离上课: ", color = Color.Gray)
                    Text(
                        if (waitMinutes > 0) "${waitMinutes}分钟" else "即将开始",
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    } else {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.TaskAlt, contentDescription = null, tint = Color(0xFF22C55E))
                Spacer(Modifier.width(12.dp))
                Text("今日课程已全部完成！", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        }
    }
}

@Composable
fun CourseCard(
    course: Course,
    currentMinute: Int,
    onCheckIn: () -> Unit,
) {
    val start = course.startHour * 60 + course.startMinute
    val end = start + course.durationMinutes
    val isOngoing = currentMinute in start..end
    val isPast = currentMinute > end
    val isFuture = currentMinute < start

    val statusColor = when {
        isOngoing -> Color(0xFF22C55E)
        isPast -> Color.Gray
        else -> MaterialTheme.colorScheme.primary
    }
    val statusText = when {
        isOngoing -> "进行中"
        isPast -> "已结束"
        else -> "未开始"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isOngoing) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
            else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(60.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(statusColor)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(course.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("${course.teacher} | ${course.location}", color = Color.Gray, fontSize = 13.sp)
                Text(course.timeRange, color = Color.Gray, fontSize = 12.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(statusText, color = statusColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                if (course.checkInRequired) {
                    FilledTonalButton(
                        onClick = onCheckIn,
                        enabled = isOngoing || isFuture,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("签到", fontSize = 12.sp)
                    }
                } else {
                    Text("无需签到", color = Color.Gray, fontSize = 11.sp)
                }
            }
        }
    }
}
