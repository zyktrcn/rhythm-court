package com.example.picodemo.platform

import androidx.activity.result.contract.ActivityResultContracts
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity

class LaunchActivity : SpatialLaunchActivity() {
    private var callback: ((Boolean) -> Unit)? = null
    private val request = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        callback?.invoke(it.values.all { allowed -> allowed })
        callback = null
    }

    internal fun askForHands(permissions: Array<String>, onResult: (Boolean) -> Unit) {
        if (callback != null) return
        callback = onResult
        request.launch(permissions)
    }
}
