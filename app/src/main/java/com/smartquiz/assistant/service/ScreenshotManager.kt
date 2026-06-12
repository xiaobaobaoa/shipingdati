package com.smartquiz.assistant.service

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import com.smartquiz.assistant.config.AppConfig
import com.smartquiz.assistant.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 截图管理器 - 使用MediaProjection实现屏幕截图
 * 支持全屏截图和框选裁剪
 */
class ScreenshotManager(private val context: Context) {

    companion object {
        const val TAG = "ScreenshotManager"
        const val REQUEST_CODE = 1001
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var projectionManager: MediaProjectionManager? = null
    private var screenWidth = 0
    private var screenHeight = 0
    private var screenDensity = 0

    init {
        projectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val metrics = DisplayMetrics()
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        wm.defaultDisplay.getRealMetrics(metrics)
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels
        screenDensity = metrics.densityDpi
        Logger.i(TAG, "屏幕尺寸: ${screenWidth}x${screenHeight}, density=${screenDensity}")
    }

    /** 获取MediaProjection授权Intent */
    fun getCaptureIntent(): Intent? {
        return projectionManager?.createScreenCaptureIntent()
    }

    /** 从授权结果初始化MediaProjection */
    fun onActivityResult(resultCode: Int, data: Intent?) {
        if (resultCode == Activity.RESULT_OK && data != null) {
            mediaProjection = projectionManager?.getMediaProjection(resultCode, data)
            Logger.i(TAG, "MediaProjection授权成功")
        } else {
            Logger.w(TAG, "MediaProjection授权失败: resultCode=$resultCode")
        }
    }

    /** 执行全屏截图 */
    suspend fun takeScreenshot(): Bitmap? = withContext(Dispatchers.IO) {
        if (mediaProjection == null) {
            Logger.w(TAG, "MediaProjection未初始化，无法截图")
            return@withContext null
        }

        try {
            val format = PixelFormat.RGBA_8888
            imageReader = ImageReader.newInstance(screenWidth, screenHeight, format, 2)

            virtualDisplay = mediaProjection?.createVirtualDisplay(
                "SmartQuizScreenCapture",
                screenWidth, screenHeight, screenDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader?.surface, null, null
            )

            // 等待一帧
            Thread.sleep(200)

            val bitmap = suspendCancellableCoroutine<Bitmap?> { continuation ->
                imageReader?.setOnImageAvailableListener({ reader ->
                    val image = reader.acquireLatestImage()
                    if (image != null) {
                        val planes = image.planes
                        val buffer = planes[0].buffer
                        val pixelStride = planes[0].pixelStride
                        val rowStride = planes[0].rowStride
                        val rowPadding = rowStride - pixelStride * screenWidth

                        val result = Bitmap.createBitmap(
                            screenWidth + rowPadding / pixelStride,
                            screenHeight, Bitmap.Config.ARGB_8888
                        )
                        result.copyPixelsFromBuffer(buffer)
                        val cropped = Bitmap.createBitmap(result, 0, 0, screenWidth, screenHeight)

                        image.close()
                        result.recycle()

                        continuation.resume(cropped) {}
                    } else {
                        continuation.resume(null) {}
                    }
                }, Handler(Looper.getMainLooper()))
            }

            Logger.i(TAG, "截图完成: ${bitmap?.width}x${bitmap?.height}")
            bitmap
        } catch (e: Exception) {
            Logger.e(TAG, "截图失败: ${e.message}", e)
            null
        } finally {
            releaseResources()
        }
    }

    /** 根据配置裁剪截图区域 */
    fun cropBitmap(bitmap: Bitmap, config: AppConfig): Bitmap {
        val left = (bitmap.width * config.selectLeft).toInt().coerceIn(0, bitmap.width - 1)
        val top = (bitmap.height * config.selectTop).toInt().coerceIn(0, bitmap.height - 1)
        val right = (bitmap.width * config.selectRight).toInt().coerceIn(left + 1, bitmap.width)
        val bottom = (bitmap.height * config.selectBottom).toInt().coerceIn(top + 1, bitmap.height)

        val width = right - left
        val height = bottom - top

        Logger.i(TAG, "裁剪区域: [${left},${top}] -> [${right},${bottom}], 尺寸=${width}x${height}")

        return try {
            Bitmap.createBitmap(bitmap, left, top, width, height)
        } catch (e: Exception) {
            Logger.w(TAG, "裁剪失败，返回原图: ${e.message}")
            bitmap
        }
    }

    /** 保存截图到文件 */
    fun saveScreenshot(bitmap: Bitmap, dir: String = ""): String? {
        return try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val saveDir = if (dir.isNotBlank()) dir
            else "${context.getExternalFilesDir(null)?.absolutePath}/screenshots"
            val dirFile = File(saveDir)
            if (!dirFile.exists()) dirFile.mkdirs()

            val file = File(dirFile, "SC_${timestamp}.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            Logger.i(TAG, "截图已保存: ${file.absolutePath}")
            file.absolutePath
        } catch (e: Exception) {
            Logger.e(TAG, "保存截图失败: ${e.message}", e)
            null
        }
    }

    /** 释放截图资源 */
    private fun releaseResources() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
    }

    /** 释放全部资源 */
    fun release() {
        releaseResources()
        mediaProjection?.stop()
        mediaProjection = null
        Logger.i(TAG, "ScreenshotManager资源已释放")
    }
}
