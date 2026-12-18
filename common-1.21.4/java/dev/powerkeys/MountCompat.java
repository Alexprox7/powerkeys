package dev.powerkeys;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * Optional riding integrations for other mods' mobs (registered by the loader module only when that mod is
 * present, e.g. Mowzie's Mobs). Common code never references the other mod.
 */
public interface MountCompat {
    List<MountCompat> ALL = new CopyOnWriteArrayList<>();

    /** Mounted attack (empty-hand right-click); true when handled. {@code target} may be null. */
    default boolean attack(ServerPlayer rider, Mob mount, LivingEntity target) { return false; }

    /** Special-move key; true when handled. {@code target} may be null. */
    default boolean special(ServerPlayer rider, Mob mount, LivingEntity target) { return false; }

    /** True: the ridden mount's own AI keeps running this tick (an attack ordered by the rider is under way). */
    default boolean runAiWhileRidden(Mob mount) { return false; }

    /** False for mounts rooted in place (they still turn and attack). */
    default boolean canWalk(Mob mount) { return true; }

    /** Server: the Universal Saddle has just tamed and mounted this mob (e.g. a horse mod's own bond). */
    default void saddled(ServerPlayer rider, Mob mount) {}

    /** Every tick while ridden, on both sides. */
    default void tickRidden(Mob mount, Player rider) {}

    static boolean canWalkAll(Mob mount) {
        for (MountCompat c : ALL) if (!c.canWalk(mount)) return false;
        return true;
    }

    static boolean anyRunsAi(Mob mount) {
        for (MountCompat c : ALL) if (c.runAiWhileRidden(mount)) return true;
        return false;
    }
}
