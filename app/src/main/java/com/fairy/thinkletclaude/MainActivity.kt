package com.fairy.thinkletclaude

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.fairy.thinkletclaude.api.ClaudeApiClient
import com.fairy.thinkletclaude.databinding.ActivityMainBinding
import com.fairy.thinkletclaude.gesture.GestureDetectorManager
import com.fairy.thinkletclaude.tts.TtsManager
import com.fairy.thinkletclaude.voice.VoiceInputManager
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    companion object {
        private const val TAG = "MainActivity"
        private const val REQUEST_PERMISSIONS = 100
        private val REQUIRED_PERMISSIONS = arrayOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
        )
    }

    private lateinit var binding: ActivityMainBinding
    private lateinit var cameraExecutor: ExecutorService
    private var gestureDetectorManager: GestureDetectorManager? = null
    private var voiceInputManager: VoiceInputManager? = null
    private var claudeApiClient: ClaudeApiClient? = null
    private var ttsManager: TtsManager? = null

    private var currentState: AppState = AppState.Idle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // スリープしないように設定
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        cameraExecutor = Executors.newSingleThreadExecutor()

        if (allPermissionsGranted()) {
            initialize()
        } else {
            ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, REQUEST_PERMISSIONS)
        }

        binding.btnClearHistory.setOnClickListener {
            claudeApiClient?.clearHistory()
            Toast.makeText(this, "会話履歴をクリアしました", Toast.LENGTH_SHORT).show()
        }
    }

    private fun initialize() {
        setupClaudeApiClient()
        setupTtsManager()
        setupVoiceInputManager()
        setupGestureDetector()
        startCamera()
        updateState(AppState.Idle)
    }

    private fun setupClaudeApiClient() {
        val apiKey = BuildConfig.CLAUDE_API_KEY
        if (apiKey.isBlank() || apiKey == "your_api_key_here") {
            updateStatusText("Claude APIキーが設定されていません\ngradle.propertiesを確認してください")
            return
        }
        claudeApiClient = ClaudeApiClient(apiKey)
    }

    private fun setupTtsManager() {
        ttsManager = TtsManager(
            context = this,
            onDone = { runOnUiThread { updateState(AppState.Idle) } },
            onError = { msg -> runOnUiThread { showError(msg) } }
        )
    }

    private fun setupVoiceInputManager() {
        voiceInputManager = VoiceInputManager(
            context = this,
            onResult = { text -> handleVoiceResult(text) },
            onError = { msg -> runOnUiThread { showError(msg) } },
            onReadyForSpeech = { runOnUiThread { updateState(AppState.Recording) } }
        )
    }

    private fun setupGestureDetector() {
        gestureDetectorManager = GestureDetectorManager(
            context = this,
            onFirstGestureDetected = {
                runOnUiThread { updateState(AppState.WaitingForSecondGesture) }
            },
            onSequenceDetected = {
                runOnUiThread { startVoiceInput() }
            }
        )
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(binding.cameraPreview.surfaceProvider)
            }

            val imageAnalyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { analysis ->
                    analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                        if (currentState is AppState.Idle ||
                            currentState is AppState.WaitingForSecondGesture) {
                            gestureDetectorManager?.processImage(imageProxy)
                        } else {
                            imageProxy.close()
                        }
                    }
                }

            // THINKLETはフロントカメラを使用（ユーザーの手が見える方向）
            val cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalyzer)
                Log.d(TAG, "カメラ起動完了")
            } catch (e: Exception) {
                Log.e(TAG, "カメラ起動失敗: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun startVoiceInput() {
        if (currentState !is AppState.Idle && currentState !is AppState.WaitingForSecondGesture) return
        gestureDetectorManager?.reset()
        voiceInputManager?.startListening()
    }

    private fun handleVoiceResult(text: String) {
        runOnUiThread {
            updateState(AppState.Processing)
            binding.tvUserInput.text = "あなた: $text"
        }

        lifecycleScope.launch {
            val result = claudeApiClient?.sendMessage(text)
                ?: Result.failure(Exception("APIクライアントが初期化されていません"))

            runOnUiThread {
                result.fold(
                    onSuccess = { response ->
                        binding.tvResponse.text = "Claude: $response"
                        updateState(AppState.Speaking(response))
                        ttsManager?.speak(response)
                    },
                    onFailure = { error ->
                        showError(error.message ?: "エラーが発生しました")
                    }
                )
            }
        }
    }

    private fun updateState(state: AppState) {
        currentState = state
        val statusText = when (state) {
            is AppState.Idle -> "待機中\nパーのジェスチャーをしてください"
            is AppState.WaitingForSecondGesture -> "パーを検出！\nグーのジェスチャーをしてください（2秒以内）"
            is AppState.Recording -> "録音中...\n話しかけてください"
            is AppState.Processing -> "処理中...\nClaudeが考えています"
            is AppState.Speaking -> "応答中...\n話し終わるまでお待ちください"
            is AppState.Error -> "エラー: ${state.message}"
        }
        updateStatusText(statusText)
    }

    private fun updateStatusText(text: String) {
        binding.tvStatus.text = text
    }

    private fun showError(message: String) {
        Log.e(TAG, message)
        ttsManager?.stop()
        voiceInputManager?.stopListening()
        gestureDetectorManager?.reset()
        updateState(AppState.Error(message))
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

        // 3秒後に待機状態に戻る
        binding.root.postDelayed({ updateState(AppState.Idle) }, 3000)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_PERMISSIONS) {
            if (allPermissionsGranted()) {
                initialize()
            } else {
                Toast.makeText(this, "カメラと音声の権限が必要です", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    private fun allPermissionsGranted() = REQUIRED_PERMISSIONS.all {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
        gestureDetectorManager?.close()
        voiceInputManager?.destroy()
        ttsManager?.shutdown()
    }
}
