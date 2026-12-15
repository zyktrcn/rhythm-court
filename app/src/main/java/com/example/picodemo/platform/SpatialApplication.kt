package com.example.picodemo.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.example.picodemo.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
