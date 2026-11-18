package io.github.vincentmichael089.rssidepth.ui.capture

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PermissionsTest {
    @Test
    fun captureNeedsOnlyLocationBeforeAndroid12() {
        assertThat(Permissions.forCapture(30)).containsExactly("android.permission.ACCESS_FINE_LOCATION")
    }

    @Test
    fun captureNeedsScanPermissionFromAndroid12() {
        assertThat(Permissions.forCapture(31)).containsExactly(
            "android.permission.ACCESS_FINE_LOCATION", "android.permission.BLUETOOTH_SCAN",
        )
    }

    @Test
    fun knownDevicesNeedConnectOnlyFromAndroid12() {
        assertThat(Permissions.forKnownDevices(30)).isEmpty()
        assertThat(Permissions.forKnownDevices(34)).containsExactly("android.permission.BLUETOOTH_CONNECT")
    }

    @Test
    fun captureNeverAsksForConnectOrBackgroundLocation() {
        assertThat(Permissions.forCapture(35)).containsNoneOf(
            "android.permission.BLUETOOTH_CONNECT", "android.permission.ACCESS_BACKGROUND_LOCATION",
        )
    }
}
