package com.signalmedia.app.media

import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import com.signalmedia.app.notification.MediaSessionListener

/**
 * MediaSessionManager 経由でアクティブなメディアセッションを取得・操作する。
 * 通知アクセス（NotificationListenerService の有効化）が必要。
 */
class MediaControllerManager(context: Context) {

    private val sessionManager: MediaSessionManager =
        context.getSystemService(MediaSessionManager::class.java)
    private val listenerComponent: ComponentName =
        ComponentName(context, MediaSessionListener::class.java)

    /** 通知アクセスが許可されているか。 */
    fun hasNotificationAccess(): Boolean = try {
        sessionManager.getActiveSessions(listenerComponent)
        true
    } catch (e: SecurityException) {
        false
    }

    /** 現在アクティブなメディアコントローラ一覧（権限なしなら空）。 */
    fun getActiveControllers(): List<MediaController> = try {
        sessionManager.getActiveSessions(listenerComponent)
    } catch (e: SecurityException) {
        emptyList()
    }

    /** 検出中の対象パッケージ一覧（設定UIの許可リスト選択用）。 */
    fun getActivePackages(): List<String> =
        getActiveControllers().map { it.packageName }.distinct()

    /**
     * 制御対象セッションを選定。
     * [allowedPackages] が空なら全セッション対象。それ以外は許可リスト内のみ。
     * 優先順位: 再生中 > 一時停止中 > その他。同一状態ならリスト先頭。
     */
    fun selectTarget(allowedPackages: Set<String>): MediaController? {
        val candidates = if (allowedPackages.isEmpty()) getActiveControllers()
                         else getActiveControllers().filter { it.packageName in allowedPackages }
        return candidates.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: candidates.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PAUSED }
            ?: candidates.firstOrNull()
    }

    /** 停車 → 再生。既に再生/バッファリング中なら送らない（反転防止）。 */
    fun playIfNotPlaying(controller: MediaController) {
        val state = controller.playbackState?.state
        if (state != PlaybackState.STATE_PLAYING &&
            state != PlaybackState.STATE_BUFFERING &&
            state != PlaybackState.STATE_CONNECTING
        ) {
            controller.transportControls.play()
        }
    }

    /** 走行 → 一時停止。再生中の場合のみ送る（反転防止）。 */
    fun pauseIfPlaying(controller: MediaController) {
        if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) {
            controller.transportControls.pause()
        }
    }

    /** 現在再生中の対象を全て一時停止し、停止したパッケージ名一覧を返す（走行移行時）。 */
    fun pauseAllPlaying(allowedPackages: Set<String>): List<String> {
        val paused = mutableListOf<String>()
        getActiveControllers().forEach { c ->
            val allowed = allowedPackages.isEmpty() || c.packageName in allowedPackages
            if (allowed && c.playbackState?.state == PlaybackState.STATE_PLAYING) {
                c.transportControls.pause()
                paused.add(c.packageName)
            }
        }
        return paused
    }
}
