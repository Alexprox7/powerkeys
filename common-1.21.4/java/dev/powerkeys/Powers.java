package dev.powerkeys;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.entity.projectile.windcharge.WindCharge;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The powers from the old datapacks, as plain server logic: no mana, no scoreboards, no markers. */
public final class Powers {
    private static final class State {
        int forceFieldEnd, fangsEnd, combatEnd, debuffEnd;
        int thornPulses, nextThorn;
        int burstLeft, nextBurst;
        int biteUntil, witherUntil;
        String burstType;
    }

    private record ChorusShot(Snowball ball, UUID owner, Vec3[] last, int[] age) {}

    private static final Map<UUID, State> STATES = new HashMap<>();
    private static final List<ChorusShot> SHOTS = new ArrayList<>();
    private static final ResourceLocation GUARDIAN_HEALTH = PowerKeys.id("guardian_health");

    private Powers() {}

    private static State st(ServerPlayer p) {
        return STATES.computeIfAbsent(p.getUUID(), k -> new State());
    }

    static void forget(UUID player) {
        STATES.remove(player);
        FireExplosionPowers.forget(player);
        DeathHealingPowers.forget(player);
        IceWaterSlimePowers.forget(player);
        FloraPowers.forget(player);
        VoidGravityPowers.forget(player);
        TimeDimensionPowers.forget(player);
    }

    // ---- helpers -------------------------------------------------------------------------------

    static int now(ServerPlayer p) {
        return p.server.getTickCount();
    }

    static void effect(LivingEntity e, Holder<MobEffect> effect, int seconds, int amp) {
        e.addEffect(new MobEffectInstance(effect, seconds * 20, amp, false, true));
    }

    static void particles(ServerLevel l, ParticleOptions type, Vec3 at, int n, double spread, double speed) {
        l.sendParticles(type, at.x, at.y, at.z, n, spread, spread, spread, speed);
    }

    static void sound(ServerPlayer p, SoundEvent s, float vol, float pitch) {
        p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), s, SoundSource.PLAYERS, vol, pitch);
    }

    /** Living things the power may hit: not players, not the caster's companions. */
    static List<LivingEntity> foes(ServerPlayer p, Vec3 center, double r, boolean hostileOnly) {
        UUID id = p.getUUID();
        return p.serverLevel().getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(center, center).inflate(r),
                e -> e.isAlive() && !(e instanceof Player) && !Companions.isFriendly(e, id)
                        && (!hostileOnly || e instanceof Enemy) && e.position().distanceToSqr(center) <= r * r);
    }

    static void hurt(ServerPlayer p, LivingEntity e, float amount) {
        e.hurtServer(p.serverLevel(), p.damageSources().indirectMagic(p, p), amount);
    }

    // ---- powers --------------------------------------------------------------------------------

    static void forceField(ServerPlayer p) {
        st(p).forceFieldEnd = now(p) + 200;
        effect(p, MobEffects.HEALTH_BOOST, 10, 0);
        effect(p, MobEffects.REGENERATION, 10, 2);
        effect(p, MobEffects.DAMAGE_RESISTANCE, 10, 3);
        effect(p, MobEffects.ABSORPTION, 10, 2);
        effect(p, MobEffects.FIRE_RESISTANCE, 10, 0);
        effect(p, MobEffects.CONDUIT_POWER, 10, 0);
        p.removeEffect(MobEffects.BLINDNESS);
        p.removeEffect(MobEffects.DARKNESS);
        p.getFoodData().eat(6, 0.6f);
        particles(p.serverLevel(), ParticleTypes.TOTEM_OF_UNDYING, p.position().add(0, 1, 0), 50, 1.5, 0.3);
        sound(p, SoundEvents.TOTEM_USE, 0.7f, 1.2f);
        Companions.msg(p, Component.translatable("msg.powerkeys.force_field"));
    }

    static void areaFangs(ServerPlayer p) {
        State s = st(p);
        s.fangsEnd = now(p) + 200;
        fangRings(p);
        Companions.msg(p, Component.translatable("msg.powerkeys.area_fangs"));
    }

    private static void fangRings(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        int[][] rings = {{3, 8}, {5, 12}, {7, 16}};
        for (int r = 0; r < rings.length; r++) {
            int radius = rings[r][0], count = rings[r][1];
            for (int i = 0; i < count; i++) {
                double a = Math.PI * 2 * i / count;
                double x = p.getX() + Math.cos(a) * radius, z = p.getZ() + Math.sin(a) * radius;
                Double y = groundY(l, x, p.getY(), z);
                if (y != null) l.addFreshEntity(new EvokerFangs(l, x, y, z, (float) a, r * 3, p));
            }
        }
        sound(p, SoundEvents.EVOKER_CAST_SPELL, 1.5f, 1f);
        particles(l, ParticleTypes.WITCH, p.position().add(0, 1, 0), 40, 3, 0.2);
    }

    /** Top of the floor near y, like the evoker does, or null if there is none within 4 blocks. */
    static Double groundY(ServerLevel l, double x, double y, double z) {
        BlockPos pos = BlockPos.containing(x, y + 2, z);
        for (int i = 0; i < 7; i++, pos = pos.below()) {
            BlockPos below = pos.below();
            if (l.getBlockState(below).isFaceSturdy(l, below, Direction.UP) && l.isEmptyBlock(pos)) return (double) pos.getY();
        }
        return null;
    }

    static void chorusTeleport(ServerPlayer p) {
        particles(p.serverLevel(), ParticleTypes.PORTAL, p.position().add(0, 1, 0), 30, 0.5, 1);
        for (int i = 0; i < 16; i++) {
            double x = p.getX() + (p.getRandom().nextDouble() - 0.5) * 16;
            double y = Mth.clamp(p.getY() + (p.getRandom().nextInt(16) - 8), p.level().getMinY(), p.level().getMaxY() - 1);
            double z = p.getZ() + (p.getRandom().nextDouble() - 0.5) * 16;
            if (p.randomTeleport(x, y, z, true)) break;
        }
        p.resetFallDistance();
        effect(p, MobEffects.MOVEMENT_SPEED, 4, 2);
        sound(p, SoundEvents.CHORUS_FRUIT_TELEPORT, 1f, 1.2f);
    }

    /** Teleport to the block you look at (up to 32 blocks). */
    static void blink(ServerPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getLookAngle().scale(32));
        BlockHitResult hit = p.serverLevel().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 to = hit.getType() == HitResult.Type.MISS ? end : Vec3.atBottomCenterOf(hit.getBlockPos().relative(hit.getDirection()));
        particles(p.serverLevel(), ParticleTypes.REVERSE_PORTAL, p.position().add(0, 1, 0), 30, 0.4, 0.05);
        if (p.randomTeleport(to.x, to.y, to.z, true)) {
            p.resetFallDistance();
            sound(p, SoundEvents.ENDERMAN_TELEPORT, 0.8f, 1.3f);
        } else {
            Companions.msg(p, Component.translatable("msg.powerkeys.blocked"));
        }
    }

    static void combatMode(ServerPlayer p) {
        st(p).combatEnd = now(p) + 200;
        effect(p, MobEffects.REGENERATION, 10, 1);
        effect(p, MobEffects.DAMAGE_RESISTANCE, 10, 1);
        effect(p, MobEffects.DAMAGE_BOOST, 10, 3);
        effect(p, MobEffects.MOVEMENT_SPEED, 10, 1);
        effect(p, MobEffects.DIG_SPEED, 10, 0);
        effect(p, MobEffects.DOLPHINS_GRACE, 10, 0);
        p.removeEffect(MobEffects.DIG_SLOWDOWN);
        p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        p.removeEffect(MobEffects.WEAKNESS);
        for (LivingEntity e : foes(p, p.position(), 32, true)) effect(e, MobEffects.GLOWING, 10, 0);
        particles(p.serverLevel(), ParticleTypes.FLAME, p.position().add(0, 1, 0), 80, 1, 0.1);
        sound(p, SoundEvents.WITHER_SPAWN, 0.4f, 1.5f);
        Companions.msg(p, Component.translatable("msg.powerkeys.combat_mode"));
    }

    static void debuffAura(ServerPlayer p) {
        st(p).debuffEnd = now(p) + 160;
        debuffPulse(p);
        Companions.msg(p, Component.translatable("msg.powerkeys.debuff_aura"));
    }

    private static void debuffPulse(ServerPlayer p) {
        for (LivingEntity e : foes(p, p.position(), 6, true)) {
            effect(e, MobEffects.MOVEMENT_SLOWDOWN, 6, 3);
            effect(e, MobEffects.WEAKNESS, 6, 1);
            effect(e, MobEffects.WITHER, 6, 0);
            particles(p.serverLevel(), ParticleTypes.SMOKE, e.position().add(0, 1, 0), 5, 0.4, 0.05);
        }
    }

    static void chorusShot(ServerPlayer p) {
        Snowball ball = new Snowball(p.serverLevel(), p, new ItemStack(Items.CHORUS_FRUIT));
        ball.shootFromRotation(p, p.getXRot(), p.getYRot(), 0f, 1.8f, 0.5f);
        p.serverLevel().addFreshEntity(ball);
        SHOTS.add(new ChorusShot(ball, p.getUUID(), new Vec3[] {ball.position()}, new int[] {0}));
        sound(p, SoundEvents.CHORUS_FRUIT_TELEPORT, 0.8f, 1.6f);
    }

    private static void chorusBurst(ServerLevel l, Vec3 at, UUID owner) {
        for (LivingEntity e : l.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(4),
                e -> e.isAlive() && !(e instanceof Player) && !Companions.isFriendly(e, owner))) {
            for (int i = 0; i < 16; i++) {
                double x = e.getX() + (e.getRandom().nextDouble() - 0.5) * 16;
                double z = e.getZ() + (e.getRandom().nextDouble() - 0.5) * 16;
                if (e.randomTeleport(x, e.getY() + e.getRandom().nextInt(8) - 4, z, true)) break;
            }
        }
        l.sendParticles(ParticleTypes.PORTAL, at.x, at.y, at.z, 120, 2, 2, 2, 1);
        l.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 40, 1, 1, 1, 0.2);
        l.playSound(null, at.x, at.y, at.z, SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 1.5f, 0.7f);
    }

    /** arg: an entity id, or combo:hoglin_rider / combo:polar_rider. */
    static void summonGuardian(ServerPlayer p, String arg) {
        ServerLevel l = p.serverLevel();
        BlockPos at = p.blockPosition().relative(p.getDirection(), 2);
        if (!l.noCollision(EntityType.IRON_GOLEM.getSpawnAABB(at.getX() + 0.5, at.getY(), at.getZ() + 0.5))) at = p.blockPosition();
        Mob main;
        if (arg.equals("combo:hoglin_rider")) {
            Hoglin hoglin = (Hoglin) spawn(l, EntityType.HOGLIN, at);
            AbstractPiglin piglin = (AbstractPiglin) spawn(l, EntityType.PIGLIN, at);
            if (hoglin == null || piglin == null) return;
            hoglin.setImmuneToZombification(true);
            piglin.setImmuneToZombification(true);
            piglin.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
            piglin.startRiding(hoglin, true);
            guardian(piglin, p);
            main = hoglin;
        } else if (arg.equals("combo:polar_rider")) {
            Mob bear = spawn(l, EntityType.POLAR_BEAR, at);
            Mob stray = spawn(l, EntityType.STRAY, at);
            if (bear == null || stray == null) return;
            stray.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
            stray.startRiding(bear, true);
            guardian(stray, p);
            main = bear;
        } else {
            ResourceLocation rl = ResourceLocation.tryParse(arg);
            EntityType<?> type = rl == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(rl).orElse(null);
            if (type == null || type == EntityType.PLAYER || type.is(PowerKeys.UNTAMEABLE)) {
                Companions.msg(p, Component.translatable("msg.powerkeys.bad_guardian", arg));
                return;
            }
            main = spawn(l, type, at);
            if (main == null) {
                Companions.msg(p, Component.translatable("msg.powerkeys.bad_guardian", arg));
                return;
            }
        }
        guardian(main, p);
        particles(l, ParticleTypes.END_ROD, main.position().add(0, 1, 0), 30, 1, 0.1);
        sound(p, SoundEvents.EVOKER_CAST_SPELL, 1f, 1.2f);
        Companions.msg(p, Component.translatable("msg.powerkeys.guardian", main.getDisplayName(), PkConfig.INSTANCE.guardianSeconds));
    }

    static void summonGuardianPreset(ServerPlayer p, String json) {
        CompanionPreset preset = CompanionPreset.parse(json);
        ResourceLocation id = preset == null ? null : ResourceLocation.tryParse(preset.entity());
        EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        String passengerId = preset == null ? "" : preset.passenger();
        ResourceLocation passengerKey = passengerId.isBlank() ? null : ResourceLocation.tryParse(passengerId);
        EntityType<?> passengerType = passengerKey == null ? null
                : BuiltInRegistries.ENTITY_TYPE.getOptional(passengerKey).orElse(null);
        boolean invalidBase = type == null || type == EntityType.PLAYER || type == EntityType.ENDER_DRAGON
                || !type.canSummon() || type.is(PowerKeys.UNTAMEABLE);
        boolean invalidPassenger = !passengerId.isBlank() && (passengerType == null || passengerType == type
                || passengerType == EntityType.PLAYER || passengerType == EntityType.ENDER_DRAGON
                || !passengerType.canSummon() || passengerType.is(PowerKeys.UNTAMEABLE));
        if (preset == null || invalidBase || invalidPassenger) {
            Companions.msg(p, Component.translatable("msg.powerkeys.bad_guardian_preset"));
            return;
        }
        ServerLevel level = p.serverLevel();
        BlockPos at = p.blockPosition().relative(p.getDirection(), 2);
        if (!level.noCollision(type.getSpawnAABB(at.getX() + 0.5, at.getY(), at.getZ() + 0.5))) at = p.blockPosition();
        Mob mob = spawn(level, type, at);
        Mob passenger = passengerType == null ? null : spawn(level, passengerType, at);
        if (mob == null || passengerType != null && passenger == null) {
            if (mob != null) mob.discard();
            if (passenger != null) passenger.discard();
            Companions.msg(p, Component.translatable("msg.powerkeys.bad_guardian_preset"));
            return;
        }
        if (passenger != null && !passenger.startRiding(mob, true)) {
            passenger.discard();
            mob.discard();
            Companions.msg(p, Component.translatable("msg.powerkeys.bad_guardian_preset"));
            return;
        }
        guardian(mob, p);
        AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) health.removeModifier(GUARDIAN_HEALTH);
        Companions.applyPresetAttributes(mob, preset);
        if (passenger != null) {
            guardian(passenger, p);
            AttributeInstance passengerHealth = passenger.getAttribute(Attributes.MAX_HEALTH);
            if (passengerHealth != null) passengerHealth.removeModifier(GUARDIAN_HEALTH);
            Companions.applyPresetAttributes(passenger, preset);
        }
        mob.setCustomName(net.minecraft.network.chat.Component.literal(preset.name()));
        mob.setCustomNameVisible(true);
        particles(level, ParticleTypes.END_ROD, mob.position().add(0, 1, 0), 30, 1, 0.1);
        sound(p, SoundEvents.EVOKER_CAST_SPELL, 1f, 1.2f);
        Companions.msg(p, Component.translatable("msg.powerkeys.guardian", mob.getDisplayName(), PkConfig.INSTANCE.guardianSeconds));
    }

    static Mob spawn(ServerLevel l, EntityType<?> type, BlockPos at) {
        Entity e = type.spawn(l, at, EntitySpawnReason.MOB_SUMMONED);
        if (e instanceof Mob m) return m;
        if (e != null) e.discard();
        return null;
    }

    static void guardian(Mob m, ServerPlayer p) {
        AttributeInstance hp = m.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null && hp.getValue() < 40 && !hp.hasModifier(GUARDIAN_HEALTH)) {
            hp.addPermanentModifier(new AttributeModifier(GUARDIAN_HEALTH, 40 - hp.getValue(), AttributeModifier.Operation.ADD_VALUE));
            m.setHealth(m.getMaxHealth());
        }
        int secs = PkConfig.INSTANCE.guardianSeconds;
        effect(m, MobEffects.GLOWING, secs > 0 ? secs : 30, 0);
        effect(m, MobEffects.DAMAGE_BOOST, secs > 0 ? secs : 30, 0);
        Companions.makeGuardian(m, p);
    }

    /** Flora: grows plants and flowers around you and heals you and your companions. */
    static void floraBloom(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        ItemStack meal = new ItemStack(Items.BONE_MEAL, 64);
        for (BlockPos pos : BlockPos.betweenClosed(p.blockPosition().offset(-6, -2, -6), p.blockPosition().offset(6, 2, 6))) {
            if (l.random.nextFloat() < 0.25f && BoneMealItem.growCrop(meal, l, pos)) {
                l.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 3, 0.3, 0.3, 0.3, 0);
            }
            meal.setCount(64);
        }
        effect(p, MobEffects.REGENERATION, 5, 1);
        for (Mob m : Companions.owned(p, 8)) effect(m, MobEffects.REGENERATION, 5, 1);
        sound(p, SoundEvents.BONE_MEAL_USE, 1f, 0.8f);
    }

    /** Flora: roots grab every hostile within 10 blocks. */
    static void floraRoots(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        for (LivingEntity e : foes(p, p.position(), 10, true)) {
            effect(e, MobEffects.MOVEMENT_SLOWDOWN, 5, 6);
            effect(e, MobEffects.WEAKNESS, 5, 0);
            hurt(p, e, 3);
            l.sendParticles(ParticleTypes.COMPOSTER, e.getX(), e.getY() + 0.3, e.getZ(), 15, 0.4, 0.3, 0.4, 0);
        }
        particles(l, ParticleTypes.SPORE_BLOSSOM_AIR, p.position().add(0, 1, 0), 60, 5, 0);
        sound(p, SoundEvents.ROOTS_PLACE, 1.5f, 0.6f);
    }

    /** Flora: three waves of thorns in front of you. */
    static void floraThorns(ServerPlayer p) {
        State s = st(p);
        s.thornPulses = 3;
        s.nextThorn = now(p);
    }

    private static void thornPulse(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        for (double d = 1; d <= 10; d += 0.5) {
            Vec3 at = eye.add(look.scale(d));
            l.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 2, 0.4, 0.4, 0.4, 0.05);
        }
        for (LivingEntity e : foes(p, p.position(), 10, false)) {
            Vec3 to = e.getEyePosition().subtract(eye).normalize();
            if (to.dot(look) > 0.64) {
                e.hurtServer(l, p.damageSources().thorns(p), 5);
                e.knockback(0.4, -look.x, -look.z);
            }
        }
        sound(p, SoundEvents.THORNS_HIT, 1f, 0.8f);
    }

    static void clearSky(ServerPlayer p) {
        if (PkConfig.INSTANCE.worldPowersOpOnly && !p.hasPermissions(2)) {
            Companions.msg(p, Component.translatable("msg.powerkeys.op_only"));
            return;
        }
        for (ServerLevel l : p.server.getAllLevels()) l.setDayTime(1000);
        p.server.overworld().setWeatherParameters(6000, 0, false, false);
        Companions.msg(p, Component.translatable("msg.powerkeys.clear_sky"));
    }

    static void copyUnderwaterAdaptation(ServerPlayer p) {
        effect(p, MobEffects.WATER_BREATHING, 600, 0);
    }

    static void copyNightVision(ServerPlayer p) {
        effect(p, MobEffects.NIGHT_VISION, 600, 0);
    }

    static void copyFireAdaptation(ServerPlayer p) {
        effect(p, MobEffects.FIRE_RESISTANCE, 600, 0);
    }

    static void copyInvisibility(ServerPlayer p) {
        effect(p, MobEffects.INVISIBILITY, 600, 0);
    }

    static void copyMushroomRefill(ServerPlayer p) {
        p.getFoodData().eat(20, 20);
    }

    static void copyArmadilloArmor(ServerPlayer p) {
        effect(p, MobEffects.DAMAGE_RESISTANCE, 20, 1);
        effect(p, MobEffects.MOVEMENT_SLOWDOWN, 20, 0);
    }

    static void copyGuardiansWatch(ServerPlayer p) {
        for (LivingEntity e : foes(p, p.position(), 12, true)) effect(e, MobEffects.DIG_SLOWDOWN, 10, 1);
    }

    // ---- Copy (SVM Powers 1.76), no mana ---------------------------------------------------------

    /** The next melee hit within 30 s poisons the target. */
    static void copyPoisonousBite(ServerPlayer p) {
        st(p).biteUntil = now(p) + 600;
        sound(p, SoundEvents.SPIDER_AMBIENT, 0.8f, 1.4f);
        Companions.msg(p, Component.translatable("msg.powerkeys.copy_poisonous_bite"));
    }

    /** For 30 s every melee hit withers the target. */
    static void copyWitheringTouch(ServerPlayer p) {
        st(p).witherUntil = now(p) + 600;
        sound(p, SoundEvents.WITHER_AMBIENT, 0.5f, 1.5f);
        Companions.msg(p, Component.translatable("msg.powerkeys.copy_withering_touch"));
    }

    /** Called after a player's melee hit lands (LivingEntityMixin). */
    public static void onMeleeHit(ServerPlayer p, LivingEntity target) {
        FireExplosionPowers.onMeleeHit(p, target);
        DeathHealingPowers.onMeleeHit(p, target);
        IceWaterSlimePowers.onMeleeHit(p, target);
        VoidGravityPowers.onMeleeHit(p, target);
        State s = STATES.get(p.getUUID());
        if (s == null) return;
        if (s.biteUntil > now(p)) {
            effect(target, MobEffects.POISON, 8, 1);
            s.biteUntil = 0;
        }
        if (s.witherUntil > now(p)) effect(target, MobEffects.WITHER, 5, 1);
    }

    /** Explosion on the caster: hurts mobs around and the caster too; never breaks blocks. */
    static void copySelfDestruct(ServerPlayer p) {
        p.serverLevel().explode(p, p.getX(), p.getY() + 0.5, p.getZ(), 4f, Level.ExplosionInteraction.NONE);
    }

    static Vec3 ahead(ServerPlayer p, double distance) {
        return p.getEyePosition().add(p.getLookAngle().scale(distance)).subtract(0, 0.2, 0);
    }

    static void copyFireball(ServerPlayer p) {
        LargeFireball f = new LargeFireball(p.serverLevel(), p, p.getLookAngle(), 1);
        Vec3 at = ahead(p, 1.5);
        f.setPos(at.x, at.y, at.z);
        p.serverLevel().addFreshEntity(f);
        sound(p, SoundEvents.GHAST_SHOOT, 1f, 1f);
    }

    static void copyWitherHead(ServerPlayer p) {
        WitherSkull skull = new WitherSkull(p.serverLevel(), p, p.getLookAngle());
        Vec3 at = ahead(p, 1.5);
        skull.setPos(at.x, at.y, at.z);
        p.serverLevel().addFreshEntity(skull);
        sound(p, SoundEvents.WITHER_SHOOT, 0.7f, 1f);
    }

    /** Shoots a wind charge; while sneaking it launches the caster forward instead (SVM: hold). */
    static void copyWindCharge(ServerPlayer p) {
        if (p.isShiftKeyDown()) {
            p.setDeltaMovement(p.getLookAngle().scale(1.6).add(0, 0.5, 0));
            p.hurtMarked = true;
            p.currentImpulseImpactPos = p.position();
            p.setIgnoreFallDamageFromCurrentImpulse(true);
            sound(p, SoundEvents.WIND_CHARGE_BURST.value(), 1f, 1f);
            return;
        }
        WindCharge charge = new WindCharge(p, p.level(), p.getX(), p.getEyeY(), p.getZ());
        charge.shootFromRotation(p, p.getXRot(), p.getYRot(), 0f, 1.5f, 1f);
        p.serverLevel().addFreshEntity(charge);
        sound(p, SoundEvents.WIND_CHARGE_THROW, 1f, 1f);
    }

    /** Evoker fangs in a line ahead; while sneaking, a ring around the caster (SVM: hold changes pattern). */
    static void copyFangsOfTheMansion(ServerPlayer p) {
        if (p.isShiftKeyDown()) fangRings(p);
        else Mounts.fireFangLine(p, p, p.getLookAngle());
    }

    /** Bullet homes on whoever hurt the caster in the last 5 s, otherwise flies where the caster looks. */
    static void copyShulkerBullet(ServerPlayer p) {
        LivingEntity attacker = p.getLastHurtByMob();
        if (attacker != null && (!attacker.isAlive() || p.tickCount - p.getLastHurtByMobTimestamp() > 100
                || Companions.isFriendly(attacker, p.getUUID()))) attacker = null;
        if (attacker == null) attacker = DeathHealingPowers.looked(p, 32, true); // without a target the bullet just falls
        ShulkerBullet bullet = new ShulkerBullet(p.serverLevel(), p, attacker, Direction.Axis.Y);
        Vec3 at = ahead(p, 1);
        bullet.setPos(at.x, at.y, at.z);
        if (attacker == null) bullet.setDeltaMovement(p.getLookAngle().scale(0.5));
        p.serverLevel().addFreshEntity(bullet);
        sound(p, SoundEvents.SHULKER_SHOOT, 1f, 1f);
    }

    /** Foes near the look line, up to range; blocks stop it unless throughBlocks. Draws the beam. */
    static List<LivingEntity> beam(ServerPlayer p, double range, boolean throughBlocks, ParticleOptions particle, double step) {
        Vec3 start = p.getEyePosition(), dir = p.getLookAngle();
        Vec3 end = start.add(dir.scale(range));
        if (!throughBlocks) {
            BlockHitResult block = p.serverLevel().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            if (block.getType() != HitResult.Type.MISS) end = block.getLocation();
        }
        double length = start.distanceTo(end);
        for (double d = 1; d <= length; d += step) particles(p.serverLevel(), particle, start.add(dir.scale(d)), 1, 0, 0);
        return foes(p, start.lerp(end, 0.5), length / 2 + 2, false).stream().filter(e -> {
            Vec3 c = e.getBoundingBox().getCenter();
            double t = Mth.clamp(c.subtract(start).dot(dir), 0, length);
            return c.distanceTo(start.add(dir.scale(t))) < 1.2 + e.getBbWidth() / 2;
        }).toList();
    }

    /** Instant shock-wave through blocks, 20 blocks. */
    static void copySonicBoom(ServerPlayer p) {
        for (LivingEntity e : beam(p, 20, true, ParticleTypes.SONIC_BOOM, 2))
            e.hurtServer(p.serverLevel(), p.damageSources().sonicBoom(p), 10);
        sound(p, SoundEvents.WARDEN_SONIC_BOOM, 2f, 1f);
    }

    /** Dragon-breath beam, 24 blocks, stopped by blocks. */
    static void copyDragonsBreath(ServerPlayer p) {
        for (LivingEntity e : beam(p, 24, false, ParticleTypes.DRAGON_BREATH, 0.4)) hurt(p, e, 8);
        sound(p, SoundEvents.ENDER_DRAGON_SHOOT, 1f, 1f);
    }

    /** Cobweb ray: a mob hit is bound in a temporary cobweb, a block hit pulls the caster to it. */
    static void copyCobwebLaunch(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        Vec3 start = p.getEyePosition();
        Vec3 end = start.add(p.getLookAngle().scale(24));
        BlockHitResult block = l.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (block.getType() != HitResult.Type.MISS) end = block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, start, end, p.getBoundingBox().expandTowards(end.subtract(start)).inflate(1),
                e -> e instanceof LivingEntity && e.isAlive() && e.isPickable() && !Companions.isFriendly(e, p.getUUID()),
                start.distanceToSqr(end));
        Vec3 impact = hit == null ? end : hit.getLocation();
        for (int i = 1; i <= 16; i++) particles(l, ParticleTypes.ITEM_COBWEB, start.lerp(impact, i / 16.0), 1, 0, 0);
        if (hit != null) {
            LivingEntity target = (LivingEntity) hit.getEntity();
            WorldBuildPowers.cobweb(l, target.blockPosition());
            effect(target, MobEffects.MOVEMENT_SLOWDOWN, 5, 3);
        } else if (block.getType() != HitResult.Type.MISS) {
            p.setDeltaMovement(impact.subtract(p.position()).normalize().scale(1.8).add(0, 0.3, 0));
            p.hurtMarked = true;
            p.currentImpulseImpactPos = p.position();
            p.setIgnoreFallDamageFromCurrentImpulse(true);
        }
        sound(p, SoundEvents.WOOL_PLACE, 1f, 0.7f);
    }

    public static void onPlayerHurt(ServerPlayer p) {
        DeathHealingPowers.onPlayerHurt(p);
    }

    /** Heals you; sneaking heals the creature you look at instead (SVM: hold). */
    static void heal(ServerPlayer p) {
        if (p.isShiftKeyDown()) {
            DeathHealingPowers.healTarget(p);
            return;
        }
        p.heal(10);
    }

    static void regenerationAura(ServerPlayer p) {
        effect(p, MobEffects.REGENERATION, 15, 0);
        for (Mob mob : Companions.owned(p, 8)) effect(mob, MobEffects.REGENERATION, 15, 0);
    }

    static void iceBridge(ServerPlayer p) {
        WorldBuildPowers.iceBridge(p);
        Companions.msg(p, Component.translatable("msg.powerkeys.ice_bridge"));
    }

    static void leafBarrier(ServerPlayer p) {
        WorldBuildPowers.leafBarrier(p);
        Companions.msg(p, Component.translatable("msg.powerkeys.leaf_barrier"));
    }

    static void warpToPlayer(ServerPlayer p) {
        ServerPlayer best = null;
        double bestD = Double.MAX_VALUE;
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) {
            if (o == p || o.isSpectator()) continue;
            double d = o.level() == p.level() ? o.distanceToSqr(p) : Double.MAX_VALUE / 2;
            if (d < bestD) {
                bestD = d;
                best = o;
            }
        }
        if (best == null) {
            Companions.msg(p, Component.translatable("msg.powerkeys.no_player"));
            return;
        }
        if (p.isPassenger()) p.stopRiding();
        p.teleportTo(best.serverLevel(), best.getX(), best.getY(), best.getZ(), java.util.Set.of(), p.getYRot(), p.getXRot(), true);
        sound(p, SoundEvents.ENDERMAN_TELEPORT, 1f, 1f);
    }

    static void clearAll(ServerPlayer p) {
        resetQuiet(p);
        particles(p.serverLevel(), ParticleTypes.POOF, p.position().add(0, 1, 0), 20, 0.7, 0.1);
        Companions.msg(p, Component.translatable("msg.powerkeys.cleared_all"));
    }

    /** Ends every power, effect, guardian and shot of the player, without message (also used by TestRun). */
    static void resetQuiet(ServerPlayer p) {
        STATES.remove(p.getUUID());
        FireExplosionPowers.forget(p.getUUID());
        DeathHealingPowers.forget(p.getUUID());
        IceWaterSlimePowers.forget(p.getUUID());
        LightningHarpiePhasePowers.forget(p);
        FloraPowers.forget(p.getUUID());
        VoidGravityPowers.forget(p.getUUID());
        TimeDimensionPowers.forget(p.getUUID());
        p.removeAllEffects();
        Companions.discardGuardians(p);
        SHOTS.removeIf(s -> {
            if (s.owner().equals(p.getUUID())) s.ball().discard();
            return s.owner().equals(p.getUUID());
        });
    }

    static void burst(ServerPlayer p, String type) {
        State s = st(p);
        s.burstType = type;
        s.burstLeft = Math.max(1, PkConfig.INSTANCE.burstCount);
        s.nextBurst = now(p);
    }

    // ---- tick ----------------------------------------------------------------------------------

    /** During a test run a power's tick error is recorded instead of crashing the world; otherwise it still crashes. */
    private static void guarded(Runnable familyTick) {
        try {
            familyTick.run();
        } catch (RuntimeException e) {
            if (!TestRun.onTickError(e)) throw e;
        }
    }

    static void tick(MinecraftServer server) {
        guarded(() -> WorldBuildPowers.tick(server));
        guarded(() -> FireExplosionPowers.tick(server));
        guarded(() -> DeathHealingPowers.tick(server));
        guarded(() -> IceWaterSlimePowers.tick(server));
        guarded(() -> LightningHarpiePhasePowers.tick(server));
        guarded(() -> FloraPowers.tick(server));
        guarded(() -> VoidGravityPowers.tick(server));
        guarded(() -> TimeDimensionPowers.tick(server));
        TestRun.tick(server);
        int t = server.getTickCount();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            State s = STATES.get(p.getUUID());
            if (s == null || !p.isAlive()) continue;
            ServerLevel l = p.serverLevel();
            if (s.forceFieldEnd > t) {
                if (t % 4 == 0) {
                    l.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1, p.getZ(), 6, 2.5, 1.2, 2.5, 0.02);
                }
                for (LivingEntity e : foes(p, p.position(), 4, false)) {
                    Vec3 away = e.position().subtract(p.position()).multiply(1, 0, 1);
                    away = away.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : away.normalize();
                    e.setDeltaMovement(away.scale(1.1).add(0, 0.3, 0));
                    e.hurtMarked = true;
                }
            }
            if (s.fangsEnd > t && (s.fangsEnd - t) % 20 == 0) fangRings(p);
            if (s.combatEnd > t) {
                if (t % 3 == 0) l.sendParticles(ParticleTypes.FLAME, p.getX(), p.getY() + 1, p.getZ(), 3, 0.6, 1, 0.6, 0.02);
                if (t % 10 == 0) for (LivingEntity e : foes(p, p.position(), 3, true)) hurt(p, e, 4);
            }
            if (s.debuffEnd > t) {
                if (t % 4 == 0) l.sendParticles(ParticleTypes.WITCH, p.getX(), p.getY() + 1, p.getZ(), 4, 3, 1, 3, 0.05);
                if (t % 10 == 0) debuffPulse(p);
            }
            if (s.thornPulses > 0 && t >= s.nextThorn) {
                thornPulse(p);
                s.thornPulses--;
                s.nextThorn = t + 10;
            }
            if (s.burstLeft > 0 && t >= s.nextBurst) {
                Projectiles.fire(p, s.burstType);
                s.burstLeft--;
                s.nextBurst = t + 3;
            }
        }
        for (Iterator<ChorusShot> it = SHOTS.iterator(); it.hasNext(); ) {
            ChorusShot shot = it.next();
            Snowball b = shot.ball();
            ServerLevel l = (ServerLevel) b.level();
            boolean near = !b.isRemoved() && !l.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(1.5),
                    e -> !(e instanceof Player) && !Companions.isFriendly(e, shot.owner())).isEmpty();
            if (b.isRemoved() || near || ++shot.age()[0] > 100) {
                b.discard();
                chorusBurst(l, shot.last()[0], shot.owner());
                it.remove();
            } else {
                shot.last()[0] = b.position();
                l.sendParticles(ParticleTypes.END_ROD, b.getX(), b.getY(), b.getZ(), 2, 0.1, 0.1, 0.1, 0.01);
            }
        }
    }
}
