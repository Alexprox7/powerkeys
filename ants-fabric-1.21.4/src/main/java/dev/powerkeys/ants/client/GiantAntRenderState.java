package dev.powerkeys.ants.client;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.item.ItemStack;

public class GiantAntRenderState extends LivingEntityRenderState {
    public boolean saddled, chest, sitting, low, steel;
    public ItemStack bodyArmor = ItemStack.EMPTY;
    public net.minecraft.world.level.block.state.BlockState cargoBlock;
    public net.minecraft.world.entity.Entity cargoMob;
    public boolean winged;
    public int flight;
    public float flightTilt, flightRoll;
}
