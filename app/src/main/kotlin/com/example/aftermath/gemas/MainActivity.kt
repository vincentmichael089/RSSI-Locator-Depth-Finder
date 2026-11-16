package com.example.aftermath.gemas

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import com.example.aftermath.gemas.ui.CaptureViewModelFactory
import com.example.aftermath.gemas.ui.capture.CaptureRoute
import com.example.aftermath.gemas.ui.capture.CaptureViewModel
import com.example.aftermath.gemas.ui.theme.GemasTheme

/** Hosts the Compose UI only. No logic lives here. */
class MainActivity : ComponentActivity() {
    private val viewModel: CaptureViewModel by viewModels { CaptureViewModelFactory(this) }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GemasTheme {
                CaptureRoute(viewModel, calculateWindowSizeClass(this).widthSizeClass)
            }
        }
    }
}
