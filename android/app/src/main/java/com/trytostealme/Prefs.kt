package com.trytostealme

import android.content.Context

/**
 * Small wrapper over SharedPreferences for the handful of settings this app keeps.
 * Everything here is local to the device.
 */
object Prefs {
  private const val FILE = "trytostealme_prefs"
  private const val KEY_THRESHOLD = "fail_threshold"
  private const val KEY_FAIL_COUNT = "fail_count"
  private const val KEY_ARMED = "armed"
  private const val KEY_DRIVE_ACCOUNT = "drive_account"
  private const val KEY_DRIVE_FOLDER = "drive_folder_id"

  const val DEFAULT_THRESHOLD = 3

  private fun prefs(ctx: Context) =
    ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

  fun getThreshold(ctx: Context): Int =
    prefs(ctx).getInt(KEY_THRESHOLD, DEFAULT_THRESHOLD)

  fun setThreshold(ctx: Context, value: Int) {
    prefs(ctx).edit().putInt(KEY_THRESHOLD, value.coerceAtLeast(1)).apply()
  }

  fun getFailCount(ctx: Context): Int =
    prefs(ctx).getInt(KEY_FAIL_COUNT, 0)

  fun setFailCount(ctx: Context, value: Int) {
    prefs(ctx).edit().putInt(KEY_FAIL_COUNT, value).apply()
  }

  fun resetFailCount(ctx: Context) = setFailCount(ctx, 0)

  /** Whether the user has armed capture-on-failed-unlock from the app UI. */
  fun isArmed(ctx: Context): Boolean =
    prefs(ctx).getBoolean(KEY_ARMED, true)

  fun setArmed(ctx: Context, armed: Boolean) {
    prefs(ctx).edit().putBoolean(KEY_ARMED, armed).apply()
  }

  /** The Google account email chosen for Drive backup, or null if not connected. */
  fun getDriveAccount(ctx: Context): String? =
    prefs(ctx).getString(KEY_DRIVE_ACCOUNT, null)

  fun setDriveAccount(ctx: Context, email: String?) {
    prefs(ctx).edit().apply {
      if (email == null) remove(KEY_DRIVE_ACCOUNT) else putString(KEY_DRIVE_ACCOUNT, email)
    }.apply()
  }

  /** Cached Drive folder id for the "tryToStealMe" folder in the user's Drive. */
  fun getDriveFolderId(ctx: Context): String? =
    prefs(ctx).getString(KEY_DRIVE_FOLDER, null)

  fun setDriveFolderId(ctx: Context, id: String?) {
    prefs(ctx).edit().apply {
      if (id == null) remove(KEY_DRIVE_FOLDER) else putString(KEY_DRIVE_FOLDER, id)
    }.apply()
  }

  fun isDriveConnected(ctx: Context): Boolean = getDriveAccount(ctx) != null
}
