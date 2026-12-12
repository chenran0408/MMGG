package com.leaf.hyperdragshare.codex;

import android.graphics.Insets;
import android.graphics.Rect;
import android.view.DisplayCutout;
import android.view.WindowInsets;
import android.view.WindowMetrics;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 33)
public class StashIslandGeometryTest {
    static WindowMetrics metrics(int width, int height, int status, DisplayCutout cutout) {
        WindowInsets insets = new WindowInsets.Builder()
                .setDisplayCutout(cutout)
                .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, status, 0, 0))
                .setVisible(WindowInsets.Type.statusBars(), status > 0).build();
        return new WindowMetrics(new Rect(10, 20, width + 10, height + 20), insets);
    }

    @Test public void densitiesAndFourHalfOpenEdges() {
        for (float density : new float[]{1, 2.75f, 3.5f}) {
            for (int dp : new int[]{320, 411, 600}) {
                int width = Math.round(dp * density);
                StashIslandGeometry island = StashIslandGeometry.compute(metrics(width, width * 2, 80, null),
                        density, DragShareSettings.SIMPLE_MENU_POSITION_BOTTOM, 72);
                Rect r = island.target;
                assertEquals(10 + width / 2, r.centerX());
                assertEquals(100 + Math.round(6 * density), r.top);
                assertEquals(Math.round(168 * density), r.width());
                assertEquals(Math.round(48 * density), r.height());
                for (int delta = -1; delta <= 1; delta++) {
                    assertEquals(delta >= 0 ? 2 : 1, island.zone(r.left + delta, r.centerY()));
                    assertEquals(delta >= 0 ? 2 : 1, island.zone(r.centerX(), r.top + delta));
                    assertEquals(delta < 0 ? 2 : 1, island.zone(r.right + delta, r.centerY()));
                    assertEquals(delta < 0 ? 2 : 1, island.zone(r.centerX(), r.bottom + delta));
                }
                assertEquals(0, island.zone(r.right + Math.round(24 * density), r.centerY()));
            }
        }
    }

    @Test public void onlyOneCentralHoleShiftsTheTarget() {
        Rect center = new Rect(190, 2, 216, 28);
        Rect side = new Rect(30, 2, 56, 28);
        Insets safe = Insets.of(0, 32, 0, 0);
        for (DisplayCutout cutout : new DisplayCutout[]{new DisplayCutout(safe, null, center, null, null),
                new DisplayCutout(safe, null, side, null, null), new DisplayCutout(safe, side, center, null, null)}) {
            StashIslandGeometry island = StashIslandGeometry.compute(metrics(400, 800, 32, cutout), 1, 1, 72);
            assertEquals(cutout.getBoundingRects().size() == 1 && cutout.getBoundingRectTop().equals(center)
                    ? 213 : 210, island.target.centerX());
        }
    }

    @Test public void clipMenuBandsAndRejectHiddenOrInsufficientSpace() {
        WindowMetrics portrait = metrics(320, 640, 24, null);
        assertEquals(111, StashIslandGeometry.compute(portrait, 1, 2, 100).target.left);
        assertEquals(230, StashIslandGeometry.compute(portrait, 1, 3, 100).target.right);
        assertNull(StashIslandGeometry.compute(portrait, 1, 5, 110));
        assertNull(StashIslandGeometry.compute(portrait, 1, 0, 72));
        assertNull(StashIslandGeometry.compute(metrics(640, 320, 24, null), 1, 1, 72));
        assertNull(StashIslandGeometry.compute(metrics(320, 640, 0, null), 1, 1, 72));
        assertEquals(70, StashIslandGeometry.compute(metrics(320, 640, 44, null), 1, 1, 72).target.top);
    }
}
