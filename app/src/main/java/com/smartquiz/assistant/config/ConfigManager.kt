package com.smartquiz.assistant.config

import android.content.Context
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.smartquiz.assistant.util.Logger
import java.io.File
import java.nio.file.*

enum class BackendType(val key: String, val displayName: String) {
    OCR("ocr", "内置OCR"),
    OPENAI("openai", "OpenAI兼容"),
    ZHIPU("zhipu", "智谱GLM-4V"),
    VOLC("volc", "火山引擎豆包"),
    TONGYI("tongyi", "通义千问VL")
}

data class ApiConfig(
    val backend: String = "ocr",
    val apiKey: String = "",
    val baseUrl: String = "",
    val model: String = "",
    val maxTokens: Int = 1000,
    val temperature: Double = 0.3,
    val systemPrompt: String = "请识别图片中的题目内容并给出答案。如果是选择题，请给出选项编号和内容。"
)

data class BoxConfig(
    val autoDetect: Boolean = true,
    val defaultX: Float = 0.0f,
    val defaultY: Float = 0.09f,
    val defaultW: Float = 1.0f,
    val defaultH: Float = 0.91f,
    val lineHeight: Int = 100,
    val gapTolerance: Int = 400
)

data class AppConfig(
    val api: ApiConfig = ApiConfig(),
    val box: BoxConfig = BoxConfig(),
    val debugEnabled: Boolean = true,
    val logFilePath: String = "",
    val screenshotDir: String = ""
)

class ConfigManager(private val context: Context) {
    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()
    private val configFile: File get() = File(context.filesDir, "config.json")
    private var watchService: WatchService? = null
    private var watchThread: Thread? = null

    @Volatile
    var config: AppConfig = AppConfig()
        private set

    private val listeners = mutableListOf<() -> Unit>()

    fun load() {
        try {
            if (configFile.exists()) {
                val text = configFile.readText()
                config = gson.fromJson(text, AppConfig::class.java)
                Logger.i("Config", "配置已加载: backend=${config.api.backend}")
            } else {
                config = AppConfig(
                    logFilePath = "${context.filesDir}/smartquiz.log",
                    screenshotDir = "${context.filesDir}/screenshots"
                )
                save()
                Logger.i("Config", "已创建默认配置")
            }
        } catch (e: Exception) {
            Logger.e("Config", "加载配置失败: ${e.message}")
        }
    }

    fun save() {
        try {
            configFile.parentFile?.mkdirs()
            configFile.writeText(gson.toJson(config))
            Logger.i("Config", "配置已保存")
        } catch (e: Exception) {
            Logger.e("Config", "保存配置失败: ${e.message}")
        }
    }

    fun updateApi(apiConfig: ApiConfig) {
        config = config.copy(api = apiConfig)
        save()
    }

    fun updateBox(boxConfig: BoxConfig) {
        config = config.copy(box = boxConfig)
        save()
    }

    fun getBackend(): BackendType {
        return BackendType.values().find { it.key == config.api.backend } ?: BackendType.OCR
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        listeners.forEach { it() }
    }

    fun startWatching() {
        try {
            val dir = configFile.parentFile?.toPath() ?: return
            watchService = FileSystems.getDefault().newWatchService()
            dir.register(watchService, StandardWatchEventKinds.ENTRY_MODIFY)
            watchThread = Thread {
                while (Thread.currentThread().isInterrupted.not()) {
                    try {
                        val key = watchService?.take() ?: break
                        for (event in key.pollEvents()) {
                            val changed = event.context()?.toString()
                            if (changed == configFile.name) {
                                load()
                                notifyListeners()
                                Logger.i("Config", "配置已热重载")
                            }
                        }
                        key.reset()
                    } catch (_: InterruptedException) {
                        break
                    } catch (_: Exception) {}
                }
            }.apply {
                isDaemon = true
                name = "ConfigWatcher"
                start()
            }
            Logger.i("Config", "配置热重载监听已启动")
        } catch (e: Exception) {
            Logger.e("Config", "热重载监听启动失败: ${e.message}")
        }
    }

    fun stopWatching() {
        watchThread?.interrupt()
        try { watchService?.close() } catch (_: Exception) {}
        Logger.i("Config", "配置热重载监听已停止")
    }
}
