package com.smartquiz.assistant.api

import android.content.Context
import android.graphics.Bitmap
import com.smartquiz.assistant.config.AppConfig
import com.smartquiz.assistant.ocr.OCRProcessor
import com.smartquiz.assistant.ocr.OCRResult
import com.smartquiz.assistant.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 后端适配器 - 管理内置OCR和多API后端的切换
 * 解决旧App中后端互斥、无法灵活切换的问题
 *
 * 支持模式:
 * 1. ocr: 纯本地OCR，无需网络
 * 2. api: 纯API调用（支持多种后端）
 * 3. hybrid: 先OCR提取题目文本，再发送给API获取答案
 */
class BackendAdapter(private val context: Context) {

    private val tag = "BackendAdapter"
    private var ocrProcessor: OCRProcessor? = null

    /** 获取OCR处理器实例（懒加载） */
    private fun getOCR(): OCRProcessor {
        if (ocrProcessor == null) {
            ocrProcessor = OCRProcessor(context)
        }
        return ocrProcessor!!
    }

    /**
     * 处理识别请求
     * @param config 当前配置
     * @param bitmap 截图位图
     * @return 识别/API结果
     */
    suspend fun process(config: AppConfig, bitmap: Bitmap): RecognitionResult {
        val backend = config.backend.lowercase()

        Logger.i(tag, "===== 开始处理请求, backend=${backend} =====")
        Logger.i(tag, "配置: model=${config.model}, baseUrl=${config.baseUrl}")

        return when (backend) {
            "ocr" -> doLocalOCR(bitmap)
            "api" -> doApiOnly(config, bitmap)
            "hybrid" -> doHybrid(config, bitmap)
            else -> {
                Logger.w(tag, "未知后端类型: $backend, 回退到OCR")
                doLocalOCR(bitmap)
            }
        }
    }

    /** 纯本地OCR模式 */
    private suspend fun doLocalOCR(bitmap: Bitmap): RecognitionResult {
        val result = getOCR().recognize(bitmap)
        return RecognitionResult(
            text = result.fullText,
            lines = result.lines.map { it.text },
            source = "builtin_ocr",
            success = result.success,
            errorMessage = result.errorMessage.takeIf { !result.success },
            elapsedMs = result.elapsedMs
        )
    }

    /** 纯API模式 */
    private suspend fun doApiOnly(config: AppConfig, bitmap: Bitmap): RecognitionResult {
        if (config.apiKey.isBlank() || config.baseUrl.isBlank()) {
            return RecognitionResult(
                text = "", lines = emptyList(), source = "api",
                success = false,
                errorMessage = "API密钥或地址未配置",
                elapsedMs = 0
            )
        }

        val startTime = System.currentTimeMillis()
        return try {
            val requestBody = ApiRequestBuilder.buildRequest(config, bitmap)
            val apiResponse = ApiClient.callApi(config.baseUrl, config.apiKey, requestBody)

            val elapsed = System.currentTimeMillis() - startTime
            if (apiResponse.success) {
                RecognitionResult(
                    text = apiResponse.content,
                    lines = apiResponse.content.split("\n").filter { it.isNotBlank() },
                    source = "api:${config.model}",
                    success = true,
                    elapsedMs = elapsed
                )
            } else {
                RecognitionResult(
                    text = "", lines = emptyList(), source = "api:${config.model}",
                    success = false,
                    errorMessage = apiResponse.errorMessage,
                    elapsedMs = elapsed
                )
            }
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - startTime
            Logger.e(tag, "API请求异常: ${e.message}", e)
            RecognitionResult(
                text = "", lines = emptyList(), source = "api",
                success = false,
                errorMessage = "API异常: ${e.message}",
                elapsedMs = elapsed
            )
        }
    }

    /** 混合模式：先OCR提取文本，再用API获取答案 */
    private suspend fun doHybrid(config: AppConfig, bitmap: Bitmap): RecognitionResult {
        // 第一步：本地OCR提取题目文字
        val ocrResult = getOCR().recognize(bitmap)
        if (!ocrResult.success || ocrResult.fullText.isBlank()) {
            return RecognitionResult(
                text = "", lines = emptyList(), source = "hybrid",
                success = false,
                errorMessage = "OCR未能识别到文字",
                elapsedMs = ocrResult.elapsedMs
            )
        }

        // 如果未配置API，则直接返回OCR结果
        if (config.apiKey.isBlank() || config.baseUrl.isBlank()) {
            return RecognitionResult(
                text = ocrResult.fullText,
                lines = ocrResult.lines.map { it.text },
                source = "hybrid_ocr_only",
                success = true,
                elapsedMs = ocrResult.elapsedMs
            )
        }

        // 第二步：将OCR识别的文本发给API，请求解答
        val startTime = System.currentTimeMillis()
        return try {
            val apiBody = ApiRequestBuilder.buildTextRequest(config, ocrResult.fullText)
            val apiResponse = ApiClient.callApi(config.baseUrl, config.apiKey, apiBody)

            val totalElapsed = System.currentTimeMillis() - startTime + ocrResult.elapsedMs
            if (apiResponse.success) {
                RecognitionResult(
                    text = "【OCR原文】\n${ocrResult.fullText}\n\n【AI解答】\n${apiResponse.content}",
                    lines = listOf(ocrResult.fullText, apiResponse.content),
                    source = "hybrid:${config.model}",
                    success = true,
                    elapsedMs = totalElapsed
                )
            } else {
                RecognitionResult(
                    text = ocrResult.fullText,
                    lines = ocrResult.lines.map { it.text },
                    source = "hybrid_ocr_fallback",
                    success = true,
                    elapsedMs = totalElapsed
                )
            }
        } catch (e: Exception) {
            Logger.w(tag, "混合模式API失败，回退到OCR: ${e.message}")
            RecognitionResult(
                text = ocrResult.fullText,
                lines = ocrResult.lines.map { it.text },
                source = "hybrid_ocr_fallback",
                success = true,
                errorMessage = "API失败，仅返回OCR结果: ${e.message}",
                elapsedMs = ocrResult.elapsedMs
            )
        }
    }

    /** 释放资源 */
    fun release() {
        ocrProcessor?.release()
        ocrProcessor = null
    }
}

/** 统一识别结果 */
data class RecognitionResult(
    val text: String,                    // 完整识别文本
    val lines: List<String>,             // 按行分割
    val source: String,                  // 数据来源: builtin_ocr / api:model / hybrid
    val success: Boolean,
    val errorMessage: String? = null,
    val elapsedMs: Long = 0
)
