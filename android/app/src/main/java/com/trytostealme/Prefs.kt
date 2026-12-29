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
  private const val KEY_BACKUP_TREE = "backup_tree_uri"
  private const val KEY_BACKUP_NAME = "backup_folder_name"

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

  /** The SAF tree URI of the backup folder the user picked (e.g. a Google Drive folder). */
  fun getBackupTreeUri(ctx: Context): String? =
    prefs(ctx).getString(KEY_BACKUP_TREE, null)

  /** Human-readable name of the picked folder, for display. */
  fun getBackupFolderName(ctx: Context): String? =
    prefs(ctx).getString(KEY_BACKUP_NAME, null)

  fun setBackup(ctx: Context, treeUri: String, name: String?) {
    prefs(ctx).edit()
      .putString(KEY_BACKUP_TREE, treeUri)
      .putString(KEY_BACKUP_NAME, name ?: "Selected folder")
      .apply()
  }

  fun clearBackup(ctx: Context) {
    prefs(ctx).edit().remove(KEY_BACKUP_TREE).remove(KEY_BACKUP_NAME).apply()
  }

  fun isBackupConfigured(ctx: Context): Boolean = getBackupTreeUri(ctx) != null
}
