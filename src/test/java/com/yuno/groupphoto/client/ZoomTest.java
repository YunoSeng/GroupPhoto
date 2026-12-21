package com.yuno.groupphoto.client;

import com.yuno.groupphoto.GroupPhotoConfig;
import org.junit.Test;
import static org.junit.Assert.*;

public class ZoomTest {
    private final Zoom zoom = new Zoom();

    @Test public void restoresNonDefaultFovAfterRapidPresses() {
        long t = 1;
        for (int i = 0; i < 150; i++) {
            zoom.update(true, 93F, t += 17000000);
            zoom.update(false, 93F, t += 17000000);
        }
        for (int i = 0; i < 110; i++) zoom.update(false, 93F, t += 17000000);
        assertEquals(93F, zoom.update(false, 93F, t + 100), 0F);
        assertEquals(0.72F, zoom.sensitivity(0.72F), 0F);
    }

    @Test public void countsNotchesAndClearsWheelOnRelease() {
        zoom.scroll(120);
        zoom.scroll(240);
        zoom.update(true, 70F, 1);
        assertEquals(0.4F / (1.2F * 1.2F * 1.2F), zoom.sensitivity(1F), 0.0001F);
        zoom.scroll(-120);
        zoom.update(false, 70F, 1000000);
        zoom.update(true, 70F, 2000000);
        assertEquals(GroupPhotoConfig.zoomDefault, zoom.sensitivity(1F), 0F);
    }

    @Test public void smoothingTracksTimeInsteadOfFrameCount() {
        Zoom high = new Zoom();
        float a = 0, b = 0;
        for (int i = 0; i <= 10; i++) a = zoom.update(true, 70F, 1L + i * 20000000L);
        for (int i = 0; i <= 40; i++) b = high.update(true, 70F, 1L + i * 5000000L);
        assertEquals(a, b, 0.001F);
    }

    @Test public void wideAngleAndSensitivityAreBounded() {
        zoom.scroll(-12000);
        for (int i = 0; i < 60; i++) {
            float fov = zoom.update(true, 110F, 1L + i * 50000000L);
            assertTrue(fov > 110F && fov < 180F);
            assertTrue(zoom.sensitivity(0.9F) <= 1F);
        }
    }

    @Test public void wideAngleIncludesSprintAndInterpolatedFov() {
        zoom.scroll(-12000);
        for (int i = 1; i <= 50; i++) zoom.update(true, 90F, i * 50000000L);
        zoom.trackFov(2F);
        assertTrue(zoom.update(true, 90F, 2600000000L) * 1.5F < 180F);
        zoom.trackFov(1F);
        assertTrue(zoom.update(true, 90F, 2700000000L) * 1.5F < 180F);
        zoom.clearFov();
        zoom.reset();
        assertEquals(90F, zoom.update(false, 90F, 2800000000L), 0F);
    }

    @Test public void focusLossImmediatelyRestoresPlayerSettings() {
        zoom.update(true, 90F, 1);
        zoom.scroll(120);
        zoom.reset();
        assertEquals(85F, zoom.update(false, 85F, 1000), 0F);
        assertEquals(0.6F, zoom.sensitivity(0.6F), 0F);
    }
}
