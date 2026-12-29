package com.trytostealme

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import java.io.File

/**
 * Copies an incident (photo + meta.json) into a folder the user picked with the Android
 * folder picker (Storage Access Framework) — typically a Google Drive folder, using the
 * Drive account already on the phone. No OAuth, no network code of our own: Android/Drive
 * handle the sync.
 *
 * Runs on a background thread (the capture service worker thread). The folder permission is
 * persisted, so this works while the phone is locked and across reboots.
 */
object BackupWriter {
  private const val TAG = "tts.Backup"

  data class Result(val saved: Boolean, val error: String?)

  fun write(ctx: Context, dir: File): Result {
    val treeUriStr = Prefs.getBackupTreeUri(ctx) ?: return Result(false, "not_configured")
    val treeUri = Uri.parse(treeUriStr)

    // Make sure we still hold the persisted permission to that folder.
    val held = ctx.contentResolver.persistedUriPermissions.any {
      it.uri == treeUri && it.isWritePermission
    }
    if (!held) {
      Log.w(TAG, "Lost permission to backup folder")
      return Result(false, "permission_lost")
    }

    val folder = DocumentFile.fromTreeUri(ctx, treeUri)
    if (folder == null || !folder.canWrite()) {
      return Result(false, "folder_unwritable")
    }

    return try {
      var ok = true
      val photo = IncidentStore.photoFile(dir)
      if (photo.exists()) {
        ok = copy(ctx, folder, "${dir.name}_photo.jpg", "image/jpeg", photo.readBytes()) && ok
      }
      val metaFile = File(dir, IncidentStore.META)
      if (metaFile.exists()) {
        ok = copy(ctx, folder, "${dir.name}_meta.json", "application/json", metaFile.readBytes()) && ok
      }
      if (ok) Result(true, null) else Result(false, "write_failed")
    } catch (t: Throwable) {
      Log.w(TAG, "Backup failed: ${t.message}")
      Result(false, t.message ?: "write_failed")
    }
  }

  private fun copy(
    ctx: Context,
    folder: DocumentFile,
    name: String,
    mime: String,
    bytes: ByteArray,
  ): Boolean {
    val existing = folder.findFile(name)
    existing?.delete()
    val doc = folder.createFile(mime, name)
    if (doc == null) {
      Log.w(TAG, "Could not create $name in backup folder")
      return false
    }
    return try {
      ctx.contentResolver.openOutputStream(doc.uri)?.use { it.write(bytes) }
      true
    } catch (t: Throwable) {
      Log.w(TAG, "Writing $name failed: ${t.message}")
      false
    }
  }
}
