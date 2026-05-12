package com.fairy.thinkletclaude

sealed class AppState {
    // 待機中（ジェスチャー待ち）
    object Idle : AppState()

    // パーを検出、グーを待っている
    object WaitingForSecondGesture : AppState()

    // 音声録音中
    object Recording : AppState()

    // Claude API呼び出し中
    object Processing : AppState()

    // 音声読み上げ中
    data class Speaking(val text: String) : AppState()

    // エラー
    data class Error(val message: String) : AppState()
}
