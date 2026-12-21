package com.yuno.groupphoto.client.gui;

import java.util.ArrayList;
import java.util.List;

import com.yuno.groupphoto.GroupPhotoConfig;
import com.yuno.groupphoto.GroupPhotoMod;

import cpw.mods.fml.client.config.GuiConfig;
import cpw.mods.fml.client.config.IConfigElement;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.common.config.ConfigElement;

/**
 * 模组配置界面（主界面 -> Mods -> 合影 -> Config）。
 */
public class GuiGroupPhotoConfig extends GuiConfig {

    @SuppressWarnings("rawtypes")
    public GuiGroupPhotoConfig(GuiScreen parent) {
        super(parent, getConfigElements(), GroupPhotoMod.MODID, false, false,
                GuiConfig.getAbridgedConfigPath(GroupPhotoConfig.getConfigFile().getAbsolutePath()));
    }

    @SuppressWarnings("rawtypes")
    private static List<IConfigElement> getConfigElements() {
        List<IConfigElement> list = new ArrayList<IConfigElement>();
        list.add(new ConfigElement(GroupPhotoConfig.config.getCategory(GroupPhotoConfig.CATEGORY_ZOOM)));
        list.add(new ConfigElement(GroupPhotoConfig.config.getCategory(GroupPhotoConfig.CATEGORY_SCREENSHOT)));
        return list;
    }
}
