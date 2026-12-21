package com.yuno.groupphoto;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

/**
 * 配置文件管理（config/groupphoto.cfg）。
 */
public class GroupPhotoConfig {

    public static final String CATEGORY_ZOOM = "zoom";
    public static final String CATEGORY_SCREENSHOT = "screenshot";

    public static Configuration config;
    private static File configFile;

    // ---- 缩放 ----
    /** 最小 FOV 倍率（放大到极致，看得最远），默认 0.01 即 100 倍 */
    public static float zoomMin = 0.01F;
    /** 最大 FOV 倍率（>1.0 为广角缩小，拍合影可容纳更多人），默认 2.0 即约 140° */
    public static float zoomMax = 2.0F;
    /** 按下按键时的初始倍率 */
    public static float zoomDefault = 0.4F;
    /** 滚轮单格缩放倍率（乘性）：每格放大/缩小为原来的 step 倍，各倍率下步进一致 */
    public static float zoomWheelStep = 1.2F;
    /** 过渡平滑速度（越大越快） */
    public static float zoomSmoothSpeed = 0.12F;
    /** 缩放时是否按比例调整鼠标灵敏度，便于精细操作 */
    public static boolean zoomAdjustSensitivity = true;

    // ---- 高清截图 ----
    /** 截图分辨率倍率（相对当前窗口） */
    public static double shotScale = 4.0D;
    /** 单边最大像素 */
    public static int shotMaxDimension = 16384;
    /** 总像素上限（防止爆显存/内存），约 128MP */
    public static int shotMaxPixels = 134217728;
    /** 截图时是否自动隐藏 HUD（物品栏、信息栏等） */
    public static boolean shotHideGUI = true;
    /** 截图时是否自动隐藏玩家/实体名字标签（头顶 ID）。默认 false：ID 照常显示 */
    public static boolean shotHideNameTags = false;

    public static void init(File file) {
        configFile = file;
        if (config == null) {
            config = new Configuration(file);
            load();
        }
    }

    public static File getConfigFile() {
        return configFile;
    }

    public static void load() {
        config.load();
        readValues();
        if (config.hasChanged()) {
            config.save();
        }
    }

    /** 从内存中的 Configuration（可能被配置界面即时修改）刷新静态字段，并持久化到磁盘 */
    public static void syncFromConfig() {
        readValues();
        config.save();
    }

    private static void readValues() {
        zoomMin = (float) config.get(CATEGORY_ZOOM, "minFovFactor", 0.01D,
                "最小 FOV 倍率（0.01 表示放大 100 倍，看得最远；0.05 表示 20 倍）。").getDouble(0.01D);
        zoomMax = (float) config.get(CATEGORY_ZOOM, "maxFovFactor", 2.0D,
                "最大 FOV 倍率（1.0 表示不缩放，2.0 表示广角约 140°，拍合影可容纳更多人）。").getDouble(2.0D);
        zoomDefault = (float) config.get(CATEGORY_ZOOM, "defaultFovFactor", 0.4D,
                "按下缩放键时的初始倍率。").getDouble(0.4D);
        zoomWheelStep = (float) config.get(CATEGORY_ZOOM, "wheelStepFactor", 1.2D,
                "滚轮每格缩放倍率（乘性）。1.2 表示每格将视野倍率乘以或除以 1.2，各倍率下步进一致；1.05 更精细，2.0 更粗。").getDouble(1.2D);
        zoomSmoothSpeed = (float) config.get(CATEGORY_ZOOM, "smoothSpeed", 0.12D,
                "FOV 过渡平滑速度（0~1，越大过渡越快）。").getDouble(0.12D);
        zoomAdjustSensitivity = config.get(CATEGORY_ZOOM, "adjustSensitivity", true,
                "缩放时是否按比例调整鼠标灵敏度，方便看清远处细节时精准操作。").getBoolean(true);

        shotScale = config.get(CATEGORY_SCREENSHOT, "scale", 4.0D,
                "高清截图分辨率倍率：截图尺寸 = 当前窗口尺寸 x 倍率。4 表示 4x 超采样。").getDouble(4.0D);
        shotMaxDimension = config.get(CATEGORY_SCREENSHOT, "maxDimension", 16384,
                "截图单边最大像素数，防止超出显卡/内存能力。").getInt(16384);
        shotMaxPixels = config.get(CATEGORY_SCREENSHOT, "maxPixels", 134217728,
                "截图总像素数上限（宽x高），防止内存溢出。默认约 1.34 亿像素。").getInt(134217728);
        shotHideGUI = config.get(CATEGORY_SCREENSHOT, "hideGui", true,
                "截图时自动隐藏 HUD（快捷栏、物品栏、右侧信息栏等），使截图画面干净。").getBoolean(true);
        shotHideNameTags = config.get(CATEGORY_SCREENSHOT, "hideNameTags", false,
                "截图时是否隐藏玩家/实体头顶的名字标签（玩家 ID）。默认 false：ID 照常显示。").getBoolean(false);

        // 参数合理性钳制
        if (!Float.isFinite(zoomMin)) zoomMin = 0.01F;
        if (!Float.isFinite(zoomMax)) zoomMax = 2F;
        if (!Float.isFinite(zoomDefault)) zoomDefault = 0.4F;
        if (!Float.isFinite(zoomWheelStep)) zoomWheelStep = 1.2F;
        if (!Float.isFinite(zoomSmoothSpeed)) zoomSmoothSpeed = 0.12F;
        if (!Double.isFinite(shotScale)) shotScale = 4D;
        zoomMin = clamp(zoomMin, 0.01F, 0.99F);
        zoomMax = clamp(zoomMax, zoomMin, 2.5F);
        zoomDefault = clamp(zoomDefault, zoomMin, zoomMax);
        zoomWheelStep = clamp(zoomWheelStep, 1.05F, 3.0F);
        zoomSmoothSpeed = clamp(zoomSmoothSpeed, 0.01F, 1.0F);
        shotScale = Math.max(0.5D, Math.min(8.0D, shotScale));
        shotMaxDimension = Math.max(512, Math.min(16384, shotMaxDimension));
        shotMaxPixels = Math.max(1024 * 1024, Math.min(134217728, shotMaxPixels));
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
