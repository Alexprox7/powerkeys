package dev.powerkeys.ants;

import java.util.EnumSet;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;

/**
 * Caravan: a tamed ant that is not sitting follows its owner in single file. Each ant follows the nearest
 * caravan member that is closer to the owner than itself, so they line up instead of crowding the owner.
 */
final class CaravanGoal extends Goal {
    private final GiantAnt ant;
    private Entity leader;
    private int repath;

    CaravanGoal(GiantAnt ant) {
        this.ant = ant;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    private Player owner() {
        return ant.getOwnerUUID() == null ? null : ant.level().getPlayerByUUID(ant.getOwnerUUID());
    }

    private Entity findLeader(Player owner) {
        Entity head = owner.getVehicle() != null ? owner.getVehicle() : owner;
        double mine = ant.distanceToSqr(head);
        Entity best = head;
        double bestDist = mine;
        for (GiantAnt other : ant.level().getEntitiesOfClass(GiantAnt.class, ant.getBoundingBox().inflate(24))) {
            if (other == ant || other == head || !other.inCaravanOf(owner) || other.distanceToSqr(head) >= mine) continue;
            double d = ant.distanceToSqr(other);
            if (d < bestDist) { best = other; bestDist = d; }
        }
        return best;
    }

    @Override
    public boolean canUse() {
        Player owner = owner();
        if (owner == null || !ant.inCaravanOf(owner) || ant.distanceToSqr(owner) > 64 * 64) return false;
        leader = findLeader(owner);
        return ant.distanceToSqr(leader) > 3.5 * 3.5;
    }

    @Override
    public boolean canContinueToUse() {
        Player owner = owner();
        return owner != null && ant.inCaravanOf(owner) && leader.isAlive() && ant.distanceToSqr(leader) > 2.5 * 2.5 && ant.distanceToSqr(owner) < 64 * 64;
    }

    @Override
    public void start() {
        repath = 0;
    }

    @Override
    public void stop() {
        ant.getNavigation().stop();
    }

    @Override
    public void tick() {
        ant.getLookControl().setLookAt(leader, 10, ant.getMaxHeadXRot());
        if (--repath <= 0) {
            repath = 10;
            Player owner = owner();
            if (owner != null) leader = findLeader(owner);
            double far = ant.distanceToSqr(leader);
            ant.getNavigation().moveTo(leader, far > 12 * 12 ? 1.6 : 1.2);
        }
    }
}
