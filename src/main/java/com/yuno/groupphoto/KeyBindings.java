package com.yuno.groupphoto;

import net.minecraft.client.settings.KeyBinding;

import org.lwjgl.input.Keyboard;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * 按键绑定：
 *  缩放     —— 按住生效，滚轮可双向调整倍率（上滚放大、下滚缩小广角），默认 ~ (KEY_GRAVE)
 *  高清截图 —— 按下生效，默认 F7
 *  自由相机 —— 按下切换，镜头脱离人物自由取景，默认 F4
 * 三个按键都可以在游戏内 选项 -> 控制 中自行修改。
 */
@SideOnly(Side.CLIENT)
public class KeyBindings {

    public static final String CATEGORY = "合影";

    public static KeyBinding zoomKey = new KeyBinding(
            "缩放（按住）", Keyboard.KEY_GRAVE, CATEGORY);

    public static KeyBinding screenshotKey = new KeyBinding(
            "高清截图", Keyboard.KEY_F7, CATEGORY);

    public static KeyBinding cameraKey = new KeyBinding(
            "自由相机", Keyboard.KEY_F4, CATEGORY);
}