package com.yuno.groupphoto.client;

import com.yuno.groupphoto.GroupPhotoConfig;
import java.io.IOException;
import java.nio.IntBuffer;
import java.nio.file.Path;
import java.time.LocalDateTime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/** Render one frame at capture resolution, then let Minecraft present it at window size. */
final class Screenshot {
    private final Minecraft mc;
    private volatile boolean saving;
    private boolean queued;
    private boolean active;
    private boolean oldHideGui;
    private int oldWidth, oldHeight;
    private Framebuffer resized;
    private CaptureSize size;
    private IntBuffer strip;

    Screenshot(Minecraft mc) {
        this.mc = mc;
    }

    void request() {
        if (saving) {
            KeyInputHandler.message(mc, "上一张照片仍在保存，请稍后再拍。");
        } else if (!active) {
            queued = true;
        }
    }

    boolean hideNames() {
        return active && GroupPhotoConfig.shotHideNameTags;
    }

    void afterWorld() {
        if (active && GroupPhotoConfig.shotHideGUI) mc.gameSettings.hideGUI = true;
    }

    void begin(boolean canShoot) {
        // The previous frame has now been presented. A user resize takes precedence.
        restoreBuffer();
        if (!queued) return;
        queued = false;
        if (!canShoot || saving) return;
        oldWidth = mc.displayWidth;
        oldHeight = mc.displayHeight;
        oldHideGui = mc.gameSettings.hideGUI;
        try {
            if (OpenGlHelper.isFramebufferEnabled()) {
                int edge = Math.min(GroupPhotoConfig.shotMaxDimension,
                        Math.min(GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE),
                                GL11.glGetInteger(GL30.GL_MAX_RENDERBUFFER_SIZE)));
                Runtime rt = Runtime.getRuntime();
                long available = rt.maxMemory() - (rt.totalMemory() - rt.freeMemory());
                // Leave room for the game and PNG encoder, even with a small Java heap.
                long pixels = Math.min(GroupPhotoConfig.shotMaxPixels, available / 8L);
                size = CaptureSize.fit(oldWidth, oldHeight, GroupPhotoConfig.shotScale, edge, pixels);
                if (size.width != oldWidth || size.height != oldHeight) {
                    resized = mc.getFramebuffer();
                    mc.displayWidth = size.width;
                    mc.displayHeight = size.height;
                    resize(resized, size.width, size.height);
                }
            } else {
                // glReadPixels must stay within the real back buffer without FBO support.
                if (Math.max(oldWidth, oldHeight) > GroupPhotoConfig.shotMaxDimension
                        || (long) oldWidth * oldHeight > GroupPhotoConfig.shotMaxPixels) {
                    throw new IllegalStateException("当前窗口超过截图上限");
                }
                size = CaptureSize.fit(oldWidth, oldHeight, 1, Integer.MAX_VALUE, Long.MAX_VALUE);
                KeyInputHandler.message(mc, "帧缓冲已关闭，按窗口分辨率保存。");
            }
            active = true;
            if (GroupPhotoConfig.shotHideGUI) {
                // Draw names with the world before hiding the hand, hotbar and scoreboard.
                mc.gameSettings.hideGUI = GroupPhotoConfig.shotHideNameTags;
            }
        } catch (RuntimeException | OutOfMemoryError ex) {
            restoreSettings();
            restoreBuffer();
            KeyInputHandler.failure(mc, "初始化截图", ex);
        }
    }

    private void resize(Framebuffer fb, int width, int height) {
        // Minecraft.resize also allocates a new loading-screen FBO on each call.
        fb.createBindFramebuffer(width, height);
        mc.entityRenderer.updateShaderGroupSize(width, height);
        fb.bindFramebuffer(true);
        fb.checkFramebufferComplete();
    }

    private void restoreBuffer() {
        Framebuffer fb = resized;
        resized = null;
        if (fb == null || mc.getFramebuffer() != fb || !OpenGlHelper.isFramebufferEnabled()) return;
        if (fb.framebufferWidth == mc.displayWidth && fb.framebufferHeight == mc.displayHeight) return;
        try {
            resize(fb, mc.displayWidth, mc.displayHeight);
        } catch (RuntimeException | OutOfMemoryError ex) {
            KeyInputHandler.failure(mc, "恢复窗口帧缓冲", ex);
        }
    }

    private void restoreSettings() {
        mc.gameSettings.hideGUI = oldHideGui;
        if (resized != null) {
            mc.displayWidth = oldWidth;
            mc.displayHeight = oldHeight;
        }
        active = false;
    }

    void cancel() {
        queued = false;
        if (active) restoreSettings();
        restoreBuffer();
    }

    void finish() {
        if (!active) return;
        try {
            Photo photo = read();
            save(photo, mc.mcDataDir.toPath().resolve("screenshots"));
        } catch (RuntimeException | OutOfMemoryError ex) {
            KeyInputHandler.failure(mc, "读取截图", ex);
        } finally {
            // Keep the color texture alive through framebufferRender to avoid a black frame.
            restoreSettings();
        }
    }

    private Photo read() {
        Photo photo = new Photo(size.width, size.height, LocalDateTime.now());
        if (strip == null) strip = BufferUtils.createIntBuffer(CaptureSize.STRIP_PIXELS);
        if (OpenGlHelper.isFramebufferEnabled()) mc.getFramebuffer().bindFramebuffer(false);
        GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
        try {
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
            int rows = size.stripRows();
            for (int y = 0; y < size.height; y += rows) {
                int count = Math.min(rows, size.height - y);
                strip.clear();
                GL11.glReadPixels(0, y, size.width, count, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, strip);
                photo.readRows(strip, y, count);
            }
            return photo;
        } finally {
            GL11.glPopClientAttrib();
        }
    }

    private void save(Photo photo, Path directory) {
        Thread writer = new Thread(() -> {
            try {
                Path file = photo.write(directory);
                mc.func_152344_a(() -> KeyInputHandler.message(mc, "高清截图已保存 " + file));
            } catch (IOException | RuntimeException | OutOfMemoryError ex) {
                mc.func_152344_a(() -> KeyInputHandler.failure(mc, "保存截图", ex));
            } finally {
                saving = false;
            }
        }, "GroupPhoto-PNG");
        writer.setDaemon(true);
        saving = true;
        try {
            writer.start();
        } catch (RuntimeException | Error ex) {
            saving = false;
            throw ex;
        }
    }
}
