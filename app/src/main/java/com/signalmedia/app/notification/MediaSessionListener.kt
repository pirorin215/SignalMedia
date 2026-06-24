package com.signalmedia.app.notification

import android.service.notification.NotificationListenerService

/**
 * 通知アクセス権のホルダー。ユーザーがこれを有効化すると
 * [android.media.session.MediaSessionManager]#getActiveSessions(component) が利用可能になる。
 *
 * 本体ロジックは Foreground Service 側で行うため、ここでは最小実装にとどめる。
 */
class MediaSessionListener : NotificationListenerService()
