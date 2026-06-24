# SignalMedia プロジェクト TODO

信号待ち等の停車を検知し、YouTube 等のメディアを自動再生/一時停止する Android アプリ。
GPS 速度で停車/走行を判定（マイコン・BLE 非依存・スマホ単独完結）。

> 由来: 元 btclock プロジェクト Phase 16。スマホ単独で完結すると判明し分離（2026-06-24）。

---

## 🔵 未完了

### Phase 1 — プロジェクトスケルトン & 最小UI
- [x] Android Studio プロジェクト作成（Kotlin・minSdk 26 目安・Foreground Service 想定）
- [x] シンプルなメイン画面（機能 ON/OFF トグル・状態表示）
- [x] Git 初期化

### Phase 2 — 位置情報・速度取得
- [x] FusedLocationProvider で速度付き位置情報を取得（`ACCESS_FINE_LOCATION`）
- [x] サンプリング周期の検討（1Hz 目安・バッテリー vs 応答性）
- [x] 速度取得のログ出力（デバッグ用）

### Phase 3 — 停車/走行判定ロジック
- [x] 速度 0（or 閾値以下）が N 秒継続 → 停車判定
- [x] 速度が閾値超え → 走行判定
- [x] デバウンス＋ヒステリシス（一時停止の揺らぎ・GPS ノイズ対策）
- [x] 判定パラメータの設定値化（速度閾値・継続時間）

### Phase 4 — MediaSession 制御
- [x] NotificationListenerService でアクティブセッション取得（YouTube 等）
- [x] 停車 → `play()`、走行 → `pause()`（現在の `PlaybackState` と照合し異なる場合のみ送信・反転防止）
- [x] 複数セッション時の対象選定（優先セッション or 最新アクティブ）

### Phase 5 — 設定UI
- [x] 「メディア自動制御」ON/OFF
- [x] 速度閾値・停車判定時間の調整
- [x] 対象メディアアプリ選択（許可リスト）

### Phase 6 — バックグラウンド運用
- [x] Foreground Service 化（常時通知・バックグラウンド位置情報の継続取得）
- [x] バッテリー最適化除外の案内（Doze 対策）
- [x] 権限リクエストフロー（位置情報・通知アクセス・バッテリー最適化）

### Phase 7 — 実機検証（ユーザー作業）
- [ ] 実走行で 信号待ち→再生 / 発発進→停止 のシーケンス確認
- [ ] GPS 精度・バッテリー消費の実測
- [ ] YouTube 無料版と Music 版それぞれで挙動確認
- [ ] 誤検知チューニング（渋滞ノロノロ走行・トンネル等の GPS ロス）

---

## 設計メモ

- **判定方式:** GPS 速度（FusedLocationProvider）。加速度センサー方式よりロバストで、スマホ固定位置・向きに依存しない。
- **MediaSession 制御:** NotificationListenerService 経由で `getActiveSessions()`。`play()`/`pause()` を直接呼出（トグル不使用・反転防止）。
- **バイク用途前提:** 走行中はスクリーン ON（ナビ利用）想定。画面 OFF 時の位置情報取得制限は Foreground Service で対応。
- **btclock との関係:** 完全独立。BLE 連携なし。将来的に連携したい場合は別途検討。

---
