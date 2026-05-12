package com.fairy.thinkletclaude.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

class TtsManager(
    context: Context,
    private val onDone: () -> Unit,
    private val onError: (String) -> Unit
) {
    companion object {
        private const val TAG = "TtsManager"
        private const val UTTERANCE_ID = "claude_response"
    }

    private var tts: TextToSpeech? = null
    private var isInitialized = false

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = tts?.setLanguage(Locale.JAPANESE)
                if (result == TextToSpeech.LANG_MISSING_DATA ||
                    result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.e(TAG, "日本語TTS未対応")
                    onError("日本語の音声が利用できません")
                } else {
                    isInitialized = true
                    Log.d(TAG, "TTS初期化完了")
                }
            } else {
                Log.e(TAG, "TTS初期化失敗")
                onError("音声エンジンの初期化に失敗しました")
            }
        }

        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                Log.d(TAG, "読み上げ開始")
            }

            override fun onDone(utteranceId: String?) {
                Log.d(TAG, "読み上げ完了")
                onDone()
            }

            override fun onError(utteranceId: String?) {
                Log.e(TAG, "読み上げエラー")
                onError("音声読み上げに失敗しました")
            }
        })
    }

    fun speak(text: String) {
        if (!isInitialized) {
            onError("音声エンジンが準備できていません")
            return
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
    }

    fun stop() {
        tts?.stop()
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
