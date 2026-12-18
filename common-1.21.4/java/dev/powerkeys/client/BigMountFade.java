package dev.powerkeys.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/** Which mounts turn see-through for the local rider in first person: anything big enough to fill the view (giants of other mods included). */
public final class BigMountFade {
    private BigMountFade() {}

    public static boolean fadedForLocalRider(Entity e) {
        if (!e.level().isClientSide || e.getBbWidth() < 2F && e.getBbHeight() < 2.5F) return false;
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && e.hasPassenger(mc.player) && mc.options.getCameraType().isFirstPerson();
    }
}
