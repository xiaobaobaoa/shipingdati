package com.fuckshuike.assistant.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar

object CourseRepository {
    private val _courses = MutableStateFlow(
        listOf(
            Course("1", "思想道德修养与法律基础", "王教授", "教3-101", 1, 8, 0, 90, checkInRequired = true),
            Course("2", "大学英语", "李老师", "外语楼201", 1, 10, 0, 90, checkInRequired = true),
            Course("3", "高等数学", "张教授", "理学院B座", 2, 8, 0, 100),
            Course("4", "形势与政策", "赵老师", "报告厅", 3, 14, 0, 120, checkInRequired = true),
            Course("5", "职业生涯规划", "刘老师", "教2-205", 4, 9, 0, 90, checkInRequired = true),
            Course("6", "大学物理实验", "陈教授", "实验楼303", 5, 13, 30, 120),
        )
    )

    private val _checkInRecords = MutableStateFlow<List<CheckInRecord>>(emptyList())

    val courses: StateFlow<List<Course>> = _courses.asStateFlow()
    val checkInRecords: StateFlow<List<CheckInRecord>> = _checkInRecords.asStateFlow()

    fun getCoursesForDay(dayOfWeek: Int): List<Course> {
        return _courses.value.filter { it.dayOfWeek == dayOfWeek && it.enabled }
    }

    fun getCurrentOrNextCourse(): Course? {
        val now = Calendar.getInstance()
        val dayOfWeek = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7
        val currentMinute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val dayCourses = getCoursesForDay(dayOfWeek)
        return dayCourses.firstOrNull { c ->
            val start = c.startHour * 60 + c.startMinute
            val end = start + c.durationMinutes
            currentMinute in start..end
        } ?: dayCourses.firstOrNull { c ->
            val start = c.startHour * 60 + c.startMinute
            currentMinute < start
        }
    }

    fun addCheckInRecord(record: CheckInRecord) {
        _checkInRecords.value = listOf(record) + _checkInRecords.value
    }

    fun toggleCourse(courseId: String) {
        _courses.value = _courses.value.map {
            if (it.id == courseId) it.copy(enabled = !it.enabled) else it
        }
    }
}
