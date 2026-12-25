package com.castlite.phone.server

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.castlite.phone.cast.BrowseShare

/** CastLite updated itself: let the TV browse this phone again without opening the app. */
class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) BrowseShare.ensureRunning()
    }
}
