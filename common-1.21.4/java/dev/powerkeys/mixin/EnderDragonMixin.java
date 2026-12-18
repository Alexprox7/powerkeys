package dev.powerkeys.mixin;

import dev.powerkeys.Mounts;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EnderDragon.class)
public abstract class EnderDragonMixin {
    @Inject(method = "aiStep", at = @At("TAIL"))
    private void pk$steerFromRider(CallbackInfo ci) {
        Mounts.steerDragonServer((EnderDragon) (Object) this);
    }
}
