package com.yuno.groupphoto;

import java.io.File;

import com.yuno.groupphoto.client.KeyInputHandler;

import cpw.mods.fml.client.event.ConfigChangedEvent;
import cpw.mods.fml.client.event.ConfigChangedEvent.OnConfigChangedEvent;
import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.Mod.EventHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;

import net.minecraftforge.common.MinecraftForge;

/**
 * 合影 (GroupPhoto) —— 纯客户端模组。
 * 功能：
 *  1. 缩放：按住按键平滑缩放视野，可放大看远处、也可缩小广角（拍合影），滚轮微调倍率；
 *  2. 高清截图：按更高分辨率重新渲染一帧并保存为 PNG，自动隐藏 HUD。
 */
@Mod(modid = GroupPhotoMod.MODID, name = GroupPhotoMod.NAME, version = GroupPhotoMod.VERSION,
        acceptedMinecraftVersions = "[1.7.10]",
        guiFactory = "com.yuno.groupphoto.client.gui.ConfigGuiFactory")
public class GroupPhotoMod {

    public static final String MODID = "groupphoto";
    public static final String NAME = "合影";
    public static final String VERSION = "1.0.0";

    @EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        // 配置文件 config/groupphoto.cfg（由 modid 自动生成）
        GroupPhotoConfig.init(event.getSuggestedConfigurationFile());
    }

    @EventHandler
    public void init(FMLInitializationEvent event) {
        // 纯客户端模组：服务端一律不加载任何客户端类
        if (FMLCommonHandler.instance().getEffectiveSide() != Side.CLIENT) {
            return;
        }
        ClientRegistry.registerKeyBinding(KeyBindings.zoomKey);
        ClientRegistry.registerKeyBinding(KeyBindings.screenshotKey);
        ClientRegistry.registerKeyBinding(KeyBindings.cameraKey);
        KeyInputHandler handler = new KeyInputHandler();
        FMLCommonHandler.instance().bus().register(handler);
        // 滚轮拦截事件走 Forge 事件总线（ForgeHooksClient.postMouseEvent 投递到 MinecraftForge.EVENT_BUS）
        MinecraftForge.EVENT_BUS.register(handler);
        FMLCommonHandler.instance().bus().register(new ConfigListener());
    }

    /** 配置界面点“完成”后，把新值刷新到运行内存并写盘 */
    private static class ConfigListener {
        @SubscribeEvent
        public void onConfigChanged(ConfigChangedEvent.OnConfigChangedEvent event) {
            if (event.modID.equals(MODID)) {
                GroupPhotoConfig.syncFromConfig();
            }
        }
    }

    /** 供 ConfigGuiFactory 使用 */
    public static File getConfigFile() {
        return GroupPhotoConfig.getConfigFile();
    }
}