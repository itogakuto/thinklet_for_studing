# Plan: Gradle Wrapper の導入

このプロジェクトに Gradle Wrapper（`gradlew` / `gradlew.bat` / `gradle/wrapper/*`）を追加し、開発者がローカルに Gradle をインストールしなくても固定バージョンでビルドできるようにします。AGP 8.2.2 は Gradle 8.2 以上を要求するため、安定版の **Gradle 8.7**（`distributionType=bin`）を採用するのが無難です。

## 前提確認（最初に実施）
- ローカルに `gradle` コマンドが入っているか確認（`gradle -v`）。
  - **入っている場合（推奨ルート）**: `gradle wrapper --gradle-version 8.7 --distribution-type bin` を実行すれば、4 つのファイルが正規生成される（最も確実）。
  - **入っていない場合**: 手動配置ルート。後述の手順で公式配布から `gradle-wrapper.jar` を取得して配置する。

## Steps（推奨ルート: gradle CLI あり）
1. ルートで `gradle wrapper --gradle-version 8.7 --distribution-type bin` を実行。
2. 生成物（`gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties`）を確認。
3. `gradlew` に実行権限を付与（macOS なので通常自動付与、必要なら `chmod +x gradlew`）。
4. `./gradlew --version` でバージョン確認。
5. `./gradlew :app:assembleDebug` でビルド検証。

## Steps（フォールバック: gradle CLI なし）
1. `gradle/wrapper/gradle-wrapper.properties` を手動作成（`distributionUrl=https\://services.gradle.org/distributions/gradle-8.7-bin.zip`、`distributionBase`/`distributionPath`/`zipStoreBase`/`zipStorePath` 標準値、`networkTimeout=10000`、`validateDistributionUrl=true`）。
2. 公式から `gradle-wrapper.jar`（Gradle 8.7 同梱版、SHA-256 検証）を取得して `gradle/wrapper/` に配置。
3. 同 Gradle バージョンの `gradlew` / `gradlew.bat` スクリプトを配置（Gradle 配布物の `media/` 内のものをそのまま使用）。
4. `chmod +x gradlew`。
5. `./gradlew --version` で確認。

## Relevant files（新規作成）
- `gradle/wrapper/gradle-wrapper.properties` — Gradle 配布 URL・バージョン指定
- `gradle/wrapper/gradle-wrapper.jar` — Wrapper 起動用 JAR（バイナリ）
- `gradlew` — Unix 起動スクリプト（実行権限付与必須）
- `gradlew.bat` — Windows 起動スクリプト
- `.gitignore`（任意・既存なら確認） — `.gradle/`, `build/` の除外。`gradle/wrapper/*` は **コミット対象**。

## Verification
1. `./gradlew --version` が Gradle 8.7 / JVM / Kotlin を表示する。
2. `./gradlew tasks` でタスクツリーが表示できる。
3. `./gradlew :app:assembleDebug` が成功する。
4. `gradle/wrapper/gradle-wrapper.jar` が Git に追跡される（`git status`/`git ls-files` 確認）。

## Decisions / 前提
- Gradle バージョン: **8.7**（AGP 8.2.2 互換、Java 17 対応の安定版）。要望があれば 8.6 / 8.5 / 最新版にも変更可。
- 配布タイプ: `bin`（`all` よりダウンロード軽量、IDE 補助が必要なら `all` に変更可）。
- スコープ: Wrapper 追加のみ。AGP・Kotlin・依存バージョンの更新は **行わない**。
- `.gradle/` は既に存在しており、`.gitignore` 整備は別タスク扱い（要望あれば追加）。

## Further Considerations
1. **セキュリティ警告**: `gradle.properties` に `CLAUDE_API_KEY` の本物らしき値が直接書かれています。Wrapper 導入と独立した問題ですが、リポジトリにコミットされている場合は **直ちに無効化（rotate）** し、`local.properties` または環境変数経由に移すことを強く推奨します。今回の Wrapper タスクに含めますか？ A) 含める / B) 別タスク / C) 無視。
2. **Gradle バージョン**: A) 8.7（推奨） / B) 8.6 / C) 最新（8.10 系）。
3. **ローカル `gradle` コマンドの有無**: 確認できれば推奨ルートで進めます。教えていただくか、私が `gradle -v` を実行して確認してもよいですか？

## 実装モード引き継ぎ（2026-05-12）

### 現在の状態（実測）
- `gradlew` / `gradlew.bat` / `gradle/wrapper/gradle-wrapper.jar` / `gradle/wrapper/gradle-wrapper.properties` は作成済み。
- `gradle/wrapper/gradle-wrapper.properties` の `distributionUrl` は `gradle-8.7-bin.zip` を指している。
- `./gradlew --version` は成功（Gradle 8.7 で起動確認済み）。
- `./gradlew tasks` と `./gradlew :app:assembleDebug` は失敗。
- 失敗メッセージは `Unsupported class file major version 66`（Groovy semantic analysis phase）。
- `java_home -V` は JDK 22 のみを返し、JDK 17/21 は見つからない。

### 主要ブロッカー
1. **JDK 22 のみ**: AGP 8.2.2 + Gradle 8.7 構成でビルド評価が通らない。
2. **Git ルートが親階層**: 対象プロジェクト直下に `.git` がなく、`git status` が周辺ファイルを大量表示する。
3. **秘密情報の平文保持**: `gradle.properties` に API キーが含まれている。

### 次アクション（実装順）
1. **JDK 17 を導入する**（最優先）
  - 例: `brew install --cask temurin@17`
  - 導入後: `export JAVA_HOME=$(/usr/libexec/java_home -v 17)`
  - 確認: `java -version` と `./gradlew --version`
2. **検証を再実行する**
  - `./gradlew tasks --no-daemon`
  - `./gradlew :app:assembleDebug --no-daemon`
3. **Wrapper を自己整合的に再生成する（任意だが推奨）**
  - `./gradlew wrapper --gradle-version 8.7 --distribution-type bin`
4. **Git 追跡確認を対象ファイル限定で行う**
  - `git status --short -- gradlew gradlew.bat gradle/wrapper/gradle-wrapper.jar gradle/wrapper/gradle-wrapper.properties`
5. **セキュリティ対応を別タスクで実施する**
  - `CLAUDE_API_KEY` を rotate し、`local.properties` または環境変数へ移設。

### 完了条件（実装モード）
- `./gradlew --version` が成功。
- `./gradlew tasks` が成功。
- `./gradlew :app:assembleDebug` が成功。
- Wrapper 4 ファイルが追跡対象として確認できる（対象パス限定の `git status` で判断）。

### 非目標（この引き継ぎで扱わない）
- AGP / Kotlin / 依存ライブラリのバージョンアップ。
- アプリの機能改修。
