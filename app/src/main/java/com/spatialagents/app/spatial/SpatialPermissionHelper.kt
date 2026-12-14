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
 * Runtime permission state tracker for `com.picovr.permission.SPATIAL_DATA` required by
 * PICO OS 6.3 `PlaneTrackingManager` and `WorldTrackingManager` in Full Space MR Mode.
 */
object SpatialPermissionHelper {
    const val PERMISSION_SPATIAL_DATA = "com.picovr.permission.SPATIAL_DATA"
    const val REQUEST_CODE_SPATIAL_DATA = 6301

    private val _granted = MutableStateFlow(false)
    val granted: StateFlow<Boolean> = _granted.asStateFlow()

    @Volatile
    private var hostActivityRef: WeakReference<Activity>? = null

    fun bindActivity(activity: Activity) {
        hostActivityRef = WeakReference(activity)
        refresh(activity)
    }

    fun refresh(context: Context): Boolean {
        val isGranted = ContextCompat.checkSelfPermission(
            context,
            PERMISSION_SPATIAL_DATA,
        ) == PackageManager.PERMISSION_GRANTED
        _granted.value = isGranted
        return isGranted
    }

    fun requestPermission(context: Context? = null): Boolean {
        val activity = (context as? Activity) ?: hostActivityRef?.get() ?: return false
        if (refresh(activity)) return true
        ActivityCompat.requestPermissions(
            activity,
            arrayOf(PERMISSION_SPATIAL_DATA),
            REQUEST_CODE_SPATIAL_DATA,
        )
        return false
    }

    fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        if (requestCode != REQUEST_CODE_SPATIAL_DATA) return
        val idx = permissions.indexOf(PERMISSION_SPATIAL_DATA)
        if (idx >= 0 && idx < grantResults.size) {
            _granted.value = grantResults[idx] == PackageManager.PERMISSION_GRANTED
        }
    }
}
