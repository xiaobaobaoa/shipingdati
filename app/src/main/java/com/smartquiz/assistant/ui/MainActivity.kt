package com.smartquiz.assistant.ui

import android.Manifest
import android.app.Activity
import android.content.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.IBinder
import android.provider.Settings
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import com.google.android.material.textfield.TextInputEditText
import com.smartquiz.assistant.R
import com.smartquiz.assistant.config.AppConfig
import com.smartquiz.assistant.config.ConfigManager
import com.smartquiz.assistant.service.FloatService
import com.smartquiz.assistant.service.ScreenshotManager
import com.smartquiz.assistant.api.ApiClient
import com.smartquiz.assistant.api.ApiRequestBuilder
import com.smartquiz.assistant.api.BackendAdapter
import com.smartquiz.assistant.match.AnswerMatcher
import com.smartquiz.assistant.ocr.OCRProcessor
import com.smartquiz.assistant.util.Logger
import kotlinx.coroutines.*

class MainActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "MainActivity"
        const val ACTION_SHOW_RESULT = "com.smartquiz.assistant.SHOW_RESULT"
        const val EXTRA_RESULT_TEXT = "result_text"
        const val EXTRA_OCR_TEXT = "ocr_text"
    }

    // --- UI Controls ---
    private lateinit var switchFloat: Switch
    private lateinit var radioGroupBackend: RadioGroup
    private lateinit var radioOcr: RadioButton
    private lateinit var radioApi: RadioButton
    private lateinit var radioHybrid: RadioButton
    private lateinit var cardApiConfig: CardView
    private lateinit var editBaseUrl: TextInputEditText
    private lateinit var editApiKey: TextInputEditText
    private lateinit var editModel: TextInputEditText
    private lateinit var editMaxTokens: TextInputEditText
    private lateinit var editTemperature: TextInputEditText
    private lateinit var checkAutoDetect: CheckBox
    private lateinit var editSelectLeft: TextInputEditText
    private lateinit var editSelectTop: TextInputEditText
    private lateinit var editSelectRight: TextInputEditText
    private lateinit var editSelectBottom: TextInputEditText
    private lateinit var editLineHeight: TextInputEditText
    private lateinit var editGapTolerance: TextInputEditText
    private lateinit var editFloatSize: TextInputEditText
    private lateinit var checkLogEnabled: CheckBox
    private lateinit var editLogLevel: TextInputEditText
    private lateinit var btnSave: Button
    private lateinit var btnTest: Button
    private lateinit var cardResult: CardView
    private lateinit var textResultContent: TextView
    private lateinit var scrollResult: ScrollView

    // --- Core Components ---
    private lateinit var configManager: ConfigManager
    private lateinit var logger: Logger
    private lateinit var appConfig: AppConfig
    private val mainScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    // --- Screenshot & Recognition ---
    private var screenshotManager: ScreenshotManager? = null
    private var pendingCaptureIntent: Intent? = null
    private var isRecognizing = false

    // --- Broadcast Receiver for FloatService results ---
    private val resultReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_SHOW_RESULT -> {
                    val resultText = intent.getStringExtra(EXTRA_RESULT_TEXT) ?: ""
                    val ocrText = intent.getStringExtra(EXTRA_OCR_TEXT) ?: ""
                    showRecognitionResult(resultText, ocrText)
                }
            }
        }
    }

    // --- MediaProjection callback ---
    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val projectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mediaProjection = projectionManager.getMediaProjection(
                Activity.RESULT_OK, result.data!!
            )
            screenshotManager = ScreenshotManager(this, mediaProjection, configManager)
            // Start FloatService with MediaProjection
            val intent = Intent(this, FloatService::class.java).apply {
                putExtra(FloatService.EXTRA_MEDIA_PROJECTION_DATA, result.data)
                putExtra(FloatService.EXTRA_SCREENSHOT_MANAGER_READY, true)
            }
            ContextCompat.startForegroundService(this, intent)
            switchFloat.isChecked = true
            Toast.makeText(this, "悬浮球已启动", Toast.LENGTH_SHORT).show()
        } else {
            switchFloat.isChecked = false
            Toast.makeText(this, "屏幕录制授权被拒绝", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Initialize core components
        logger = Logger(this)
        configManager = ConfigManager(this, logger)
        appConfig = configManager.loadConfig()

        // Initialize UI
        initViews()
        loadConfigToUI()
        setupListeners()
        registerReceiver()

        // Check if coming from notification to show result
        intent?.let { handleIntent(it) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        if (intent.action == ACTION_SHOW_RESULT) {
            val resultText = intent.getStringExtra(EXTRA_RESULT_TEXT) ?: ""
            val ocrText = intent.getStringExtra(EXTRA_OCR_TEXT) ?: ""
            showRecognitionResult(resultText, ocrText)
        }
    }

    private fun initViews() {
        switchFloat = findViewById(R.id.switch_float)
        radioGroupBackend = findViewById(R.id.radio_group_backend)
        radioOcr = findViewById(R.id.radio_ocr)
        radioApi = findViewById(R.id.radio_api)
        radioHybrid = findViewById(R.id.radio_hybrid)
        cardApiConfig = findViewById(R.id.card_api_config)
        editBaseUrl = findViewById(R.id.edit_base_url)
        editApiKey = findViewById(R.id.edit_api_key)
        editModel = findViewById(R.id.edit_model)
        editMaxTokens = findViewById(R.id.edit_max_tokens)
        editTemperature = findViewById(R.id.edit_temperature)
        checkAutoDetect = findViewById(R.id.check_auto_detect)
        editSelectLeft = findViewById(R.id.edit_select_left)
        editSelectTop = findViewById(R.id.edit_select_top)
        editSelectRight = findViewById(R.id.edit_select_right)
        editSelectBottom = findViewById(R.id.edit_select_bottom)
        editLineHeight = findViewById(R.id.edit_line_height)
        editGapTolerance = findViewById(R.id.edit_gap_tolerance)
        editFloatSize = findViewById(R.id.edit_float_size)
        checkLogEnabled = findViewById(R.id.check_log_enabled)
        editLogLevel = findViewById(R.id.edit_log_level)
        btnSave = findViewById(R.id.btn_save)
        btnTest = findViewById(R.id.btn_test)
        cardResult = findViewById(R.id.card_result)
        textResultContent = findViewById(R.id.text_result_content)
        scrollResult = findViewById(R.id.scroll_result)
    }

    private fun loadConfigToUI() {
        // Backend mode
        when (appConfig.backend) {
            "ocr" -> radioOcr.isChecked = true
            "hybrid" -> radioHybrid.isChecked = true
            else -> radioApi.isChecked = true
        }
        cardApiConfig.visibility = if (appConfig.backend == "ocr") View.GONE else View.VISIBLE

        // API config
        editBaseUrl.setText(appConfig.baseUrl)
        editApiKey.setText(appConfig.apiKey)
        editModel.setText(appConfig.model)
        editMaxTokens.setText(appConfig.maxTokens.toString())
        editTemperature.setText(appConfig.temperature.toString())

        // Screenshot
        checkAutoDetect.isChecked = appConfig.autoDetect
        editSelectLeft.setText(appConfig.selectLeft.toString())
        editSelectTop.setText(appConfig.selectTop.toString())
        editSelectRight.setText(appConfig.selectRight.toString())
        editSelectBottom.setText(appConfig.selectBottom.toString())
        editLineHeight.setText(appConfig.lineHeight.toString())
        editGapTolerance.setText(appConfig.gapTolerance.toString())

        // Float
        editFloatSize.setText(appConfig.floatSize.toString())

        // Log
        checkLogEnabled.isChecked = appConfig.logEnabled
        editLogLevel.setText(appConfig.logLevel)
    }

    private fun collectConfigFromUI(): AppConfig {
        val backend = when (radioGroupBackend.checkedRadioButtonId) {
            R.id.radio_ocr -> "ocr"
            R.id.radio_hybrid -> "hybrid"
            else -> "api"
        }
        val baseUrl = editBaseUrl.text?.toString()?.trim() ?: ""
        val apiKey = editApiKey.text?.toString()?.trim() ?: ""
        val model = editModel.text?.toString()?.trim() ?: ""
        val maxTokens = editMaxTokens.text?.toString()?.toIntOrNull() ?: 1024
        val temperature = editTemperature.text?.toString()?.toFloatOrNull() ?: 0.7f
        val autoDetect = checkAutoDetect.isChecked
        val selectLeft = editSelectLeft.text?.toString()?.toIntOrNull() ?: 5
        val selectTop = editSelectTop.text?.toString()?.toIntOrNull() ?: 10
        val selectRight = editSelectRight.text?.toString()?.toIntOrNull() ?: 95
        val selectBottom = editSelectBottom.text?.toString()?.toIntOrNull() ?: 90
        val lineHeight = editLineHeight.text?.toString()?.toIntOrNull() ?: 40
        val gapTolerance = editGapTolerance.text?.toString()?.toIntOrNull() ?: 10
        val floatSize = editFloatSize.text?.toString()?.toIntOrNull() ?: 48
        val logEnabled = checkLogEnabled.isChecked
        val logLevel = editLogLevel.text?.toString()?.trim()?.uppercase() ?: "DEBUG"

        return AppConfig(
            backend = backend,
            baseUrl = baseUrl,
            apiKey = apiKey,
            model = model,
            maxTokens = maxTokens,
            temperature = temperature,
            autoDetect = autoDetect,
            selectLeft = selectLeft,
            selectTop = selectTop,
            selectRight = selectRight,
            selectBottom = selectBottom,
            lineHeight = lineHeight,
            gapTolerance = gapTolerance,
            floatSize = floatSize,
            logEnabled = logEnabled,
            logLevel = logLevel
        )
    }

    private fun setupListeners() {
        // Backend mode switch: show/hide API config
        radioGroupBackend.setOnCheckedChangeListener { _, checkedId ->
            val showApi = checkedId != R.id.radio_ocr
            cardApiConfig.visibility = if (showApi) View.VISIBLE else View.GONE
        }

        // Float switch
        switchFloat.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                requestFloatServicePermissions()
            } else {
                stopFloatService()
            }
        }

        // Save button
        btnSave.setOnClickListener {
            saveConfiguration()
        }

        // Test button
        btnTest.setOnClickListener {
            testConfiguration()
        }
    }

    private fun requestFloatServicePermissions() {
        // Check overlay permission (for Android 6+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this)
                .setTitle("需要悬浮窗权限")
                .setMessage("SmartQuiz需要悬浮窗权限来显示悬浮球。请在设置中授予权限。")
                .setPositiveButton("去设置") { _, _ ->
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                }
                .setNegativeButton("取消") { _, _ ->
                    switchFloat.isChecked = false
                }
                .show()
            return
        }

        // Check and request MediaProjection permission
        val projectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val captureIntent = projectionManager.createScreenCaptureIntent()
        mediaProjectionLauncher.launch(captureIntent)
    }

    private fun stopFloatService() {
        val intent = Intent(this, FloatService::class.java)
        stopService(intent)
        screenshotManager?.release()
        screenshotManager = null
        Toast.makeText(this, "悬浮球已关闭", Toast.LENGTH_SHORT).show()
    }

    private fun saveConfiguration() {
        val newConfig = collectConfigFromUI()
        configManager.saveConfig(newConfig)
        appConfig = newConfig
        Toast.makeText(this, "配置已保存", Toast.LENGTH_SHORT).show()
        logger.log(Logger.Level.INFO, TAG, "Configuration saved: backend=${newConfig.backend}")
    }

    private fun testConfiguration() {
        val config = collectConfigFromUI()
        if (isRecognizing) {
            Toast.makeText(this, "正在处理中，请稍候", Toast.LENGTH_SHORT).show()
            return
        }

        // For testing, capture a screenshot and try to recognize
        if (screenshotManager == null) {
            Toast.makeText(this, "请先启动悬浮球", Toast.LENGTH_SHORT).show()
            return
        }

        isRecognizing = true
        btnTest.isEnabled = false
        btnTest.text = "处理中..."

        mainScope.launch {
            try {
                // Take screenshot
                val bitmap = withContext(Dispatchers.IO) {
                    screenshotManager?.takeScreenshot()
                }

                if (bitmap == null) {
                    showError("截图失败，请检查权限")
                    return@launch
                }

                // Crop if needed
                val cropped = if (!config.autoDetect) {
                    screenshotManager?.cropBitmap(bitmap, config)
                } else {
                    bitmap
                }

                // Process based on backend mode
                when (config.backend) {
                    "ocr" -> {
                        processWithOCR(cropped ?: bitmap, config)
                    }
                    "api" -> {
                        processWithAPI(cropped ?: bitmap, config)
                    }
                    "hybrid" -> {
                        processWithHybrid(cropped ?: bitmap, config)
                    }
                }
            } catch (e: Exception) {
                showError("处理失败: ${e.message}")
                logger.log(Logger.Level.ERROR, TAG, "Test failed", e)
            } finally {
                isRecognizing = false
                withContext(Dispatchers.Main) {
                    btnTest.isEnabled = true
                    btnTest.text = "测试配置"
                }
            }
        }
    }

    private suspend fun processWithOCR(bitmap: Bitmap, config: AppConfig) {
        withContext(Dispatchers.IO) {
            val ocrProcessor = OCRProcessor(this@MainActivity)
            val recognizedText = ocrProcessor.recognizeText(bitmap)

            withContext(Dispatchers.Main) {
                if (recognizedText.isNullOrBlank()) {
                    showError("OCR未识别到文字")
                } else {
                    val blocked = AnswerMatcher.splitQuestionBlocks(recognizedText)
                    val sb = StringBuilder()
                    sb.appendLine("===== OCR 识别结果 =====")
                    sb.appendLine("识别到 ${blocked.size} 个题目块")
                    sb.appendLine()
                    for ((index, block) in blocked.withIndex()) {
                        sb.appendLine("--- 题目 ${index + 1} ---")
                        sb.appendLine(block.trim())
                        sb.appendLine()
                    }
                    showRecognitionResult(sb.toString(), recognizedText)
                }
                ocrProcessor.release()
            }
        }
    }

    private suspend fun processWithAPI(bitmap: Bitmap, config: AppConfig) {
        withContext(Dispatchers.IO) {
            try {
                val apiBuilder = ApiRequestBuilder()
                val requestBody = apiBuilder.buildRequest(config, bitmap)
                val apiClient = ApiClient()

                val responseText = apiClient.callApi(
                    baseUrl = config.baseUrl,
                    apiKey = config.apiKey,
                    requestBody = requestBody
                )

                val parsedContent = apiClient.parseResponse(responseText)
                val answer = AnswerMatcher.extractAnswer(parsedContent)

                withContext(Dispatchers.Main) {
                    val sb = StringBuilder()
                    sb.appendLine("===== API 识别结果 =====")
                    sb.appendLine()
                    sb.appendLine("模型回答：")
                    sb.appendLine(parsedContent)
                    sb.appendLine()
                    if (answer.success) {
                        sb.appendLine("提取答案：${answer.answer}")
                    }
                    showRecognitionResult(sb.toString(), parsedContent)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    showError("API调用失败: ${e.message}")
                }
            }
        }
    }

    private suspend fun processWithHybrid(bitmap: Bitmap, config: AppConfig) {
        withContext(Dispatchers.IO) {
            try {
                // Step 1: Local OCR
                val ocrProcessor = OCRProcessor(this@MainActivity)
                val recognizedText = ocrProcessor.recognizeText(bitmap)
                ocrProcessor.release()

                if (recognizedText.isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        showError("OCR未识别到文字，无法进行混合模式")
                    }
                    return@withContext
                }

                // Step 2: Send recognized text to API for answering
                val apiBuilder = ApiRequestBuilder()
                val requestBody = apiBuilder.buildTextRequest(
                    config = config,
                    userText = recognizedText
                )
                val apiClient = ApiClient()
                val responseText = apiClient.callApi(
                    baseUrl = config.baseUrl,
                    apiKey = config.apiKey,
                    requestBody = requestBody
                )

                val parsedContent = apiClient.parseResponse(responseText)
                val answer = AnswerMatcher.extractAnswer(parsedContent)

                withContext(Dispatchers.Main) {
                    val sb = StringBuilder()
                    sb.appendLine("===== 混合模式结果 =====")
                    sb.appendLine()
                    sb.appendLine("【OCR识别文字】")
                    sb.appendLine(recognizedText)
                    sb.appendLine()
                    sb.appendLine("【API解答】")
                    sb.appendLine(parsedContent)
                    sb.appendLine()
                    if (answer.success) {
                        sb.appendLine("提取答案：${answer.answer}")
                    }
                    showRecognitionResult(sb.toString(), recognizedText)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    showError("混合模式失败: ${e.message}")
                }
            }
        }
    }

    private fun showRecognitionResult(resultText: String, ocrText: String) {
        cardResult.visibility = View.VISIBLE
        textResultContent.text = resultText
        scrollResult.post { scrollResult.fullScroll(View.FOCUS_DOWN) }

        // Log to file
        logger.log(Logger.Level.INFO, TAG, "=== Recognition Result ===")
        logger.log(Logger.Level.INFO, TAG, resultText)
    }

    private fun showError(message: String) {
        cardResult.visibility = View.VISIBLE
        textResultContent.text = "⚠️ $message"
        logger.log(Logger.Level.ERROR, TAG, message)
    }

    private fun registerReceiver() {
        val filter = IntentFilter().apply {
            addAction(ACTION_SHOW_RESULT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(resultReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(resultReceiver, filter)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(resultReceiver)
        } catch (e: Exception) { /* ignore */ }
        mainScope.cancel()
    }
}
