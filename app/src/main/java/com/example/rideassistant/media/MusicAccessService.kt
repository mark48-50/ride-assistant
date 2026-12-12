package com.example.rideassistant.media

import android.service.notification.NotificationListenerService

/**
 * Android only lets an app read the active media sessions if it holds an enabled notification
 * listener. This component exists to be that listener and nothing else. It deliberately
 * overrides nothing: it never receives, reads or stores the content of any notification.
 */
class MusicAccessService : NotificationListenerService()
