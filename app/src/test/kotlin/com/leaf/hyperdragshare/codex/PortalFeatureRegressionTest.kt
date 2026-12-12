package com.leaf.hyperdragshare.codex

import android.os.Bundle
import android.app.Activity
import androidx.compose.ui.graphics.Color
import org.robolectric.Robolectric
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class PortalFeatureRegressionTest {
    private val context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences(HookFeatureFlags.PREFS, 0)

    @Test fun nativeGlassOnlyRequestedWhenAllowedAndFallbackKeepsCorrectSurface() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val choices = listOf(false, true)
        for (prefer in choices) for (success in choices) {
            var requests = 0
            val backdrop = NativeGlassBackdrop(activity, ModernOverlayWindowTest.FakeGlassApi()) {
                requests++
                if (success) FloatArray(42) else null
            }
            val settings = DragShareSettings.defaults().toBuilder().setModernNativeGlassEnabled(prefer).build()
            val overlay = ModernMenuOverlayView(activity, emptyList(), emptyMap(), settings, false, backdrop)
            activity.setContentView(overlay)
            for (supported in choices) for (radius in listOf(0, 60)) {
                val blur = ModernOverlayWindow.shouldUseNativeBackdropBlur(radius, supported)
                val native = overlay.updateNativeBackdropBlurAvailability(blur, radius)
                assertEquals(prefer && supported && radius > 0 && success, native)
                assertEquals(native, backdrop.isActive())
                for (surface in listOf(Color.White, Color.Black)) {
                    val expected = when {
                        native -> Color.Transparent
                        supported && radius > 0 -> surface.copy(alpha = .8f)
                        else -> surface
                    }
                    assertEquals(expected, modernOverlayCardColor(surface, 80, blur, native))
                }
            }
            assertEquals(if (prefer) 1 else 0, requests)
            overlay.disposeOverlay()
        }
        controller.pause().stop().destroy()
    }

    @Test fun glassDefaultsAndRoundTripsThroughLocalAndHostSettings() {
        assertTrue(DragShareSettings.readLocal(context).modernNativeGlassEnabled)
        assertTrue(DragShareSettings.fromBundle(Bundle()).modernNativeGlassEnabled)
        for (enabled in listOf(false, true)) {
            val settings = DragShareSettings.defaults().toBuilder().setModernNativeGlassEnabled(enabled).build()
            settings.saveLocal(context)
            val saved = DragShareSettings.readLocal(context).toBuilder().build()
            assertEquals(enabled, saved.modernNativeGlassEnabled)
            assertEquals(enabled, DragShareSettings.fromBundle(saved.toBundle()).modernNativeGlassEnabled)
        }
    }

    @Test fun sidebarDefaultsToPortalAndNeverChangesPortalOrStandaloneAccess() {
        for (portal in listOf(false, true)) {
            prefs.edit().clear().putBoolean(HookFeatureFlags.PORTAL, portal).apply()
            assertEquals(portal, HookFeatureFlags.read(prefs).stashSidebar)
            for (sidebar in listOf(false, true)) {
                prefs.edit().putBoolean(HookFeatureFlags.STASH_SIDEBAR, sidebar).apply()
                val flags = HookFeatureFlags.read(prefs)
                assertEquals(portal && sidebar, flags.embedStash())
                assertEquals(portal, flags.portal)
                assertTrue(flags.windowRuntime())
            }
        }
    }

    @Test fun serviceConnectionAndInjectionAreIndependent() {
        assertEquals("LSPosed 服务已连接", serviceConnectionLabel(true))
        assertEquals("不适用", ActivationEvidence.NOT_APPLICABLE.label())
        assertEquals("LSPosed 服务未连接", serviceConnectionLabel(false))
        assertEquals("正常", ActivationEvidence.READY.label())
    }

    @Test fun manualReadOnSameServiceRecoversWithoutWriting() {
        var reads = 0
        val read = {
            readFeatureSwitches(false, { "runtime" }) {
                if (++reads == 1) error("read failed")
                prefs
            }
        }
        assertTrue(read().isFailure)
        val state = read().getOrThrow()
        assertTrue(state.flags.portal)
        assertTrue(state.pending.isEmpty())
        assertTrue(prefs.all.isEmpty())
        assertEquals(2, reads)
    }
}
