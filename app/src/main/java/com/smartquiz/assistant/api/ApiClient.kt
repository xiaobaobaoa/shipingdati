package com.smartquiz.assistant.api

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.smartquiz.assistant.util.Logger
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * API调用客户端 - 基于OkHttp实现
 * 完全替代旧App的curl命令行方式
 * 支持30秒连接超时/60秒读取超时
 */
object ApiClient {
    private const val TAG = "ApiClient"
    private val gson = Gson()
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    data class ApiResponse(
        val content: String,
        val success: Boolean,
        val errorMessage: String = "",
        val statusCode: Int = 0
    )

    fun callApi(baseUrl: String, apiKey: String, requestBody: String): ApiResponse {
        Logger.i(TAG, "===== API请求开始 =====")
        Logger.i(TAG, "URL: $baseUrl")
        Logger.i(TAG, "Body大小: ${requestBody.length}字符")

        val startTime = System.currentTimeMillis()

        try {
            val body = requestBody.toRequestBody(JSON_MEDIA_TYPE)
            val request = Request.Builder()
                .url(baseUrl)
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .post(body)
                .build()

            val response = client.newCall(request).execute()
            val elapsedMs = System.currentTimeMillis() - startTime
            val responseBodyStr = response.body?.string() ?: ""
            val statusCode = response.code

            Logger.i(TAG, "HTTP状态码: $statusCode, 耗时: ${elapsedMs}ms")
            Logger.d(TAG, "响应体: ${responseBodyStr.take(500)}")

            if (!response.isSuccessful) {
                return ApiResponse(
                    content = "",
                    success = false,
                    errorMessage = "HTTP ${statusCode}: ${responseBodyStr.take(200)}",
                    statusCode = statusCode
                )
            }

            // 解析OpenAI兼容格式的响应
            val extractedContent = parseResponse(responseBodyStr)

            if (extractedContent.isNotBlank()) {
                Logger.i(TAG, "API成功, 返回内容: ${extractedContent.take(100)}...")
                return ApiResponse(
                    content = extractedContent,
                    success = true,
                    statusCode = statusCode
                )
            } else {
                Logger.w(TAG, "API成功但内容为空, 原始响应: ${responseBodyStr.take(300)}")
                return ApiResponse(
                    content = responseBodyStr,
                    success = true,
                    statusCode = statusCode
                )
            }
        } catch (e: Exception) {
            val elapsedMs = System.currentTimeMillis() - startTime
            Logger.e(TAG, "API请求失败: ${e.message}, 耗时: ${elapsedMs}ms", e)
            return ApiResponse(
                content = "",
                success = false,
                errorMessage = "请求异常: ${e.message}",
                statusCode = -1
            )
        }
    }

    /** 解析OpenAI兼容格式的JSON响应 */
    private fun parseResponse(responseBody: String): String {
        return try {
            val root = JsonParser.parseString(responseBody).asJsonObject
            val choices = root.getAsJsonArray("choices")

            if (choices != null && choices.size() > 0) {
                val first = choices[0].asJsonObject
                val message = first.getAsJsonObject("message")
                message?.get("content")?.asString ?: ""
            } else {
                // 兼容智谱格式: choices[0].delta (stream模式部分响应)
                ""
            }
        } catch (e: Exception) {
            Logger.w(TAG, "JSON解析失败，返回原始文本: ${e.message}")
            responseBody
        }
    }
}
