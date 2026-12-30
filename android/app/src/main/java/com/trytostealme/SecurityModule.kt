package com.trytostealme

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.documentfile.provider.DocumentFile
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.facebook.react.bridge.BaseActivityEventListener
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.modules.core.DeviceEventManagerModule
import java.lang.ref.WeakReference

/**
 * Bridge between JS and the native security pieces. Everything it does is local to the
 * device: toggle Device Admin, nudge the user through battery-optimisation and permission
 * settings, read/write the fail threshold, and list/delete locally stored incidents.
 */
class SecurityModule(private val reactContext: ReactApplicationContext) :
  ReactContextBaseJavaModule(reactContext) {

  companion object {
    const val NAME = "SecurityModule"
    const val EVENT_INCIDENT = "onIncident"
    private const val RC_PICK_TREE = 9100
    private const val RC_SIGN_IN = 9101
    private const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.file"

    private var ctxRef: WeakReference<ReactApplicationContext>? = null

    /** Called by CaptureService when an incident finishes, so JS can refresh. No-op if JS is not running. */
    fun emitIncident(id: String) {
      val ctx = ctxRef?.get() ?: return
      if (!ctx.hasActiveReactInstance()) return
      ctx.getJSModule(DeviceEventManagerModule.RCTDeviceEventEmitter::class.java)
        .emit(EVENT_INCIDENT, id)
    }
  }

  private var pendingFolderPromise: Promise? = null
  private var pendingDrivePromise: Promise? = null

  private val activityListener = object : BaseActivityEventListener() {
    override fun onActivityResult(
      activity: Activity?,
      requestCode: Int,
      resultCode: Int,
      data: Intent?,
    ) {
      when (requestCode) {
        RC_PICK_TREE -> onFolderPicked(resultCode, data)
        RC_SIGN_IN -> onDriveSignedIn(data)
      }
    }

    private fun onDriveSignedIn(data: Intent?) {
      val promise = pendingDrivePromise ?: return
      pendingDrivePromise = null
      try {
        val account = GoogleSignIn.getSignedInAccountFromIntent(data)
          .getResult(ApiException::class.java)
        val email = account.email
        Prefs.setDriveAccount(reactContext, email)
        promise.resolve(email)
      } catch (e: ApiException) {
        promise.reject(
          "drive_signin_failed",
          "Google sign-in failed (code ${e.statusCode}). " +
            "An Android OAuth client for this app's package and signing key must exist.",
          e,
        )
      } catch (t: Throwable) {
        promise.reject("drive_signin_failed", t)
      }
    }

    private fun onFolderPicked(resultCode: Int, data: Intent?) {
      val promise = pendingFolderPromise ?: return
      pendingFolderPromise = null
      val uri = data?.data
      if (resultCode != Activity.RESULT_OK || uri == null) {
        promise.resolve(null) // user cancelled
        return
      }
      try {
        // Persist read+write access so the capture service can write later, even after reboot.
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
          Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        reactContext.contentResolver.takePersistableUriPermission(uri, flags)
        val parentName = DocumentFile.fromTreeUri(reactContext, uri)?.name
        // Auto-create the tryToStealMe folder now, so the user never makes it by hand.
        val appFolder = BackupWriter.ensureAppFolder(reactContext, uri)
        if (appFolder == null) {
          promise.reject(
            "backup_unwritable",
            "Could not create a folder in that location. Pick somewhere you can write to.",
          )
          return
        }
        val display = if (parentName != null) {
          "${BackupWriter.APP_FOLDER} (in $parentName)"
        } else {
          BackupWriter.APP_FOLDER
        }
        Prefs.setBackup(reactContext, uri.toString(), display)
        promise.resolve(display)
      } catch (t: Throwable) {
        promise.reject("backup_pick_failed", t)
      }
    }
  }

  init {
    ctxRef = WeakReference(reactContext)
    reactContext.addActivityEventListener(activityListener)
  }

  override fun getName(): String = NAME

  // --- Backup folder (e.g. a Google Drive folder, via the folder picker) ------

  @ReactMethod
  fun isBackupConfigured(promise: Promise) =
    promise.resolve(Prefs.isBackupConfigured(reactContext))

  @ReactMethod
  fun getBackupFolder(promise: Promise) =
    promise.resolve(Prefs.getBackupFolderName(reactContext))

  @ReactMethod
  fun chooseBackupFolder(promise: Promise) {
    val activity = currentActivity
    if (activity == null) {
      promise.reject("no_activity", "App must be in the foreground to pick a folder")
      return
    }
    try {
      pendingFolderPromise = promise
      val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
        addFlags(
          Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        )
      }
      activity.startActivityForResult(intent, RC_PICK_TREE)
    } catch (t: Throwable) {
      pendingFolderPromise = null
      promise.reject("backup_pick_failed", t)
    }
  }

  @ReactMethod
  fun clearBackupFolder(promise: Promise) {
    try {
      Prefs.getBackupTreeUri(reactContext)?.let { uriStr ->
        runCatching {
          reactContext.contentResolver.releasePersistableUriPermission(
            Uri.parse(uriStr),
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
          )
        }
      }
      Prefs.clearBackup(reactContext)
      promise.resolve(true)
    } catch (t: Throwable) {
      promise.reject("backup_clear_failed", t)
    }
  }

  // --- Google Drive auto-backup (Drive API / OAuth) --------------------------

  @ReactMethod
  fun isDriveConnected(promise: Promise) =
    promise.resolve(Prefs.isDriveConnected(reactContext))

  @ReactMethod
  fun getDriveAccount(promise: Promise) =
    promise.resolve(Prefs.getDriveAccount(reactContext))

  /** Sign in with Google and remember the account for automatic Drive uploads. */
  @ReactMethod
  fun connectDrive(promise: Promise) {
    val activity = currentActivity
    if (activity == null) {
      promise.reject("no_activity", "App must be in the foreground to connect Drive")
      return
    }
    try {
      pendingDrivePromise = promise
      val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
        .requestEmail()
        .requestScopes(Scope(DRIVE_SCOPE))
        .build()
      val client = GoogleSignIn.getClient(activity, gso)
      activity.startActivityForResult(client.signInIntent, RC_SIGN_IN)
    } catch (t: Throwable) {
      pendingDrivePromise = null
      promise.reject("drive_connect_failed", t)
    }
  }

  @ReactMethod
  fun disconnectDrive(promise: Promise) {
    try {
      val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).build()
      GoogleSignIn.getClient(reactContext, gso).signOut()
      Prefs.clearDrive(reactContext)
      promise.resolve(true)
    } catch (t: Throwable) {
      promise.reject("drive_disconnect_failed", t)
    }
  }

  private fun dpm(): DevicePolicyManager =
    reactContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

  // --- Device Admin ---------------------------------------------------------

  @ReactMethod
  fun isAdminActive(promise: Promise) {
    promise.resolve(dpm().isAdminActive(AdminReceiver.componentName(reactContext)))
  }

  @ReactMethod
  fun requestAdmin(promise: Promise) {
    try {
      val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, AdminReceiver.componentName(reactContext))
        .putExtra(
          DevicePolicyManager.EXTRA_ADD_EXPLANATION,
          "tryToStealMe needs Device Admin to detect failed unlock attempts. It uses only the " +
            "watch-login policy and never locks or wipes your phone."
        )
      launch(intent)
      promise.resolve(true)
    } catch (t: Throwable) {
      promise.reject("admin_request_failed", t)
    }
  }

  @ReactMethod
  fun removeAdmin(promise: Promise) {
    try {
      dpm().removeActiveAdmin(AdminReceiver.componentName(reactContext))
      promise.resolve(true)
    } catch (t: Throwable) {
      promise.reject("admin_remove_failed", t)
    }
  }

  // --- Battery optimisation --------------------------------------------------

  @ReactMethod
  fun isIgnoringBatteryOptimizations(promise: Promise) {
    val pm = reactContext.getSystemService(Context.POWER_SERVICE) as PowerManager
    promise.resolve(pm.isIgnoringBatteryOptimizations(reactContext.packageName))
  }

  @ReactMethod
  fun requestIgnoreBatteryOptimizations(promise: Promise) {
    try {
      val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        .setData(Uri.parse("package:${reactContext.packageName}"))
      launch(intent)
      promise.resolve(true)
    } catch (t: Throwable) {
      // Fall back to the general list if the direct prompt is unavailable.
      try {
        launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        promise.resolve(true)
      } catch (t2: Throwable) {
        promise.reject("battery_request_failed", t2)
      }
    }
  }

  // --- Settings shortcuts ----------------------------------------------------

  @ReactMethod
  fun openAppSettings(promise: Promise) {
    try {
      launch(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
          .setData(Uri.parse("package:${reactContext.packageName}"))
      )
      promise.resolve(true)
    } catch (t: Throwable) {
      promise.reject("open_settings_failed", t)
    }
  }

  // --- Settings values -------------------------------------------------------

  @ReactMethod
  fun getThreshold(promise: Promise) = promise.resolve(Prefs.getThreshold(reactContext))

  @ReactMethod
  fun setThreshold(value: Int, promise: Promise) {
    Prefs.setThreshold(reactContext, value)
    promise.resolve(Prefs.getThreshold(reactContext))
  }

  @ReactMethod
  fun getFailCount(promise: Promise) = promise.resolve(Prefs.getFailCount(reactContext))

  @ReactMethod
  fun isArmed(promise: Promise) = promise.resolve(Prefs.isArmed(reactContext))

  @ReactMethod
  fun setArmed(armed: Boolean, promise: Promise) {
    Prefs.setArmed(reactContext, armed)
    promise.resolve(armed)
  }

  // --- Incidents (local only) ------------------------------------------------

  /** Returns a JSON string: array of incident meta objects, newest first. */
  @ReactMethod
  fun listIncidents(promise: Promise) {
    try {
      promise.resolve(IncidentStore.list(reactContext).toString())
    } catch (t: Throwable) {
      promise.reject("list_failed", t)
    }
  }

  @ReactMethod
  fun deleteIncident(id: String, promise: Promise) {
    promise.resolve(IncidentStore.delete(reactContext, id))
  }

  @ReactMethod
  fun deleteAllIncidents(promise: Promise) {
    IncidentStore.deleteAll(reactContext)
    promise.resolve(true)
  }

  /** Run a capture cycle now, for testing on a real device without failing unlocks. */
  @ReactMethod
  fun simulateIncident(promise: Promise) {
    try {
      CaptureService.start(reactContext, reason = "Manual test")
      promise.resolve(true)
    } catch (t: Throwable) {
      promise.reject("simulate_failed", t)
    }
  }

  // --- NativeEventEmitter plumbing ------------------------------------------

  @ReactMethod fun addListener(eventName: String) { /* required, no-op */ }

  @ReactMethod fun removeListeners(count: Int) { /* required, no-op */ }

  // --- helpers ---------------------------------------------------------------

  private fun launch(intent: Intent) {
    val activity = currentActivity
    if (activity != null) {
      activity.startActivity(intent)
    } else {
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      reactContext.startActivity(intent)
    }
  }
}
