package dev.powerkeys.ants.client;

import dev.powerkeys.ants.AntsConfig;
import dev.powerkeys.ants.GiantAnt;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/** Camera roll for the ceiling walk: eases to upside down over about two seconds, and back. */
public final class CeilingCamera {
    private static float roll, prevRoll;

    private CeilingCamera() {}

    static void tick(Minecraft mc) {
        prevRoll = roll;
        boolean on = AntsConfig.ceilingCameraRoll && mc.player != null && mc.player.getVehicle() instanceof GiantAnt a && a.isOnCeiling();
        float target = on ? Mth.PI : 0;
        roll += Mth.clamp(target - roll, -0.08F, 0.08F);
    }

    public static float roll() {
        return Mth.lerp(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true), prevRoll, roll);
    }

    public static boolean flipped() {
        return roll > Mth.HALF_PI;
    }
}
