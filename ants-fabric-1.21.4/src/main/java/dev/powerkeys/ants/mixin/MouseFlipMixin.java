package dev.powerkeys.ants.mixin;

import dev.powerkeys.ants.client.CeilingCamera;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** With the view rolled upside down, mouse movement is mirrored back so it still feels natural. */
@Mixin(Entity.class)
abstract class MouseFlipMixin {
    @ModifyVariable(method = "turn", at = @At("HEAD"), ordinal = 0, argsOnly = true)
    private double powerkeysAnts$yaw(double d) {
        return (Object) this instanceof LocalPlayer && CeilingCamera.flipped() ? -d : d;
    }

    @ModifyVariable(method = "turn", at = @At("HEAD"), ordinal = 1, argsOnly = true)
    private double powerkeysAnts$pitch(double d) {
        return (Object) this instanceof LocalPlayer && CeilingCamera.flipped() ? -d : d;
    }
}
