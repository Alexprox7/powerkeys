package dev.powerkeys.fabric.compat;

import dev.powerkeys.MountCompat;
import icy.betterhorses.net.IHorseData;
import icy.betterhorses.net.feature.HorseCombat;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.AbstractHorse;

/**
 * Icy's Better Horses: a horse given the Universal Saddle is fully bonded at once (all hearts, so every bond-tier
 * ability of its breed is unlocked) and, being ridden the PowerKeys way, answers Icy's own keys (gears, rear,
 * charge, free look), which need the rider at the reins. The mounted attack is the breed's kick.
 * Loaded only when Icy's Better Horses is installed.
 */
public final class IcyHorseMounts implements MountCompat {
    private static final int FULL_BOND = 100;
    private static final double KICK_REACH = 1.5;

    private IcyHorseMounts() {}

    public static void register() {
        MountCompat.ALL.add(new IcyHorseMounts());
    }

    @Override
    public void saddled(ServerPlayer rider, Mob mount) {
        if (!(mount instanceof AbstractHorse horse)) return;
        IHorseData data = IHorseData.of(horse);
        if (data.bh_getOwner() == null) data.bh_setOwner(rider.getUUID());
        data.bh_setBond(FULL_BOND);
    }

    @Override
    public boolean attack(ServerPlayer rider, Mob mount, LivingEntity target) {
        if (!(mount instanceof AbstractHorse horse)) return false;
        if (target == null || !HorseCombat.mayTarget(target)) {
            rider.displayClientMessage(Component.translatable("msg.powerkeys.mount_no_target"), true);
            return true;
        }
        double reach = horse.getBbWidth() + target.getBbWidth() / 2 + KICK_REACH; // from the hind legs, wherever it faces
        if (horse.distanceToSqr(target) > reach * reach) {
            rider.displayClientMessage(Component.translatable("msg.powerkeys.mount_too_far", target.getDisplayName()), true);
            return true;
        }
        HorseCombat.strike((ServerLevel) horse.level(), horse, IHorseData.of(horse), target);
        return true;
    }
}
