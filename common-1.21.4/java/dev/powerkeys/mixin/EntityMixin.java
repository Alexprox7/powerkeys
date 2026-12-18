package dev.powerkeys.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityMixin {
    @Inject(method = "canAddPassenger", at = @At("HEAD"), cancellable = true)
    private void pk$allowDragonRider(Entity passenger, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof EnderDragon && passenger instanceof Player)
            cir.setReturnValue(((Entity) (Object) this).getPassengers().isEmpty());
    }
}
