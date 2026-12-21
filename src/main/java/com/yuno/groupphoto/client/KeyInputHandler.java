package com.yuno.groupphoto.client;

import com.yuno.groupphoto.KeyBindings;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.gameevent.TickEvent.Phase;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.ChatComponentText;
import net.minecraftforge.client.event.FOVUpdateEvent;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.event.world.WorldEvent;
import org.apache.logging.log4j.LogManager;

@SideOnly(Side.CLIENT)
public final class KeyInputHandler {
    private final Minecraft mc = Minecraft.getMinecraft();
    private final Zoom zoom = new Zoom();
    private final FreeCamera camera = new FreeCamera(mc);
    private final Screenshot photo = new Screenshot(mc);
    private boolean zoomApplied;
    private float originalFov;
    private float originalSensitivity;

    private boolean focused() {
        return mc.theWorld != null && mc.thePlayer != null && mc.currentScreen == null && mc.inGameHasFocus;
    }

    @SubscribeEvent
    public void onKeyInput(InputEvent.KeyInputEvent event) {
        handleBindings();
    }

    @SubscribeEvent
    public void onMouseInput(InputEvent.MouseInputEvent event) {
        handleBindings();
    }

    private void handleBindings() {
        boolean shoot = KeyBindings.screenshotKey.isPressed();
        boolean toggle = KeyBindings.cameraKey.isPressed();
        if (!focused()) return;
        if (toggle) camera.toggle();
        if (shoot) photo.request();
        camera.blockActions();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onFov(FOVUpdateEvent event) {
        if (event.entity == mc.thePlayer) zoom.trackFov(event.newfov);
    }

    @SubscribeEvent
    public void onMouseEvent(MouseEvent event) {
        if (!focused()) return;
        if (camera.active() && (event.button == 0 || event.button == 1)) {
            camera.blockActions();
            event.setCanceled(true);
        } else if (event.dwheel != 0 && KeyBindings.zoomKey.getIsKeyPressed()) {
            zoom.scroll(event.dwheel);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onRenderLivingSpecials(RenderLivingEvent.Specials.Pre event) {
        if (photo.hideNames()) event.setCanceled(true);
    }

    @SubscribeEvent
    public void onRenderHand(RenderHandEvent event) {
        if (camera.active()) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void beforeEffects(RenderWorldLastEvent event) {
        camera.alignEffects();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void afterEffects(RenderWorldLastEvent event) {
        camera.restoreBody();
        photo.afterWorld();
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == Phase.START && camera.active()) {
            camera.restoreBody();
            camera.validate();
            camera.blockActions();
        }
    }

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == Phase.START) {
            restoreZoom();
            boolean focused = focused();
            camera.update(focused);
            if (focused) applyZoom();
            else zoom.reset();
            photo.begin(focused);
        } else {
            restoreZoom();
            camera.afterRender();
            photo.finish();
        }
    }

    // Scope temporary values to the render only. A menu save must never persist zoom.
    private void applyZoom() {
        GameSettings settings = mc.gameSettings;
        originalFov = settings.fovSetting;
        originalSensitivity = settings.mouseSensitivity;
        float fov = zoom.update(KeyBindings.zoomKey.getIsKeyPressed(), originalFov, System.nanoTime());
        float sensitivity = zoom.sensitivity(originalSensitivity);
        if (fov != originalFov || sensitivity != originalSensitivity) {
            zoomApplied = true;
            settings.fovSetting = fov;
            settings.mouseSensitivity = sensitivity;
        }
    }

    private void restoreZoom() {
        if (zoomApplied) {
            mc.gameSettings.fovSetting = originalFov;
            mc.gameSettings.mouseSensitivity = originalSensitivity;
            zoomApplied = false;
        }
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        if (!event.world.isRemote || event.world != mc.theWorld) return;
        restoreZoom();
        zoom.reset();
        zoom.clearFov();
        camera.exit();
        photo.cancel();
    }

    static void message(Minecraft mc, String text) {
        if (mc.thePlayer != null) mc.thePlayer.addChatMessage(new ChatComponentText("[合影] " + text));
    }

    static void failure(Minecraft mc, String operation, Throwable cause) {
        LogManager.getLogger("GroupPhoto").error(operation, cause);
        message(mc, operation + "失败，请查看客户端日志。");
    }
}
