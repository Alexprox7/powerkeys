package dev.powerkeys;

import dev.powerkeys.mixin.LivingEntityAccessor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Universal riding: any mob with a player on top becomes player-controlled, horse style.
 * The rider's client simulates the movement (like vanilla horses), the server only accepts it.
 */
public final class Mounts {
    private static final ResourceLocation STEP_ID = PowerKeys.id("mount_step");
    private static final Set<Mob> RIDDEN = Collections.newSetFromMap(new WeakHashMap<>());

    private Mounts() {}

    public static boolean isUniversalMount(Entity e) {
        return e instanceof Mob m && m.getFirstPassenger() instanceof Player && !m.getType().is(PowerKeys.NATIVE_MOUNTS);
    }

    public static boolean isFlyer(Mob m) {
        return m.getType().is(PowerKeys.FLYING_MOUNTS) || isFlyingMonster(m);
    }

    /** Ghasts and phantoms ignore gravity on their own. */
    private static boolean isFlyingMonster(Mob m) {
        return m instanceof Ghast || m instanceof Phantom;
    }

    private static boolean isSwimmer(Mob m) {
        return m.getType().is(PowerKeys.SWIMMING_MOUNTS) || m instanceof WaterAnimal;
    }

    /** Flyers always, swimmers while in water: steer in 3D where the rider looks. */
    private static boolean steersIn3d(Mob m) {
        return isFlyer(m) || (isSwimmer(m) && m.isInWater());
    }

    public static Vec3 riddenInput(Mob m, Player p) {
        if (steersIn3d(m)) return Vec3.ZERO;
        float forward = p.zza <= 0 ? p.zza * 0.5f : p.zza;
        return new Vec3(p.xxa * 0.5f, 0, forward);
    }

    public static float riddenSpeed(Mob m, Player p) {
        AttributeInstance a = m.getAttribute(Attributes.MOVEMENT_SPEED);
        double base = Mth.clamp(a == null ? 0.25 : a.getValue(), 0.2, 0.4);
        return (float) (base * PkConfig.INSTANCE.rideSpeedMultiplier * (RideClientState.sprint ? 1.6 : 1.0));
    }

    public static void tickRidden(Mob m, Player p) {
        m.setYRot(p.getYRot());
        m.yRotO = m.getYRot();
        m.setXRot(p.getXRot() * 0.5f);
        m.yBodyRot = m.getYRot();
        m.yHeadRot = m.getYRot();
        m.resetFallDistance();
        AttributeInstance step = m.getAttribute(Attributes.STEP_HEIGHT);
        if (step != null && !step.hasModifier(STEP_ID)) {
            step.addTransientModifier(new AttributeModifier(STEP_ID, PkConfig.INSTANCE.stepHeight, AttributeModifier.Operation.ADD_VALUE));
        }
        if (isFlyer(m)) m.setNoGravity(true);
        if (!m.level().isClientSide) {
            RIDDEN.add(m);
            return;
        }
        if (!m.isLocalInstanceAuthoritative()) return;

        boolean jump = ((LivingEntityAccessor) p).pk$isJumping();
        if (steersIn3d(m)) {
            Vec3 look = p.getLookAngle();
            Vec3 left = new Vec3(look.z, 0, -look.x);
            Vec3 dir = look.scale(p.zza).add(left.scale(p.xxa));
            double speed = PkConfig.INSTANCE.flySpeed * (RideClientState.sprint ? 1.8 : 1.0) * (isFlyer(m) ? 1.0 : 0.7);
            Vec3 target = dir.lengthSqr() > 1.0E-4 ? dir.normalize().scale(speed) : Vec3.ZERO;
            if (jump) target = target.add(0, speed * 0.6, 0);
            m.setDeltaMovement(m.getDeltaMovement().lerp(target, 0.25));
        } else if (jump && m.onGround()) {
            Vec3 v = m.getDeltaMovement();
            Vec3 boost = p.getLookAngle().multiply(1, 0, 1).scale(p.zza > 0 ? 0.3 : 0);
            m.setDeltaMovement(v.x + boost.x, PkConfig.INSTANCE.jumpStrength, v.z + boost.z);
            m.hasImpulse = true;
        }
    }

    /** Server tick: undo the riding tweaks once the player gets off. */
    static void tick() {
        for (Mob m : new ArrayList<>(RIDDEN)) {
            if (m.isRemoved() || !isUniversalMount(m)) {
                RIDDEN.remove(m);
                AttributeInstance step = m.getAttribute(Attributes.STEP_HEIGHT);
                if (step != null) step.removeModifier(STEP_ID);
                if (isFlyer(m) && !(isFlyingMonster(m))) m.setNoGravity(false);
            }
        }
    }
}
