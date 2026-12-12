package com.sandos.rider

import android.app.Application
import com.sandos.rider.di.AppContainer

/** Application entry point; owns the process-wide [AppContainer]. */
class SandosRiderApp : Application() {

    lateinit var container: AppContainer

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
