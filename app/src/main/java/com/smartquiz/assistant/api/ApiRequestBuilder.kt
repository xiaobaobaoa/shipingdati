package com.smartquiz.assistant.api

import android.graphics.Bitmap
import android.util.Base64
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.smartquiz.assistant.config.AppConfig
import com.smartquiz.assistant.util.Logger
import java.io.ByteArrayOutputStream

/**
 * API请求体构建器 - 构建标准OpenAI兼容格式的多模态请求体
 *
 * 核心改进：解决旧App"请求体JSON硬编码为纯文本字符串"问题
 * 新格式：content为数组，包含type:image_url和type:text对象
 *
 * 旧App的错误格式（FuckShuikeFree）:
 *   "content": "data:image/png;base64,..."
 *
 * 新App的正确格式（SmartQuiz）:
 *   "content": [
 *     {"type": "image_url", "image_url": {"url": "data:image/png;base64,..."}},
 *     {"type": "text", "text": "请识别图片中的题目内容"}
 *   ]
 */
object ApiRequestBuilder {
    private val TAG = "ApiRequestBuilder"
    private val gson = Gson()

    /**
     * 构建含图片的多模态请求体
     * 用于OCR识别 + API解答的模式
     */
    fun buildRequest(config: AppConfig, bitmap: Bitmap): String {
        val base64Image = bitmapToBase64(bitmap)
        if (base64Image == null) {
            Logger.e(TAG, "图片转Base64失败")
            return ""
        }

        return buildRequestInternal(config, base64Image, config.systemPrompt)
    }

    /**
     * 构建纯文本请求体（用于混合模式：先OCR再发给API）
     */
    fun buildTextRequest(config: AppConfig, ocrText: String): String {
        val root = JsonObject()
        root.addProperty("model", config.model.ifBlank { "gpt-3.5-turbo" })
        root.addProperty("max_tokens", config.maxTokens)
        root.addProperty("temperature", config.temperature)

        val messages = JsonArray()

        // system prompt
        val systemMsg = JsonObject()
        systemMsg.addProperty("role", "system")
        systemMsg.addProperty("content", config.systemPrompt.ifBlank {
            "你是答题助手，请根据题目给出正确答案。选择题请给出选项字母和内容。"
        })
        messages.add(systemMsg)

        // user message - 纯文本
        val userMsg = JsonObject()
        userMsg.addProperty("role", "user")
        userMsg.addProperty("content", "以下是OCR从图片中识别出的题目内容，请解答：\n\n$ocrText")
        messages.add(userMsg)

        root.add("messages", messages)
        return gson.toJson(root)
    }

    /** 构建多模态请求体（内部实现） */
    private fun buildRequestInternal(config: AppConfig, base64Image: String, userText: String): String {
        val root = JsonObject()
        root.addProperty("model", config.model.ifBlank { "glm-4v-flash" })
        root.addProperty("max_tokens", config.maxTokens)
        root.addProperty("temperature", config.temperature)

        // 构建messages数组
        val messages = JsonArray()

        // system prompt
        if (config.systemPrompt.isNotBlank()) {
            val systemMsg = JsonObject()
            systemMsg.addProperty("role", "system")
            systemMsg.addProperty("content", config.systemPrompt)
            messages.add(systemMsg)
        }

        // user message - 多模态数组格式（核心改进！）
        val userMsg = JsonObject()
        userMsg.addProperty("role", "user")

        val contentArray = JsonArray()

        // 图片部分 - type: image_url
        val imagePart = JsonObject()
        imagePart.addProperty("type", "image_url")
        val imageUrl = JsonObject()
        imageUrl.addProperty("url", "data:image/png;base64,$base64Image")
        imagePart.add("image_url", imageUrl)
        contentArray.add(imagePart)

        // 文字部分 - type: text
        val textPart = JsonObject()
        textPart.addProperty("type", "text")
        textPart.addProperty("text", userText.ifBlank { "请识别图片中的题目内容并给出答案" })
        contentArray.add(textPart)

        userMsg.add("content", contentArray)
        messages.add(userMsg)

        root.add("messages", messages)

        val json = gson.toJson(root)
        Logger.d(TAG, "请求体: ${json.take(300)}...")
        return json
    }

    /**
     * 根据后端类型拼接完整URL
     * 不同的API后端有不同的路径格式
     */
    fun getFullUrl(config: AppConfig): String {
        val base = config.baseUrl.trimEnd('/')
        if (base.contains("/chat/completions") || base.contains("/v1/") || 
            base.contains("/v3/") || base.contains("/v4/")) {
            return base
        }
        // 根据模型名推断后端
        val model = config.model.lowercase()
        return when {
            model.contains("glm") -> "$base/v4/chat/completions"      // 智谱
            model.contains("doubao") || model.contains("seed") -> "$base/api/v3/chat/completions"  // 火山引擎
            else -> "$base/v1/chat/completions"                        // OpenAI兼容
        }
    }

    /** Bitmap转Base64字符串 */
    private fun bitmapToBase64(bitmap: Bitmap): String? {
        return try {
            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 90, stream)
            val byteArray = stream.toByteArray()
            Base64.encodeToString(byteArray, Base64.NO_WRAP)
        } catch (e: Exception) {
            Logger.e(TAG, "Bitmap转Base64失败: ${e.message}", e)
            null
        }
    }
}
