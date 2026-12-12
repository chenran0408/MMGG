package com.leaf.hyperdragshare.gestures.xposed

import com.leaf.hyperdragshare.codex.saveGestureBooleanSetting
import com.leaf.hyperdragshare.gestures.config.ConfigContract as C
import com.leaf.hyperdragshare.gestures.config.ConfigProvider
import com.leaf.hyperdragshare.gestures.config.ConfigStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class GestureSettingsProviderTest {
    private val context = RuntimeEnvironment.getApplication()
    private val store = ConfigStore(context)
    private val prefs = store.preferences()
    private val provider = Robolectric.setupContentProvider(ConfigProvider::class.java, C.URI.authority!!)

    @Test fun oldHiddenButtonCanBeRestored() {
        val key = C.KEY_HIDE_SYSTEM_RECENTS_CLEAR
        assertFalse(C.DEFAULT_HIDE_SYSTEM_RECENTS_CLEAR)
        prefs.edit().putBoolean(key, true).apply()
        assertTrue(GestureConfig.from(provider.call("get", null, null)).hideSystemRecentsClear)
        saveGestureBooleanSetting(context, store, key, false)
        val bundle = provider.call("get", null, null)!!
        assertFalse(bundle.getBoolean(key, true))
        assertFalse(GestureConfig.from(bundle).hideSystemRecentsClear)
    }

    @Test fun explicitCornerKeysIndependentlyOverrideLegacyValues() {
        fun checkValues(speed: Int, haptic: Boolean) {
            val bundle = provider.call("get", null, null)!!
            val host = GestureConfig.from(bundle)
            assertEquals(speed, ConfigStore.bottomAnimationSpeed(prefs))
            assertEquals(haptic, ConfigStore.bottomTriggerHaptic(prefs))
            assertEquals(speed, bundle.getInt(C.KEY_BOTTOM_ANIMATION_SPEED))
            assertEquals(haptic, bundle.getBoolean(C.KEY_BOTTOM_TRIGGER_HAPTIC))
            assertEquals(speed, host.bottomAnimationSpeed)
            assertEquals(haptic, host.bottomTriggerHaptic)
        }
        checkValues(75, true)
        prefs.edit().putInt(C.KEY_FAN_ANIMATION_SPEED, 140).putBoolean(C.KEY_HAPTIC, false).apply()
        for (speed in listOf(null, 95)) for (haptic in listOf(null, true)) {
            prefs.edit().apply {
                if (speed == null) remove(C.KEY_BOTTOM_ANIMATION_SPEED) else putInt(C.KEY_BOTTOM_ANIMATION_SPEED, speed)
                if (haptic == null) remove(C.KEY_BOTTOM_TRIGGER_HAPTIC) else putBoolean(C.KEY_BOTTOM_TRIGGER_HAPTIC, haptic)
            }.apply()
            checkValues(speed ?: 140, haptic ?: false)
        }
    }
}
