package com.yuno.groupphoto.client;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

/**
 * 自由相机实体：一个不加入世界、不渲染、无碰撞的隐形“视角锚点”。
 * 用作 Minecraft.renderViewEntity，让渲染管线把镜头架到它的位置上。
 * 它只提供位置、朝向和眼高，供 EntityRenderer.orientCamera 计算镜头。
 */
public class CameraEntity extends EntityLivingBase {

    public CameraEntity(World world) {
        super(world);
        this.setSize(0.6F, 1.8F);
    }

    @Override
    public ItemStack getHeldItem() {
        return null;
    }

    @Override
    public ItemStack getEquipmentInSlot(int slot) {
        return null;
    }

    @Override
    public void setCurrentItemOrArmor(int slot, ItemStack item) {
    }

    @Override
    public ItemStack[] getLastActiveItems() {
        return new ItemStack[0];
    }

    /**
     * 眼高偏移。必须与玩家的 getEyeHeight() 保持一致，而不是 1.62。
     * 1.7.10 中玩家的 getEyeHeight() 返回 getDefaultEyeHeight() == 0.12F
     * （yOffset 才是 1.62，负责 boundingBox 与 orientCamera 的镜头高度）。
     * Neodymium 等渲染优化模组用 posY + getEyeHeight() 计算地形原点，
     * 若这里返回 1.62，地形会整体下沉约 1.5 格，导致实体/模组方块看起来高一格。
     */
    @Override
    public float getEyeHeight() {
        return 0.12F;
    }
}