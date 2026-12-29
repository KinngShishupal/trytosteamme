package com.trytostealme

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Device Admin receiver. With the <watch-login> policy declared in res/xml/device_admin.xml,
 * Android delivers onPasswordFailed() / onPasswordSucceeded() here.
 *
 * On each failed unlock we bump a counter; once it reaches the user-configured threshold we
 * kick off a single foreground capture cycle (photo + location) and reset the counter.
 */
class AdminReceiver : DeviceAdminReceiver() {

  companion object {
    private const val TAG = "tts.AdminReceiver"

    fun componentName(ctx: Context): ComponentName =
      ComponentName(ctx.applicationContext, AdminReceiver::class.java)
  }

  override fun onEnabled(context: Context, intent: Intent) {
    super.onEnabled(context, intent)
    Prefs.resetFailCount(context)
    Log.i(TAG, "Device admin enabled")
  }

  override fun onDisabled(context: Context, intent: Intent) {
    super.onDisabled(context, intent)
    Log.i(TAG, "Device admin disabled")
  }

  override fun onPasswordSucceeded(context: Context, intent: Intent) {
    super.onPasswordSucceeded(context, intent)
    // A correct unlock clears the streak of failures.
    Prefs.resetFailCount(context)
  }

  override fun onPasswordFailed(context: Context, intent: Intent) {
    super.onPasswordFailed(context, intent)

    if (!Prefs.isArmed(context)) {
      Log.i(TAG, "Failed unlock, but capture is disarmed; ignoring")
      return
    }

    val count = Prefs.getFailCount(context) + 1
    Prefs.setFailCount(context, count)
    val threshold = Prefs.getThreshold(context)
    Log.i(TAG, "Failed unlock #$count (threshold $threshold)")

    if (count >= threshold) {
      Prefs.resetFailCount(context)
      CaptureService.start(context, reason = "Failed unlock x$count")
    }
  }
}
