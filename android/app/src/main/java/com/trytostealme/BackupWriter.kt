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
  const val APP_FOLDER = "tryToStealMe"

  data class Result(val saved: Boolean, val error: String?)

  /**
   * Finds or creates the "tryToStealMe" folder inside the location the user granted, so the
   * user never has to make it by hand. Returns null if the grant is unusable.
   */
  fun ensureAppFolder(ctx: Context, treeUri: Uri): DocumentFile? {
    val tree = DocumentFile.fromTreeUri(ctx, treeUri) ?: return null
    if (!tree.canWrite()) return null
    return tree.findFile(APP_FOLDER)?.takeIf { it.isDirectory }
      ?: tree.createDirectory(APP_FOLDER)
  }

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

    val appFolder = ensureAppFolder(ctx, treeUri)
    if (appFolder == null) {
      return Result(false, "folder_unwritable")
    }

    return try {
      // One subfolder per incident, named by date & time (reuse it on a retry).
      val subName = folderNameFor(dir.name)
      val sub = appFolder.findFile(subName)?.takeIf { it.isDirectory }
        ?: appFolder.createDirectory(subName)
      if (sub == null) {
        Log.w(TAG, "Could not create incident subfolder")
        return Result(false, "subfolder_failed")
      }

      var ok = true
      val photo = IncidentStore.photoFile(dir)
      if (photo.exists()) {
        ok = copy(ctx, sub, "photo.jpg", "image/jpeg", photo.readBytes()) && ok
      }
      val back = IncidentStore.backPhotoFile(dir)
      if (back.exists()) {
        ok = copy(ctx, sub, "back.jpg", "image/jpeg", back.readBytes()) && ok
      }
      val metaFile = File(dir, IncidentStore.META)
      if (metaFile.exists()) {
        ok = copy(ctx, sub, "meta.json", "application/json", metaFile.readBytes()) && ok
      }
      if (ok) Result(true, null) else Result(false, "write_failed")
    } catch (t: Throwable) {
      Log.w(TAG, "Backup failed: ${t.message}")
      Result(false, t.message ?: "write_failed")
    }
  }

  /**
   * Turns an incident id ("yyyyMMdd_HHmmss") into a readable, filesystem-safe folder name
   * ("yyyy-MM-dd_HH-mm-ss"). Falls back to the raw id if it isn't in the expected shape.
   */
  private fun folderNameFor(id: String): String {
    val m = Regex("""(\d{4})(\d{2})(\d{2})_(\d{2})(\d{2})(\d{2})""").matchEntire(id)
      ?: return id
    val (y, mo, d, h, mi, s) = m.destructured
    return "$y-$mo-$d" + "_" + "$h-$mi-$s"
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
