package com.spatialagents.app.spatial

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * Runtime permission state tracker for `RECORD_AUDIO` used by spatial voice orchestration.
 */
object SpatialPermissionHelper {
    const val PERMISSION_RECORD_AUDIO = android.Manifest.permission.RECORD_AUDIO
    const val REQUEST_CODE_RECORD_AUDIO = 6302

    private val _audioGranted = MutableStateFlow(false)
    val audioGranted: StateFlow<Boolean> = _audioGranted.asStateFlow()

    @Volatile
    private var hostActivityRef: WeakReference<Activity>? = null

    fun bindActivity(activity: Activity) {
        hostActivityRef = WeakReference(activity)
        refreshAudio(activity)
    }

    fun refreshAudio(context: Context): Boolean {
        val isGranted = ContextCompat.checkSelfPermission(
            context,
            PERMISSION_RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        _audioGranted.value = isGranted
        return isGranted
    }

    fun requestAudioPermission(context: Context? = null): Boolean {
        val activity = (context as? Activity) ?: hostActivityRef?.get() ?: return false
        if (refreshAudio(activity)) return true
        ActivityCompat.requestPermissions(
            activity,
            arrayOf(PERMISSION_RECORD_AUDIO),
            REQUEST_CODE_RECORD_AUDIO,
        )
        return false
    }

    fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        if (requestCode != REQUEST_CODE_RECORD_AUDIO) return
        val idx = permissions.indexOf(PERMISSION_RECORD_AUDIO)
        if (idx >= 0 && idx < grantResults.size) {
            _audioGranted.value = grantResults[idx] == PackageManager.PERMISSION_GRANTED
        }
    }
}
