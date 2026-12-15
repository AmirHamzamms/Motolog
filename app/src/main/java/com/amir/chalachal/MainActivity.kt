package com.amir.chalachal

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        RemoteWork.schedule(this)
        setContent { AppTheme { App() } }
    }

    override fun onResume() {
        super.onResume()
        if (Prefs.enabled(this)) TrackingService.start(this)
        Thread {
            Remote.refresh(applicationContext)
            Geo.fillMissing(applicationContext)
        }.start()
    }
}
