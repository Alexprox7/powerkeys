package dev.powerkeys;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.WindCharge;
import net.minecraft.world.phys.Vec3;

/** Generic launcher: fires any entity listed in config "projectiles" where the player looks. */
public final class Projectiles {
    private Projectiles() {}

    static void fire(ServerPlayer p, String id) {
        Double speed = PkConfig.INSTANCE.projectiles.get(id);
        Identifier rl = Identifier.tryParse(id);
        // the id comes from the client: only server-configured entries are launchable
        if (speed == null || rl == null) {
            Companions.msg(p, Component.translatable("msg.powerkeys.bad_projectile", id));
            return;
        }
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(rl).orElse(null);
        ServerLevel level = p.level();
        Entity e = type == null ? null : type.create(level, EntitySpawnReason.TRIGGERED);
        if (e == null || e instanceof LivingEntity) {
            if (e != null) e.discard();
            Companions.msg(p, Component.translatable("msg.powerkeys.bad_projectile", id));
            return;
        }
        Vec3 look = p.getLookAngle();
        Vec3 pos = p.getEyePosition().add(look.scale(1.2));
        e.snapTo(pos.subtract(0, e.getBbHeight() / 2, 0), p.getYRot(), p.getXRot());
        if (e instanceof Projectile pr) {
            pr.setOwner(p);
            pr.shootFromRotation(p, p.getXRot(), p.getYRot(), 0f, speed.floatValue(), 0.5f);
            if (pr instanceof AbstractArrow a) a.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        } else {
            e.setDeltaMovement(look.scale(speed));
            if (e instanceof PrimedTnt t) t.setFuse(40);
        }
        level.addFreshEntity(e);
        SoundEvent sound = e instanceof AbstractArrow ? SoundEvents.ARROW_SHOOT
                : e instanceof WindCharge ? SoundEvents.WIND_CHARGE_THROW
                : e instanceof AbstractHurtingProjectile ? SoundEvents.BLAZE_SHOOT
                : SoundEvents.SNOWBALL_THROW;
        level.playSound(null, p.getX(), p.getY(), p.getZ(), sound, SoundSource.PLAYERS, 0.8f, 0.9f + level.getRandom().nextFloat() * 0.2f);
    }

    /** Removes the player's own flying projectiles (and launched TNT) nearby. */
    static void clear(ServerPlayer p) {
        int n = 0;
        for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(64),
                e -> (e instanceof Projectile pr && pr.getOwner() == p) || e instanceof PrimedTnt)) {
            e.discard();
            n++;
        }
        Companions.msg(p, Component.translatable("msg.powerkeys.cleared", n));
    }
}
