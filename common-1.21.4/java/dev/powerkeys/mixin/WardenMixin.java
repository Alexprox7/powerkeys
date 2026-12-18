package dev.powerkeys.mixin;

import dev.powerkeys.Companions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Warden.class)
public abstract class WardenMixin {
    @Inject(method = "applyDarknessAround", at = @At("HEAD"), cancellable = true)
    private static void pk$keepCompanionWardenPeaceful(ServerLevel level, Vec3 pos, Entity source, int duration, CallbackInfo ci) {
        if (source instanceof Warden && Companions.ownerOf(source) != null) ci.cancel();
    }
}
