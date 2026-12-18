package dev.powerkeys.mixin;

import dev.powerkeys.Mounts;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Mob.class)
public abstract class MobMixin {
    /** A player sitting on any mob steers it. */
    @Inject(method = "getControllingPassenger", at = @At("HEAD"), cancellable = true)
    private void pk$playerControls(CallbackInfoReturnable<LivingEntity> cir) {
        Mob self = (Mob) (Object) this;
        if (Mounts.isUniversalMount(self)) cir.setReturnValue((Player) self.getFirstPassenger());
    }

    /** The mount's own AI (goals and brain) is paused while ridden, so it never fights its rider. */
    @Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
    private void pk$pauseAi(CallbackInfo ci) {
        if (Mounts.isUniversalMount((Mob) (Object) this) && !dev.powerkeys.MountCompat.anyRunsAi((Mob) (Object) this)) ci.cancel();
    }
}
