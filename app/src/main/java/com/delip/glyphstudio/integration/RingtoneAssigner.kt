package com.delip.glyphstudio.integration

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Environment
import android.provider.ContactsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File

object RingtoneAssigner {

    fun exportToMediaStore(
        context: Context,
        sourceFile: File,
        displayName: String,
        asNotification: Boolean
    ): Result<Uri> = runCatching {
        val isOgg = sourceFile.extension.equals("ogg", ignoreCase = true)
        val mime = if (isOgg) "audio/ogg" else "audio/wav"
        val cleanName = displayName.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().ifBlank { "GlyphTrack" }
        val fileName = "$cleanName.${sourceFile.extension.lowercase()}"
        val relPath = if (asNotification) {
            Environment.DIRECTORY_NOTIFICATIONS
        } else {
            "${Environment.DIRECTORY_RINGTONES}/Compositions"
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            put(MediaStore.Audio.Media.TITLE, cleanName)
            put(MediaStore.Audio.Media.IS_RINGTONE, if (!asNotification) 1 else 0)
            put(MediaStore.Audio.Media.IS_NOTIFICATION, if (asNotification) 1 else 0)
            put(MediaStore.Audio.Media.IS_ALARM, 0)
            put(MediaStore.Audio.Media.IS_MUSIC, 0)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Could not create MediaStore entry")

        resolver.openOutputStream(uri)?.use { out ->
            sourceFile.inputStream().use { inp -> inp.copyTo(out) }
        } ?: error("Could not open MediaStore stream")

        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        uri
    }

    fun setAsDefault(context: Context, uri: Uri, asNotification: Boolean): Result<Unit> = runCatching {
        val type = if (asNotification) RingtoneManager.TYPE_NOTIFICATION else RingtoneManager.TYPE_RINGTONE
        RingtoneManager.setActualDefaultRingtoneUri(context, type, uri)
    }

    fun assignToContact(context: Context, contactUri: Uri, ringtoneUri: Uri): Result<String> = runCatching {
        val name = context.contentResolver.query(
            contactUri,
            arrayOf(ContactsContract.Contacts.DISPLAY_NAME),
            null, null, null
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "Contact"

        val values = ContentValues().apply {
            put(ContactsContract.Contacts.CUSTOM_RINGTONE, ringtoneUri.toString())
        }
        val rows = context.contentResolver.update(contactUri, values, null, null)
        if (rows <= 0) error("Failed to update contact ringtone")
        name
    }

    fun shareFile(context: Context, file: File, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val mime = if (file.extension.equals("ogg", ignoreCase = true)) "audio/ogg" else "audio/wav"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share $title"))
    }
}
