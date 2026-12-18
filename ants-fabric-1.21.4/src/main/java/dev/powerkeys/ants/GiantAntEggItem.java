package dev.powerkeys.ants;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/** Laid by a conquered queen: placed on a block it hatches a baby giant ant that is already yours. */
public class GiantAntEggItem extends Item {
    public GiantAntEggItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (!(ctx.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        BlockPos at = ctx.getClickedPos().relative(ctx.getClickedFace());
        GiantAnt baby = (level.random.nextInt(4) == 0 ? AntsMod.WINGED_ANT : AntsMod.GIANT_ANT).create(level, EntitySpawnReason.SPAWN_ITEM_USE); // one in four has wings
        if (baby == null) return InteractionResult.FAIL;
        baby.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, ctx.getRotation() + 180, 0);
        baby.setAge(-24000);
        if (ctx.getPlayer() != null) baby.tameWithName(ctx.getPlayer());
        level.addFreshEntity(baby);
        level.playSound(null, at, SoundEvents.TURTLE_EGG_HATCH, baby.getSoundSource(), 1, 1);
        ctx.getItemInHand().consume(1, ctx.getPlayer());
        return InteractionResult.SUCCESS;
    }
}
