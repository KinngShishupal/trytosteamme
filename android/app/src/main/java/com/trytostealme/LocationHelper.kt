package com.trytostealme

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.TimeUnit

/** One fresh fix from the fused provider. Returns null if unavailable or timed out. */
object LocationHelper {
  private const val TAG = "tts.Location"

  fun hasPermission(ctx: Context): Boolean =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED ||
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED

  @SuppressLint("MissingPermission")
  fun getOneShot(ctx: Context, timeoutMs: Long = 15_000L): Location? {
    if (!hasPermission(ctx)) {
      Log.w(TAG, "No location permission")
      return null
    }
    return try {
      val client = LocationServices.getFusedLocationProviderClient(ctx.applicationContext)
      val cts = CancellationTokenSource()
      val req = CurrentLocationRequest.Builder()
        .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
        .setDurationMillis(timeoutMs)
        .build()
      val task = client.getCurrentLocation(req, cts.token)
      Tasks.await(task, timeoutMs, TimeUnit.MILLISECONDS)
    } catch (t: Throwable) {
      Log.w(TAG, "Location fix failed: ${t.message}")
      null
    }
  }

  fun mapsLink(lat: Double, lon: Double): String =
    "https://www.google.com/maps/search/?api=1&query=$lat,$lon"
}
