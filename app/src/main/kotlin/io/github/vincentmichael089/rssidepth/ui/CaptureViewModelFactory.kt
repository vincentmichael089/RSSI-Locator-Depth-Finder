package io.github.vincentmichael089.rssidepth.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import io.github.vincentmichael089.rssidepth.demo.DemoHook
import io.github.vincentmichael089.rssidepth.platform.AndroidBluetoothScanner
import io.github.vincentmichael089.rssidepth.platform.AndroidCompass
import io.github.vincentmichael089.rssidepth.platform.AndroidLocationSource
import io.github.vincentmichael089.rssidepth.platform.AndroidPairedDevices
import io.github.vincentmichael089.rssidepth.settings.SharedPreferencesSettingsStore
import io.github.vincentmichael089.rssidepth.ui.capture.CaptureViewModel

/** Manual constructor injection: the only place that wires Android implementations. */
class CaptureViewModelFactory(context: Context, private val demoHook: DemoHook) : ViewModelProvider.Factory {
    private val appContext = context.applicationContext

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(CaptureViewModel::class.java)) { "unknown ViewModel" }
        val paired = AndroidPairedDevices(appContext)
        val viewModel = CaptureViewModel(
            scanner = demoHook.scanner(AndroidBluetoothScanner(appContext, paired)),
            location = demoHook.location(AndroidLocationSource(appContext)),
            compass = AndroidCompass(appContext),
            pairedDevices = paired,
            settings = SharedPreferencesSettingsStore(
                appContext.getSharedPreferences(SharedPreferencesSettingsStore.FILE_NAME, Context.MODE_PRIVATE),
            ),
        )
        demoHook.attach(viewModel.state)
        return viewModel as T
    }
}
