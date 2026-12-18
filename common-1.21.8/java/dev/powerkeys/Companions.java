package dev.powerkeys;

import dev.powerkeys.mixin.MobAccessor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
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

    static boolean isFriendly(Entity e, UUID owner) {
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

    // ---- taming --------------------------------------------------------------------------------

    static void tame(Mob mob, ServerPlayer owner) {
        setTag(mob, OWNER, owner.getUUID().toString());
        mob.setPersistenceRequired();
        if (mob instanceof NeutralMob n) n.stopBeingAngry();
        setup(mob);
        setTarget(mob, null);
        ServerLevel level = (ServerLevel) mob.level();
        level.sendParticles(ParticleTypes.HEART, mob.getX(), mob.getEyeY() + 0.3, mob.getZ(), 7, 0.4, 0.4, 0.4, 0);
        level.playSound(null, mob.blockPosition(), SoundEvents.ZOMBIE_VILLAGER_CURE, SoundSource.PLAYERS, 0.6f, 1.6f);
    }

    static void release(Mob mob) {
        for (String p : new String[] {OWNER, STAY, EXPIRE, HOME}) setTag(mob, p, null);
        TRACKED.remove(mob);
        // shortcut: its own target goals come back when the chunk reloads, not instantly
    }

    /** Hostile instincts off: drop every target goal; targets are chosen by {@link #tickCompanion}. */
    private static void setup(Mob mob) {
        ((MobAccessor) mob).pk$targetSelector().removeAllGoals(g -> true);
        TRACKED.add(mob);
    }

    public static void onEntityLoad(Entity e) {
        if (e instanceof Mob m && ownerOf(m) != null) setup(m);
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
        if (mob.isOnFire() && !mob.isInLava()) mob.clearFire(); // no sun burn for zombies, phantoms...

        UUID ownerId = ownerOf(mob);
        ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
        if (badTarget(getTarget(mob), ownerId, owner)) setTarget(mob, null);
        if (mob instanceof NeutralMob n && ownerId.equals(n.getPersistentAngerTarget())) n.stopBeingAngry();

        if (mob.tickCount % 10 != 0 || owner == null || owner.level() != level || Mounts.isUniversalMount(mob)) return;

        if (getTarget(mob) == null) {
            LivingEntity threat = pickThreat(mob, owner, ownerId);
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

    /** False cancels the damage. Owners and companions can't hurt each other; ridden mounts can't die. */
    public static boolean allowDamage(LivingEntity victim, DamageSource src) {
        if (src.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
        if (Mounts.isUniversalMount(victim)) return false;
        Entity attacker = src.getEntity();
        if (attacker == null || attacker == victim) return true;
        UUID victimSide = victim instanceof Player ? victim.getUUID() : ownerOf(victim);
        if (victimSide == null) return true;
        UUID attackerSide = attacker instanceof Player ? attacker.getUUID() : ownerOf(attacker);
        return !victimSide.equals(attackerSide);
    }

    // ---- items ---------------------------------------------------------------------------------

    /** Right-click with the Loyalty Totem or the Mob Saddle. Runs before the mob's own interaction (villager trades etc.). */
    public static InteractionResult onUseEntity(Player player, Level level, InteractionHand hand, Entity target) {
        ItemStack stack = player.getItemInHand(hand);
        boolean totem = stack.is(PowerKeys.LOYALTY_TOTEM.get());
        boolean saddle = stack.is(PowerKeys.MOB_SADDLE.get());
        if (!(totem || saddle) || !(target instanceof Mob mob)) return InteractionResult.PASS;
        if (saddle && mob.getType().is(PowerKeys.NATIVE_MOUNTS)) return InteractionResult.PASS;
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
        if (totem) {
            if (owner == null) {
                tame(mob, sp);
                stack.hurtAndBreak(1, sp, LivingEntity.getSlotForHand(hand));
                msg(sp, Component.translatable("msg.powerkeys.tamed", mob.getDisplayName()));
            } else if (sp.isShiftKeyDown()) {
                release(mob);
                msg(sp, Component.translatable("msg.powerkeys.released", mob.getDisplayName()));
            } else {
                boolean stay = !mob.getTags().contains(STAY);
                if (stay) mob.addTag(STAY);
                else mob.removeTag(STAY);
                msg(sp, Component.translatable(stay ? "msg.powerkeys.stay" : "msg.powerkeys.follow", mob.getDisplayName()));
            }
            return InteractionResult.SUCCESS;
        }
        // saddle: riding a mob makes it yours, so it stays peaceful after you get off
        if (owner == null) tame(mob, sp);
        if (mob.isVehicle() && !(mob.getFirstPassenger() instanceof Player)) mob.ejectPassengers();
        if (sp.startRiding(mob, true)) {
            setTag(sp, LAST_MOUNT, mob.getUUID().toString());
            msg(sp, Component.translatable("msg.powerkeys.riding", mob.getDisplayName()));
        }
        return InteractionResult.SUCCESS;
    }

    // ---- commands (keybinds) -------------------------------------------------------------------

    static void toggleFollow(ServerPlayer p) {
        List<Mob> list = owned(p, 64);
        boolean anyFollowing = list.stream().anyMatch(m -> !m.getTags().contains(STAY));
        for (Mob m : list) {
            if (anyFollowing) m.addTag(STAY);
            else m.removeTag(STAY);
        }
        msg(p, Component.translatable(anyFollowing ? "msg.powerkeys.all_stay" : "msg.powerkeys.all_follow", list.size()));
    }

    static void attackLooked(ServerPlayer p) {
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
        List<Mob> list = owned(p, 48);
        for (Mob m : list) setTarget(m, target);
        msg(p, Component.translatable("msg.powerkeys.attack", list.size(), target.getDisplayName()));
    }

    static void recall(ServerPlayer p) {
        int n = 0;
        for (Mob m : owned(p, 100000)) {
            if (m.isPassenger() || Mounts.isUniversalMount(m)) continue;
            m.teleportTo(p.getX(), p.getY(), p.getZ());
            m.removeTag(STAY);
            m.getNavigation().stop();
            n++;
        }
        msg(p, Component.translatable("msg.powerkeys.recalled", n));
    }

    static void setHome(ServerPlayer p) {
        String home = p.getBlockX() + "," + p.getBlockY() + "," + p.getBlockZ() + "," + p.level().dimension().location();
        List<Mob> list = owned(p, 32);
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
        for (ServerLevel l : p.level().getServer().getAllLevels()) {
            if (l.getEntity(id) instanceof Mob m && m.isAlive()) return m;
        }
        return null;
    }

    private static void teleport(Mob m, ServerLevel to, double x, double y, double z) {
        if (m.level() == to) m.teleportTo(x, y, z);
        else m.teleportTo(to, x, y, z, Set.of(), m.getYRot(), m.getXRot(), false);
    }

    static void callMount(ServerPlayer p) {
        Mob m = lastMount(p);
        if (m == null) {
            msg(p, Component.translatable("msg.powerkeys.no_mount"));
            return;
        }
        if (m.isVehicle()) return;
        m.removeTag(STAY);
        teleport(m, p.level(), p.getX(), p.getY(), p.getZ());
        p.level().playSound(null, p.blockPosition(), SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(0).value(), SoundSource.PLAYERS, 1f, 1f);
        msg(p, Component.translatable("msg.powerkeys.mount_called", m.getDisplayName()));
    }

    static void sendMountHome(ServerPlayer p) {
        Mob m = lastMount(p);
        if (m == null) {
            msg(p, Component.translatable("msg.powerkeys.no_mount"));
            return;
        }
        String home = tagValue(m, HOME);
        String[] parts = home == null ? new String[0] : home.split(",", 4);
        ResourceLocation dim = parts.length == 4 ? ResourceLocation.tryParse(parts[3]) : null;
        ServerLevel to = dim == null ? null : p.level().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, dim));
        if (to == null) {
            msg(p, Component.translatable("msg.powerkeys.no_home"));
            return;
        }
        if (m.getFirstPassenger() == p) p.stopRiding();
        m.ejectPassengers();
        teleport(m, to, Integer.parseInt(parts[0]) + 0.5, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]) + 0.5);
        m.addTag(STAY);
        p.level().playSound(null, p.blockPosition(), SoundEvents.ENDER_PEARL_THROW, SoundSource.PLAYERS, 1f, 1f);
        msg(p, Component.translatable("msg.powerkeys.mount_home", m.getDisplayName()));
    }

    // ---- guardians -----------------------------------------------------------------------------

    static void makeGuardian(Mob mob, ServerPlayer owner) {
        tame(mob, owner);
        int secs = PkConfig.INSTANCE.guardianSeconds;
        if (secs > 0) setTag(mob, EXPIRE, Long.toString(mob.level().getGameTime() + secs * 20L));
        List<Mob> guardians = new ArrayList<>(owned(owner, 100000).stream().filter(m -> tagValue(m, EXPIRE) != null).toList());
        guardians.sort(Comparator.comparingLong(m -> Long.parseLong(tagValue(m, EXPIRE))));
        while (guardians.size() > Math.max(1, PkConfig.INSTANCE.maxGuardians)) guardians.remove(0).discard();
    }

    static void discardGuardians(ServerPlayer p) {
        for (Mob m : owned(p, 100000)) if (tagValue(m, EXPIRE) != null) m.discard();
    }

    static void msg(ServerPlayer p, Component c) {
        p.displayClientMessage(c, true);
    }
}
