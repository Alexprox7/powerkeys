package dev.powerkeys.ants.test;

/** Reaches the package-private safety check through the public ant (tests only). */
final class Access {
    static boolean canGrab(dev.powerkeys.ants.GiantAnt ant, net.minecraft.world.entity.Entity e) {
        return ant.canCarry(e);
    }
}
