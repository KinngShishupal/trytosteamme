package com.trytostealme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Clears the consecutive-failure counter after a reboot, so a reboot can't carry a
 * partial streak across into a fresh boot. Device Admin itself survives reboot, so no
 * re-registration is needed here.
 */
class BootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
      Prefs.resetFailCount(context)
      Log.i("tts.BootReceiver", "Boot completed; fail counter reset")
    }
  }
}
