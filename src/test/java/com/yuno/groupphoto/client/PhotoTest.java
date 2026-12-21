package com.yuno.groupphoto.client;

import java.awt.image.BufferedImage;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import javax.imageio.ImageIO;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class PhotoTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test public void preservesFourTimesResolutionWhenPossible() {
        CaptureSize s = CaptureSize.fit(1920, 1080, 4, 16384, 134217728);
        assertEquals(7680, s.width);
        assertEquals(4320, s.height);
        assertTrue(s.stripRows() * s.width <= CaptureSize.STRIP_PIXELS);
    }

    @Test public void portraitImageFitsGpuLimit() {
        CaptureSize s = CaptureSize.fit(1080, 1920, 8, 4096, 134217728);
        assertEquals(2304, s.width);
        assertEquals(4096, s.height);
    }

    @Test public void pixelBudgetAndAspectSurviveRounding() {
        for (int edge : new int[] {512, 1024, 4096, 16384}) {
            for (int w = 100; w < 4000; w += 13) {
                CaptureSize s = CaptureSize.fit(w, 1371, 7.5, edge, 3001001);
                assertTrue(s.width <= edge && s.height <= edge);
                assertTrue(s.width > 0 && s.height > 0 && (long) s.width * s.height <= 3001001);
                assertEquals(w / 1371D, s.width / (double) s.height, 0.01);
            }
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsBadScaleBeforeAllocation() {
        CaptureSize.fit(1200, 700, Double.NaN, 4096, 1000000);
    }

    @Test public void savesCorrectColorsAndOrderAcrossUnevenStrips() throws Exception {
        Photo p = new Photo(2, 3, LocalDateTime.now());
        p.readRows(IntBuffer.wrap(new int[]{0x0000ff, 0xff00ff, 0x00ff00, 0x0}), 0, 2);
        p.readRows(IntBuffer.wrap(new int[]{0xff0000, 0xffffff}), 2, 1);
        BufferedImage result = ImageIO.read(p.write(tmp.getRoot().toPath()).toFile());
        assertEquals(0xffff0000, result.getRGB(0, 0));
        assertEquals(0xffffffff, result.getRGB(1, 0));
        assertEquals(0xff00ff00, result.getRGB(0, 1));
        assertEquals(0xff0000ff, result.getRGB(0, 2));
        assertEquals(0xffff00ff, result.getRGB(1, 2));
    }

    @Test public void existingScreenshotIsNeverOverwritten() throws Exception {
        Path dir = tmp.getRoot().toPath().resolve("screenshots");
        Photo p = new Photo(1, 1, LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        Path first = p.write(dir);
        byte[] original = Files.readAllBytes(first);
        p.readRows(IntBuffer.wrap(new int[]{0xffffff}), 0, 1);
        Path second = p.write(dir);
        assertNotEquals(first, second);
        assertArrayEquals(original, Files.readAllBytes(first));
        assertEquals("2026-01-02_03.04.05_2.png", second.getFileName().toString());
    }
}
