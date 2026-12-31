package com.trytostealme

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraCharacteristics
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject

/**
 * Runs ONE capture cycle (front photo + one location fix), writes it to a local incident
 * folder, and stops. It is a foreground service with a deliberately visible, high-importance
 * notification: this app never captures silently.
 *
 * No network access — nothing here uploads anything.
 */
class CaptureService : Service() {

  companion object {
    private const val TAG = "tts.CaptureService"
    private const val CHANNEL_ID = "tts_capture"
    private const val ONGOING_ID = 42
    private const val DONE_ID = 43
    private const val EXTRA_REASON = "reason"

    fun start(ctx: Context, reason: String) {
      val intent = Intent(ctx.applicationContext, CaptureService::class.java)
        .putExtra(EXTRA_REASON, reason)
      ContextCompat.startForegroundService(ctx.applicationContext, intent)
    }
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val reason = intent?.getStringExtra(EXTRA_REASON) ?: "Failed unlock"
    ensureChannel()

    val notification = buildOngoing()
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        startForeground(
          ONGOING_ID,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        )
      } else {
        startForeground(ONGOING_ID, notification)
      }
    } catch (t: Throwable) {
      // Android 12+ can refuse a background-started FGS (see README limitations).
      Log.w(TAG, "startForeground refused: ${t.message}")
      stopSelf()
      return START_NOT_STICKY
    }

    Thread({ runCycle(reason) }, "tts-capture-cycle").start()
    return START_NOT_STICKY
  }

  private fun runCycle(reason: String) {
    val dir = IncidentStore.newIncidentDir(this)
    val meta = JSONObject()
    val now = System.currentTimeMillis()
    meta.put("timestampMs", now)
    meta.put("timeIso", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.US).format(java.util.Date(now)))
    meta.put("reason", reason)

    // 1) Photos — front first, then back (one camera opens at a time).
    val photo = IncidentStore.photoFile(dir)
    val gotPhoto = try {
      CameraCapture.capture(this, photo, CameraCharacteristics.LENS_FACING_FRONT)
    } catch (t: Throwable) {
      Log.w(TAG, "Front camera failed: ${t.message}"); false
    }
    meta.put("photo", gotPhoto)

    val back = IncidentStore.backPhotoFile(dir)
    val gotBack = try {
      CameraCapture.capture(this, back, CameraCharacteristics.LENS_FACING_BACK)
    } catch (t: Throwable) {
      Log.w(TAG, "Back camera failed: ${t.message}"); false
    }
    meta.put("backPhoto", gotBack)

    // 2) Location
    try {
      val loc = LocationHelper.getOneShot(this)
      if (loc != null) {
        val l = JSONObject()
        l.put("lat", loc.latitude)
        l.put("lon", loc.longitude)
        l.put("accuracyM", loc.accuracy.toDouble())
        l.put("mapsLink", LocationHelper.mapsLink(loc.latitude, loc.longitude))
        meta.put("location", l)
      } else {
        meta.put("location", JSONObject.NULL)
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Location failed: ${t.message}")
      meta.put("location", JSONObject.NULL)
    }

    IncidentStore.writeMeta(dir, meta)
    Log.i(TAG, "Incident saved: ${dir.name} (front=$gotPhoto back=$gotBack)")

    // 3) Optional backup. Prefer automatic Google Drive (Drive API) if connected,
    //    otherwise fall back to a folder the user picked manually.
    var backedUp = false
    when {
      Prefs.isDriveConnected(this) -> {
        val result = DriveUploader.upload(this, dir)
        backedUp = result.saved
        meta.put("backedUp", result.saved)
        if (result.error != null) meta.put("backupError", result.error)
        IncidentStore.writeMeta(dir, meta)
        Log.i(TAG, "Drive backup: ${result.saved} (${result.error ?: "ok"})")
      }
      Prefs.isBackupConfigured(this) -> {
        val result = BackupWriter.write(this, dir)
        backedUp = result.saved
        meta.put("backedUp", result.saved)
        if (result.error != null) meta.put("backupError", result.error)
        IncidentStore.writeMeta(dir, meta) // record backup status locally
        Log.i(TAG, "Backup: ${result.saved} (${result.error ?: "ok"})")
      }
      else -> {
        meta.put("backedUp", false)
        IncidentStore.writeMeta(dir, meta)
      }
    }

    SecurityModule.emitIncident(dir.name)
    postDone(gotPhoto || gotBack, backedUp)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      stopForeground(STOP_FOREGROUND_REMOVE)
    } else {
      @Suppress("DEPRECATION") stopForeground(true)
    }
    stopSelf()
  }

  private fun ensureChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
        val ch = NotificationChannel(
          CHANNEL_ID,
          "Intruder capture",
          NotificationManager.IMPORTANCE_HIGH
        ).apply { description = "Shown whenever tryToStealMe takes an intruder photo" }
        mgr.createNotificationChannel(ch)
      }
    }
  }

  private fun buildOngoing(): Notification =
    NotificationCompat.Builder(this, CHANNEL_ID)
      .setContentTitle("Try to Steal Me — capturing")
      .setContentText("Taking an intruder photo and location after failed unlocks")
      .setSmallIcon(android.R.drawable.ic_menu_camera)
      .setOngoing(true)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_STATUS)
      .build()

  private fun postDone(gotPhoto: Boolean, backedUp: Boolean) {
    val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val base = if (gotPhoto) "Intruder photos + location saved"
    else "Incident logged (photos unavailable)"
    val backup = when {
      backedUp && Prefs.isDriveConnected(this) -> " · backed up to Google Drive"
      backedUp -> " · backed up to your folder"
      Prefs.isDriveConnected(this) || Prefs.isBackupConfigured(this) -> " · backup failed"
      else -> ""
    }
    val text = "$base$backup. Open the app to review."
    val n = NotificationCompat.Builder(this, CHANNEL_ID)
      .setContentTitle("Try to Steal Me — incident recorded")
      .setContentText(text)
      .setSmallIcon(android.R.drawable.ic_menu_report_image)
      .setAutoCancel(true)
      .setPriority(NotificationCompat.PRIORITY_DEFAULT)
      .build()
    mgr.notify(DONE_ID, n)
  }
}
