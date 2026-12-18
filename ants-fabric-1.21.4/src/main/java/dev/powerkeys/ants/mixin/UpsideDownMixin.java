package dev.powerkeys.ants.mixin;

import dev.powerkeys.ants.GiantAnt;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A giant ant on the ceiling and its rider are drawn upside down (the vanilla "Dinnerbone" flip), for everyone. */
@Mixin(LivingEntityRenderer.class)
abstract class UpsideDownMixin {
    @Inject(method = "isEntityUpsideDown", at = @At("HEAD"), cancellable = true)
    private static void powerkeysAnts$ceiling(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        if (e instanceof GiantAnt a && a.isOnCeiling() || e.getVehicle() instanceof GiantAnt v && v.isOnCeiling()) cir.setReturnValue(true);
    }
}
