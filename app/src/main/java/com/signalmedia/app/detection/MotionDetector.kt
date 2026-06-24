package com.signalmedia.app.detection

enum class MotionState { UNKNOWN, STOPPED, MOVING }

/**
 * 停車 / 走行 判定器。速度ヒステリシスと時間デバウンスでチャタリングを防ぐ。
 *
 * - MOVING → STOPPED: 速度が [stopThresholdMps] を下回り [stopDurationMs] 継続で停車確定。
 *   短い停止（一時停止の揺らぎ・GPS ノイズ）では確定しない。
 * - STOPPED → MOVING: 速度が [moveThresholdMps]（停車閾値 + ヒステリシス幅）を超えた瞬間に走行確定。
 *   発進を速やかに検知し、ノロノロ走行での誤停車を防ぐ。
 *
 * スレッドセーフではない。単一のコルーチンから駆動すること。
 */
class MotionDetector(
    var stopThresholdMps: Float,
    var moveThresholdMps: Float,
    var stopDurationMs: Long,
) {
    var state: MotionState = MotionState.UNKNOWN
        private set

    private var stopCandidateSinceMs: Long = 0L

    fun reset() {
        state = MotionState.UNKNOWN
        stopCandidateSinceMs = 0L
    }

    /**
     * 1 サンプルを入力。状態が変化した場合のみ新しい状態を返し、それ以外は null。
     * [hasSpeed] = false（速度未計測）のサンプルは無視する。
     */
    fun onSample(speedMps: Float, hasSpeed: Boolean, nowMs: Long): MotionState? {
        if (!hasSpeed) return null

        return when (state) {
            MotionState.UNKNOWN -> {
                if (speedMps >= moveThresholdMps) {
                    transitionTo(MotionState.MOVING, nowMs)
                } else if (speedMps <= stopThresholdMps) {
                    if (stopCandidateSinceMs == 0L) stopCandidateSinceMs = nowMs
                    if (nowMs - stopCandidateSinceMs >= stopDurationMs) {
                        transitionTo(MotionState.STOPPED, nowMs)
                    } else null
                } else null
            }

            MotionState.MOVING -> {
                if (speedMps <= stopThresholdMps) {
                    if (stopCandidateSinceMs == 0L) stopCandidateSinceMs = nowMs
                    if (nowMs - stopCandidateSinceMs >= stopDurationMs) {
                        transitionTo(MotionState.STOPPED, nowMs)
                    } else null
                } else {
                    stopCandidateSinceMs = 0L
                    null
                }
            }

            MotionState.STOPPED -> {
                if (speedMps >= moveThresholdMps) {
                    transitionTo(MotionState.MOVING, nowMs)
                } else null
            }
        }
    }

    private fun transitionTo(next: MotionState, nowMs: Long): MotionState {
        state = next
        stopCandidateSinceMs = 0L
        return next
    }
}
