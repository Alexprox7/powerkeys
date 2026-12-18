package dev.powerkeys;

import dev.powerkeys.mixin.LivingEntityAccessor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.breeze.Breeze;
import net.minecraft.world.entity.projectile.DragonFireball;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.windcharge.BreezeWindCharge;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Universal riding: any mob with a player on top becomes player-controlled, horse style.
 * The rider's client simulates the movement (like vanilla horses), the server only accepts it.
 */
public final class Mounts {
    private static final ResourceLocation STEP_ID = PowerKeys.id("mount_step");
    private static final Set<Mob> RIDDEN = Collections.newSetFromMap(new WeakHashMap<>());

    private Mounts() {}

    /**
     * Any mob with a player on top, except native mounts; a tamed horse without a vanilla saddle counts too (the
     * Universal Saddle tames it), decided from synced state so the rider's client steers it like the server.
     */
    public static boolean isUniversalMount(Entity e) {
        return e instanceof Mob m && m.getFirstPassenger() instanceof Player && (!m.getType().is(PowerKeys.NATIVE_MOUNTS)
                || m instanceof net.minecraft.world.entity.animal.horse.AbstractHorse h && h.isTamed() && !h.isSaddled());
    }

    public static boolean isFlyer(Mob m) {
        return m.getType().is(PowerKeys.FLYING_MOUNTS) || m instanceof FlyingMob;
    }

    private static boolean isSwimmer(Mob m) {
        return m.getType().is(PowerKeys.SWIMMING_MOUNTS) || m instanceof WaterAnimal;
    }

    /** Flyers always, swimmers while in water: steer in 3D where the rider looks. */
    private static boolean steersIn3d(Mob m) {
        return isFlyer(m) || (isSwimmer(m) && m.isInWater());
    }

    public static Vec3 riddenInput(Mob m, Player p) {
        if (!MountCompat.canWalkAll(m)) return Vec3.ZERO;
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
        for (MountCompat c : MountCompat.ALL) c.tickRidden(m, p);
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
        boolean jump = ((LivingEntityAccessor) p).pk$isJumping();
        if (!isFlyer(m) && !isSwimmer(m) && m.getFluidHeight(FluidTags.WATER) > m.getFluidJumpThreshold())
            m.addDeltaMovement(new Vec3(0, 0.08, 0));
        if (m instanceof Spider && m.horizontalCollision && p.zza > 0) {
            Vec3 v = m.getDeltaMovement();
            m.setDeltaMovement(v.x, Math.max(v.y, 0.2), v.z);
        }
        if (!m.level().isClientSide) {
            RIDDEN.add(m);
            return;
        }
        if (!m.isControlledByLocalInstance()) return;

        if (steersIn3d(m)) {
            Vec3 look = p.getLookAngle();
            Vec3 left = new Vec3(look.z, 0, -look.x);
            Vec3 dir = look.scale(p.zza).add(left.scale(p.xxa));
            double speed = PkConfig.INSTANCE.flySpeed * (RideClientState.sprint ? 1.8 : 1.0) * (isFlyer(m) ? 1.0 : 0.7);
            Vec3 target = dir.lengthSqr() > 1.0E-4 ? dir.normalize().scale(speed) : Vec3.ZERO;
            if (jump) target = target.add(0, speed * 0.6, 0);
            m.setDeltaMovement(m.getDeltaMovement().lerp(target, 0.25));
        } else if (jump && m.onGround() && MountCompat.canWalkAll(m)) {
            Vec3 v = m.getDeltaMovement();
            Vec3 boost = p.getLookAngle().multiply(1, 0, 1).scale(p.zza > 0 ? 0.3 : 0);
            m.setDeltaMovement(v.x + boost.x, PkConfig.INSTANCE.jumpStrength, v.z + boost.z);
            m.hasImpulse = true;
        }
    }

    public static void steerDragonServer(EnderDragon dragon) {
        if (dragon.level().isClientSide || !isUniversalMount(dragon)
                || !(dragon.getControllingPassenger() instanceof ServerPlayer rider)) return;
        var input = rider.getLastClientInput();
        float forward = (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0);
        float strafe = (input.right() ? 1 : 0) - (input.left() ? 1 : 0);
        Vec3 look = rider.getLookAngle();
        Vec3 left = new Vec3(look.z, 0, -look.x);
        Vec3 direction = look.scale(forward).add(left.scale(strafe));
        double speed = PkConfig.INSTANCE.flySpeed * (input.sprint() ? 1.8 : 1.0);
        Vec3 motion = direction.lengthSqr() > 1.0E-4 ? direction.normalize().scale(speed) : Vec3.ZERO;
        if (input.jump()) motion = motion.add(0, speed * 0.6, 0);
        dragon.setNoGravity(true);
        dragon.setYRot(rider.getYRot());
        dragon.yRotO = dragon.getYRot();
        dragon.setXRot(rider.getXRot() * 0.5f);
        dragon.yBodyRot = dragon.getYRot();
        dragon.yHeadRot = dragon.getYRot();
        dragon.setDeltaMovement(motion);
        dragon.hasImpulse = true;
        dragon.hurtMarked = true;
    }

    /** Living entity the rider looks at within 32 blocks, never the mount or a friend. */
    private static LivingEntity lookedTarget(ServerPlayer rider, Mob mount) {
        Vec3 start = rider.getEyePosition();
        Vec3 end = start.add(rider.getLookAngle().scale(32));
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(rider, start, end,
                rider.getBoundingBox().expandTowards(end.subtract(start)).inflate(1),
                e -> e instanceof LivingEntity && e != mount && e.isAlive() && e.isPickable()
                        && !Companions.isFriendly(e, rider.getUUID()), 32 * 32);
        return hit == null ? null : (LivingEntity) hit.getEntity();
    }

    /** Special-move key: only mounts with an integration (see {@link MountCompat}) have special moves. */
    static void special(ServerPlayer rider) {
        if (!(rider.getVehicle() instanceof Mob mount) || !isUniversalMount(mount)) return;
        LivingEntity target = lookedTarget(rider, mount);
        for (MountCompat c : MountCompat.ALL) if (c.special(rider, mount, target)) return;
    }

    /** Empty-hand right-click prefers melee in range, then uses the ridden mob's projectile. */
    static void attack(ServerPlayer rider) {
        if (!(rider.getVehicle() instanceof Mob mount) || !isUniversalMount(mount)) return;
        if (mount instanceof Creeper creeper) {
            creeper.ignite();
            return;
        }
        LivingEntity target = lookedTarget(rider, mount);
        for (MountCompat c : MountCompat.ALL) if (c.attack(rider, mount, target)) return;
        double meleeRange = target == null ? 0 : mount.getBbWidth() + target.getBbWidth() + 2;
        AttributeInstance damage = mount.getAttribute(Attributes.ATTACK_DAMAGE);
        if (target != null && damage != null && damage.getValue() > 0
                && mount.distanceToSqr(target) <= meleeRange * meleeRange) {
            mount.doHurtTarget((ServerLevel) mount.level(), target);
            return;
        }
        if (target != null && mount instanceof Shulker shulker) {
            ((ServerLevel) mount.level()).addFreshEntity(new ShulkerBullet(mount.level(), shulker, target, Direction.Axis.Y));
            return;
        }
        // Every other mob shoots its own projectile the same way, aimed at the target or where the rider looks.
        fireToward(rider, mount, target == null ? rider.getLookAngle()
                : target.getEyePosition().subtract(mount.getEyePosition()));
    }

    private static void fireToward(ServerPlayer rider, Mob mount, Vec3 look) {
        Vec3 direction = look.normalize();
        ServerLevel level = (ServerLevel) mount.level();
        if (mount instanceof Shulker shulker) {
            ShulkerBullet bullet = new ShulkerBullet(level, shulker, null, Direction.Axis.Y);
            bullet.setPos(mount.getX(), mount.getEyeY(), mount.getZ());
            bullet.setDeltaMovement(direction.scale(0.5));
            level.addFreshEntity(bullet);
        } else if (mount instanceof SnowGolem) {
            Snowball snowball = new Snowball(level, mount, new ItemStack(Items.SNOWBALL));
            snowball.setPos(mount.getX(), mount.getEyeY() - 0.1, mount.getZ());
            snowball.setDeltaMovement(direction.scale(1.5));
            level.addFreshEntity(snowball);
        } else if (mount instanceof Guardian guardian) {
            fireGuardianBeam(rider, guardian, direction);
        } else if (mount instanceof Warden warden) {
            fireWardenSonicBoom(rider, warden, direction);
        } else if (mount instanceof Witch) {
            fireWitchPotion(mount, direction);
        } else if (mount instanceof Llama llama) {
            fireLlamaSpit(llama, direction);
        } else if (mount instanceof Blaze) {
            level.addFreshEntity(new SmallFireball(level, mount, direction));
        } else if (mount instanceof Ghast) {
            LargeFireball fireball = new LargeFireball(level, mount, direction, 1);
            // spawn ahead like vanilla, so the fireball does not hit the rider sitting on top
            fireball.setPos(mount.getX() + direction.x * 4, mount.getY(0.5) + 0.5, mount.getZ() + direction.z * 4);
            level.addFreshEntity(fireball);
        } else if (mount instanceof WitherBoss) {
            level.addFreshEntity(new net.minecraft.world.entity.projectile.WitherSkull(level, mount, direction));
        } else if (mount instanceof EnderDragon) {
            DragonFireball fireball = new DragonFireball(level, mount, direction);
            fireball.setPos(mount.getX() + direction.x * 6, mount.getY() + 2, mount.getZ() + direction.z * 6);
            level.addFreshEntity(fireball);
            level.levelEvent(null, 1017, mount.blockPosition(), 0); // vanilla dragon shoot sound
        } else if (mount instanceof Breeze breeze) {
            BreezeWindCharge charge = new BreezeWindCharge(breeze, level);
            charge.shoot(direction.x, direction.y, direction.z, 1.2f, 0);
            level.addFreshEntity(charge);
        } else if (mount instanceof Evoker) {
            fireFangLine(rider, mount, direction);
        } else if (!fireEquippedRangedWeapon(mount, direction) && mount instanceof RangedAttackMob) {
            Arrow arrow = new Arrow(level, mount, new ItemStack(Items.ARROW), null);
            arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
            arrow.shoot(direction.x, direction.y, direction.z, 1.6f, 0);
            level.addFreshEntity(arrow);
        }
    }

    private static boolean fireEquippedRangedWeapon(Mob mount, Vec3 direction) {
        ServerLevel level = (ServerLevel) mount.level();
        ItemStack weapon = mount.getMainHandItem();
        if (weapon.is(Items.TRIDENT)) {
            ThrownTrident trident = new ThrownTrident(level, mount, weapon.copy());
            trident.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
            trident.shoot(direction.x, direction.y, direction.z, 2.5f, 0);
            level.addFreshEntity(trident);
            return true;
        }
        if (weapon.is(Items.BOW) || weapon.is(Items.CROSSBOW)) {
            Arrow arrow = new Arrow(level, mount, new ItemStack(Items.ARROW), weapon.copy());
            arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
            arrow.shoot(direction.x, direction.y, direction.z, weapon.is(Items.CROSSBOW) ? 3.15f : 1.6f, 0);
            level.addFreshEntity(arrow);
            return true;
        }
        return false;
    }

    private static void fireGuardianBeam(ServerPlayer rider, Guardian guardian, Vec3 direction) {
        ServerLevel level = (ServerLevel) guardian.level();
        Vec3 start = guardian.getEyePosition();
        Vec3 end = start.add(direction.normalize().scale(16));
        var block = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, guardian));
        if (block.getType() != HitResult.Type.MISS) end = block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(guardian, start, end,
                guardian.getBoundingBox().expandTowards(end.subtract(start)).inflate(1),
                e -> e instanceof LivingEntity && e != guardian && e.isAlive() && e.isPickable()
                        && !Companions.isFriendly(e, rider.getUUID()), start.distanceToSqr(end));
        Vec3 impact = hit == null ? end : hit.getLocation();
        if (hit != null) {
            AttributeInstance attack = guardian.getAttribute(Attributes.ATTACK_DAMAGE);
            float damage = (float) (attack == null ? 6 : attack.getValue());
            ((LivingEntity) hit.getEntity()).hurtServer(level, level.damageSources().indirectMagic(guardian, guardian), damage);
        }
        for (int i = 1; i <= 24; i++) {
            Vec3 point = start.lerp(impact, i / 24.0);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
        level.playSound(null, guardian.blockPosition(), SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE, 1f, 1f);
    }

    private static void fireWardenSonicBoom(ServerPlayer rider, Warden warden, Vec3 direction) {
        ServerLevel level = (ServerLevel) warden.level();
        Vec3 start = warden.getEyePosition();
        Vec3 end = start.add(direction.normalize().scale(15));
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(warden, start, end,
                warden.getBoundingBox().expandTowards(end.subtract(start)).inflate(1),
                e -> e instanceof LivingEntity && e != warden && e.isAlive() && e.isPickable()
                        && !Companions.isFriendly(e, rider.getUUID()), 15 * 15);
        Vec3 impact = hit == null ? end : hit.getLocation();
        if (hit != null)
            ((LivingEntity) hit.getEntity()).hurtServer(level, level.damageSources().sonicBoom(warden), 10f);
        level.sendParticles(ParticleTypes.SONIC_BOOM, impact.x, impact.y, impact.z, 1, 0, 0, 0, 0);
        level.playSound(null, warden.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 3f, 1f);
    }

    /** Evoker line of 16 fangs; owned by the rider so the fangs skip the rider and their companions. */
    static void fireFangLine(ServerPlayer rider, Entity evoker, Vec3 direction) {
        ServerLevel level = (ServerLevel) evoker.level();
        Vec3 flat = new Vec3(direction.x, 0, direction.z);
        if (flat.lengthSqr() < 1.0E-4) flat = evoker.getLookAngle().multiply(1, 0, 1);
        flat = flat.normalize();
        float yaw = (float) Mth.atan2(flat.z, flat.x);
        for (int i = 0; i < 16; i++) {
            double x = evoker.getX() + flat.x * (1.25 * (i + 1)), z = evoker.getZ() + flat.z * (1.25 * (i + 1));
            Double y = Powers.groundY(level, x, evoker.getY(), z);
            if (y != null) level.addFreshEntity(new EvokerFangs(level, x, y, z, yaw, i, rider));
        }
        level.playSound(null, evoker.blockPosition(), SoundEvents.EVOKER_CAST_SPELL, SoundSource.HOSTILE, 1f, 1f);
    }

    private static void fireLlamaSpit(Llama llama, Vec3 direction) {
        LlamaSpit spit = new LlamaSpit(llama.level(), llama);
        spit.shoot(direction.x, direction.y, direction.z, 1.5f, 0);
        llama.level().addFreshEntity(spit);
    }

    private static void fireWitchPotion(Mob witch, Vec3 direction) {
        ItemStack stack = new ItemStack(Items.SPLASH_POTION);
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.HARMING));
        ThrownPotion potion = new ThrownPotion(witch.level(), witch, stack);
        potion.setDeltaMovement(direction.normalize().scale(0.75));
        witch.level().addFreshEntity(potion);
    }

    /** Server tick: undo the riding tweaks once the player gets off. */
    static void tick() {
        for (Mob m : new ArrayList<>(RIDDEN)) {
            if (m.isRemoved() || !isUniversalMount(m)) {
                RIDDEN.remove(m);
                AttributeInstance step = m.getAttribute(Attributes.STEP_HEIGHT);
                if (step != null) step.removeModifier(STEP_ID);
                if (isFlyer(m) && !(m instanceof FlyingMob)) m.setNoGravity(false);
            }
        }
    }
}
