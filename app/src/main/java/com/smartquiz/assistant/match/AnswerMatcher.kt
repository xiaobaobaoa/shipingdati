package com.smartquiz.assistant.match

import com.smartquiz.assistant.ocr.OCRResult
import com.smartquiz.assistant.util.Logger

/**
 * 答案匹配层 - 从OCR/API返回的文本中提取题目和答案
 *
 * 功能：
 * 1. 智能识别题目类型（单选/多选/判断/填空/简答）
 * 2. 提取选项和答案
 * 3. 从AI回复中解析结构化答案
 * 4. 支持匹配已知答案库
 */
class AnswerMatcher {

    private val tag = "AnswerMatcher"

    /**
     * 分析OCR识别的文本，提取结构化题目信息
     */
    fun analyzeQuestions(ocrResult: OCRResult): QuestionAnalysis {
        val lines = ocrResult.lines.map { it.text }
        val fullText = ocrResult.fullText

        Logger.i(tag, "===== 开始分析题目 (${lines.size}行) =====")

        // 尝试识别题目块（按空行或题号分割）
        val questionBlocks = splitQuestionBlocks(lines)
        Logger.i(tag, "识别到 ${questionBlocks.size} 个题目块")

        val questions = questionBlocks.mapNotNull { block ->
            parseSingleQuestion(block)
        }

        return QuestionAnalysis(
            questions = questions,
            rawText = fullText,
            lineCount = lines.size,
            success = questions.isNotEmpty()
        )
    }

    /** 将文本行按题目分割 */
    private fun splitQuestionBlocks(lines: List<String>): List<List<String>> {
        val blocks = mutableListOf<MutableList<String>>()
        var currentBlock = mutableListOf<String>()
        var lastLineEmpty = false

        for (line in lines) {
            val trimmed = line.trim()

            // 空行作为分隔符
            if (trimmed.isEmpty()) {
                if (currentBlock.isNotEmpty()) {
                    blocks.add(currentBlock)
                    currentBlock = mutableListOf()
                }
                lastLineEmpty = true
                continue
            }

            // 题号开头（1. 2. 3. 或 一、 二、 等）通常表示新题目
            if (isQuestionStart(trimmed) && currentBlock.isNotEmpty() && currentBlock.size > 1) {
                blocks.add(currentBlock)
                currentBlock = mutableListOf()
            }

            currentBlock.add(trimmed)
            lastLineEmpty = false
        }

        if (currentBlock.isNotEmpty()) {
            blocks.add(currentBlock)
        }

        return blocks
    }

    /** 判断一行文本是否是题目的开头 */
    private fun isQuestionStart(text: String): Boolean {
        return text.matches(Regex("^[\\d一二三四五六七八九十]+[、.．\\s)]"))
    }

    /** 解析单个题目块 */
    private fun parseSingleQuestion(block: List<String>): Question? {
        if (block.isEmpty()) return null

        val fullText = block.joinToString("\n")

        // 提取题号
        val questionNumber = extractQuestionNumber(block.firstOrNull() ?: "")

        // 提取题目内容（去除题号前缀）
        val questionText = block.firstOrNull()?.replace(Regex("^[\\d一二三四五六七八九十]+[、.．\\s)]"), "") ?: ""

        // 提取选项
        val options = extractOptions(block)

        // 判断题目类型
        val type = determineQuestionType(block, fullText)

        return Question(
            number = questionNumber,
            text = questionText,
            fullText = fullText,
            options = options,
            type = type
        )
    }

    private fun extractQuestionNumber(firstLine: String): Int {
        val match = Regex("^(\\d+)").find(firstLine)
        return match?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    /** 从文本行中提取选项列表 */
    private fun extractOptions(block: List<String>): List<Option> {
        val options = mutableListOf<Option>()
        val optionRegex = Regex("^[A-Ea-e][.．、)]?\\s*")

        for (line in block) {
            val trimmed = line.trim()
            val match = optionRegex.find(trimmed)
            if (match != null) {
                val label = match.value.first().uppercase()
                val content = trimmed.removeRange(0, match.value.length).trim()
                options.add(Option(label = label, content = content, fullLine = trimmed))
            }
        }

        return options
    }

    /** 判断题目类型 */
    private fun determineQuestionType(block: List<String>, fullText: String): QuestionType {
        val text = fullText.lowercase()
        return when {
            text.contains("多选题") || text.contains("多选") -> QuestionType.MULTIPLE_CHOICE
            text.contains("单选题") || text.contains("单选") -> QuestionType.SINGLE_CHOICE
            text.contains("判断题") || text.contains("判断") || text.matches(".*[×√✔✘].*") -> QuestionType.TRUE_FALSE
            text.contains("填空题") || text.contains("填空") -> QuestionType.FILL_BLANK
            text.contains("简答题") || text.contains("简答") || text.contains("问答题") -> QuestionType.SHORT_ANSWER
            block.any { it.matches(Regex("^[A-Ea-e][.．、)]?\\s*")) } -> QuestionType.SINGLE_CHOICE
            else -> QuestionType.UNKNOWN
        }
    }

    /**
     * 从API返回的答案文本中提取结构化答案
     */
    fun extractAnswer(apiResponse: String): AnswerResult {
        Logger.i(tag, "===== 解析API答案 =====")

        val cleaned = apiResponse.trim()

        // 尝试多种答案提取模式
        val answerPatterns = listOf(
            Regex("答案[：:]?\\s*([A-Ea-e][^\\n]*)"),
            Regex("正确[答案]?[：:]?\\s*([A-Ea-e][^\\n]*)"),
            Regex("选[：:]?\\s*([A-Ea-e])"),
            Regex("(?:因此|所以|故|综上)[^，。]*选\\s*([A-Ea-e])"),
            Regex("(\\d+)[.．、)]?\\s*[：:]?\\s*答案[：:]?\\s*([A-Ea-e])"),
            Regex("(?:正确选项|正确答案)[：:]?\\s*([A-Ea-e])")
        )

        var bestAnswer: String? = null
        for (pattern in answerPatterns) {
            val match = pattern.find(cleaned)
            if (match != null) {
                bestAnswer = match.groupValues.last().uppercase()
                Logger.i(tag, "匹配到答案: $bestAnswer (正则: ${pattern.pattern()})")
                break
            }
        }

        // 取全文作为说明
        val explanation = cleaned

        return AnswerResult(
            extractedAnswer = bestAnswer ?: "未自动识别",
            fullText = cleaned,
            explanation = if (bestAnswer != null) explanation else "",
            success = bestAnswer != null
        )
    }

    /**
     * 批量匹配答案（针对题号）
     */
    fun matchAnswers(questions: List<Question>, answers: List<AnswerResult>): List<MatchedPair> {
        val pairs = mutableListOf<MatchedPair>()
        for (i in 0 until minOf(questions.size, answers.size)) {
            pairs.add(
                MatchedPair(
                    question = questions[i],
                    answer = answers[i],
                    matchConfidence = if (answers[i].success) 1.0 else 0.0
                )
            )
        }
        return pairs
    }
}

/** 题目类型枚举 */
enum class QuestionType {
    SINGLE_CHOICE,      // 单选题
    MULTIPLE_CHOICE,    // 多选题
    TRUE_FALSE,         // 判断题
    FILL_BLANK,         // 填空题
    SHORT_ANSWER,       // 简答题
    UNKNOWN             // 未知
}

/** 单个选项 */
data class Option(
    val label: String,      // A/B/C/D/E
    val content: String,    // 选项内容
    val fullLine: String    // 完整行文本
)

/** 题目信息 */
data class Question(
    val number: Int,
    val text: String,
    val fullText: String,
    val options: List<Option>,
    val type: QuestionType
)

/** 题目分析结果 */
data class QuestionAnalysis(
    val questions: List<Question>,
    val rawText: String,
    val lineCount: Int,
    val success: Boolean
)

/** 答案解析结果 */
data class AnswerResult(
    val extractedAnswer: String,
    val fullText: String,
    val explanation: String,
    val success: Boolean
)

/** 题目-答案匹配对 */
data class MatchedPair(
    val question: Question,
    val answer: AnswerResult,
    val matchConfidence: Double
)
