package io.github.vincentmichael089.rssidepth.settings

import com.google.common.truth.Truth.assertThat
import io.github.vincentmichael089.rssidepth.fakes.FakeSettingsStore
import org.junit.Test

class SettingsStoreTest {
    @Test
    fun savedSettingsComeBackOnTheNextLoad() {
        val store: SettingsStore = FakeSettingsStore()
        store.save(AppSettings(-55.0, 2.7))
        assertThat(store.load()).isEqualTo(AppSettings(-55.0, 2.7))
    }

    @Test
    fun inMemoryStoreStartsWithDefaults() {
        val store = InMemorySettingsStore()
        assertThat(store.load()).isEqualTo(AppSettings())
        store.save(AppSettings(-70.0, 3.0))
        assertThat(store.load().pathLossExponent).isEqualTo(3.0)
    }

    /** CLAUDE.md privacy: only the agreed settings are stored, never addresses or locations. */
    @Test
    fun settingsHoldOnlyPreferenceNumbers() {
        val fields = AppSettings::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }
        assertThat(fields.map { it.name }).containsExactly("txPower", "pathLossExponent")
    }
}
