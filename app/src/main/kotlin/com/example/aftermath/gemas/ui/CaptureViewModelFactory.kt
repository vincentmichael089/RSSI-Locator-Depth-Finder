package com.example.aftermath.gemas.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.aftermath.gemas.platform.AndroidBluetoothScanner
import com.example.aftermath.gemas.platform.AndroidCompass
import com.example.aftermath.gemas.platform.AndroidLocationSource
import com.example.aftermath.gemas.platform.AndroidPairedDevices
import com.example.aftermath.gemas.ui.capture.CaptureViewModel

/** Manual constructor injection: the only place that wires Android implementations. */
class CaptureViewModelFactory(context: Context) : ViewModelProvider.Factory {
    private val appContext = context.applicationContext

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(CaptureViewModel::class.java)) { "unknown ViewModel" }
        val paired = AndroidPairedDevices(appContext)
        return CaptureViewModel(
            scanner = AndroidBluetoothScanner(appContext, paired),
            location = AndroidLocationSource(appContext),
            compass = AndroidCompass(appContext),
            pairedDevices = paired,
        ) as T
    }
}
