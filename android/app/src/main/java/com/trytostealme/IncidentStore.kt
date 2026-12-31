package com.trytostealme

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Incidents are stored ONLY in the app's private internal storage
 * (filesDir/incidents/<id>/). Nothing is uploaded. The user reviews and deletes
 * them from inside the app.
 */
object IncidentStore {
  private const val DIR = "incidents"
  const val PHOTO = "photo.jpg"
  const val BACK_PHOTO = "back.jpg"
  const val META = "meta.json"

  fun root(ctx: Context): File =
    File(ctx.applicationContext.filesDir, DIR).apply { mkdirs() }

  fun newIncidentDir(ctx: Context): File {
    val id = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    return File(root(ctx), id).apply { mkdirs() }
  }

  fun writeMeta(dir: File, meta: JSONObject) {
    File(dir, META).writeText(meta.toString(2))
  }

  fun photoFile(dir: File): File = File(dir, PHOTO)

  fun backPhotoFile(dir: File): File = File(dir, BACK_PHOTO)

  /** Newest first. Each entry is the parsed meta.json plus resolved file paths. */
  fun list(ctx: Context): JSONArray {
    val out = JSONArray()
    val dirs = root(ctx).listFiles { f -> f.isDirectory }?.sortedByDescending { it.name } ?: emptyList()
    for (d in dirs) {
      val metaFile = File(d, META)
      val meta = if (metaFile.exists()) {
        runCatching { JSONObject(metaFile.readText()) }.getOrDefault(JSONObject())
      } else JSONObject()
      meta.put("id", d.name)
      val photo = File(d, PHOTO)
      meta.put("photoPath", if (photo.exists()) photo.absolutePath else JSONObject.NULL)
      val back = File(d, BACK_PHOTO)
      meta.put("backPhotoPath", if (back.exists()) back.absolutePath else JSONObject.NULL)
      out.put(meta)
    }
    return out
  }

  fun delete(ctx: Context, id: String): Boolean {
    val safe = id.substringAfterLast('/').substringAfterLast('\\')
    val dir = File(root(ctx), safe)
    if (!dir.exists()) return false
    return dir.deleteRecursively()
  }

  fun deleteAll(ctx: Context) {
    root(ctx).deleteRecursively()
  }
}
