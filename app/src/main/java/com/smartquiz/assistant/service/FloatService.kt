package com.smartquiz.assistant.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import com.smartquiz.assistant.R
import com.smartquiz.assistant.api.ApiClient
import com.smartquiz.assistant.api.ApiRequestBuilder
import com.smartquiz.assistant.config.AppConfig
import com.smartquiz.assistant.config.ConfigManager
import com.smartquiz.assistant.match.AnswerMatcher
import com.smartquiz.assistant.ocr.OCRProcessor
import com.smartquiz.assistant.ui.MainActivity
import com.smartquiz.assistant.util.Logger
import kotlinx.coroutines.*

/**
 * 悬浮窗服务 - 完整实现
 * 管理悬浮球、截图、OCR/API识别，并将结果发送回MainActivity
 */
class FloatService : Service() {

    companion object {
        const val TAG = "FloatService"
        const val ACTION_TRIGGER_SCREENSHOT = "com.smartquiz.assistant.ACTION_TRIGGER_SCREENSHOT"
        const val EXTRA_MEDIA_PROJECTION_DATA = "media_projection_data"
        const val EXTRA_SCREENSHOT_MANAGER_READY = "screenshot_manager_ready"

        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "FloatServiceChannel"
        private const val ACTION_RECOGNIZE = "com.smartquiz.assistant.ACTION_RECOGNIZE"
    }

    private lateinit var windowManager: WindowManager
    private var floatView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    // 触摸相关
    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f
    private var isDragging = false

    // 截图与识别
    private var mediaProjection: MediaProjection? = null
    private var screenshotManager: ScreenshotManager? = null
    private lateinit var configManager: ConfigManager
    private lateinit var logger: Logger
    private var isProcessing = false
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val backgroundHandler = Handler(Looper.getMainLooper())

    // 截图触发广播接收
    private val screenshotReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_TRIGGER_SCREENSHOT -> {
                    triggerScreenshotAndRecognize()
                }
                ACTION_RECOGNIZE -> {
                    // 从外部直接传入截图路径的场景（预留）
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        logger = Logger(this)
        configManager = ConfigManager(this, logger)

        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())

        // 注册截图触发广播
        val filter = IntentFilter().apply {
            addAction(ACTION_TRIGGER_SCREENSHOT)
            addAction(ACTION_RECOGNIZE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenshotReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(screenshotReceiver, filter)
        }

        Logger.i(TAG, "悬浮窗服务创建完成")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "SHOW" -> {
                showFloatView()
            }
            "HIDE" -> {
                hideFloatView()
            }
            else -> {
                // 首次启动：初始化 MediaProjection
                if (intent?.hasExtra(EXTRA_MEDIA_PROJECTION_DATA) == true) {
                    val data = intent.getParcelableExtra<Intent>(EXTRA_MEDIA_PROJECTION_DATA)
                    if (data != null) {
                        initMediaProjection(data)
                    }
                }
                // 无论是否有MediaProjection数据，都显示悬浮球
                showFloatView()
            }
        }
        return START_STICKY
    }

    private fun initMediaProjection(data: Intent) {
        try {
            val projectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjection = projectionManager.getMediaProjection(Service.RESULT_OK, data)
            screenshotManager = ScreenshotManager(this, mediaProjection!!, configManager)
            Logger.i(TAG, "MediaProjection 初始化成功")
        } catch (e: Exception) {
            Logger.e(TAG, "MediaProjection 初始化失败: ${e.message}", e)
        }
    }

    /** 显示悬浮球 */
    private fun showFloatView() {
        if (floatView != null) return

        floatView = LayoutInflater.from(this).inflate(R.layout.layout_float_view, null)
        val floatIcon = floatView?.findViewById<ImageView>(R.id.iv_float_icon)

        // 从配置读取上次位置和尺寸
        val config = configManager.loadConfig()
        val savedX = config.floatX
        val savedY = config.floatY
        val sizeDp = config.floatSize.toFloat()

        // 获取屏幕尺寸
        val display = windowManager.defaultDisplay
        val screenSize = Point()
        display.getSize(screenSize)

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }

        layoutParams = WindowManager.LayoutParams(
            dpToPx(sizeDp).toInt(),
            dpToPx(sizeDp).toInt(),
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (savedX > 0) savedX else screenSize.x - dpToPx(60f).toInt()
            y = if (savedY > 0) savedY else screenSize.y / 3
        }

        // 悬浮球点击事件
        floatView?.setOnClickListener {
            if (!isDragging) {
                Logger.i(TAG, "悬浮球点击，触发截图")
                triggerScreenshotAndRecognize()
            }
        }

        // 悬浮球拖动
        floatView?.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    isDragging = false
                    initialX = layoutParams?.x ?: 0
                    initialY = layoutParams?.y ?: 0
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (Math.abs(dx) > 5 || Math.abs(dy) > 5) {
                        isDragging = true
                        layoutParams?.x = initialX + dx
                        layoutParams?.y = initialY + dy
                        windowManager.updateViewLayout(floatView!!, layoutParams)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    // 保存位置到配置
                    val posX = layoutParams?.x ?: 0
                    val posY = layoutParams?.y ?: 0
                    configManager.updateConfig("floatX", posX)
                    configManager.updateConfig("floatY", posY)
                    true
                }
                else -> false
            }
        }

        try {
            windowManager.addView(floatView, layoutParams)
            Logger.i(TAG, "悬浮球已显示 (位置: ${layoutParams?.x}, ${layoutParams?.y})")
        } catch (e: Exception) {
            Logger.e(TAG, "显示悬浮球失败: ${e.message}", e)
        }
    }

    /** 隐藏悬浮球 */
    fun hideFloatView() {
        floatView?.let {
            try {
                windowManager.removeView(it)
                Logger.i(TAG, "悬浮球已隐藏")
            } catch (e: Exception) {
                Logger.w(TAG, "移除悬浮球时出错: ${e.message}")
            }
        }
        floatView = null
        layoutParams = null
    }

    /** 触发截图并执行识别 */
    private fun triggerScreenshotAndRecognize() {
        if (isProcessing) {
            Logger.w(TAG, "正在处理中，忽略本次触发")
            showToast("处理中，请稍候...")
            return
        }
        if (screenshotManager == null) {
            Logger.e(TAG, "ScreenshotManager 未初始化")
            showToast("请先通过主界面启动悬浮球")
            return
        }

        isProcessing = true

        scope.launch {
            try {
                Logger.i(TAG, "开始截图流程...")

                // 1. 截图
                val bitmap = withContext(Dispatchers.IO) {
                    screenshotManager?.takeScreenshot()
                }

                if (bitmap == null) {
                    showToast("截图失败")
                    sendResultToMain("截图失败：无法获取屏幕内容")
                    return@launch
                }

                Logger.i(TAG, "截图成功: ${bitmap.width}x${bitmap.height}")

                // 2. 加载配置决定处理模式
                val config = configManager.loadConfig()

                // 3. 根据模式处理
                when (config.backend) {
                    "ocr" -> {
                        processOCR(bitmap, config)
                    }
                    "api" -> {
                        processAPI(bitmap, config)
                    }
                    "hybrid" -> {
                        processHybrid(bitmap, config)
                    }
                    else -> {
                        processOCR(bitmap, config)
                    }
                }
            } catch (e: Exception) {
                Logger.e(TAG, "截图识别流程异常", e)
                sendResultToMain("处理异常: ${e.message}")
            } finally {
                isProcessing = false
            }
        }
    }

    private suspend fun processOCR(bitmap: android.graphics.Bitmap, config: AppConfig) {
        withContext(Dispatchers.IO) {
            val ocrProcessor = OCRProcessor(this@FloatService)
            try {
                val recognizedText = ocrProcessor.recognizeText(bitmap)

                withContext(Dispatchers.Main) {
                    if (recognizedText.isNullOrBlank()) {
                        sendResultToMain("OCR未识别到文字\n\n提示：请确保屏幕上有清晰的题目内容")
                    } else {
                        val blocks = AnswerMatcher.splitQuestionBlocks(recognizedText)
                        val sb = StringBuilder()
                        sb.appendLine("✅ OCR识别完成")
                        sb.appendLine("识别到 ${blocks.size} 个题目区域")
                        sb.appendLine()
                        for ((index, block) in blocks.withIndex()) {
                            sb.appendLine("── 题目${index + 1} ──")
                            sb.appendLine(block.trim())
                            sb.appendLine()
                        }
                        sendResultToMain(sb.toString())
                    }
                }
            } finally {
                ocrProcessor.release()
            }
        }
    }

    private suspend fun processAPI(bitmap: android.graphics.Bitmap, config: AppConfig) {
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
                    sb.appendLine("✅ API识别完成")
                    sb.appendLine("模型: ${config.model}")
                    sb.appendLine()
                    sb.appendLine("【模型回答】")
                    sb.appendLine(parsedContent)
                    sb.appendLine()
                    if (answer.success) {
                        sb.appendLine("【提取答案】${answer.answer}")
                    }
                    sendResultToMain(sb.toString())
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    sendResultToMain("API调用失败: ${e.message}")
                }
            }
        }
    }

    private suspend fun processHybrid(bitmap: android.graphics.Bitmap, config: AppConfig) {
        withContext(Dispatchers.IO) {
            val ocrProcessor = OCRProcessor(this@FloatService)
            try {
                val recognizedText = ocrProcessor.recognizeText(bitmap)

                if (recognizedText.isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        sendResultToMain("OCR未识别到文字，无法进行混合模式\n\n提示：请确保屏幕上有清晰的题目内容")
                    }
                    return@withContext
                }

                // 将OCR文本发送给文本API解答
                val apiBuilder = ApiRequestBuilder()
                val requestBody = apiBuilder.buildTextRequest(config, recognizedText)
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
                    sb.appendLine("✅ 混合模式完成")
                    sb.appendLine("模型: ${config.model}")
                    sb.appendLine()
                    sb.appendLine("【OCR识别文字】")
                    sb.appendLine(recognizedText)
                    sb.appendLine()
                    sb.appendLine("【API解答】")
                    sb.appendLine(parsedContent)
                    sb.appendLine()
                    if (answer.success) {
                        sb.appendLine("【提取答案】${answer.answer}")
                    }
                    sendResultToMain(sb.toString())
                }
            } finally {
                ocrProcessor.release()
            }
        }
    }

    /** 发送识别结果到 MainActivity */
    private fun sendResultToMain(resultText: String) {
        val intent = Intent(MainActivity.ACTION_SHOW_RESULT).apply {
            putExtra(MainActivity.EXTRA_RESULT_TEXT, resultText)
            putExtra(MainActivity.EXTRA_OCR_TEXT, resultText)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        sendBroadcast(intent)

        // 同时弹起MainActivity通知
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_SHOW_RESULT
            putExtra(MainActivity.EXTRA_RESULT_TEXT, resultText)
            putExtra(MainActivity.EXTRA_OCR_TEXT, resultText)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(launchIntent)

        Logger.i(TAG, "结果已发送到MainActivity")
    }

    private fun showToast(message: String) {
        // 通过广播让MainActivity显示Toast（简化处理）
        Logger.i(TAG, "Toast: $message")
    }

    // --- 通知相关 ---
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "SmartQuiz悬浮球服务",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "保持悬浮球在后台运行"
            }
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SmartQuiz 答题助手")
            .setContentText("点击悬浮球截图识别")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun dpToPx(dp: Float): Float {
        return dp * resources.displayMetrics.density
    }

    override fun onDestroy() {
        hideFloatView()
        try {
            unregisterReceiver(screenshotReceiver)
        } catch (e: Exception) { /* ignore */ }
        screenshotManager?.release()
        mediaProjection?.stop()
        scope.cancel()
        super.onDestroy()
        Logger.i(TAG, "悬浮窗服务销毁")
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
