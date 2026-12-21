package com.yuno.groupphoto.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MovementInput;
import net.minecraft.util.Vec3;

/** A view detached from the client player. Never move the body back over a server correction. */
final class FreeCamera {
    private final Minecraft mc;
    private final MovementInput stationary = new MovementInput();
    private CameraEntity cameraEntity;
    private EntityLivingBase savedView;
    private EntityClientPlayerMP player;
    private MovementInput savedInput;
    private int thirdPerson;
    private float frozenYaw, frozenPitch;
    private long lastCameraMoveNanos;
    private boolean bodyPosSwapped;
    private double bodySavedPosX, bodySavedPosY, bodySavedPosZ;
    private double bodySavedLastX, bodySavedLastY, bodySavedLastZ;
    private double bodySavedPrevX, bodySavedPrevY, bodySavedPrevZ;

    FreeCamera(Minecraft mc) {
        this.mc = mc;
    }

    boolean active() {
        return cameraEntity != null;
    }

    void toggle() {
        if (active()) {
            exit();
            KeyInputHandler.message(mc, "已退出自由相机模式。");
            return;
        }
        EntityClientPlayerMP p = mc.thePlayer;
        if (mc.theWorld == null || p == null || !p.isEntityAlive() || mc.renderViewEntity != p) return;
        try {
            CameraEntity view = new CameraEntity(mc.theWorld);
            view.yOffset = 1.62F;
            view.setPosition(p.posX, p.posY, p.posZ);
            view.rotationYaw = frozenYaw = p.rotationYaw;
            view.rotationPitch = frozenPitch = p.rotationPitch;
            player = p;
            savedInput = p.movementInput;
            savedView = mc.renderViewEntity;
            thirdPerson = mc.gameSettings.thirdPersonView;
            cameraEntity = view;
            syncPosition();
            p.movementInput = stationary;
            p.setSprinting(false);
            p.setSneaking(false);
            mc.gameSettings.thirdPersonView = 0;
            mc.renderViewEntity = view;
            blockActions();
            KeyInputHandler.message(mc, "已进入自由相机模式，使用移动、跳跃和潜行键取景。");
        } catch (RuntimeException ex) {
            exit();
            KeyInputHandler.failure(mc, "开启自由相机", ex);
        }
    }

    void exit() {
        if (!active()) return;
        restoreBody();
        if (player.movementInput == stationary) player.movementInput = savedInput;
        if (mc.renderViewEntity == cameraEntity) {
            mc.renderViewEntity = mc.thePlayer == player && mc.theWorld == cameraEntity.worldObj
                    ? savedView : mc.thePlayer;
        }
        if (mc.gameSettings.thirdPersonView == 0) mc.gameSettings.thirdPersonView = thirdPerson;
        cameraEntity = null;
        savedInput = null;
        player = null;
        savedView = null;
        lastCameraMoveNanos = 0;
    }

    void maintain() {
        if (!active()) return;
        if (mc.theWorld != cameraEntity.worldObj || mc.thePlayer != player
                || mc.renderViewEntity != cameraEntity || !player.isEntityAlive() || player.isPlayerSleeping()) {
            exit();
            return;
        }
        // ManaMetal reinstalls the same input at both client tick boundaries.
        // Keep the body idle, but yield if another mod takes over with a new controller.
        if (player.movementInput == savedInput) player.movementInput = stationary;
        if (player.movementInput != stationary) {
            exit();
            return;
        }
        blockActions();
    }

    void blockActions() {
        if (!active()) return;
        suppress(mc.gameSettings.keyBindAttack);
        suppress(mc.gameSettings.keyBindUseItem);
        suppress(mc.gameSettings.keyBindSneak);
    }

    private static void suppress(KeyBinding binding) {
        KeyBinding.setKeyBindState(binding.getKeyCode(), false);
        while (binding.isPressed()) {
            // Drain clicks queued before entry or by a custom keyboard binding.
        }
    }

    void update(boolean focused) {
        maintain();
        if (!active()) return;
        player.moveForward = player.moveStrafing = 0;
        player.limbSwing = player.limbSwingAmount = player.prevLimbSwingAmount = 0;
        player.setSneaking(false);
        // Track the actual body orientation at the start of each render, including teleports.
        frozenYaw = player.rotationYaw;
        frozenPitch = player.rotationPitch;
        syncPosition();
        if (focused) moveCamera();
        else lastCameraMoveNanos = 0;
    }

    private void syncPosition() {
        cameraEntity.lastTickPosX = cameraEntity.prevPosX = cameraEntity.posX;
        cameraEntity.lastTickPosY = cameraEntity.prevPosY = cameraEntity.posY;
        cameraEntity.lastTickPosZ = cameraEntity.prevPosZ = cameraEntity.posZ;
        cameraEntity.prevRotationYaw = cameraEntity.rotationYaw;
        cameraEntity.prevRotationPitch = cameraEntity.rotationPitch;
    }

    private void moveCamera() {
        boolean sprint = mc.gameSettings.keyBindSprint.getIsKeyPressed();
        boolean forward = mc.gameSettings.keyBindForward.getIsKeyPressed();
        boolean back = mc.gameSettings.keyBindBack.getIsKeyPressed();
        boolean left = mc.gameSettings.keyBindLeft.getIsKeyPressed();
        boolean right = mc.gameSettings.keyBindRight.getIsKeyPressed();
        boolean up = mc.gameSettings.keyBindJump.getIsKeyPressed();
        boolean down = GameSettings.isKeyDown(mc.gameSettings.keyBindSneak);

        if (!(forward || back || left || right || up || down)) {
            lastCameraMoveNanos = 0;
            return;
        }
        Vec3 look = cameraEntity.getLookVec();
        double fx = look.xCoord;
        double fy = look.yCoord;
        double fz = look.zCoord;
        double yawRad = Math.toRadians(cameraEntity.rotationYaw);
        double rx = -Math.cos(yawRad);
        double rz = -Math.sin(yawRad);

        double mx = 0.0D, my = 0.0D, mz = 0.0D;
        if (forward) { mx += fx; my += fy; mz += fz; }
        if (back)    { mx -= fx; my -= fy; mz -= fz; }
        if (right)   { mx += rx; mz += rz; }
        if (left)    { mx -= rx; mz -= rz; }
        if (up)      { my += 1.0D; }
        if (down)    { my -= 1.0D; }

        double len = Math.sqrt(mx * mx + my * my + mz * mz);
        if (len < 0.001D) {
            lastCameraMoveNanos = 0L;
            return;
        }

        // 按真实时间步长移动，保证相机速度与帧率无关（原 0.10/0.35 每帧 ≈ 6/21 方块每秒 @60fps）
        long now = System.nanoTime();
        if (lastCameraMoveNanos == 0L) {
            lastCameraMoveNanos = now;
        }
        double delta = (now - lastCameraMoveNanos) / 1.0e9;
        lastCameraMoveNanos = now;
        if (delta < 0.0D) delta = 0.0D;
        if (delta > 0.25D) delta = 0.25D;  // 卡顿/暂停后避免瞬移

        double speedPerSec = sprint ? 21.0D : 6.0D;
        double step = speedPerSec * delta;
        cameraEntity.setPosition(
                cameraEntity.posX + (mx / len) * step,
                cameraEntity.posY + (my / len) * step,
                cameraEntity.posZ + (mz / len) * step);
    }

    void afterRender() {
        restoreBody();
        if (!active() || player != mc.thePlayer || mc.renderViewEntity != cameraEntity) return;
        float deltaYaw = player.rotationYaw - frozenYaw;
        float deltaPitch = player.rotationPitch - frozenPitch;
        cameraEntity.rotationYaw += deltaYaw;
        cameraEntity.rotationPitch = Math.max(-90F, Math.min(90F, cameraEntity.rotationPitch + deltaPitch));
        player.rotationYaw = player.prevRotationYaw = frozenYaw;
        player.rotationPitch = player.prevRotationPitch = frozenPitch;
    }

    // Some effects use the player's interpolated coordinates as the camera origin.
    // Restrict the substitution to RenderWorldLast and keep the original player reference.
    void alignEffects() {
        if (!active() || player != mc.thePlayer || bodyPosSwapped) return;
        bodySavedPosX = player.posX;
        bodySavedPosY = player.posY;
        bodySavedPosZ = player.posZ;
        bodySavedLastX = player.lastTickPosX;
        bodySavedLastY = player.lastTickPosY;
        bodySavedLastZ = player.lastTickPosZ;
        bodySavedPrevX = player.prevPosX;
        bodySavedPrevY = player.prevPosY;
        bodySavedPrevZ = player.prevPosZ;
        player.posX = cameraEntity.posX;
        player.posY = cameraEntity.posY;
        player.posZ = cameraEntity.posZ;
        player.lastTickPosX = cameraEntity.posX;
        player.lastTickPosY = cameraEntity.posY;
        player.lastTickPosZ = cameraEntity.posZ;
        player.prevPosX = cameraEntity.posX;
        player.prevPosY = cameraEntity.posY;
        player.prevPosZ = cameraEntity.posZ;
        bodyPosSwapped = true;
    }

    void restoreBody() {
        if (!bodyPosSwapped) return;
        player.posX = bodySavedPosX;
        player.posY = bodySavedPosY;
        player.posZ = bodySavedPosZ;
        player.lastTickPosX = bodySavedLastX;
        player.lastTickPosY = bodySavedLastY;
        player.lastTickPosZ = bodySavedLastZ;
        player.prevPosX = bodySavedPrevX;
        player.prevPosY = bodySavedPrevY;
        player.prevPosZ = bodySavedPrevZ;
        bodyPosSwapped = false;
    }
}
