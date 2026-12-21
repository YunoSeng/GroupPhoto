package com.yuno.groupphoto.client;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.IntBuffer;
import java.text.SimpleDateFormat;
import java.util.Date;

import javax.imageio.ImageIO;

import com.yuno.groupphoto.GroupPhotoConfig;
import com.yuno.groupphoto.KeyBindings;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.gameevent.TickEvent.Phase;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MovementInput;
import net.minecraft.util.Vec3;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;

import org.lwjgl.BufferUtils;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * 核心事件处理：
 *  - 缩放：按住按键时平滑改变 FOV（滚轮上滚放大、下滚缩小广角），松开后平滑还原；
 *  - 高清截图：把主渲染目标临时放大为 窗口分辨率 x 倍率，渲染一帧后抓取像素，
 *    异步保存 PNG（避免卡顿），延迟到下一帧开头恢复渲染目标（避免黑闪）；
 *  - 自由相机：镜头脱离人物，可独立移动/转向取景（拍合影），人物原地冻结并可见。
 */
@SideOnly(Side.CLIENT)
public class KeyInputHandler {

    private final Minecraft mc = Minecraft.getMinecraft();

    // ==================== 缩放状态 ====================
    private boolean zoomActive = false;
    private float originalFOV = 70.0F;
    private float currentFOV = 70.0F;
    private float targetFOV = 70.0F;
    private float zoomFactor = 0.4F;
    private float baseSensitivity = 0.5F;

    // ==================== 高清截图状态 ====================
    private boolean shotQueued = false;
    private boolean shotActive = false;
    private int shotWidth = 0;
    private int shotHeight = 0;
    private int oldDisplayWidth = 0;
    private int oldDisplayHeight = 0;
    private boolean oldHideGUI = false;

    // ==================== 自由相机状态 ====================
    private boolean cameraMode = false;
    private CameraEntity cameraEntity = null;
    private EntityLivingBase savedRenderViewEntity = null;
    private EntityClientPlayerMP savedPlayer = null;
    private MovementInput savedMovementInput = null;
    private int savedThirdPersonView = 0;
    private float frozenYaw = 0.0F;
    private float frozenPitch = 0.0F;
    private double frozenPosX = 0.0D;
    private double frozenPosY = 0.0D;
    private double frozenPosZ = 0.0D;
    private long lastCameraMoveNanos = 0L;
    // 本体位置交换：RenderWorldLastEvent 期间临时把 thePlayer 的坐标换成相机坐标，
    // 让那些用 thePlayer 当镜头原点渲染特效的模组对准相机；结束前恢复
    private boolean bodyPosSwapped = false;
    private double bodySavedPosX, bodySavedPosY, bodySavedPosZ;
    private double bodySavedLastX, bodySavedLastY, bodySavedLastZ;
    private double bodySavedPrevX, bodySavedPrevY, bodySavedPrevZ;

    // 缩放期间提前消费的滚轮增量（防止原版用它切换快捷栏物品）
    private int pendingWheelDelta = 0;

    @SubscribeEvent
    public void onKeyInput(InputEvent.KeyInputEvent event) {
        if (KeyBindings.screenshotKey.isPressed() && !shotActive) {
            shotQueued = true;
        }
        if (KeyBindings.cameraKey.isPressed()) {
            if (cameraMode) {
                exitCameraMode();
            } else {
                enterCameraMode();
            }
        }
    }

    /** 在 Forge 鼠标事件钩子中拦截滚轮，阻止原版切换快捷栏，同时累加滚轮增量供缩放使用 */
    @SubscribeEvent
    public void onMouseEvent(MouseEvent event) {
        // 自由相机模式下禁用左右键：点击自己的本体会向服务器发送攻击/交互包，
        // 被判定为 "Cannot interact with self!" 踢出；且自由相机下左右键本就无作用
        if (cameraMode && (event.button == 0 || event.button == 1)) {
            event.setCanceled(true);
            return;
        }
        if (!zoomActive) return;
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            pendingWheelDelta += wheel;
            event.setCanceled(true);
        }
    }

    /** 截图帧隐藏玩家/实体头顶名字标签（玩家 ID 属于 3D 世界渲染，不在 hideGUI 范围内） */
    @SubscribeEvent
    public void onRenderLivingSpecials(RenderLivingEvent.Specials.Pre event) {
        if (shotActive && GroupPhotoConfig.shotHideNameTags) {
            event.setCanceled(true);
        }
    }

    /** 自由相机模式下隐藏第一人称手部（否则镜头前会出现一只悬浮的手） */
    @SubscribeEvent
    public void onRenderHand(RenderHandEvent event) {
        if (cameraMode) {
            event.setCanceled(true);
        }
    }

    /** 世界渲染结束后（名字标签已画好）：再设 hideGUI，只隐藏手和快捷栏，保住名字标签 */
    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        if (shotActive && GroupPhotoConfig.shotHideGUI && !GroupPhotoConfig.shotHideNameTags) {
            mc.gameSettings.hideGUI = true;
        }
    }

    /**
     * 世界渲染结束前（最低优先级，先于其他模组的 RenderWorldLast 处理器）：
     * 把 thePlayer 的坐标临时替换为相机坐标。
     * 不少模组在 RenderWorldLastEvent 里用 mc.thePlayer 当镜头原点来画方块特效；
     * 自由相机下 thePlayer（本体）被冻结、与镜头不同步，导致特效跟着本体跑而不是定在原地。
     * 交换坐标后这些模组读到的就是镜头位置，特效即对齐相机。
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onRenderWorldLastPre(RenderWorldLastEvent event) {
        if (!cameraMode || cameraEntity == null || mc.thePlayer == null) return;
        bodySavedPosX = mc.thePlayer.posX;
        bodySavedPosY = mc.thePlayer.posY;
        bodySavedPosZ = mc.thePlayer.posZ;
        bodySavedLastX = mc.thePlayer.lastTickPosX;
        bodySavedLastY = mc.thePlayer.lastTickPosY;
        bodySavedLastZ = mc.thePlayer.lastTickPosZ;
        bodySavedPrevX = mc.thePlayer.prevPosX;
        bodySavedPrevY = mc.thePlayer.prevPosY;
        bodySavedPrevZ = mc.thePlayer.prevPosZ;
        mc.thePlayer.posX = cameraEntity.posX;
        mc.thePlayer.posY = cameraEntity.posY;
        mc.thePlayer.posZ = cameraEntity.posZ;
        mc.thePlayer.lastTickPosX = cameraEntity.posX;
        mc.thePlayer.lastTickPosY = cameraEntity.posY;
        mc.thePlayer.lastTickPosZ = cameraEntity.posZ;
        mc.thePlayer.prevPosX = cameraEntity.posX;
        mc.thePlayer.prevPosY = cameraEntity.posY;
        mc.thePlayer.prevPosZ = cameraEntity.posZ;
        bodyPosSwapped = true;
    }

    /** 世界渲染结束后（最高优先级）：恢复本体坐标 */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onRenderWorldLastPost(RenderWorldLastEvent event) {
        if (!bodyPosSwapped || mc.thePlayer == null) return;
        mc.thePlayer.posX = bodySavedPosX;
        mc.thePlayer.posY = bodySavedPosY;
        mc.thePlayer.posZ = bodySavedPosZ;
        mc.thePlayer.lastTickPosX = bodySavedLastX;
        mc.thePlayer.lastTickPosY = bodySavedLastY;
        mc.thePlayer.lastTickPosZ = bodySavedLastZ;
        mc.thePlayer.prevPosX = bodySavedPrevX;
        mc.thePlayer.prevPosY = bodySavedPrevY;
        mc.thePlayer.prevPosZ = bodySavedPrevZ;
        bodyPosSwapped = false;
    }

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == Phase.START) {
            // 延迟恢复：上一帧的截图渲染目标在本帧开头还原，避免黑闪
            if (shotActive) {
                restoreDisplay();
            }
            updateCameraMode();
            updateZoom();
            if (shotQueued && !shotActive) {
                startScreenshot();
            }
        } else if (event.phase == Phase.END) {
            applyCameraLook();
            if (shotActive) {
                finishScreenshot();
            }
        }
    }

    // ==================== 缩放 ====================

    private void updateZoom() {
        boolean keyDown = KeyBindings.zoomKey.getIsKeyPressed();

        // 完全空闲（未缩放且已还原）时，同步用户在选项里改过的 FOV 与灵敏度
        if (!zoomActive && Math.abs(currentFOV - targetFOV) < 0.05F && Math.abs(currentFOV - originalFOV) < 0.05F) {
            originalFOV = mc.gameSettings.fovSetting;
            currentFOV = originalFOV;
            targetFOV = originalFOV;
            baseSensitivity = mc.gameSettings.mouseSensitivity;
        }

        if (keyDown && !zoomActive) {
            // 按下：进入缩放。
            // 注意：不要重新读取 fovSetting——若上一次缩放尚未完全还原（平滑过渡中），
            // fovSetting 是中间值（如 50），重新读取会污染 originalFOV，导致最终 FOV 停在错误值。
            // originalFOV 只在完全空闲时（上面的同步逻辑）更新。
            zoomActive = true;
            zoomFactor = clamp(GroupPhotoConfig.zoomDefault, GroupPhotoConfig.zoomMin, GroupPhotoConfig.zoomMax);
            targetFOV = originalFOV * zoomFactor;
            baseSensitivity = mc.gameSettings.mouseSensitivity;
        } else if (!keyDown && zoomActive) {
            // 松开：先立刻还原灵敏度，再平滑还原 FOV
            zoomActive = false;
            targetFOV = originalFOV;
            mc.gameSettings.mouseSensitivity = baseSensitivity;
        }

        if (zoomActive) {
            // 按住期间滚轮调整倍率（增量来自被拦截的鼠标滚轮事件）
            int wheel = pendingWheelDelta;
            pendingWheelDelta = 0;
            if (wheel != 0) {
                // 乘性步进：每格按固定比例缩放，避免高倍率下单格跳变过大
                float step = GroupPhotoConfig.zoomWheelStep;
                zoomFactor *= (wheel > 0 ? (1.0F / step) : step);
                zoomFactor = clamp(zoomFactor, GroupPhotoConfig.zoomMin, GroupPhotoConfig.zoomMax);
                targetFOV = originalFOV * zoomFactor;
            }
            // 按比例调整灵敏度，便于缩放时精细操作
            if (GroupPhotoConfig.zoomAdjustSensitivity) {
                mc.gameSettings.mouseSensitivity = baseSensitivity * Math.max(zoomFactor, 0.02F);
            }
        }

        // 平滑过渡
        if (Math.abs(currentFOV - targetFOV) > 0.05F) {
            currentFOV += (targetFOV - currentFOV) * GroupPhotoConfig.zoomSmoothSpeed;
        } else {
            currentFOV = targetFOV;
        }
        mc.gameSettings.fovSetting = currentFOV;

        // 兜底：未缩放时确保 FOV 与灵敏度精确还原
        if (!zoomActive && currentFOV == originalFOV && mc.gameSettings.mouseSensitivity != baseSensitivity) {
            mc.gameSettings.mouseSensitivity = baseSensitivity;
        }
    }

    // ==================== 高清截图 ====================

    private void startScreenshot() {
        shotQueued = false;
        try {
            oldDisplayWidth = Math.max(1, mc.displayWidth);
            oldDisplayHeight = Math.max(1, mc.displayHeight);

            int sw = (int) Math.round(oldDisplayWidth * GroupPhotoConfig.shotScale);
            int sh = (int) Math.round(oldDisplayHeight * GroupPhotoConfig.shotScale);

            // 单边上限钳制
            int maxDim = GroupPhotoConfig.shotMaxDimension;
            if (sw > maxDim || sh > maxDim) {
                double k = Math.min((double) maxDim / sw, (double) maxDim / sh);
                sw = (int) (sw * k);
                sh = (int) (sh * k);
            }
            // 总像素上限钳制
            long maxPixels = GroupPhotoConfig.shotMaxPixels;
            while ((long) sw * sh > maxPixels) {
                sw = sw * 3 / 4;
                sh = sh * 3 / 4;
            }
            sw = Math.max(1, sw);
            sh = Math.max(1, sh);

            shotWidth = sw;
            shotHeight = sh;

            // 截图时隐藏 HUD（快捷栏、物品栏、右侧信息栏等），保持画面干净
            oldHideGUI = mc.gameSettings.hideGUI;
            if (GroupPhotoConfig.shotHideGUI && GroupPhotoConfig.shotHideNameTags) {
                // 连名字标签一起隐藏：立即设 hideGUI（原版 isGuiEnabled 会连带隐藏名字）
                mc.gameSettings.hideGUI = true;
            }
            // 若 shotHideGUI 但保留名字（shotHideNameTags=false）：
            // 延迟到 RenderWorldLastEvent 再设 hideGUI，让名字在实体渲染阶段先画好，随后只隐藏手和快捷栏

            // 通过 Minecraft.resize() 重设主渲染目标尺寸；
            // 注意：createBindFramebuffer 末尾会把渲染目标解绑回屏幕(glBindFramebuffer(0))，
            // 必须重新绑定大 FBO，否则本帧世界会渲染到屏幕上而不是截图纹理里
            mc.resize(sw, sh);
            mc.getFramebuffer().bindFramebuffer(true);
            shotActive = true;
        } catch (Throwable t) {
            t.printStackTrace();
            shotActive = false;
            restoreDisplay();
            printChat("[合影] 高清截图初始化失败: " + t.getMessage());
        }
    }

    private void finishScreenshot() {
        try {
            Framebuffer fb = mc.getFramebuffer();
            int w = shotWidth;
            int h = shotHeight;

            // 同步读取像素（快，~几十毫秒）：从大纹理读回 CPU
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
            IntBuffer pixelBuffer = BufferUtils.createIntBuffer(w * h);
            if (OpenGlHelper.isFramebufferEnabled()) {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, fb.framebufferTexture);
                GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, 0x80E1, 0x8367, pixelBuffer);
            } else {
                GL11.glReadPixels(0, 0, w, h, 0x80E1, 0x8367, pixelBuffer);
            }
            int[] pixels = new int[w * h];
            pixelBuffer.clear();
            pixelBuffer.get(pixels);
            // 垂直翻转（glGetTexImage 返回底行在上，翻转为 BufferedImage 所需的顶行在上）
            net.minecraft.client.renderer.texture.TextureUtil.func_147953_a(pixels, w, h);

            // 异步保存（PNG 压缩 + 写盘在后台线程，释放主线程继续渲染）
            final int fw = w, fh = h;
            final int[] finalPixels = pixels;
            final File dir = new File(mc.mcDataDir, "screenshots");
            Thread t = new Thread(() -> {
                try {
                    BufferedImage image = new BufferedImage(fw, fh, BufferedImage.TYPE_INT_RGB);
                    image.setRGB(0, 0, fw, fh, finalPixels, 0, fw);
                    if (!dir.exists()) {
                        dir.mkdirs();
                    }
                    File file = getTimestampedPNGFile(dir);
                    ImageIO.write(image, "png", file);
                    final String path = file.getAbsolutePath();
                    mc.func_152344_a(() -> printChat("[合影] 高清截图已保存: " + path));
                } catch (Throwable t2) {
                    t2.printStackTrace();
                    final String err = String.valueOf(t2.getMessage());
                    mc.func_152344_a(() -> printChat("[合影] 高清截图保存失败: " + err));
                }
            }, "GroupPhoto-Screenshot");
            t.setDaemon(true);
            t.start();
        } catch (Throwable t) {
            t.printStackTrace();
            printChat("[合影] 高清截图读取失败: " + t.getMessage());
        }
        // shotActive 不在这里清除——延迟到下一帧的 START 由 restoreDisplay 清除，避免黑闪
    }

    /** 生成标准截图文件名（yyyy-MM-dd_HH.mm.ss[_N].png），与原版规则一致 */
    private static File getTimestampedPNGFile(File dir) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd_HH.mm.ss");
        String base = fmt.format(new Date());
        int i = 1;
        while (true) {
            File f = new File(dir, base + (i == 1 ? "" : "_" + i) + ".png");
            if (!f.exists()) {
                return f;
            }
            i++;
        }
    }

    private void restoreDisplay() {
        try {
            // 还原 HUD 显示状态
            mc.gameSettings.hideGUI = oldHideGUI;

            if (oldDisplayWidth > 0 && oldDisplayHeight > 0) {
                mc.resize(oldDisplayWidth, oldDisplayHeight);
                // resize 末尾解绑了 FBO，重新绑定以便本帧渲染写入正确目标
                mc.getFramebuffer().bindFramebuffer(true);
            }
            mc.displayWidth = oldDisplayWidth;
            mc.displayHeight = oldDisplayHeight;
        } catch (Throwable t) {
            t.printStackTrace();
        } finally {
            shotActive = false;
        }
    }

    // ==================== 自由相机 ====================

    private void enterCameraMode() {
        if (cameraMode || mc.theWorld == null || mc.thePlayer == null) return;
        try {
            cameraEntity = new CameraEntity(mc.theWorld);
            // 眼睛高度必须与 EntityRenderer.orientCamera 硬编码的 1.62 一致，否则相机整体抬高一格
            cameraEntity.yOffset = 1.62F;
            cameraEntity.setPosition(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ);
            cameraEntity.prevPosX = cameraEntity.posX;
            cameraEntity.prevPosY = cameraEntity.posY;
            cameraEntity.prevPosZ = cameraEntity.posZ;
            cameraEntity.lastTickPosX = cameraEntity.posX;
            cameraEntity.lastTickPosY = cameraEntity.posY;
            cameraEntity.lastTickPosZ = cameraEntity.posZ;
            frozenYaw = mc.thePlayer.rotationYaw;
            frozenPitch = mc.thePlayer.rotationPitch;
            cameraEntity.rotationYaw = frozenYaw;
            cameraEntity.rotationPitch = frozenPitch;
            cameraEntity.prevRotationYaw = frozenYaw;
            cameraEntity.prevRotationPitch = frozenPitch;

            savedRenderViewEntity = mc.renderViewEntity;
            savedThirdPersonView = mc.gameSettings.thirdPersonView;
            savedPlayer = mc.thePlayer;
            savedMovementInput = mc.thePlayer.movementInput;

            // 记录冻结位置并清零速度/掉落，防止服务器位置同步导致本体漂移或“浮空一格”
            frozenPosX = mc.thePlayer.posX;
            frozenPosY = mc.thePlayer.posY;
            frozenPosZ = mc.thePlayer.posZ;
            mc.thePlayer.motionX = 0.0D;
            mc.thePlayer.motionY = 0.0D;
            mc.thePlayer.motionZ = 0.0D;
            mc.thePlayer.fallDistance = 0.0F;
            // 关闭疾跑/潜行并复位摆动动画，避免本体定格在奔跑姿态或跟随潜行键蹲下
            mc.thePlayer.setSprinting(false);
            mc.thePlayer.setSneaking(false);
            mc.thePlayer.limbSwing = 0.0F;
            mc.thePlayer.limbSwingAmount = 0.0F;
            mc.thePlayer.prevLimbSwingAmount = 0.0F;

            // 冻结玩家移动：替换成空输入（base MovementInput 的 updatePlayerMoveState 是空实现，字段恒为 0）
            mc.thePlayer.movementInput = new MovementInput();
            // 镜头脱离人物：渲染管线改为跟随相机实体
            mc.renderViewEntity = cameraEntity;
            mc.gameSettings.thirdPersonView = 0;

            cameraMode = true;
            printChat("[合影] 已进入自由相机模式：鼠标转视角，WASD 移动，空格/Shift 升降，F7 截图，再按 F4 退出。");
        } catch (Throwable t) {
            t.printStackTrace();
            exitCameraMode();
        }
    }

    private void exitCameraMode() {
        if (!cameraMode) return;
        if (mc.thePlayer != null && mc.thePlayer == savedPlayer && savedMovementInput != null) {
            mc.thePlayer.movementInput = savedMovementInput;
        }
        if (savedRenderViewEntity != null) {
            mc.renderViewEntity = savedRenderViewEntity;
        } else if (mc.thePlayer != null) {
            mc.renderViewEntity = mc.thePlayer;
        }
        mc.gameSettings.thirdPersonView = savedThirdPersonView;
        cameraEntity = null;
        savedMovementInput = null;
        savedRenderViewEntity = null;
        savedPlayer = null;
        cameraMode = false;
        printChat("[合影] 已退出自由相机模式。");
    }

    private void updateCameraMode() {
        if (!cameraMode) return;
        if (mc.theWorld == null || mc.thePlayer == null || cameraEntity == null || mc.renderViewEntity != cameraEntity) {
            exitCameraMode();
            return;
        }
        // 插值基准（上一帧位置/朝向）：prevPos 供 orientCamera 用，lastTickPos 供 renderWorld 视锥剔除用，必须同步
        cameraEntity.lastTickPosX = cameraEntity.posX;
        cameraEntity.lastTickPosY = cameraEntity.posY;
        cameraEntity.lastTickPosZ = cameraEntity.posZ;
        cameraEntity.prevPosX = cameraEntity.posX;
        cameraEntity.prevPosY = cameraEntity.posY;
        cameraEntity.prevPosZ = cameraEntity.posZ;
        cameraEntity.prevRotationYaw = cameraEntity.rotationYaw;
        cameraEntity.prevRotationPitch = cameraEntity.rotationPitch;

        // 冻结本体位置：抵消服务器位置同步（setPositionAndRotation2 插值）带来的漂移，
        // 并恢复眼睛高度/包围盒，避免 yOffset 被清零导致本体“浮空”或被重力拉扯
        mc.thePlayer.yOffset = 1.62F;
        mc.thePlayer.ySize = 0.0F;
        mc.thePlayer.motionX = 0.0D;
        mc.thePlayer.motionY = 0.0D;
        mc.thePlayer.motionZ = 0.0D;
        mc.thePlayer.setPosition(frozenPosX, frozenPosY, frozenPosZ);
        mc.thePlayer.prevPosX = frozenPosX;
        mc.thePlayer.prevPosY = frozenPosY;
        mc.thePlayer.prevPosZ = frozenPosZ;
        mc.thePlayer.lastTickPosX = frozenPosX;
        mc.thePlayer.lastTickPosY = frozenPosY;
        mc.thePlayer.lastTickPosZ = frozenPosZ;
        // 复位移动输入/摆动动画，确保本体静止且不保持奔跑姿态
        mc.thePlayer.moveForward = 0.0F;
        mc.thePlayer.moveStrafing = 0.0F;
        mc.thePlayer.limbSwing = 0.0F;
        mc.thePlayer.limbSwingAmount = 0.0F;
        mc.thePlayer.prevLimbSwingAmount = 0.0F;
        // 阻止潜行键让本体蹲下（自由相机把潜行键用于相机下降，本体必须保持站立）
        mc.thePlayer.setSneaking(false);
        // 进一步屏蔽“潜行键被按下”的状态：某些渲染/动画模组直接读 keyBindSneak 的 pressed，
        // 光靠 setSneaking(false) 无法让它们停止蹲姿；相机下降改用原始键盘状态检测
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindSneak.getKeyCode(), false);

        // 相机朝向在 END 阶段由 applyCameraLook 累加鼠标增量（本体朝向保持冻结）
        moveCamera();
    }

    private void moveCamera() {
        boolean sprint = mc.gameSettings.keyBindSprint.getIsKeyPressed();
        boolean forward = mc.gameSettings.keyBindForward.getIsKeyPressed();
        boolean back = mc.gameSettings.keyBindBack.getIsKeyPressed();
        boolean left = mc.gameSettings.keyBindLeft.getIsKeyPressed();
        boolean right = mc.gameSettings.keyBindRight.getIsKeyPressed();
        boolean up = mc.gameSettings.keyBindJump.getIsKeyPressed();
        boolean down = Keyboard.isKeyDown(mc.gameSettings.keyBindSneak.getKeyCode());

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

    /**
     * 渲染结束阶段：把本帧鼠标改变本体朝向后产生的增量，累加到相机实体，
     * 再把本体朝向复位到进入相机模式时的冻结值——这样相机转动时玩家本体纹丝不动。
     */
    private void applyCameraLook() {
        if (!cameraMode || cameraEntity == null || mc.thePlayer == null) return;
        float deltaYaw = mc.thePlayer.rotationYaw - frozenYaw;
        float deltaPitch = mc.thePlayer.rotationPitch - frozenPitch;
        if (deltaYaw != 0.0F || deltaPitch != 0.0F) {
            cameraEntity.rotationYaw += deltaYaw;
            cameraEntity.rotationPitch += deltaPitch;
        }
        cameraEntity.rotationPitch = clamp(cameraEntity.rotationPitch, -90.0F, 90.0F);
        // 冻结本体朝向（连同插值字段一起复位，避免模型抖动）
        mc.thePlayer.rotationYaw = frozenYaw;
        mc.thePlayer.rotationPitch = frozenPitch;
        mc.thePlayer.prevRotationYaw = frozenYaw;
        mc.thePlayer.prevRotationPitch = frozenPitch;
    }

    private void printChat(String message) {
        if (mc.thePlayer != null) {
            mc.thePlayer.addChatMessage(new net.minecraft.util.ChatComponentText(message));
        }
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}