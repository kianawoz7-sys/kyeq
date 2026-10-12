package dev.kyeq.poc.core.media

import android.service.notification.NotificationListenerService

/** Permission bridge only. Never reads or stores the user's unrelated notifications. */
class MediaAccessService : NotificationListenerService()
