package dev.powerkeys.ants.mixin;

import dev.powerkeys.ants.client.CeilingCamera;
import net.minecraft.client.Camera;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ceiling walk: rolls the view slowly upside down (vanilla has no camera roll). */
@Mixin(Camera.class)
abstract class CameraRollMixin {
    @Shadow @Final private Quaternionf rotation;
    @Shadow @Final private Vector3f forwards;
    @Shadow @Final private Vector3f up;
    @Shadow @Final private Vector3f left;

    @Inject(method = "setRotation(FF)V", at = @At("TAIL"))
    private void powerkeysAnts$roll(float yRot, float xRot, CallbackInfo ci) {
        float roll = CeilingCamera.roll();
        if (roll == 0) return;
        rotation.rotateZ(roll);
        forwards.set(0, 0, -1).rotate(rotation);
        up.set(0, 1, 0).rotate(rotation);
        left.set(-1, 0, 0).rotate(rotation);
    }
}
