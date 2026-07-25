package com.videorecord.app.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.videorecord.app.recorder.AudioSourceMode

object PermissionHelper {
    fun missingPermissions(context: Context, audioMode: AudioSourceMode): List<String> {
        val needed = mutableListOf<String>()
        if (audioMode.needsMicrophone) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed += Manifest.permission.RECORD_AUDIO
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed += Manifest.permission.POST_NOTIFICATIONS
            }
        }
        return needed
    }

    fun supportsInternalAudio(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
}
