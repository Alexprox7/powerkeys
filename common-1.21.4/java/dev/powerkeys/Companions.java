package dev.powerkeys;

import dev.powerkeys.mixin.MobAccessor;
import dev.powerkeys.mixin.HorseAccessor;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.nio.charset.StandardCharsets;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * "Mind control": any mob can become a player's companion. Ownership lives in plain entity tags
 * (saved with the entity, no extra data), so it survives restarts on every loader.
 */
public final class Companions {
    static final String OWNER = "pk_owner:";
    static final String STAY = "pk_stay";
    static final String EXPIRE = "pk_expire:";
    static final String HOME = "pk_home:";
    static final String LAST_MOUNT = "pk_lastmount:";
    private static final String MOUNT_PROFILE = "pk_mount_profile:";
    static final String GUARDIAN = "powers.guardian";

    private static final Set<Mob> TRACKED = Collections.newSetFromMap(new WeakHashMap<>());

    private Companions() {}

    // ---- tag helpers -------------------------------------------------------------------------

    static String tagValue(Entity e, String prefix) {
        for (String t : e.getTags()) if (t.startsWith(prefix)) return t.substring(prefix.length());
        return null;
    }

    static void setTag(Entity e, String prefix, String value) {
        e.getTags().removeIf(t -> t.startsWith(prefix));
        if (value != null) e.addTag(prefix + value);
    }

    public static UUID ownerOf(Entity e) {
        String v = tagValue(e, OWNER);
        if (v == null) return null;
        try {
            return UUID.fromString(v);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public static boolean isFriendly(Entity e, UUID owner) {
        return owner != null && (owner.equals(e.getUUID()) || owner.equals(ownerOf(e)));
    }

    static List<Mob> owned(ServerPlayer p, double radius) {
        UUID id = p.getUUID();
        List<Mob> out = new ArrayList<>();
        for (Mob m : TRACKED) {
            if (!m.isRemoved() && m.level() == p.level() && id.equals(ownerOf(m)) && m.distanceToSqr(p) <= radius * radius) out.add(m);
        }
        return out;
    }

    private static boolean isGuardian(Mob mob) { return mob.getTags().contains(GUARDIAN); }

    private static List<Mob> ownedCompanions(ServerPlayer p, double radius) {
        return owned(p, radius).stream().filter(m -> m.getTags().contains("pk_companion")).toList();
    }

    private static List<Mob> ownedGuardians(ServerPlayer p, double radius) {
        return owned(p, radius).stream().filter(Companions::isGuardian).toList();
    }

    // ---- taming --------------------------------------------------------------------------------

    static void tame(Mob mob, ServerPlayer owner) {
        setTag(mob, OWNER, owner.getUUID().toString());
        mob.addTag("pk_companion");
        mob.removeTag(GUARDIAN);
        mob.removeTag(STAY);
        setTag(mob, EXPIRE, null);
        mob.addTag("kotamo_tamed");
        mob.addTag("powers.ally");
        mob.setPersistenceRequired();
        strengthen(mob);
        if (mob instanceof NeutralMob n) n.stopBeingAngry();
        setup(mob);
        setTarget(mob, null);
        ServerLevel level = (ServerLevel) mob.level();
        level.sendParticles(ParticleTypes.HEART, mob.getX(), mob.getEyeY() + 0.3, mob.getZ(), 7, 0.4, 0.4, 0.4, 0);
        level.playSound(null, mob.blockPosition(), SoundEvents.ZOMBIE_VILLAGER_CURE, SoundSource.PLAYERS, 0.6f, 1.6f);
    }

    static void release(Mob mob) {
        for (String p : new String[] {OWNER, STAY, EXPIRE, HOME}) setTag(mob, p, null);
        mob.removeTag(GUARDIAN);
        mob.removeTag("pk_companion");
        mob.removeTag("kotamo_tamed");
        mob.removeTag("powers.ally");
        TRACKED.remove(mob);
        // shortcut: its own target goals come back when the chunk reloads, not instantly
    }

    private static void strengthen(Mob mob) {
        AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
        AttributeInstance follow = mob.getAttribute(Attributes.FOLLOW_RANGE);
        AttributeInstance attack = mob.getAttribute(Attributes.ATTACK_DAMAGE);
        AttributeInstance armor = mob.getAttribute(Attributes.ARMOR);
        AttributeInstance fall = mob.getAttribute(Attributes.FALL_DAMAGE_MULTIPLIER);
        if (health != null) health.setBaseValue(Math.max(health.getBaseValue(), 40));
        if (follow != null) follow.setBaseValue(Math.max(follow.getBaseValue(), 32));
        if (attack != null) attack.setBaseValue(Math.max(attack.getBaseValue(), 12));
        if (armor != null) armor.setBaseValue(Math.max(armor.getBaseValue(), 8));
        if (fall != null) fall.setBaseValue(Math.min(fall.getBaseValue(), 0.35));
        mob.setHealth(mob.getMaxHealth());
    }

    static void summonCompanion(ServerPlayer owner, String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        EntityType<?> type = key == null ? null : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(key).orElse(null);
        if (type == null || type == EntityType.PLAYER) {
            msg(owner, Component.translatable("msg.powerkeys.bad_summon", id));
            return;
        }
        ServerLevel level = owner.serverLevel();
        var pos = owner.blockPosition().relative(owner.getDirection(), 2);
        Entity spawned = type.spawn(level, pos, EntitySpawnReason.MOB_SUMMONED);
        if (!(spawned instanceof Mob mob)) {
            if (spawned != null) spawned.discard();
            msg(owner, Component.translatable("msg.powerkeys.bad_summon", id));
            return;
        }
        tame(mob, owner);
        mob.setCustomName(Component.translatable("entity.powerkeys.companion", mob.getType().getDescription()));
        mob.setCustomNameVisible(true);
        msg(owner, Component.translatable("msg.powerkeys.companion_summoned", mob.getDisplayName()));
    }

    public static void summonPreset(ServerPlayer owner, String json) {
        CompanionPreset p = CompanionPreset.parse(json);
        if (p == null) { msg(owner, Component.translatable("msg.powerkeys.bad_preset")); return; }
        EntityType<?> baseType = entityType(p.entity());
        EntityType<?> riderType = p.passenger().isBlank() ? null : entityType(p.passenger());
        if (baseType == null || baseType == EntityType.PLAYER || !baseType.canSummon() || (riderType == null && !p.passenger().isBlank())
                || (riderType != null && (riderType == EntityType.PLAYER || !riderType.canSummon() || riderType == baseType))) {
            msg(owner, Component.translatable("msg.powerkeys.bad_preset")); return;
        }
        ServerLevel level = owner.serverLevel();
        var pos = owner.blockPosition().relative(owner.getDirection(), 2);
        Entity base = baseType.spawn(level, pos, EntitySpawnReason.MOB_SUMMONED);
        if (!(base instanceof Mob mob)) {
            if (base != null) base.discard();
            msg(owner, Component.translatable("msg.powerkeys.bad_preset")); return;
        }
        tame(mob, owner);
        applyPresetAttributes(mob, p);
        if (!p.name().isBlank()) mob.setCustomName(Component.literal(p.name()));
        if (riderType != null) {
            Entity passengerEntity = riderType.spawn(level, pos, EntitySpawnReason.MOB_SUMMONED);
            if (!(passengerEntity instanceof Mob passenger) || !passenger.startRiding(mob, true)) {
                if (passengerEntity != null) passengerEntity.discard();
                mob.discard();
                msg(owner, Component.translatable("msg.powerkeys.bad_preset")); return;
            }
            tame(passenger, owner);
            applyPresetAttributes(passenger, p);
        }
        msg(owner, Component.translatable("msg.powerkeys.companion_summoned", mob.getDisplayName()));
    }

    static void applyPresetAttributes(Mob mob, CompanionPreset preset) {
        AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) { health.setBaseValue(preset.effectiveHealth()); mob.setHealth(mob.getMaxHealth()); }
        AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.setBaseValue(preset.effectiveSpeed());
        AttributeInstance jump = mob.getAttribute(Attributes.JUMP_STRENGTH);
        if (jump != null) jump.setBaseValue(preset.effectiveJump());
    }

    static void createSpecialMount(ServerPlayer owner, String name) {
        name = name.trim();
        if (name.isEmpty() || name.length() > 32 || name.codePoints().anyMatch(Character::isISOControl)) {
            msg(owner, Component.translatable("msg.powerkeys.bad_mount_name"));
            return;
        }
        String profile = mountProfilePrefix(name);
        String existing = tagValue(owner, profile);
        if (existing != null) {
            msg(owner, Component.translatable("msg.powerkeys.mount_exists", name));
            return;
        }
        if (owner.getTags().stream().filter(t -> t.startsWith(MOUNT_PROFILE)).count() >= 4) {
            msg(owner, Component.translatable("msg.powerkeys.mount_limit"));
            return;
        }
        ServerLevel level = owner.serverLevel();
        var pos = owner.blockPosition().relative(owner.getDirection(), 2);
        Entity spawned = EntityType.HORSE.spawn(level, pos, EntitySpawnReason.MOB_SUMMONED);
        if (!(spawned instanceof Horse horse)) {
            if (spawned != null) spawned.discard();
            return;
        }
        tame(horse, owner);
        horse.setTamed(true);
        horse.setOwnerUUID(owner.getUUID());
        ((HorseAccessor) horse).pk$setTypeVariant(0);
        setAttribute(horse, Attributes.ARMOR, 10);
        setAttribute(horse, Attributes.ARMOR_TOUGHNESS, 10);
        setAttribute(horse, Attributes.BURNING_TIME, 0);
        setAttribute(horse, Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, 1);
        setAttribute(horse, Attributes.ATTACK_DAMAGE, 0);
        setAttribute(horse, Attributes.JUMP_STRENGTH, 1);
        setAttribute(horse, Attributes.KNOCKBACK_RESISTANCE, 1);
        setAttribute(horse, Attributes.MAX_HEALTH, 60);
        setAttribute(horse, Attributes.MOVEMENT_EFFICIENCY, 1);
        setAttribute(horse, Attributes.MOVEMENT_SPEED, 0.8);
        setAttribute(horse, Attributes.OXYGEN_BONUS, 1);
        setAttribute(horse, Attributes.SAFE_FALL_DISTANCE, 20);
        setAttribute(horse, Attributes.SCALE, 1.25);
        setAttribute(horse, Attributes.STEP_HEIGHT, 3);
        setAttribute(horse, Attributes.WATER_MOVEMENT_EFFICIENCY, 1);
        horse.setHealth(horse.getMaxHealth());
        horse.setCustomName(Component.literal(name));
        horse.setCustomNameVisible(true);
        horse.equipSaddle(new ItemStack(Items.SADDLE), SoundSource.PLAYERS);
        horse.addTag("pk_special_mount");
        setTag(owner, profile, horse.getUUID().toString());
        setTag(horse, HOME, horse.getBlockX() + "," + horse.getBlockY() + "," + horse.getBlockZ() + "," + level.dimension().location());
        msg(owner, Component.translatable("msg.powerkeys.mount_created", name));
    }

    private static void setAttribute(LivingEntity entity, Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, double value) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null) instance.setBaseValue(value);
    }

    private static String mountProfilePrefix(String name) {
        String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(name.getBytes(StandardCharsets.UTF_8));
        return MOUNT_PROFILE + encoded + ":";
    }

    private static EntityType<?> entityType(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key == null ? null : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(key).orElse(null);
    }

    /** Hostile instincts off: drop every target goal; targets are chosen by {@link #tickCompanion}. */
    private static void setup(Mob mob) {
        ((MobAccessor) mob).pk$targetSelector().removeAllGoals(g -> true);
        TRACKED.add(mob);
    }

    public static void onEntityLoad(Entity e) {
        if (e instanceof Mob m && ownerOf(m) != null) {
            if (isGuardian(m)) m.removeTag("pk_companion");
            setup(m);
        }
    }

    // ---- targeting -----------------------------------------------------------------------------

    static LivingEntity getTarget(Mob mob) {
        Brain<?> b = mob.getBrain();
        if (b.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_PRESENT)) {
            return b.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        }
        return mob.getTarget();
    }

    static void setTarget(Mob mob, LivingEntity target) {
        mob.setTarget(target);
        Brain<?> b = mob.getBrain();
        if (b.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
            if (target == null) b.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            else b.setMemory(MemoryModuleType.ATTACK_TARGET, target);
        }
        if (target == null && b.checkMemory(MemoryModuleType.ANGRY_AT, MemoryStatus.REGISTERED)) b.eraseMemory(MemoryModuleType.ANGRY_AT);
    }

    private static boolean recentlyFought(ServerPlayer owner, LivingEntity e) {
        return (e == owner.getLastHurtByMob() && owner.tickCount - owner.getLastHurtByMobTimestamp() < 200)
                || (e == owner.getLastHurtMob() && owner.tickCount - owner.getLastHurtMobTimestamp() < 200);
    }

    /** Companions never aim at their owner, at each other, or at players the owner is not fighting. */
    private static boolean badTarget(LivingEntity t, UUID ownerId, ServerPlayer owner) {
        if (t == null) return false;
        if (!t.isAlive() || isFriendly(t, ownerId)) return true;
        return t instanceof Player && (owner == null || !recentlyFought(owner, t));
    }

    private static LivingEntity pickThreat(Mob mob, ServerPlayer owner, UUID ownerId) {
        LivingEntity a = owner.getLastHurtByMob();
        if (a != null && a != mob && !badTarget(a, ownerId, owner) && recentlyFought(owner, a)) return a;
        LivingEntity b = owner.getLastHurtMob();
        if (b != null && b != mob && !badTarget(b, ownerId, owner) && recentlyFought(owner, b)) return b;
        AABB box = owner.getBoundingBox().inflate(12);
        return mob.level().getEntitiesOfClass(Mob.class, box,
                        m -> m instanceof Enemy && !(m instanceof Creeper) && m.isAlive() && ownerOf(m) == null)
                .stream().min(Comparator.comparingDouble(m -> m.distanceToSqr(mob))).orElse(null);
    }

    private static LivingEntity pickLocalThreat(Mob mob, UUID ownerId) {
        LivingEntity attacker = mob.getLastHurtByMob();
        if (attacker != null && attacker.isAlive() && !isFriendly(attacker, ownerId)) return attacker;
        AABB area = mob.getBoundingBox().inflate(12);
        return mob.level().getEntitiesOfClass(Mob.class, area,
                        m -> m instanceof Enemy && m.isAlive() && ownerOf(m) == null)
                .stream().min(Comparator.comparingDouble(m -> m.distanceToSqr(mob))).orElse(null);
    }

    // ---- tick ----------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        for (Mob mob : new ArrayList<>(TRACKED)) {
            if (mob.isRemoved()) {
                TRACKED.remove(mob);
                continue;
            }
            tickCompanion(mob, server);
        }
    }

    private static void tickCompanion(Mob mob, MinecraftServer server) {
        ServerLevel level = (ServerLevel) mob.level();
        String expire = tagValue(mob, EXPIRE);
        if (expire != null && level.getGameTime() >= Long.parseLong(expire)) {
            level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY() + 1, mob.getZ(), 20, 0.5, 0.5, 0.5, 0.05);
            mob.discard();
            return;
        }
        if (mob.getTags().contains("pk_companion") && mob.isOnFire() && !mob.isInLava()) mob.clearFire();

        UUID ownerId = ownerOf(mob);
        ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
        LivingEntity target = getTarget(mob);
        if (isGuardian(mob) ? target != null && (!target.isAlive() || isFriendly(target, ownerId)) : badTarget(target, ownerId, owner))
            setTarget(mob, null);
        if (mob instanceof NeutralMob n && ownerId.equals(n.getPersistentAngerTarget())) n.stopBeingAngry();
        boolean peacefulWarden = mob instanceof Warden;
        if (peacefulWarden) setTarget(mob, null);

        if (mob.tickCount % 10 != 0 || Mounts.isUniversalMount(mob)) return;

        if (isGuardian(mob)) {
            if (!peacefulWarden && getTarget(mob) == null) setTarget(mob, pickLocalThreat(mob, ownerId));
            if (getTarget(mob) == null && !mob.isPassenger() && !mob.isLeashed()) returnGuardianToPost(mob, server);
            return;
        }

        if (owner == null || owner.level() != level) return;

        if (!peacefulWarden && getTarget(mob) == null) {
            LivingEntity threat = mob.getTags().contains(STAY) || mob.isLeashed()
                    ? pickLocalThreat(mob, ownerId) : pickThreat(mob, owner, ownerId);
            if (threat != null) setTarget(mob, threat);
        }
        if (!mob.getTags().contains(STAY) && !mob.isPassenger() && !mob.isLeashed()) {
            double d = mob.distanceToSqr(owner);
            if (d > 24 * 24) {
                mob.teleportTo(owner.getX(), owner.getY(), owner.getZ());
                mob.getNavigation().stop();
            } else if (d > 7 * 7 && getTarget(mob) == null) {
                mob.getNavigation().moveTo(owner, 1.2);
            }
        }
    }

    private static void returnGuardianToPost(Mob mob, MinecraftServer server) {
        String home = tagValue(mob, HOME);
        if (home == null) return;
        String[] parts = home.split(",", 4);
        try {
            ResourceLocation dimension = parts.length == 4 ? ResourceLocation.tryParse(parts[3]) : null;
            ServerLevel destination = dimension == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
            if (destination == null) return;
            double x = Integer.parseInt(parts[0]) + 0.5;
            double y = Integer.parseInt(parts[1]);
            double z = Integer.parseInt(parts[2]) + 0.5;
            if (mob.level() != destination) teleport(mob, destination, x, y, z);
            else if (mob.distanceToSqr(x, y, z) > 8 * 8) mob.getNavigation().moveTo(x, y, z, 1.0);
            else mob.getNavigation().stop();
        } catch (IllegalArgumentException ignored) {
            setTag(mob, HOME, null);
        }
    }

    /** False cancels the damage. Owners and companions can't hurt each other; ridden mounts can't die. */
    public static boolean allowDamage(LivingEntity victim, DamageSource src) {
        if (src.getDirectEntity() instanceof net.minecraft.world.entity.projectile.ThrownPotion potion
                && potion.getOwner() instanceof net.minecraft.world.entity.monster.Witch witch && ownerOf(witch) != null
                && (victim instanceof Player || ownerOf(victim) != null)) return false;
        if (victim.getTags().contains("pk_companion") && src.is(DamageTypeTags.IS_FIRE)) return false;
        if (victim.getVehicle() instanceof Creeper && src.is(DamageTypeTags.IS_EXPLOSION)) return false;
        return true;
    }

    // ---- items ---------------------------------------------------------------------------------

    /** Right-click with either totem or the Mob Saddle, before the mob's own interaction. */
    public static InteractionResult onUseEntity(Player player, Level level, InteractionHand hand, Entity target) {
        if (target instanceof EnderDragonPart part) target = part.parentMob;
        ItemStack stack = player.getItemInHand(hand);
        if (target instanceof Mob leashed && ownerOf(leashed) != null && stack.is(Items.LEAD)) {
            if (level.isClientSide) return InteractionResult.SUCCESS;
            if (!player.getUUID().equals(ownerOf(leashed))) {
                msg((ServerPlayer) player, Component.translatable("msg.powerkeys.not_yours"));
                return InteractionResult.SUCCESS;
            }
            leashed.setLeashedTo(player, true);
            if (!player.getAbilities().instabuild) stack.shrink(1);
            return InteractionResult.SUCCESS;
        }
        if (PowerKeys.COMPANION_HORN.get() != null && stack.is(PowerKeys.COMPANION_HORN.get()))
            return CompanionHorn.act(player, hand, target);
        if (PowerKeys.DISCORD_STAFF.get() != null && stack.is(PowerKeys.DISCORD_STAFF.get()))
            return DiscordStaff.act(player, hand, target);
        boolean controlTotem = stack.is(PowerKeys.LOYALTY_TOTEM.get());
        boolean trustTotem = PowerKeys.TRUST_TOTEM.get() != null && stack.is(PowerKeys.TRUST_TOTEM.get());
        boolean saddle = stack.is(PowerKeys.MOB_SADDLE.get());
        if (!(controlTotem || trustTotem || saddle) || !(target instanceof Mob mob)) return InteractionResult.PASS;
        // horses (vanilla and horse mods' breeds) take the Universal Saddle; pigs, striders and camels keep their own
        if (saddle && mob.getType().is(PowerKeys.NATIVE_MOUNTS) && !(mob instanceof net.minecraft.world.entity.animal.horse.AbstractHorse)) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        ServerPlayer sp = (ServerPlayer) player;

        UUID owner = ownerOf(mob);
        if (owner != null && !owner.equals(sp.getUUID())) {
            msg(sp, Component.translatable("msg.powerkeys.not_yours"));
            return InteractionResult.SUCCESS;
        }
        if (mob.getType().is(PowerKeys.UNTAMEABLE)) {
            msg(sp, Component.translatable("msg.powerkeys.untameable"));
            return InteractionResult.SUCCESS;
        }
        if (controlTotem || trustTotem) {
            if (owner != null && sp.isShiftKeyDown()) {
                release(mob);
                msg(sp, Component.translatable("msg.powerkeys.released", mob.getDisplayName()));
            } else if (trustTotem) {
                tame(mob, sp);
                msg(sp, Component.translatable("msg.powerkeys.tamed", mob.getDisplayName()));
            } else if (owner == null) {
                makePermanentGuardian(mob, sp);
                msg(sp, Component.translatable("msg.powerkeys.guardian_bound", mob.getDisplayName()));
            } else if (isGuardian(mob)) {
                msg(sp, Component.translatable("msg.powerkeys.guardian_bound", mob.getDisplayName()));
            } else {
                msg(sp, Component.translatable("msg.powerkeys.companion_protected", mob.getDisplayName()));
            }
            stack.hurtAndBreak(1, sp, LivingEntity.getSlotForHand(hand));
            return InteractionResult.SUCCESS;
        }
        if (mob instanceof net.minecraft.world.entity.animal.horse.AbstractHorse horse) {
            // tamed on the spot (hearts) and steerable at once, without a vanilla saddle
            if (!horse.isTamed() && !horse.tameWithName(sp)) return InteractionResult.SUCCESS; // a horse mod refused (its message)
            ((ServerLevel) mob.level()).sendParticles(ParticleTypes.HEART, mob.getX(), mob.getEyeY() + 0.3, mob.getZ(), 7, 0.4, 0.4, 0.4, 0);
            for (MountCompat c : MountCompat.ALL) c.saddled(sp, mob);
        }
        // A new saddle mount becomes a stationary guard; riding an existing companion never demotes it.
        if (owner == null) makePermanentGuardian(mob, sp);
        if (mob.isVehicle() && !(mob.getFirstPassenger() instanceof Player)) mob.ejectPassengers();
        if (sp.startRiding(mob, true)) {
            setTag(sp, LAST_MOUNT, mob.getUUID().toString());
            msg(sp, Component.translatable("msg.powerkeys.riding", mob.getDisplayName()));
        }
        return InteractionResult.SUCCESS;
    }

    // ---- commands (keybinds) -------------------------------------------------------------------

    static void toggleFollow(ServerPlayer p) {
        List<Mob> list = ownedCompanions(p, 64);
        boolean anyFollowing = list.stream().anyMatch(m -> !m.getTags().contains(STAY));
        for (Mob m : list) {
            if (anyFollowing) m.addTag(STAY);
            else m.removeTag(STAY);
        }
        msg(p, Component.translatable(anyFollowing ? "msg.powerkeys.all_stay" : "msg.powerkeys.all_follow", list.size()));
    }

    static void attackLooked(ServerPlayer p) {
        attackLooked(p, false);
    }

    static void attackGuardians(ServerPlayer p) {
        attackLooked(p, true);
    }

    private static void attackLooked(ServerPlayer p, boolean guardians) {
        UUID id = p.getUUID();
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getLookAngle().scale(48));
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, eye, end, p.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1),
                e -> e instanceof LivingEntity && e.isAlive() && e.isPickable() && !isFriendly(e, id), 48 * 48);
        if (hit == null) {
            msg(p, Component.translatable("msg.powerkeys.no_target"));
            return;
        }
        LivingEntity target = (LivingEntity) hit.getEntity();
        List<Mob> list = guardians ? ownedGuardians(p, 48) : ownedCompanions(p, 48);
        for (Mob m : list) setTarget(m, target);
        msg(p, Component.translatable(guardians ? "msg.powerkeys.guardian_attack" : "msg.powerkeys.attack", list.size(), target.getDisplayName()));
    }

    static void recall(ServerPlayer p) {
        int n = 0;
        for (Mob m : ownedCompanions(p, 100000)) {
            if (m.isPassenger() || Mounts.isUniversalMount(m)) continue;
            m.teleportTo(p.getX(), p.getY(), p.getZ());
            m.removeTag(STAY);
            m.getNavigation().stop();
            n++;
        }
        msg(p, Component.translatable("msg.powerkeys.recalled", n));
    }

    static void returnCompanionsHome(ServerPlayer p) {
        int n = 0;
        for (Mob m : ownedCompanions(p, 100000)) {
            if (m.isPassenger() || Mounts.isUniversalMount(m) || !teleportToStoredHome(m, p.server)) continue;
            m.addTag(STAY);
            m.getNavigation().stop();
            n++;
        }
        msg(p, Component.translatable("msg.powerkeys.companions_home", n));
    }

    static void setHome(ServerPlayer p) {
        String home = p.getBlockX() + "," + p.getBlockY() + "," + p.getBlockZ() + "," + p.level().dimension().location();
        List<Mob> list = ownedCompanions(p, 32);
        for (Mob m : list) setTag(m, HOME, home);
        Mob mount = lastMount(p);
        if (mount != null && !list.contains(mount)) setTag(mount, HOME, home);
        msg(p, Component.translatable("msg.powerkeys.home_set", list.size()));
    }

    private static Mob lastMount(ServerPlayer p) {
        String v = tagValue(p, LAST_MOUNT);
        if (v == null) return null;
        UUID id;
        try {
            id = UUID.fromString(v);
        } catch (IllegalArgumentException e) {
            return null;
        }
        for (ServerLevel l : p.server.getAllLevels()) {
            if (l.getEntity(id) instanceof Mob m && m.isAlive()) return m;
        }
        return null;
    }

    private static Mob mountFor(ServerPlayer p, String name) {
        if (name == null || name.isBlank()) return lastMount(p);
        String id = tagValue(p, mountProfilePrefix(name));
        if (id == null) return null;
        try {
            UUID uuid = UUID.fromString(id);
            for (ServerLevel level : p.server.getAllLevels()) {
                if (level.getEntity(uuid) instanceof Mob mob && mob.isAlive() && mob.getTags().contains("pk_special_mount")
                        && p.getUUID().equals(ownerOf(mob)) && mob.getCustomName() != null
                        && name.equals(mob.getCustomName().getString())) return mob;
            }
        } catch (IllegalArgumentException ignored) { }
        return null;
    }

    static void teleport(Mob m, ServerLevel to, double x, double y, double z) {
        if (m.level() == to) m.teleportTo(x, y, z);
        else m.teleportTo(to, x, y, z, Set.of(), m.getYRot(), m.getXRot(), false);
    }

    static boolean teleportToStoredHome(Mob mob, MinecraftServer server) {
        String home = tagValue(mob, HOME);
        if (home == null) return false;
        String[] parts = home.split(",", 4);
        try {
            ResourceLocation dimension = parts.length == 4 ? ResourceLocation.tryParse(parts[3]) : null;
            ServerLevel destination = dimension == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
            if (destination == null) return false;
            teleport(mob, destination, Integer.parseInt(parts[0]) + 0.5, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]) + 0.5);
            return true;
        } catch (IllegalArgumentException ignored) {
            setTag(mob, HOME, null);
            return false;
        }
    }

    static void callMount(ServerPlayer p, String name) {
        Mob m = mountFor(p, name);
        if (m == null) {
            msg(p, Component.translatable("msg.powerkeys.no_mount"));
            return;
        }
        if (m.isVehicle()) return;
        m.removeTag(STAY);
        teleport(m, p.serverLevel(), p.getX(), p.getY(), p.getZ());
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(0).value(), SoundSource.PLAYERS, 1f, 1f);
        msg(p, Component.translatable("msg.powerkeys.mount_called", m.getDisplayName()));
    }

    static void setMountHome(ServerPlayer p, String name) {
        Mob m = mountFor(p, name);
        if (m == null) {
            msg(p, Component.translatable("msg.powerkeys.no_mount"));
            return;
        }
        String home = p.getBlockX() + "," + p.getBlockY() + "," + p.getBlockZ() + "," + p.level().dimension().location();
        setTag(m, HOME, home);
        msg(p, Component.translatable("msg.powerkeys.mount_home_set", m.getDisplayName()));
    }

    static void sendMountHome(ServerPlayer p, String name) {
        Mob m = mountFor(p, name);
        if (m == null) {
            msg(p, Component.translatable("msg.powerkeys.no_mount"));
            return;
        }
        String home = tagValue(m, HOME);
        String[] parts = home == null ? new String[0] : home.split(",", 4);
        ResourceLocation dim = parts.length == 4 ? ResourceLocation.tryParse(parts[3]) : null;
        ServerLevel to = dim == null ? null : p.server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
        if (to == null) {
            msg(p, Component.translatable("msg.powerkeys.no_home"));
            return;
        }
        if (m.getFirstPassenger() == p) p.stopRiding();
        m.ejectPassengers();
        teleport(m, to, Integer.parseInt(parts[0]) + 0.5, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]) + 0.5);
        m.addTag(STAY);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.ENDER_PEARL_THROW, SoundSource.PLAYERS, 1f, 1f);
        msg(p, Component.translatable("msg.powerkeys.mount_home", m.getDisplayName()));
    }

    static void setGuardianHome(ServerPlayer p) {
        List<Mob> list = ownedGuardians(p, 100000);
        for (Mob m : list) setTag(m, HOME, m.getBlockX() + "," + m.getBlockY() + "," + m.getBlockZ() + "," + m.level().dimension().location());
        msg(p, Component.translatable("msg.powerkeys.guardian_home_set", list.size()));
    }

    static void returnGuardiansHome(ServerPlayer p) {
        List<Mob> list = ownedGuardians(p, 100000);
        for (Mob m : list) {
            setTarget(m, null);
            if (!m.isPassenger() && !m.isLeashed()) teleportGuardianHome(m, p.server);
        }
        msg(p, Component.translatable("msg.powerkeys.guardian_home", list.size()));
    }

    private static void teleportGuardianHome(Mob mob, MinecraftServer server) {
        teleportToStoredHome(mob, server);
    }

    // ---- guardians -----------------------------------------------------------------------------

    static void makeGuardian(Mob mob, ServerPlayer owner) {
        makeGuardian(mob, owner, true);
    }

    private static void makePermanentGuardian(Mob mob, ServerPlayer owner) {
        makeGuardian(mob, owner, false);
    }

    private static void makeGuardian(Mob mob, ServerPlayer owner, boolean temporary) {
        boolean wasCompanion = mob.getTags().contains("pk_companion");
        if (wasCompanion) return;
        tame(mob, owner);
        mob.removeTag("pk_companion");
        mob.addTag(GUARDIAN);
        mob.addTag(STAY);
        setTag(mob, HOME, mob.getBlockX() + "," + mob.getBlockY() + "," + mob.getBlockZ() + "," + mob.level().dimension().location());
        int secs = PkConfig.INSTANCE.guardianSeconds;
        if (temporary && secs > 0) setTag(mob, EXPIRE, Long.toString(mob.level().getGameTime() + secs * 20L));
        else setTag(mob, EXPIRE, null);
        List<Mob> guardians = new ArrayList<>(ownedGuardians(owner, 100000));
        guardians.sort(Comparator.comparingLong(m -> {
            String expiry = tagValue(m, EXPIRE);
            return expiry == null ? Long.MAX_VALUE / 2 - m.tickCount : Long.parseLong(expiry);
        }));
        while (guardians.size() > Math.max(1, PkConfig.INSTANCE.maxGuardians)) guardians.remove(0).discard();
    }

    static void discardGuardians(ServerPlayer p) {
        for (Mob m : ownedGuardians(p, 100000)) m.discard();
    }

    static void msg(ServerPlayer p, Component c) {
        p.displayClientMessage(c, true);
    }
}
