package com.spatialagents.app

import android.os.Bundle
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity
import com.spatialagents.app.spatial.SpatialPermissionHelper

/**
 * Entry launcher activity for PICO OS 6.3 Shared Space Mixed Reality.
 * Renders the [DefaultWindowContainer] registered by [SpatialAgentsApplication] and handles
 * runtime microphone permission callbacks for voice-first agent orchestration.
 */
class MainActivity : SpatialLaunchActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SpatialPermissionHelper.bindActivity(this)
    }

    override fun onResume() {
        super.onResume()
        SpatialPermissionHelper.bindActivity(this)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        SpatialPermissionHelper.onRequestPermissionsResult(requestCode, permissions, grantResults)
    }
}
