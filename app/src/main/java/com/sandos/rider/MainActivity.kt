package com.sandos.rider

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.sandos.rider.ui.RiderRoot
import com.sandos.rider.ui.RiderViewModel

class MainActivity : ComponentActivity() {

    private val container by lazy { (application as SandosRiderApp).container }
    private val viewModel: RiderViewModel by viewModels { RiderViewModel.factory(container) }
    private var shortcutTarget by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        shortcutTarget = intent?.getStringExtra(EXTRA_SHORTCUT_TARGET)
        // Hold the splash until persisted language/theme are known, so the first frame is correct.
        splash.setKeepOnScreenCondition { !viewModel.state.value.settingsLoaded }
        enableEdgeToEdge()
        setContent {
            RiderRoot(
                viewModel = viewModel,
                container = container,
                shortcutTarget = shortcutTarget,
                onShortcutHandled = { shortcutTarget = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_SHORTCUT_TARGET)?.let { shortcutTarget = it }
    }

    companion object {
        const val EXTRA_SHORTCUT_TARGET = "com.sandos.rider.extra.SHORTCUT_TARGET"
    }
}
