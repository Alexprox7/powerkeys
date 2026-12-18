package dev.powerkeys;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** SVM Powers 1.76 Time and Dimension Traveler families, without mana. "Hold" variants are triggered by sneaking. */
final class TimeDimensionPowers {
    private record Spot(ServerLevel level, Vec3 pos, float yRot, float xRot) {}

    private static final class State {
        int accelLevel, accelUntil, stopUntil, hopAt, gate; // gate: 0 overworld, 1 nether, 2 end; hopAt: tick the hop lands
        Spot stamp, pocketReturn;
        final List<Spot> fronts = new ArrayList<>();
        int frontsUntil;
    }

    private static final String FROZEN_TAG = "powerkeys.time_stopped", POCKET_TAG = "powerkeys.pocket|";
    private static final ResourceLocation ACCEL = ResourceLocation.fromNamespaceAndPath("powerkeys", "time_accelerate");
    private static final List<Holder<Attribute>> ACCEL_ATTRS = List.of(Attributes.MOVEMENT_SPEED, Attributes.ATTACK_SPEED, Attributes.BLOCK_BREAK_SPEED);
    /** Datapack dimension (data/powerkeys/dimension/pocket.json): flat floors of magenta glass, like SVM's pocket. */
    private static final ResourceKey<Level> POCKET = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath("powerkeys", "pocket"));
    private static final int POCKET_SURFACE = 73; // total height of the layers in pocket.json, counted from min_y
    private static final List<ResourceKey<Level>> GATES = List.of(Level.OVERWORLD, Level.NETHER, Level.END);

    private static final Map<UUID, State> STATES = new HashMap<>();
    /** Mobs frozen by Time Stop, mapped to the caster. They carry FROZEN_TAG so a crash can't leave them frozen for good. */
    private static final Map<Mob, UUID> FROZEN = new WeakHashMap<>();
    /** Last 5 s of positions (one sample every 10 ticks) of living things near players, for Rewind. */
    private static final Map<LivingEntity, ArrayDeque<Spot>> HISTORY = new WeakHashMap<>();
    private static final Map<Entity, Integer> GATE_COOLDOWN = new WeakHashMap<>();

    private TimeDimensionPowers() {}

    private static State st(ServerPlayer p) {
        return STATES.computeIfAbsent(p.getUUID(), k -> new State());
    }

    static void forget(UUID player) {
        STATES.remove(player);
        FROZEN.entrySet().removeIf(e -> {
            if (!e.getValue().equals(player)) return false;
            unfreeze(e.getKey());
            return true;
        });
        // acceleration modifiers and the pocket are cleaned up by tick when the player has no state
    }

    private static void msg(ServerPlayer p, String key, Object... args) {
        Companions.msg(p, Component.translatable("msg.powerkeys." + key, args));
    }

    private static void teleport(Entity e, Spot s) {
        e.teleportTo(s.level(), s.pos().x, s.pos().y, s.pos().z, Set.of(), s.yRot(), s.xRot(), true);
        e.resetFallDistance();
    }

    private static Spot here(Entity e) {
        return new Spot((ServerLevel) e.level(), e.position(), e.getYRot(), e.getXRot());
    }

    // ---- Time ----------------------------------------------------------------------------------

    private static void unfreeze(Mob m) {
        if (!m.removeTag(FROZEN_TAG)) return;
        m.setNoAi(false);
        m.setNoGravity(false);
    }

    /** Freezes foes within 40 blocks for 5 s (sneak 10 s): no AI, no movement, no gravity. Press again to end early. */
    static void timeStop(ServerPlayer p) {
        State s = st(p);
        if (s.stopUntil > Powers.now(p)) {
            s.stopUntil = 0;
            return; // tick unfreezes
        }
        s.stopUntil = Powers.now(p) + (p.isShiftKeyDown() ? 200 : 100);
        for (LivingEntity e : Powers.foes(p, p.position(), 40, false)) {
            // mobs already NoAI/NoGravity are left alone, so unfreezing never changes what someone else set
            if (!(e instanceof Mob m) || m.isNoAi() || m.isNoGravity()) continue;
            m.addTag(FROZEN_TAG);
            m.setNoAi(true);
            m.setNoGravity(true);
            m.setDeltaMovement(Vec3.ZERO);
            FROZEN.put(m, p.getUUID());
        }
        for (Projectile pr : p.serverLevel().getEntitiesOfClass(Projectile.class, p.getBoundingBox().inflate(40), pr -> pr.getOwner() != p))
            pr.setDeltaMovement(Vec3.ZERO);
        Powers.particles(p.serverLevel(), ParticleTypes.END_ROD, p.position().add(0, 1, 0), 60, 3, 0.05);
        Powers.sound(p, SoundEvents.BELL_RESONATE, 1f, 0.5f);
    }

    /** Each press raises acceleration (max 5) for 15 s: +25% speed, attack speed and mining speed per level, plus hunger. Sneak: stop. */
    static void accelerate(ServerPlayer p) {
        State s = st(p);
        s.accelLevel = p.isShiftKeyDown() ? 0 : Math.min(5, s.accelLevel + 1);
        s.accelUntil = Powers.now(p) + 300;
        applyAccel(p, s.accelLevel);
        if (s.accelLevel > 0) Powers.effect(p, MobEffects.HUNGER, 15, s.accelLevel - 1);
        msg(p, "time_accelerate_level", s.accelLevel);
        Powers.sound(p, SoundEvents.NOTE_BLOCK_CHIME.value(), 1f, 0.8f + s.accelLevel * 0.2f);
    }

    private static void applyAccel(ServerPlayer p, int level) {
        for (Holder<Attribute> a : ACCEL_ATTRS) {
            AttributeInstance inst = p.getAttribute(a);
            if (inst == null) continue;
            inst.removeModifier(ACCEL);
            if (level > 0) inst.addTransientModifier(new AttributeModifier(ACCEL, 0.25 * level, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
    }

    /** Skips ahead up to 9 blocks where you look, stopping before walls, and shakes off Slowness. */
    static void timeSkip(ServerPlayer p) {
        Vec3 eye = p.getEyePosition(), dir = p.getLookAngle();
        BlockHitResult hit = p.serverLevel().clip(new ClipContext(eye, eye.add(dir.scale(9)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 to = hit.getType() == HitResult.Type.MISS ? hit.getLocation() : hit.getLocation().subtract(dir.scale(0.7));
        to = to.subtract(0, p.getEyeHeight() * 0.8, 0);
        Powers.particles(p.serverLevel(), ParticleTypes.REVERSE_PORTAL, p.position().add(0, 1, 0), 20, 0.4, 0.05);
        if (p.isPassenger()) p.stopRiding();
        p.teleportTo(to.x, to.y, to.z);
        p.resetFallDistance();
        p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        Powers.sound(p, SoundEvents.ENDERMAN_TELEPORT, 0.8f, 1.6f);
    }

    /** First press saves where you are; the next press brings you back there (even from another dimension). Sneak: save again. */
    static void timestamp(ServerPlayer p) {
        State s = st(p);
        if (s.stamp == null || p.isShiftKeyDown()) {
            s.stamp = here(p);
            msg(p, "time_stamp_saved");
            Powers.sound(p, SoundEvents.LODESTONE_COMPASS_LOCK, 1f, 1f);
            return;
        }
        if (p.isPassenger()) p.stopRiding();
        teleport(p, s.stamp);
        s.stamp = null;
        Powers.effect(p, MobEffects.SLOW_FALLING, 1, 0);
        Powers.sound(p, SoundEvents.ENDERMAN_TELEPORT, 1f, 0.8f);
    }

    /** You and the mobs within 32 blocks go back to where you were about 5 s ago. */
    static void rewind(ServerPlayer p) {
        List<LivingEntity> targets = new ArrayList<>(Powers.foes(p, p.position(), 32, false));
        targets.add(p);
        int moved = 0;
        for (LivingEntity e : targets) {
            ArrayDeque<Spot> h = HISTORY.get(e);
            if (h == null || h.isEmpty() || h.peekFirst().level() != e.level()) continue;
            if (e == p && p.isPassenger()) p.stopRiding();
            teleport(e, h.peekFirst());
            h.clear();
            Powers.particles(p.serverLevel(), ParticleTypes.REVERSE_PORTAL, e.position().add(0, 1, 0), 15, 0.4, 0.05);
            moved++;
        }
        Powers.effect(p, MobEffects.SLOW_FALLING, 1, 0);
        if (moved == 0) msg(p, "no_target");
        Powers.sound(p, SoundEvents.BEACON_DEACTIVATE, 1f, 0.6f);
    }

    // ---- Dimension Traveler --------------------------------------------------------------------

    /** Portal jump to where you look (up to 32 blocks); arrows and fireballs near your start are thrown back. */
    static void quickPortal(ServerPlayer p) {
        Vec3 eye = p.getEyePosition(), dir = p.getLookAngle();
        BlockHitResult hit = p.serverLevel().clip(new ClipContext(eye, eye.add(dir.scale(32)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 to = hit.getType() == HitResult.Type.MISS ? hit.getLocation() : hit.getLocation().subtract(dir.scale(0.7));
        if (hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == net.minecraft.core.Direction.UP) to = hit.getLocation();
        else to = to.subtract(0, p.getEyeHeight() * 0.8, 0);
        for (Projectile pr : p.serverLevel().getEntitiesOfClass(Projectile.class, p.getBoundingBox().inflate(4), pr -> pr.getOwner() != p)) {
            pr.setDeltaMovement(pr.getDeltaMovement().scale(-1));
            pr.hurtMarked = true;
        }
        Powers.particles(p.serverLevel(), ParticleTypes.PORTAL, p.position().add(0, 1, 0), 40, 0.5, 0.5);
        if (p.isPassenger()) p.stopRiding();
        p.teleportTo(to.x, to.y, to.z);
        p.resetFallDistance();
        Powers.particles(p.serverLevel(), ParticleTypes.PORTAL, p.position().add(0, 1, 0), 40, 0.5, 0.5);
        Powers.sound(p, SoundEvents.ENDERMAN_TELEPORT, 1f, 1.2f);
    }

    /** Sneak: choose the destination (Overworld, Nether, End). Press: travel there; Overworld/Nether keep the x8 scale. */
    static void dimensionalGate(ServerPlayer p) {
        State s = st(p);
        if (p.isShiftKeyDown()) {
            s.gate = (s.gate + 1) % GATES.size();
            msg(p, "dimension_gate_dest", Component.translatable("msg.powerkeys.dimension_" + s.gate));
            return;
        }
        ResourceKey<Level> key = GATES.get(s.gate);
        ServerLevel to = p.server.getLevel(key);
        if (to == null || to == p.serverLevel()) {
            msg(p, "dimension_gate_same");
            return;
        }
        BlockPos dest;
        if (key == Level.END) {
            dest = new BlockPos(100, 49, 0);
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
                to.setBlockAndUpdate(dest.offset(x, -1, z), Blocks.OBSIDIAN.defaultBlockState());
                for (int y = 0; y < 3; y++) to.setBlockAndUpdate(dest.offset(x, y, z), Blocks.AIR.defaultBlockState());
            }
        } else {
            double scale = p.serverLevel().dimension() == Level.NETHER ? 8 : key == Level.NETHER ? 0.125 : 1;
            dest = safeSpot(to, BlockPos.containing(p.getX() * scale, p.getY(), p.getZ() * scale));
        }
        if (p.isPassenger()) p.stopRiding();
        teleport(p, new Spot(to, Vec3.atBottomCenterOf(dest), p.getYRot(), p.getXRot()));
        Powers.sound(p, SoundEvents.PORTAL_TRAVEL, 0.4f, 1.2f);
    }

    /** Highest safe standing spot in a column near pos (in the Nether below the roof); builds a small platform if none. */
    private static BlockPos safeSpot(ServerLevel l, BlockPos near) {
        int top = l.dimension() == Level.NETHER ? 120 : l.getMaxY() - 2, bottom = l.getMinY() + 1;
        for (int r = 0; r <= 8; r += 4) for (int dx = -r; dx <= r; dx += 4) for (int dz = -r; dz <= r; dz += 4) {
            int x = near.getX() + dx, z = near.getZ() + dz;
            l.getChunk(x >> 4, z >> 4); // make sure the column is generated
            for (int y = top; y > bottom; y--) {
                BlockPos feet = new BlockPos(x, y, z);
                if (l.getBlockState(feet).isAir() && l.getBlockState(feet.above()).isAir()
                        && l.getBlockState(feet.below()).isFaceSturdy(l, feet.below(), net.minecraft.core.Direction.UP)
                        && l.getFluidState(feet.below()).isEmpty()) return feet;
            }
        }
        BlockPos feet = new BlockPos(near.getX(), Math.max(bottom + 2, Math.min(top - 3, 64)), near.getZ());
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            l.setBlockAndUpdate(feet.offset(x, -1, z), Blocks.OBSIDIAN.defaultBlockState());
            for (int y = 0; y < 2; y++) l.setBlockAndUpdate(feet.offset(x, y, z), Blocks.AIR.defaultBlockState());
        }
        return feet;
    }

    /**
     * Opens a gate where you stand (two at most, 30 s). Anything that walks into one comes out of the other.
     * Sneak: close your gates.
     */
    static void frontGates(ServerPlayer p) {
        State s = st(p);
        if (p.isShiftKeyDown()) {
            s.fronts.clear();
            Powers.sound(p, SoundEvents.ENDER_EYE_DEATH, 1f, 1f);
            return;
        }
        if (s.fronts.size() >= 2) s.fronts.remove(0);
        s.fronts.add(here(p));
        s.frontsUntil = Powers.now(p) + 600;
        GATE_COOLDOWN.put(p, Powers.now(p) + 40);
        msg(p, "dimension_front_" + s.fronts.size());
        Powers.sound(p, SoundEvents.END_PORTAL_FRAME_FILL, 1f, 1f);
    }

    /**
     * SVM Dimension Hop: after a 2.5 s charge you and every creature within 8 blocks drop into the pocket dimension,
     * at the same x/z. Inside you are faster, jump higher and hit harder. Press again: 1 s charge, then you and
     * whatever is near you go back where you left.
     */
    static void dimensionHop(ServerPlayer p) {
        State s = st(p);
        if (s.hopAt > 0) return;
        if (p.server.getLevel(POCKET) == null) {
            msg(p, "blocked");
            return;
        }
        boolean inside = p.level().dimension() == POCKET;
        if (inside && s.pocketReturn == null) s.pocketReturn = fromPocketTag(p); // after a relog the tag still knows the way back
        s.hopAt = Powers.now(p) + (inside ? 20 : 50);
        Powers.sound(p, inside ? SoundEvents.ELDER_GUARDIAN_CURSE : SoundEvents.ENDER_CHEST_OPEN, 1f, inside ? 2f : 0f);
    }

    private static void hopTick(ServerPlayer p, State s, int t) {
        ServerLevel l = p.serverLevel();
        Powers.effect(p, MobEffects.MOVEMENT_SLOWDOWN, 1, 5);
        if (t % 2 == 0) Powers.particles(l, ParticleTypes.END_ROD, p.position().add(0, 1, 0), 6, 1.5, 0.05);
        Powers.particles(l, ParticleTypes.PORTAL, p.position(), 20, 5, 0.1);
        if (t % 10 == 0) Powers.sound(p, SoundEvents.WITHER_SHOOT, 0.5f, 1.2f);
        if (t < s.hopAt) return;
        s.hopAt = 0;
        List<LivingEntity> riders = l.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(8),
                e -> e != p && e.isAlive() && !(e instanceof Player) && !e.isPassenger());
        Spot from = here(p);
        if (l.dimension() == POCKET) {
            Spot back = s.pocketReturn != null ? s.pocketReturn : fromPocketTag(p);
            if (back == null) back = new Spot(p.server.overworld(), Vec3.atBottomCenterOf(p.server.overworld().getSharedSpawnPos()), p.getYRot(), p.getXRot());
            leavePocket(p, s, back);
            for (LivingEntity e : riders) teleport(e, new Spot(back.level(), back.pos().add(e.position().subtract(from.pos())).multiply(1, 0, 1).add(0, back.pos().y, 0), e.getYRot(), e.getXRot()));
        } else {
            ServerLevel pocket = p.server.getLevel(POCKET);
            if (pocket == null) return;
            double y = pocket.getMinY() + POCKET_SURFACE;
            s.pocketReturn = from;
            p.getTags().removeIf(x -> x.startsWith(POCKET_TAG));
            p.addTag(pocketTag(from));
            if (p.isPassenger()) p.stopRiding();
            teleport(p, new Spot(pocket, new Vec3(p.getX(), y, p.getZ()), p.getYRot(), p.getXRot()));
            for (LivingEntity e : riders) teleport(e, new Spot(pocket, new Vec3(e.getX(), y, e.getZ()), e.getYRot(), e.getXRot()));
            Powers.effect(p, MobEffects.BLINDNESS, 2, 0);
        }
        Powers.sound(p, SoundEvents.ENDER_EYE_DEATH, 1f, 0.7f);
        Powers.particles(p.serverLevel(), ParticleTypes.FLASH, p.position().add(0, 1, 0), 1, 0, 0);
    }

    /** Return point kept on the player too, so a crash or logout inside the pocket still brings them back. */
    private static String pocketTag(Spot s) {
        return POCKET_TAG + s.level().dimension().location() + "|" + s.pos().x + "|" + s.pos().y + "|" + s.pos().z;
    }

    private static Spot fromPocketTag(ServerPlayer p) {
        String tag = p.getTags().stream().filter(x -> x.startsWith(POCKET_TAG)).findFirst().orElse(null);
        if (tag == null) return null;
        try {
            String[] parts = tag.substring(POCKET_TAG.length()).split("[|]");
            ServerLevel l = p.server.getLevel(ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, ResourceLocation.parse(parts[0])));
            if (l == null) return null;
            return new Spot(l, new Vec3(Double.parseDouble(parts[1]), Double.parseDouble(parts[2]), Double.parseDouble(parts[3])), p.getYRot(), p.getXRot());
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void leavePocket(ServerPlayer p, State s, Spot back) {
        p.getTags().removeIf(tag -> tag.startsWith(POCKET_TAG));
        if (s != null) s.pocketReturn = null;
        if (p.isPassenger()) p.stopRiding();
        teleport(p, back);
        Powers.effect(p, MobEffects.BLINDNESS, 2, 0);
        Powers.effect(p, MobEffects.SLOW_FALLING, 3, 0);
    }

    /** Brings the player out of the pocket now, without the charge (power reset, test run). */
    static void leavePocketNow(ServerPlayer p) {
        if (p.level().dimension() != POCKET) return;
        State s = STATES.get(p.getUUID());
        Spot back = s != null && s.pocketReturn != null ? s.pocketReturn : fromPocketTag(p);
        if (back == null) back = new Spot(p.server.overworld(), Vec3.atBottomCenterOf(p.server.overworld().getSharedSpawnPos()), p.getYRot(), p.getXRot());
        leavePocket(p, s, back);
    }

    // ---- tick ----------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        int t = server.getTickCount();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            State s = STATES.get(p.getUUID());
            if (s == null || s.accelLevel > 0 && s.accelUntil <= t) {
                if (s != null) s.accelLevel = 0;
                AttributeInstance inst = p.getAttribute(Attributes.MOVEMENT_SPEED);
                if (inst != null && inst.hasModifier(ACCEL)) applyAccel(p, 0);
            }
            if (t % 10 == 0 && p.isAlive()) {
                for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(32), LivingEntity::isAlive)) {
                    ArrayDeque<Spot> h = HISTORY.computeIfAbsent(e, k -> new ArrayDeque<>());
                    if (h.size() >= 10) h.pollFirst();
                    h.addLast(here(e));
                }
            }
            if (t % 40 == 0) // mobs left frozen by a crash or a lost caster wake up when a player comes near
                for (Mob m : p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(48),
                        m -> m.getTags().contains(FROZEN_TAG) && !FROZEN.containsKey(m))) unfreeze(m);
            if (p.level().dimension() == POCKET && p.isAlive()) {
                if (t % 20 == 0) {
                    Powers.effect(p, MobEffects.MOVEMENT_SPEED, 2, 3);
                    Powers.effect(p, MobEffects.JUMP, 2, 3);
                    Powers.effect(p, MobEffects.DAMAGE_BOOST, 2, 2);
                }
            } else if (t % 20 == 0 && (s == null || s.pocketReturn == null)) {
                p.getTags().removeIf(x -> x.startsWith(POCKET_TAG)); // left the pocket some other way (death, portal)
            }
            if (s == null) continue;
            if (s.stopUntil > 0 && s.stopUntil <= t) {
                s.stopUntil = 0;
                FROZEN.entrySet().removeIf(e -> {
                    if (!e.getValue().equals(p.getUUID())) return false;
                    unfreeze(e.getKey());
                    return true;
                });
                Powers.sound(p, SoundEvents.BELL_RESONATE, 1f, 1.5f);
            }
            if (s.hopAt > 0 && p.isAlive()) hopTick(p, s, t);
            if (s.pocketReturn != null && p.level().dimension() != POCKET && s.hopAt == 0) s.pocketReturn = null;
            if (!s.fronts.isEmpty()) {
                if (s.frontsUntil <= t) { s.fronts.clear(); continue; }
                for (int i = 0; i < s.fronts.size(); i++) {
                    Spot g = s.fronts.get(i);
                    if (t % 4 == 0) g.level().sendParticles(ParticleTypes.PORTAL, g.pos().x, g.pos().y + 1, g.pos().z, 12, 0.4, 0.8, 0.4, 0.2);
                    if (s.fronts.size() < 2) continue;
                    Spot other = s.fronts.get(1 - i);
                    for (LivingEntity e : g.level().getEntitiesOfClass(LivingEntity.class, new AABB(g.pos(), g.pos()).inflate(0.8, 1, 0.8),
                            e -> e.isAlive() && GATE_COOLDOWN.getOrDefault(e, 0) <= t && !(e instanceof Player && e != p))) {
                        GATE_COOLDOWN.put(e, t + 60);
                        if (e.isPassenger()) e.stopRiding();
                        teleport(e, new Spot(other.level(), other.pos(), e.getYRot(), e.getXRot()));
                    }
                }
            }
        }
        for (Map.Entry<Mob, UUID> e : FROZEN.entrySet()) {
            Mob m = e.getKey();
            if (m.isAlive()) m.setDeltaMovement(Vec3.ZERO);
            else if (t % 20 == 0) m.removeTag(FROZEN_TAG);
        }
        if (t % 200 == 0) HISTORY.keySet().removeIf(Entity::isRemoved);
    }
}
