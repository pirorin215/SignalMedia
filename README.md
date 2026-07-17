# SignalMedia

信号待ち等の停車を検知し、YouTube などのメディアを自動で**再生 / 一時停止**する Android アプリ。
GPS の速度情報から停車・走行を判定する**スマホ単独完結型**（マイコン・BLE 非依存）。

> **由来:** 元 `btclock` プロジェクトの Phase 16。スマホ単独で完結すると判明し、2026-06-24 に分離。

---

## 動作原理

GPS 速度を 1Hz でサンプリングし、ヒステリシス付きの判定器で停車 / 走行を確定したうえで、`MediaSession` 経由で対象アプリを制御します。

```mermaid
flowchart LR
    A[FusedLocationProvider<br/>1Hz・速度付き] --> B[SpeedProvider]
    B --> C[MotionDetector<br/>ヒステリシス+時間デバウンス]
    C -- 停車確定 --> D[play 対象セッション]
    C -- 走行確定 --> E[pause 全再生セッション]
    D --> F[(YouTube / Music 等)]
    E --> F
```

- **停車 → 再生:** 速度が閾値以下で `stopDurationSec` 秒継続で確定。既に再生中なら送らない（反転防止）。
- **走行 → 一時停止:** 速度が「閾値 + 1.8 km/h」を超えた瞬間に走行確定。発進を速やかに検知。
- **判定方式:** GPS 速度（`FusedLocationProvider`）。加速度センサー方式よりロバストで、スマホの固定位置・向きに依存しない。

---

## 必要な権限（3 点）

アプリ起動後に**すべて有効化**する必要があります。いずれかが欠けると制御できません。

| 権限 | 役割 |
|---|---|
| 位置情報（`ACCESS_FINE_LOCATION`） | GPS 速度の取得 |
| 通知アクセス（NotificationListenerService） | `MediaSessionManager.getActiveSessions()` で YouTube 等のセッションを取得 |
| バッテリー最適化の除外 | Doze による 1Hz サンプリングの遅延・停止を防ぐ |

> バックグラウンド位置情報は Foreground Service（`FOREGROUND_SERVICE_TYPE_LOCATION`）で常時取得します。

---

## 初回セットアップ

1. アプリを起動し、画面の案内に従い上記 3 つの権限を許可する。
2. メイン画面で「メディア自動制御」を **ON** にする。
3. 必要に応じて再生停止速度・再生/一時停止 判定時間・対象アプリを調整する。
4. バックグラウンドに回しても Foreground Service が監視を継続します。

---

## 設定項目

| 項目 | デフォルト | 説明 |
|---|---|---|
| メディア自動制御 | OFF | トグルで Foreground Service を開始 / 停止 |
| 再生停止速度 | `5.4 km/h` | これ未満が継続すると停車候補 |
| 再生/一時停止 判定時間 | `3 秒` | 候補状態がこの時間継続で停車確定（再生開始） |
| 対象メディアアプリ | なし（全対象） | 許可リスト。空 = 全セッションを制御対象 |

設定は DataStore Preferences に永続化されます。

---

## アーキテクチャ

```
app/src/main/java/com/signalmedia/app/
├── SignalMediaApp.kt          # Application（SettingsRepository 保持）
├── ui/                        # Compose UI（MainActivity / MainScreen / MainViewModel）
├── service/                   # Foreground Service 本体
│   ├── SignalMediaService.kt  #   位置→判定→制御のパイプラインを統括
│   └── ServiceStatusHolder.kt #   Service ↔ UI 間の状態受け渡し
├── location/SpeedProvider.kt  # FusedLocationProvider で 1Hz 速度取得
├── detection/MotionDetector.kt# 停車/走行判定（ヒステリシス+デバウンス）
├── media/MediaControllerManager.kt # MediaSession 取得・play/pause 制御
├── notification/MediaSessionListener.kt # 通知アクセス権ホルダー（本体は Service 側）
├── permission/Permissions.kt  # 権限リクエストフロー
└── data/SettingsRepository.kt # DataStore 設定永続化
```

### パイプラインの駆動

`SignalMediaService` が `SpeedProvider.samples` を購読し、各サンプルを `MotionDetector.onSample()` に投入。状態が変化したときのみ `MediaControllerManager` で制御を実行します（イベント駆動）。

```kotlin
speedProvider.samples.collect { sample ->
    val changed = detector.onSample(sample.speedKmh, sample.hasSpeed, sample.timestampMs)
    if (changed != null) onMotionChanged(changed)  // play / pause を発火
}
```

---

## ビルド

```bash
./gradlew assembleDebug          # Debug APK
./gradlew installDebug          # 端末へインストール
```

- Android Studio（Giraffe 以降推奨） / Gradle 8.11.1
- JDK 17

---

## 技術スタック

- **Kotlin** 2.0.21 / **Jetpack Compose**（Material 3, BOM 2024.12.01）
- **minSdk 26** / **targetSdk 35** / **compileSdk 35**
- `play-services-location` 21.3.0（FusedLocationProvider）
- `androidx.datastore:datastore-preferences` 1.1.1
- `androidx.lifecycle:lifecycle-service` 2.8.7

---

## 既知の制約・注意点

- **YouTube 無料版の制約:** YouTube は外部アプリからの `play()` を、自身が前面・画面 ON の特定条件下でのみ受け付ける場合があり、一時停止後の自動再開が効かないことがあります（YouTube Premium / Music では挙動が異なります）。
- **セッションの非アクティブ化:** 対象アプリを長く一時停止したままにすると、当該アプリが MediaSession を非アクティブ化し、制御対象から外れることがあります。
- **OEM ROM のバッテリー管理:** Xiaomi / Huawei / OPPO など独自の強制停止を持つ端末では、バッテリー最適化を除外していても位置更新が止まる場合があります。
- **実機検証:** 実走行での精度・バッテリー消費・誤検知チューニングは未完了です。

### 動作確認用ログ

```bash
adb logcat -s SignalMedia/Speed SignalMedia/Service
```

| ログ | 確認できること |
|---|---|
| `SignalMedia/Speed`（速度サンプル） | 位置情報が 1Hz で取得できているか |
| `motion -> STOPPED/MOVING` | 停車 / 走行判定ができているか |
| lastAction（`▶ 再生` / `⏸ 停止`） | 制御コマンドが送られているか |

---

## ライセンス

現時点で未定義（個人プロジェクト）。
