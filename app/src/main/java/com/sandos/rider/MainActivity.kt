package com.sandos.rider

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.sandos.rider.ui.RiderRoot
import com.sandos.rider.ui.RiderViewModel

class MainActivity : ComponentActivity() {

    private val container by lazy { (application as SandosRiderApp).container }
    private val viewModel: RiderViewModel by viewModels { RiderViewModel.factory(container) }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Hold the splash until persisted language/theme are known, so the first frame is correct.
        splash.setKeepOnScreenCondition { !viewModel.state.value.settingsLoaded }
        enableEdgeToEdge()
        setContent {
            RiderRoot(viewModel = viewModel, container = container)
        }
    }
}
