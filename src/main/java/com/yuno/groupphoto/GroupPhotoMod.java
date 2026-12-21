package com.yuno.groupphoto;

import java.io.File;

import com.yuno.groupphoto.client.KeyInputHandler;

import cpw.mods.fml.client.event.ConfigChangedEvent;
import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.Mod.EventHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;

import net.minecraftforge.common.MinecraftForge;

/** 合影的客户端入口，注册缩放、自由相机和截图。 */
@Mod(modid = GroupPhotoMod.MODID, name = GroupPhotoMod.NAME, version = GroupPhotoMod.VERSION,
        acceptedMinecraftVersions = "[1.7.10]",
        guiFactory = "com.yuno.groupphoto.client.gui.ConfigGuiFactory")
public class GroupPhotoMod {

    public static final String MODID = "groupphoto";
    public static final String NAME = "合影";
    public static final String VERSION = "1.0.1";

    @EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        // 配置文件 config/groupphoto.cfg（由 modid 自动生成）
        GroupPhotoConfig.init(event.getSuggestedConfigurationFile());
    }

    @EventHandler
    public void init(FMLInitializationEvent event) {
        // 纯客户端模组：服务端一律不加载任何客户端类
        if (event.getSide() != Side.CLIENT) {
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
    public static final class ConfigListener {
        @SubscribeEvent
        public void onConfigChanged(ConfigChangedEvent.OnConfigChangedEvent event) {
            if (MODID.equals(event.modID)) {
                GroupPhotoConfig.syncFromConfig();
            }
        }
    }

    /** 供 ConfigGuiFactory 使用 */
    public static File getConfigFile() {
        return GroupPhotoConfig.getConfigFile();
    }
}
