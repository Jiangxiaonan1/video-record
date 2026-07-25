package com.videorecord.app.recorder

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class OutputTarget(
    val uri: Uri?,
    val filePath: String?,
    val pfd: ParcelFileDescriptor,
    val displayName: String
) {
    fun closeQuietly() {
        try {
            pfd.close()
        } catch (_: Throwable) {
        }
    }
}

object OutputFileHelper {
    fun create(context: Context): OutputTarget {
        val name = "REC_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_MOVIES + "/ScreenRecords"
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("无法创建 MediaStore 条目")
            val pfd = resolver.openFileDescriptor(uri, "w")
                ?: error("无法打开输出文件")
            OutputTarget(uri = uri, filePath = null, pfd = pfd, displayName = name)
        } else {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                "ScreenRecords"
            )
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, name)
            val pfd = ParcelFileDescriptor.open(
                file,
                ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_TRUNCATE
            )
            OutputTarget(uri = null, filePath = file.absolutePath, pfd = pfd, displayName = name)
        }
    }

    fun finalize(context: Context, target: OutputTarget, success: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && target.uri != null) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.IS_PENDING, 0)
                if (!success) {
                    // Still clear pending so user can see partial file, or delete on failure.
                }
            }
            try {
                if (success) {
                    context.contentResolver.update(target.uri, values, null, null)
                } else {
                    context.contentResolver.delete(target.uri, null, null)
                }
            } catch (_: Throwable) {
            }
        } else if (!success) {
            target.filePath?.let { File(it).delete() }
        }
        target.closeQuietly()
    }
}
