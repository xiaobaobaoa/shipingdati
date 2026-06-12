package com.smartquiz.assistant.util

import android.util.Log
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.*

object Logger {
    private const val TAG = "SmartQuiz"
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())
    private var logFile: File? = null
    private var isDebugEnabled = true

    fun init(filePath: String) {
        logFile = File(filePath)
        logFile?.parentFile?.mkdirs()
    }

    fun setDebugEnabled(enabled: Boolean) {
        isDebugEnabled = enabled
    }

    fun i(tag: String, msg: String) {
        Log.i(TAG, "[$tag] $msg")
        writeLog("INFO", tag, msg)
    }

    fun d(tag: String, msg: String) {
        if (!isDebugEnabled) return
        Log.d(TAG, "[$tag] $msg")
        writeLog("DEBUG", tag, msg)
    }

    fun e(tag: String, msg: String) {
        Log.e(TAG, "[$tag] $msg")
        writeLog("ERROR", tag, msg)
    }

    private fun writeLog(level: String, tag: String, msg: String) {
        try {
            val file = logFile ?: return
            val time = dateFormat.format(Date())
            val line = "[$time] [$level] [$tag] $msg\n"
            val fw = FileWriter(file, true)
            fw.write(line)
            fw.close()
        } catch (_: Exception) {}
    }
}
