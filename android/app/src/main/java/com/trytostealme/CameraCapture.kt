package com.trytostealme

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Size
import androidx.core.content.ContextCompat
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Takes a single still from the FRONT or BACK camera using Camera2 + ImageReader with no
 * preview surface. There is no UI surface involved, but the capture is announced by the
 * visible foreground-service notification that CaptureService posts before calling this.
 *
 * Blocking: call from a background thread (CaptureService uses a worker thread). Only one
 * camera is opened at a time, so capture front and back in sequence, not in parallel.
 */
object CameraCapture {
  private const val TAG = "tts.Camera"
  private const val MAX_DIM = 1600

  fun hasPermission(ctx: Context): Boolean =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
      PackageManager.PERMISSION_GRANTED

  @SuppressLint("MissingPermission")
  fun capture(
    ctx: Context,
    output: File,
    facing: Int = CameraCharacteristics.LENS_FACING_FRONT,
    timeoutMs: Long = 12_000L,
  ): Boolean {
    if (!hasPermission(ctx)) {
      Log.w(TAG, "No camera permission")
      return false
    }

    val manager = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    val cameraId = cameraIdForFacing(manager, facing) ?: run {
      Log.w(TAG, "No camera found for facing=$facing")
      return false
    }

    val characteristics = manager.getCameraCharacteristics(cameraId)
    val size = pickSize(characteristics)

    val thread = HandlerThread("tts-camera").apply { start() }
    val handler = Handler(thread.looper)
    val done = CountDownLatch(1)
    var success = false

    val reader = ImageReader.newInstance(size.width, size.height, ImageFormat.JPEG, 1)
    reader.setOnImageAvailableListener({ r ->
      try {
        r.acquireLatestImage()?.use { image ->
          val buffer = image.planes[0].buffer
          val bytes = ByteArray(buffer.remaining())
          buffer.get(bytes)
          output.outputStream().use { it.write(bytes) }
          success = true
        }
      } catch (t: Throwable) {
        Log.w(TAG, "Writing image failed: ${t.message}")
      } finally {
        done.countDown()
      }
    }, handler)

    var cameraDevice: CameraDevice? = null
    try {
      manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
        override fun onOpened(device: CameraDevice) {
          cameraDevice = device
          try {
            device.createCaptureSession(
              listOf(reader.surface),
              object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                  try {
                    val req = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
                    req.addTarget(reader.surface)
                    req.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                    val sensorOrientation =
                      characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
                    req.set(CaptureRequest.JPEG_ORIENTATION, sensorOrientation)
                    session.capture(req.build(), null, handler)
                  } catch (t: Throwable) {
                    Log.w(TAG, "Capture request failed: ${t.message}")
                    done.countDown()
                  }
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                  Log.w(TAG, "Capture session config failed")
                  done.countDown()
                }
              },
              handler
            )
          } catch (t: Throwable) {
            Log.w(TAG, "createCaptureSession failed: ${t.message}")
            done.countDown()
          }
        }

        override fun onDisconnected(device: CameraDevice) {
          device.close()
          done.countDown()
        }

        override fun onError(device: CameraDevice, error: Int) {
          Log.w(TAG, "Camera error $error")
          device.close()
          done.countDown()
        }
      }, handler)

      done.await(timeoutMs, TimeUnit.MILLISECONDS)
    } catch (t: Throwable) {
      Log.w(TAG, "openCamera failed: ${t.message}")
    } finally {
      try { cameraDevice?.close() } catch (_: Throwable) {}
      try { reader.close() } catch (_: Throwable) {}
      thread.quitSafely()
    }

    return success
  }

  private fun cameraIdForFacing(manager: CameraManager, facing: Int): String? {
    for (id in manager.cameraIdList) {
      val f = manager.getCameraCharacteristics(id)
        .get(CameraCharacteristics.LENS_FACING)
      if (f == facing) return id
    }
    return null
  }

  private fun pickSize(characteristics: CameraCharacteristics): Size {
    val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
    val sizes = map?.getOutputSizes(ImageFormat.JPEG)?.toList().orEmpty()
    if (sizes.isEmpty()) return Size(640, 480)
    // Smallest size whose longest edge is still >= MAX_DIM, else the largest available.
    val capped = sizes.filter { maxOf(it.width, it.height) <= MAX_DIM }
    return capped.maxByOrNull { it.width.toLong() * it.height }
      ?: sizes.minByOrNull { it.width.toLong() * it.height }!!
  }
}
