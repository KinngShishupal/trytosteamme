package com.trytostealme

import android.os.Bundle
import android.util.Log
import com.facebook.react.ReactActivity
import com.facebook.react.ReactActivityDelegate
import com.facebook.react.defaults.DefaultNewArchitectureEntryPoint.fabricEnabled
import com.facebook.react.defaults.DefaultReactActivityDelegate
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability

class MainActivity : ReactActivity() {

  // Google Play In-App Updates. Only does anything when the app was installed
  // from Google Play AND a newer version is live on Play; a no-op otherwise.
  private val appUpdateManager: AppUpdateManager by lazy {
    AppUpdateManagerFactory.create(this)
  }

  // Fires while the app is in the foreground as a flexible update downloads.
  private val installListener = InstallStateUpdatedListener { state ->
    if (state.installStatus() == InstallStatus.DOWNLOADED) {
      // Update finished downloading: install it and restart the app.
      appUpdateManager.completeUpdate()
    }
  }

  /**
   * Returns the name of the main component registered from JavaScript. This is used to schedule
   * rendering of the component.
   */
  override fun getMainComponentName(): String = "tryToStealMe"

  /**
   * Returns the instance of the [ReactActivityDelegate]. We use [DefaultReactActivityDelegate]
   * which allows you to enable New Architecture with a single boolean flags [fabricEnabled]
   */
  override fun createReactActivityDelegate(): ReactActivityDelegate =
      DefaultReactActivityDelegate(this, mainComponentName, fabricEnabled)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    checkForAppUpdate()
  }

  private fun checkForAppUpdate() {
    appUpdateManager.appUpdateInfo
      .addOnSuccessListener { info ->
        val updateAvailable =
          info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE
        if (updateAvailable && info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)) {
          try {
            appUpdateManager.registerListener(installListener)
            // Shows Google Play's "Update available" prompt. The user can accept
            // or decline; if accepted it downloads in the background.
            appUpdateManager.startUpdateFlowForResult(
              info,
              AppUpdateType.FLEXIBLE,
              this,
              UPDATE_REQUEST_CODE
            )
          } catch (e: Exception) {
            Log.w(TAG, "Could not start in-app update flow", e)
          }
        }
      }
      .addOnFailureListener { e ->
        Log.w(TAG, "In-app update check failed", e)
      }
  }

  override fun onResume() {
    super.onResume()
    // If a flexible update finished downloading while the app was in the
    // background, prompt to install it now.
    appUpdateManager.appUpdateInfo.addOnSuccessListener { info ->
      if (info.installStatus() == InstallStatus.DOWNLOADED) {
        appUpdateManager.completeUpdate()
      }
    }
  }

  override fun onDestroy() {
    super.onDestroy()
    try {
      appUpdateManager.unregisterListener(installListener)
    } catch (_: Exception) {
    }
  }

  companion object {
    private const val TAG = "MainActivity"
    private const val UPDATE_REQUEST_CODE = 17865
  }
}
