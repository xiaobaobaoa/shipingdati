package com.smartquiz.assistant.config

/**
 * SmartQuiz 配置数据模型
 * 对应 config.json 的完整结构，支持热重载
 */
data class AppConfig(
    // ===== 通用设置 =====
    val backend: String = "ocr",                    // 后端类型: ocr / api
    val apiKey: String = "",                        // API密钥
    val baseUrl: String = "",                       // API基础地址
    val model: String = "",                         // 模型名称
    val maxTokens: Int = 1000,                      // 最大输出token
    val temperature: Double = 0.3,                  // 生成温度
    val systemPrompt: String = "请识别图片中的题目内容并给出答案。如果是选择题，请给出选项编号和内容。",

    // ===== 框选参数 =====
    val selectLeft: Double = 0.09,                  // 框选左边界比例
    val selectTop: Double = 0.09,                   // 框选上边界比例
    val selectRight: Double = 0.91,                 // 框选右边界比例
    val selectBottom: Double = 0.91,                // 框选下边界比例
    val autoDetect: Boolean = true,                 // 自动检测题目区域
    val lineHeight: Int = 100,                      // 行高(px)，用于自动检测
    val gapTolerance: Int = 400,                    // 行间距容差(px)

    // ===== 悬浮窗设置 =====
    val floatX: Int = 0,                            // 悬浮窗X位置
    val floatY: Int = 0,                            // 悬浮窗Y位置
    val floatSize: Float = 48f,                     // 悬浮球大小(dp)

    // ===== 日志设置 =====
    val logEnabled: Boolean = true,
    val logLevel: String = "INFO",                  // DEBUG / INFO / ERROR
    val logFilePath: String = ""                    // 空=使用默认路径
)
