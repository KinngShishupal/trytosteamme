package com.trytostealme

import android.accounts.Account
import android.content.Context
import android.util.Log
import com.google.android.gms.auth.GoogleAuthUtil
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

/**
 * Automatic backup to the user's Google Drive via the Drive REST API.
 *
 * Needs a Google account connected once (see SecurityModule.connectDrive). With that,
 * every incident is copied to Drive with ZERO folder-picking: the app finds (or creates)
 * a single "tryToStealMe" folder, makes a dated sub-folder for the incident, and uploads
 * photo.jpg + meta.json into it. Uses the drive.file scope, so the app can only see the
 * files it creates — not the rest of the user's Drive.
 */
object DriveUploader {
  private const val TAG = "DriveUploader"
  const val APP_FOLDER = "tryToStealMe"
  private const val SCOPE = "oauth2:https://www.googleapis.com/auth/drive.file"
  private const val FOLDER_MIME = "application/vnd.google-apps.folder"

  data class Result(val saved: Boolean, val error: String?)

  fun upload(ctx: Context, dir: File): Result {
    val email = Prefs.getDriveAccount(ctx)
      ?: return Result(false, "Google Drive is not connected")
    return try {
      val token = GoogleAuthUtil.getToken(ctx, Account(email, "com.google"), SCOPE)
      val rootId = ensureRootFolder(ctx, token)
      val subId = createFolder(token, dir.name, rootId)

      val photo = File(dir, "photo.jpg")
      val back = File(dir, "back.jpg")
      val meta = File(dir, "meta.json")
      if (photo.exists()) {
        uploadFile(token, subId, "photo.jpg", photo.readBytes(), "image/jpeg")
      }
      if (back.exists()) {
        uploadFile(token, subId, "back.jpg", back.readBytes(), "image/jpeg")
      }
      if (meta.exists()) {
        uploadFile(token, subId, "meta.json", meta.readBytes(), "application/json")
      }
      Result(true, null)
    } catch (t: Throwable) {
      Log.w(TAG, "Drive upload failed", t)
      Result(false, t.message ?: t.javaClass.simpleName)
    }
  }

  /** Find the existing tryToStealMe folder (cached id first), else create it. */
  private fun ensureRootFolder(ctx: Context, token: String): String {
    Prefs.getDriveFolderId(ctx)?.let { cached ->
      if (folderExists(token, cached)) return cached
    }
    val found = findFolder(token, APP_FOLDER)
    val id = found ?: createFolder(token, APP_FOLDER, null)
    Prefs.setDriveFolderId(ctx, id)
    return id
  }

  private fun folderExists(token: String, id: String): Boolean {
    val url = URL("https://www.googleapis.com/drive/v3/files/$id?fields=id,trashed")
    val conn = open(url, "GET", token)
    return try {
      if (conn.responseCode != 200) {
        false
      } else {
        val obj = JSONObject(conn.inputStream.bufferedReader().readText())
        !obj.optBoolean("trashed", false)
      }
    } catch (t: Throwable) {
      false
    } finally {
      conn.disconnect()
    }
  }

  private fun findFolder(token: String, name: String): String? {
    val q = "name='${name.replace("'", "\\'")}' and mimeType='$FOLDER_MIME' and trashed=false"
    val url = URL(
      "https://www.googleapis.com/drive/v3/files?spaces=drive&fields=files(id)&q=" +
        URLEncoder.encode(q, "UTF-8"),
    )
    val conn = open(url, "GET", token)
    return try {
      if (conn.responseCode != 200) {
        null
      } else {
        val files = JSONObject(conn.inputStream.bufferedReader().readText())
          .optJSONArray("files")
        if (files != null && files.length() > 0) files.getJSONObject(0).getString("id") else null
      }
    } finally {
      conn.disconnect()
    }
  }

  private fun createFolder(token: String, name: String, parentId: String?): String {
    val meta = JSONObject().put("name", name).put("mimeType", FOLDER_MIME)
    if (parentId != null) {
      meta.put("parents", org.json.JSONArray().put(parentId))
    }
    val url = URL("https://www.googleapis.com/drive/v3/files?fields=id")
    val conn = open(url, "POST", token)
    conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
    conn.doOutput = true
    conn.outputStream.use { it.write(meta.toString().toByteArray()) }
    return readId(conn, "Could not create Drive folder")
  }

  private fun uploadFile(
    token: String,
    parentId: String,
    name: String,
    bytes: ByteArray,
    mime: String,
  ) {
    val boundary = "ttsm" + System.nanoTime()
    val meta = JSONObject().put("name", name)
      .put("parents", org.json.JSONArray().put(parentId))
    val head = ("--$boundary\r\n" +
      "Content-Type: application/json; charset=UTF-8\r\n\r\n" +
      meta.toString() + "\r\n" +
      "--$boundary\r\n" +
      "Content-Type: $mime\r\n\r\n").toByteArray()
    val tail = "\r\n--$boundary--\r\n".toByteArray()

    val url = URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id")
    val conn = open(url, "POST", token)
    conn.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
    conn.doOutput = true
    conn.outputStream.use { out ->
      out.write(head)
      out.write(bytes)
      out.write(tail)
    }
    readId(conn, "Could not upload $name to Drive")
  }

  private fun open(url: URL, method: String, token: String): HttpURLConnection {
    val conn = url.openConnection() as HttpURLConnection
    conn.requestMethod = method
    conn.connectTimeout = 30000
    conn.readTimeout = 60000
    conn.setRequestProperty("Authorization", "Bearer $token")
    return conn
  }

  private fun readId(conn: HttpURLConnection, errPrefix: String): String {
    try {
      val code = conn.responseCode
      if (code !in 200..299) {
        val body = (conn.errorStream ?: conn.inputStream)?.bufferedReader()?.readText().orEmpty()
        throw RuntimeException("$errPrefix (HTTP $code) $body")
      }
      val obj = JSONObject(conn.inputStream.bufferedReader().readText())
      return if (obj.has("id")) obj.getString("id") else throw RuntimeException(errPrefix)
    } finally {
      conn.disconnect()
    }
  }
}
