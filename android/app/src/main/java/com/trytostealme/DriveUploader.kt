package com.trytostealme

import android.accounts.Account
import android.content.Context
import android.util.Log
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Uploads an incident (photo + meta.json) to the user's OWN Google Drive, into a
 * "tryToStealMe" folder, using the account the user connected in the app.
 *
 * Transparency: this only ever uploads to the signed-in account's Drive. There is no
 * other destination and no server in between. Runs on a background thread (the capture
 * service worker thread).
 */
object DriveUploader {
  private const val TAG = "tts.Drive"
  private const val SCOPE = "oauth2:https://www.googleapis.com/auth/drive.file"
  private const val FOLDER_NAME = "tryToStealMe"
  private const val FOLDER_MIME = "application/vnd.google-apps.folder"

  /** Result of an upload attempt, recorded into meta.json. */
  data class Result(val uploaded: Boolean, val error: String?)

  fun upload(ctx: Context, dir: File): Result {
    val email = Prefs.getDriveAccount(ctx) ?: return Result(false, "not_connected")
    val account = Account(email, "com.google")

    val token = try {
      GoogleAuthUtil.getToken(ctx, account, SCOPE)
    } catch (e: UserRecoverableAuthException) {
      Log.w(TAG, "Drive consent needed again: ${e.message}")
      return Result(false, "needs_reconsent")
    } catch (t: Throwable) {
      Log.w(TAG, "Token fetch failed: ${t.message}")
      return Result(false, "token_failed")
    }

    return try {
      val folderId = ensureFolder(ctx, token)
      val photo = IncidentStore.photoFile(dir)
      var ok = true
      if (photo.exists()) {
        ok = uploadFile(token, folderId, "${dir.name}_photo.jpg", "image/jpeg", photo.readBytes()) && ok
      }
      val metaFile = File(dir, IncidentStore.META)
      if (metaFile.exists()) {
        ok = uploadFile(token, folderId, "${dir.name}_meta.json", "application/json", metaFile.readBytes()) && ok
      }
      if (ok) Result(true, null) else Result(false, "upload_failed")
    } catch (t: Throwable) {
      Log.w(TAG, "Upload failed: ${t.message}")
      Result(false, (t.message ?: "upload_failed"))
    } finally {
      // Don't keep the token cached longer than needed.
      runCatching { GoogleAuthUtil.clearToken(ctx, token) }
    }
  }

  // --- folder ---------------------------------------------------------------

  private fun ensureFolder(ctx: Context, token: String): String? {
    Prefs.getDriveFolderId(ctx)?.let { return it }

    // Look for an existing folder with our name.
    val q = "name='$FOLDER_NAME' and mimeType='$FOLDER_MIME' and trashed=false"
    val listUrl = "https://www.googleapis.com/drive/v3/files?spaces=drive&fields=files(id,name)&q=" +
      URLEncoder.encode(q, "UTF-8")
    val listResp = httpGet(listUrl, token)
    if (listResp != null) {
      val files = JSONObject(listResp).optJSONArray("files")
      if (files != null && files.length() > 0) {
        val id = files.getJSONObject(0).getString("id")
        Prefs.setDriveFolderId(ctx, id)
        return id
      }
    }

    // Create it.
    val body = JSONObject().put("name", FOLDER_NAME).put("mimeType", FOLDER_MIME).toString()
    val createResp = httpPostJson("https://www.googleapis.com/drive/v3/files?fields=id", token, body)
    if (createResp != null) {
      val obj = JSONObject(createResp)
      val id = if (obj.has("id")) obj.getString("id") else null
      if (!id.isNullOrEmpty()) {
        Prefs.setDriveFolderId(ctx, id)
        return id
      }
    }
    return null // fall back to uploading into Drive root
  }

  // --- uploads --------------------------------------------------------------

  private fun uploadFile(
    token: String,
    folderId: String?,
    name: String,
    mime: String,
    bytes: ByteArray,
  ): Boolean {
    val boundary = "ttsb" + System.currentTimeMillis()
    val metaJson = JSONObject().put("name", name).apply {
      if (folderId != null) put("parents", org.json.JSONArray().put(folderId))
    }.toString()

    val url = URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id")
    val conn = url.openConnection() as HttpURLConnection
    return try {
      conn.requestMethod = "POST"
      conn.doOutput = true
      conn.connectTimeout = 30000
      conn.readTimeout = 60000
      conn.setRequestProperty("Authorization", "Bearer $token")
      conn.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")

      conn.outputStream.use { out ->
        out.write("--$boundary\r\n".toByteArray())
        out.write("Content-Type: application/json; charset=UTF-8\r\n\r\n".toByteArray())
        out.write(metaJson.toByteArray())
        out.write("\r\n--$boundary\r\n".toByteArray())
        out.write("Content-Type: $mime\r\n\r\n".toByteArray())
        out.write(bytes)
        out.write("\r\n--$boundary--\r\n".toByteArray())
      }
      val code = conn.responseCode
      if (code in 200..299) {
        true
      } else {
        Log.w(TAG, "Upload $name HTTP $code: ${conn.errorStream?.bufferedReader()?.readText()}")
        false
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Upload $name threw: ${t.message}")
      false
    } finally {
      conn.disconnect()
    }
  }

  private fun httpGet(urlStr: String, token: String): String? {
    val conn = (URL(urlStr).openConnection() as HttpURLConnection)
    return try {
      conn.requestMethod = "GET"
      conn.connectTimeout = 30000
      conn.readTimeout = 30000
      conn.setRequestProperty("Authorization", "Bearer $token")
      if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().readText() else null
    } catch (t: Throwable) {
      Log.w(TAG, "GET failed: ${t.message}"); null
    } finally {
      conn.disconnect()
    }
  }

  private fun httpPostJson(urlStr: String, token: String, body: String): String? {
    val conn = (URL(urlStr).openConnection() as HttpURLConnection)
    return try {
      conn.requestMethod = "POST"
      conn.doOutput = true
      conn.connectTimeout = 30000
      conn.readTimeout = 30000
      conn.setRequestProperty("Authorization", "Bearer $token")
      conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
      conn.outputStream.use { it.write(body.toByteArray()) }
      if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().readText() else null
    } catch (t: Throwable) {
      Log.w(TAG, "POST failed: ${t.message}"); null
    } finally {
      conn.disconnect()
    }
  }
}
