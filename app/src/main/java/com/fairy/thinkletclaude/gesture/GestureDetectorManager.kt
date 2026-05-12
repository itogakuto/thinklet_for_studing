package com.fairy.thinkletclaude.gesture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizer
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizerResult

class GestureDetectorManager(
    private val context: Context,
    private val onSequenceDetected: () -> Unit,
    private val onFirstGestureDetected: () -> Unit
) {
    companion object {
        private const val TAG = "GestureDetector"
        private const val MODEL_FILE = "gesture_recognizer.task"
        private const val GESTURE_PAR = "Open_Palm"      // パー
        private const val GESTURE_GUU = "Closed_Fist"    // グー
        private const val SECOND_GESTURE_TIMEOUT_MS = 2000L
        private const val GESTURE_COOLDOWN_MS = 500L
    }

    private var gestureRecognizer: GestureRecognizer? = null

    // ジェスチャー状態管理
    private var waitingForSecondGesture = false
    private var firstGestureTime = 0L
    private var lastGestureTime = 0L
    private var lastDetectedGesture = ""

    init {
        setupGestureRecognizer()
    }

    private fun setupGestureRecognizer() {
        try {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath(MODEL_FILE)
                .build()

            val options = GestureRecognizer.GestureRecognizerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.IMAGE)
                .setNumHands(1)
                .build()

            gestureRecognizer = GestureRecognizer.createFromOptions(context, options)
            Log.d(TAG, "GestureRecognizer initialized")
        } catch (e: Exception) {
            Log.e(TAG, "GestureRecognizer初期化失敗: ${e.message}")
        }
    }

    fun processImage(imageProxy: ImageProxy) {
        val bitmap = imageProxy.toBitmap()
        val rotatedBitmap = rotateBitmap(bitmap, imageProxy.imageInfo.rotationDegrees.toFloat())

        try {
            val mpImage = BitmapImageBuilder(rotatedBitmap).build()
            val result = gestureRecognizer?.recognize(mpImage)
            result?.let { processGestureResult(it) }
        } catch (e: Exception) {
            Log.e(TAG, "ジェスチャー認識エラー: ${e.message}")
        } finally {
            imageProxy.close()
        }
    }

    private fun processGestureResult(result: GestureRecognizerResult) {
        if (result.gestures().isEmpty()) return

        val topGesture = result.gestures()[0].firstOrNull() ?: return
        val gestureName = topGesture.categoryName()
        val score = topGesture.score()

        // 認識精度が低い場合は無視
        if (score < 0.7f) return

        val currentTime = SystemClock.elapsedRealtime()

        // クールダウン中は無視（同じジェスチャーの連続検出を防ぐ）
        if (gestureName == lastDetectedGesture &&
            currentTime - lastGestureTime < GESTURE_COOLDOWN_MS) return

        Log.d(TAG, "ジェスチャー検出: $gestureName (スコア: $score)")

        // 2段階ジェスチャー判定
        when {
            !waitingForSecondGesture && gestureName == GESTURE_PAR -> {
                // 1段階目：パーを検出
                waitingForSecondGesture = true
                firstGestureTime = currentTime
                lastDetectedGesture = gestureName
                lastGestureTime = currentTime
                Log.d(TAG, "1段階目（パー）検出 → グーを待機中")
                onFirstGestureDetected()
            }
            waitingForSecondGesture && gestureName == GESTURE_GUU -> {
                // タイムアウトチェック
                if (currentTime - firstGestureTime <= SECOND_GESTURE_TIMEOUT_MS) {
                    // 2段階目：グーを検出
                    waitingForSecondGesture = false
                    lastDetectedGesture = gestureName
                    lastGestureTime = currentTime
                    Log.d(TAG, "2段階目（グー）検出 → 音声入力開始")
                    onSequenceDetected()
                } else {
                    // タイムアウト、リセット
                    Log.d(TAG, "タイムアウト → リセット")
                    reset()
                }
            }
            waitingForSecondGesture &&
                currentTime - firstGestureTime > SECOND_GESTURE_TIMEOUT_MS -> {
                // タイムアウト
                Log.d(TAG, "タイムアウト → リセット")
                reset()
            }
        }
    }

    fun reset() {
        waitingForSecondGesture = false
        firstGestureTime = 0L
        lastDetectedGesture = ""
    }

    fun close() {
        gestureRecognizer?.close()
    }

    private fun rotateBitmap(bitmap: Bitmap, degrees: Float): Bitmap {
        if (degrees == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
