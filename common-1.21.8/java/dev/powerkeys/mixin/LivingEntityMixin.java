package dev.powerkeys.mixin;

import dev.powerkeys.Mounts;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Default ride hooks of LivingEntity; horses, pigs and striders override them and stay untouched. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "tickRidden", at = @At("HEAD"))
    private void pk$tickRidden(Player player, Vec3 input, CallbackInfo ci) {
        if ((Object) this instanceof Mob m && Mounts.isUniversalMount(m)) Mounts.tickRidden(m, player);
    }

    @Inject(method = "getRiddenInput", at = @At("HEAD"), cancellable = true)
    private void pk$riddenInput(Player player, Vec3 input, CallbackInfoReturnable<Vec3> cir) {
        if ((Object) this instanceof Mob m && Mounts.isUniversalMount(m)) cir.setReturnValue(Mounts.riddenInput(m, player));
    }

    @Inject(method = "getRiddenSpeed", at = @At("HEAD"), cancellable = true)
    private void pk$riddenSpeed(Player player, CallbackInfoReturnable<Float> cir) {
        if ((Object) this instanceof Mob m && Mounts.isUniversalMount(m)) cir.setReturnValue(Mounts.riddenSpeed(m, player));
    }
}
