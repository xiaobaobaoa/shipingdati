package com.fuckshuike.assistant.data

data class Course(
    val id: String,
    val name: String,
    val teacher: String,
    val location: String,
    val dayOfWeek: Int,
    val startHour: Int,
    val startMinute: Int,
    val durationMinutes: Int,
    val enabled: Boolean = true,
    val checkInRequired: Boolean = false,
) {
    val endHour: Int get() = (startHour * 60 + startMinute + durationMinutes) / 60
    val endMinute: Int get() = (startHour * 60 + startMinute + durationMinutes) % 60

    val timeRange: String get() {
        val sh = startHour.toString().padStart(2, '0')
        val sm = startMinute.toString().padStart(2, '0')
        val eh = endHour.toString().padStart(2, '0')
        val em = endMinute.toString().padStart(2, '0')
        return "$sh:$sm - $eh:$em"
    }
}

data class CheckInRecord(
    val courseId: String,
    val courseName: String,
    val timestamp: Long,
    val method: String,
    val success: Boolean,
)
