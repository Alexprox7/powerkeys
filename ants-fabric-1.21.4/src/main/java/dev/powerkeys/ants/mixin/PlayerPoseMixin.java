package dev.powerkeys.ants.mixin;

import dev.powerkeys.ants.GiantAnt;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** On a giant ant in low pose the rider lies flat (swimming pose), so head and camera fit 1-block tunnels. */
@Mixin(Player.class)
public abstract class PlayerPoseMixin {
    @Inject(method = "updatePlayerPose", at = @At("HEAD"), cancellable = true)
    private void ants$lieOnLowAnt(CallbackInfo ci) {
        Player self = (Player) (Object) this;
        if (self.getVehicle() instanceof GiantAnt ant && (ant.isLow() || ant.isOnCeiling())) {
            self.setPose(Pose.SWIMMING);
            ci.cancel();
        }
    }
}
