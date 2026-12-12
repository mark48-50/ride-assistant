package com.example.rideassistant.media

import android.net.Uri

/** Local playback accepts only `content://` URIs from the system picker. */
object AudioUri {
    fun isAcceptedScheme(scheme: String?): Boolean = scheme.equals("content", ignoreCase = true)

    fun accepts(uri: Uri?): Boolean =
        uri != null && isAcceptedScheme(uri.scheme) && !uri.authority.isNullOrEmpty()
}
