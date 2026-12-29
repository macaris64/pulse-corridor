package com.lumgoo.pulsecorridor.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.lumgoo.pulsecorridor.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
