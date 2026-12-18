package dev.powerkeys.mixin.client;

import dev.powerkeys.client.BigMountFade;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Big mounts are drawn see-through for their own rider: the vanilla "invisible but visible" path, which both
 * LivingEntityRenderer and GeckoLib renderers honour (the giant ants do the same through their render state).
 */
@Mixin(Entity.class)
public abstract class EntityFadeMixin {
    @Inject(method = "isInvisible", at = @At("HEAD"), cancellable = true)
    private void pk$fadeForRider(CallbackInfoReturnable<Boolean> cir) {
        if (BigMountFade.fadedForLocalRider((Entity) (Object) this)) cir.setReturnValue(true);
    }

    @Inject(method = "isInvisibleTo", at = @At("HEAD"), cancellable = true)
    private void pk$stillVisibleToRider(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (BigMountFade.fadedForLocalRider((Entity) (Object) this)) cir.setReturnValue(false);
    }
}
