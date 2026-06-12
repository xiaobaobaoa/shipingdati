package com.smartquiz.assistant.ocr

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.smartquiz.assistant.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 内置OCR引擎 - 基于ML Kit中文文字识别
 * 完全离线运行，不需要网络
 */
class OCRProcessor(private val context: Context) {

    private val tag = "OCRProcessor"
    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    /**
     * 识别图片中的文字
     * @param bitmap 待识别的位图
     * @return 识别结果，包含全部文本和按行分割的文本列表
     */
    suspend fun recognize(bitmap: Bitmap): OCRResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val result = recognizer.process(image).await()

            val fullText = result.text
            val lines = mutableListOf<OCRLine>()

            // 提取每行文字及其边界框
            for (block in result.textBlocks) {
                for (line in block.lines) {
                    val boundingBox = line.boundingBox
                    lines.add(
                        OCRLine(
                            text = line.text,
                            left = boundingBox?.left ?: 0,
                            top = boundingBox?.top ?: 0,
                            right = boundingBox?.right ?: 0,
                            bottom = boundingBox?.bottom ?: 0,
                            confidence = line.confidence?.toDouble() ?: 0.0
                        )
                    )
                }
            }

            // 按垂直位置排序
            lines.sortBy { it.top }

            val elapsed = System.currentTimeMillis() - startTime
            Logger.i(tag, "OCR识别完成: ${lines.size}行, ${fullText.length}字符, 耗时${elapsed}ms")

            OCRResult(
                fullText = fullText,
                lines = lines,
                success = fullText.isNotBlank(),
                elapsedMs = elapsed
            )
        } catch (e: Exception) {
            Logger.e(tag, "OCR识别失败: ${e.message}", e)
            OCRResult(
                fullText = "",
                lines = emptyList(),
                success = false,
                errorMessage = e.message ?: "未知OCR错误",
                elapsedMs = System.currentTimeMillis() - startTime
            )
        }
    }

    /** 释放OCR资源 */
    fun release() {
        try {
            recognizer.close()
            Logger.i(tag, "OCR资源已释放")
        } catch (e: Exception) {
            Logger.w(tag, "释放OCR资源时出错: ${e.message}")
        }
    }
}

/** OCR单行文本 */
data class OCRLine(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val confidence: Double
)

/** OCR识别结果 */
data class OCRResult(
    val fullText: String,
    val lines: List<OCRLine>,
    val success: Boolean,
    val errorMessage: String = "",
    val elapsedMs: Long = 0
)
