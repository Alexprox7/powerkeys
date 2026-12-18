package dev.powerkeys.ants.mixin;

import dev.powerkeys.ants.AntsMod;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.equipment.Equippable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Vanilla horse armor is reserved to the horse; the giant ant may wear it too. */
@Mixin(Equippable.class)
public abstract class EquippableMixin {
    @Inject(method = "canBeEquippedBy", at = @At("HEAD"), cancellable = true)
    private void ants$giantAntWearsHorseArmor(EntityType<?> type, CallbackInfoReturnable<Boolean> cir) {
        Equippable self = (Equippable) (Object) this;
        if ((type == AntsMod.GIANT_ANT || type == AntsMod.WINGED_ANT || type == AntsMod.QUEEN_ANT) && self.slot() == EquipmentSlot.BODY && self.allowedEntities()
                .map(set -> set.contains(EntityType.HORSE.builtInRegistryHolder())).orElse(false)) cir.setReturnValue(true);
    }
}
