package io.github.vincentmichael089.rssidepth

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import io.github.vincentmichael089.rssidepth.ui.CaptureViewModelFactory
import io.github.vincentmichael089.rssidepth.ui.capture.CaptureRoute
import io.github.vincentmichael089.rssidepth.ui.capture.CaptureViewModel
import io.github.vincentmichael089.rssidepth.ui.theme.GemasTheme

/** Hosts the Compose UI only. No logic lives here. */
class MainActivity : ComponentActivity() {
    private val demoHook get() = (application as RssiDepthApp).demoHook
    private val viewModel: CaptureViewModel by viewModels { CaptureViewModelFactory(this, demoHook) }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GemasTheme {
                CaptureRoute(viewModel, calculateWindowSizeClass(this).widthSizeClass, demoHook = demoHook)
            }
        }
    }
}
