package dev.powerkeys;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** SVM Powers 1.76 Void and Gravity families, without mana. "Hold" variants are triggered by sneaking. */
final class VoidGravityPowers {
    private static final class State {
        boolean lowGravity, revertNext;
        int swapUntil, revertHitUntil;
    }

    /** Void bullet / charging void: a slow orb that flies to a point, then lingers and hurts what touches it. */
    private static final class Orb {
        final UUID owner; final ServerLevel level; final float radius, damage; final int slowAmp;
        Vec3 pos, target; double speed; int until;
        Orb(ServerPlayer p, Vec3 target, double speed, float radius, float damage, int slowAmp, int life) {
            owner = p.getUUID(); level = p.serverLevel(); pos = Powers.ahead(p, 1.2); this.target = target;
            this.speed = speed; this.radius = radius; this.damage = damage; this.slowAmp = slowAmp; until = Powers.now(p) + life;
        }
    }

    private enum Kind { GRAVITY, BLACK_HOLE, LOW_GRAVITY }

    private static final class Field {
        final UUID owner; final ServerLevel level; final Kind kind; final double radius;
        Vec3 center; boolean repel, follow; double followDistance; int until;
        Field(ServerPlayer p, Kind kind, Vec3 center, double radius, int life) {
            owner = p.getUUID(); level = p.serverLevel(); this.kind = kind; this.center = center; this.radius = radius;
            until = Powers.now(p) + life;
        }
    }

    private record Mod(LivingEntity entity, Holder<Attribute> attribute, ResourceLocation id, int until) {}

    private static final ResourceLocation LOW_GRAVITY = id("low_gravity"), STRENGTHEN = id("strengthen"),
            STRENGTHEN_FALL = id("strengthen_fall"), REVERT = id("revert");

    private static final Map<UUID, State> STATES = new HashMap<>();
    private static final List<Orb> ORBS = new ArrayList<>();
    private static final List<Field> FIELDS = new ArrayList<>();
    private static final List<Mod> MODS = new ArrayList<>();

    private VoidGravityPowers() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("powerkeys", path);
    }

    private static State st(ServerPlayer p) {
        return STATES.computeIfAbsent(p.getUUID(), k -> new State());
    }

    static void forget(UUID player) {
        STATES.remove(player);
        ORBS.removeIf(o -> o.owner.equals(player));
        FIELDS.removeIf(f -> f.owner.equals(player));
        // attribute modifiers on mobs expire on their own in tick; the caster's low gravity is cleaned up there too
    }

    private static Vec3 cursor(ServerPlayer p, double range) {
        Vec3 eye = p.getEyePosition();
        BlockHitResult hit = p.serverLevel().clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.MISS ? hit.getLocation() : hit.getLocation().subtract(p.getLookAngle().scale(0.6));
    }

    private static LivingEntity aimed(ServerPlayer p, double range) {
        return Powers.beam(p, range, false, ParticleTypes.PORTAL, 1.5).stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
    }

    private static Field fieldAt(ServerPlayer p, Vec3 at, double extra) {
        return FIELDS.stream().filter(f -> f.owner.equals(p.getUUID()) && f.level == p.serverLevel()
                        && f.center.distanceTo(at) <= f.radius + extra)
                .min(Comparator.comparingDouble(f -> f.center.distanceToSqr(at))).orElse(null);
    }

    private static void toggled(ServerPlayer p, String action, boolean on) {
        Companions.msg(p, Component.translatable("msg.powerkeys.toggle", Component.translatable("menu.powerkeys." + action),
                on ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF));
    }

    /** Transient modifier (never saved), removed by tick when it expires; recasting refreshes it. */
    private static void modify(LivingEntity e, Holder<Attribute> attribute, ResourceLocation id, double amount, int ticks) {
        AttributeInstance inst = e.getAttribute(attribute);
        if (inst == null) return;
        inst.removeModifier(id);
        inst.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        MODS.removeIf(m -> m.entity() == e && m.id().equals(id));
        MODS.add(new Mod(e, attribute, id, e.getServer().getTickCount() + ticks));
    }

    private static void addField(ServerPlayer p, Field f) {
        if (FIELDS.stream().filter(o -> o.owner.equals(p.getUUID()) && o.kind == f.kind).count() >= 3)
            FIELDS.stream().filter(o -> o.owner.equals(p.getUUID()) && o.kind == f.kind).findFirst().ifPresent(FIELDS::remove);
        FIELDS.add(f);
    }

    // ---- Void ----------------------------------------------------------------------------------

    /** Small void orb flies to the cursor (24 blocks) and lingers 10 s: 2 damage + Slowness III to foes touching it. */
    static void voidBullet(ServerPlayer p) {
        ORBS.add(new Orb(p, cursor(p, 24), 0.5, 0.9f, 2f, 2, 200));
        Powers.sound(p, SoundEvents.ENDERMAN_TELEPORT, 0.6f, 0.5f);
    }

    /** Bigger, slower orb (sneak: even bigger) lingering 15 s: 1.5 damage + Slowness II on contact. */
    static void chargingVoid(ServerPlayer p) {
        boolean big = p.isShiftKeyDown();
        ORBS.add(new Orb(p, cursor(p, 24), 0.25, big ? 2.5f : 1.5f, 1.5f, 1, 300));
        Powers.sound(p, SoundEvents.BEACON_ACTIVATE, 0.8f, 0.5f);
    }

    /** Sends your void orb nearest to the cursor line flying to the cursor. */
    static void voidManipulation(ServerPlayer p) {
        Vec3 to = cursor(p, 32);
        Orb best = ORBS.stream().filter(o -> o.owner.equals(p.getUUID()) && o.level == p.serverLevel()
                        && o.pos.distanceTo(p.position()) < 48)
                .min(Comparator.comparingDouble(o -> o.pos.distanceToSqr(to))).orElse(null);
        if (best == null) {
            Companions.msg(p, Component.translatable("msg.powerkeys.void_no_orb"));
            return;
        }
        best.target = to;
        best.speed = 0.9;
        best.until = Math.max(best.until, Powers.now(p) + 100);
        Powers.sound(p, SoundEvents.ENDER_EYE_LAUNCH, 1f, 0.6f);
    }

    /** For 6 s (sneak 12 s) you become a moving void: invisible and fast; foes you pass through take 1 damage + Slowness IV. */
    static void voidSwap(ServerPlayer p) {
        int seconds = p.isShiftKeyDown() ? 12 : 6;
        st(p).swapUntil = Powers.now(p) + seconds * 20;
        Powers.effect(p, MobEffects.INVISIBILITY, seconds, 0);
        Powers.effect(p, MobEffects.MOVEMENT_SPEED, seconds, 1);
        Powers.particles(p.serverLevel(), ParticleTypes.REVERSE_PORTAL, p.position().add(0, 1, 0), 40, 0.5, 0.1);
        Powers.sound(p, SoundEvents.ENDERMAN_TELEPORT, 1f, 0.4f);
    }

    /** Black hole at the cursor for 20 s (sneak 40 s): pulls foes within 9 blocks in and hurts those at its core. */
    static void blackHole(ServerPlayer p) {
        addField(p, new Field(p, Kind.BLACK_HOLE, cursor(p, 32), 9, p.isShiftKeyDown() ? 800 : 400));
        Powers.sound(p, SoundEvents.END_PORTAL_SPAWN, 0.7f, 0.5f);
    }

    // ---- Gravity -------------------------------------------------------------------------------

    /** Gravitational field at the cursor for 15 s pulling foes in: radius 4.5, sneak 9 (placed up to 48 blocks away). */
    static void gravitationalField(ServerPlayer p) {
        boolean big = p.isShiftKeyDown();
        Field f = new Field(p, Kind.GRAVITY, cursor(p, big ? 48 : 24), big ? 9 : 4.5, 300);
        f.repel = st(p).revertNext;
        st(p).revertNext = false;
        addField(p, f);
        Powers.sound(p, SoundEvents.RESPAWN_ANCHOR_CHARGE, 1f, 0.6f);
    }

    /**
     * Aimed mob: gravity x3.5 and fall damage x2.5 for 4 s. Else your field at the cursor collapses, crushing foes inside
     * for 7.5. Else the block at the cursor breaks (never unbreakable blocks or containers).
     */
    static void strengthen(ServerPlayer p) {
        LivingEntity e = aimed(p, 24);
        if (e != null) {
            modify(e, Attributes.GRAVITY, STRENGTHEN, 2.5, 80);
            modify(e, Attributes.FALL_DAMAGE_MULTIPLIER, STRENGTHEN_FALL, 1.5, 80);
            e.setDeltaMovement(e.getDeltaMovement().add(0, -1, 0));
            e.hurtMarked = true;
            Powers.sound(p, SoundEvents.ANVIL_LAND, 0.6f, 0.5f);
            return;
        }
        Vec3 at = cursor(p, 48);
        Field f = fieldAt(p, at, 2);
        if (f != null && f.kind == Kind.GRAVITY) {
            for (LivingEntity foe : Powers.foes(p, f.center, f.radius, false)) Powers.hurt(p, foe, 7.5f);
            Powers.particles(f.level, ParticleTypes.EXPLOSION, f.center, 3, f.radius / 3, 0);
            FIELDS.remove(f);
            Powers.sound(p, SoundEvents.GENERIC_EXPLODE.value(), 1f, 0.6f);
            return;
        }
        Vec3 eye = p.getEyePosition();
        BlockHitResult hit = p.serverLevel().clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(24)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        BlockPos pos = hit.getBlockPos();
        BlockState state = p.serverLevel().getBlockState(pos);
        if (hit.getType() != HitResult.Type.BLOCK || state.isAir() || state.getDestroySpeed(p.serverLevel(), pos) < 0
                || state.hasBlockEntity() || !p.mayInteract(p.serverLevel(), pos)) {
            Companions.msg(p, Component.translatable("msg.powerkeys.no_target"));
            return;
        }
        p.serverLevel().destroyBlock(pos, true, p);
    }

    /** Toggle: your field nearest the cursor follows where you look, at its current distance. */
    static void gravityManipulation(ServerPlayer p) {
        Field following = FIELDS.stream().filter(f -> f.owner.equals(p.getUUID()) && f.follow).findFirst().orElse(null);
        if (following != null) {
            following.follow = false;
            toggled(p, "gravity_manipulation", false);
            return;
        }
        Field f = fieldAt(p, cursor(p, 48), 6);
        if (f == null) {
            Companions.msg(p, Component.translatable("msg.powerkeys.gravity_no_field"));
            return;
        }
        f.follow = true;
        f.followDistance = Math.max(3, f.center.distanceTo(p.getEyePosition()));
        toggled(p, "gravity_manipulation", true);
    }

    /** Aimed mob: pulled right in front of you. Else: you are pulled to your field at the cursor. */
    static void pull(ServerPlayer p) {
        LivingEntity e = aimed(p, 32);
        if (e != null) {
            Vec3 to = Powers.ahead(p, 2);
            e.teleportTo(to.x, p.getY(), to.z);
            Powers.sound(p, SoundEvents.CHORUS_FRUIT_TELEPORT, 1f, 0.7f);
            return;
        }
        Field f = fieldAt(p, cursor(p, 48), 6);
        if (f == null) {
            Companions.msg(p, Component.translatable("msg.powerkeys.no_target"));
            return;
        }
        if (p.isPassenger()) p.stopRiding();
        p.teleportTo(f.center.x, f.center.y, f.center.z);
        p.resetFallDistance();
        Powers.sound(p, SoundEvents.CHORUS_FRUIT_TELEPORT, 1f, 0.7f);
    }

    /**
     * Toggle low gravity on yourself (gravity x0.3, no fall damage, looking up while airborne floats you higher).
     * Sneak: a 15 s low-gravity zone of radius 6 around you (Slow Falling for everything inside).
     */
    static void lowGravity(ServerPlayer p) {
        if (p.isShiftKeyDown()) {
            addField(p, new Field(p, Kind.LOW_GRAVITY, p.position(), 6, 300));
            Powers.sound(p, SoundEvents.AMETHYST_BLOCK_CHIME, 1f, 0.5f);
            return;
        }
        State s = st(p);
        s.lowGravity = !s.lowGravity;
        AttributeInstance inst = p.getAttribute(Attributes.GRAVITY);
        if (inst != null) {
            inst.removeModifier(LOW_GRAVITY);
            if (s.lowGravity) inst.addTransientModifier(new AttributeModifier(LOW_GRAVITY, -0.7, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        toggled(p, "gravity_low", s.lowGravity);
    }

    /** Next melee hit (within 10 s) inverts the target's gravity for 3 s. Sneak: flips your active fields between pull and push. */
    static void revert(ServerPlayer p) {
        if (p.isShiftKeyDown()) {
            boolean any = false;
            for (Field f : FIELDS) if (f.owner.equals(p.getUUID()) && f.kind == Kind.GRAVITY) { f.repel = !f.repel; any = true; }
            if (!any) {
                st(p).revertNext = true; // no field yet: the next one is born repelling
                Companions.msg(p, Component.translatable("msg.powerkeys.gravity_revert_next"));
            }
        } else {
            st(p).revertHitUntil = Powers.now(p) + 200;
            Companions.msg(p, Component.translatable("msg.powerkeys.gravity_revert"));
        }
        Powers.sound(p, SoundEvents.ILLUSIONER_MIRROR_MOVE, 1f, 1.4f);
    }

    static void onMeleeHit(ServerPlayer p, LivingEntity target) {
        State s = STATES.get(p.getUUID());
        if (s == null || s.revertHitUntil < Powers.now(p)) return;
        s.revertHitUntil = 0;
        modify(target, Attributes.GRAVITY, REVERT, -1.5, 60);
        target.setDeltaMovement(target.getDeltaMovement().add(0, 0.3, 0));
        target.hurtMarked = true;
        Powers.particles(p.serverLevel(), ParticleTypes.REVERSE_PORTAL, target.position().add(0, 1, 0), 20, 0.4, 0.05);
    }

    // ---- tick ----------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        int t = server.getTickCount();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            State s = STATES.get(p.getUUID());
            if (s == null || !s.lowGravity) {
                AttributeInstance inst = p.getAttribute(Attributes.GRAVITY);
                if (inst != null && inst.hasModifier(LOW_GRAVITY)) inst.removeModifier(LOW_GRAVITY);
            }
            if (s == null || !p.isAlive()) continue;
            if (s.lowGravity) {
                p.resetFallDistance();
                if (!p.onGround() && p.getXRot() < -45 && p.getDeltaMovement().y < 0.25) {
                    p.setDeltaMovement(p.getDeltaMovement().add(0, 0.06, 0));
                    p.hurtMarked = true;
                }
                if (t % 5 == 0) Powers.particles(p.serverLevel(), ParticleTypes.END_ROD, p.position(), 1, 0.3, 0.01);
            }
            if (s.swapUntil > t) {
                Powers.particles(p.serverLevel(), ParticleTypes.REVERSE_PORTAL, p.position().add(0, 1, 0), 4, 0.4, 0.02);
                if (t % 10 == 0) for (LivingEntity e : Powers.foes(p, p.position().add(0, 1, 0), 1.6, false)) {
                    Powers.hurt(p, e, 1);
                    Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 1, 3);
                }
            }
        }
        for (Iterator<Orb> it = ORBS.iterator(); it.hasNext(); ) {
            Orb o = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(o.owner);
            if (p == null || o.until <= t || !o.level.isLoaded(BlockPos.containing(o.pos))) { it.remove(); continue; }
            Vec3 d = o.target.subtract(o.pos);
            o.pos = d.length() <= o.speed ? o.target : o.pos.add(d.normalize().scale(o.speed));
            o.level.sendParticles(ParticleTypes.SQUID_INK, o.pos.x, o.pos.y, o.pos.z, (int) (o.radius * 4), o.radius / 3, o.radius / 3, o.radius / 3, 0);
            o.level.sendParticles(ParticleTypes.REVERSE_PORTAL, o.pos.x, o.pos.y, o.pos.z, 2, o.radius / 2, o.radius / 2, o.radius / 2, 0);
            // while flying it checks every tick, or a fast orb slips past a foe between two checks
            boolean flying = !o.pos.equals(o.target);
            if ((flying || t % 10 == 0) && p.serverLevel() == o.level) for (LivingEntity e : Powers.foes(p, o.pos, o.radius + 0.5, false)) {
                Powers.hurt(p, e, o.damage);
                Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 1, o.slowAmp);
            }
        }
        for (Iterator<Field> it = FIELDS.iterator(); it.hasNext(); ) {
            Field f = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(f.owner);
            if (p == null || f.until <= t || p.serverLevel() != f.level) { it.remove(); continue; }
            if (f.follow) f.center = p.getEyePosition().add(p.getLookAngle().scale(f.followDistance));
            Vec3 c = f.center;
            switch (f.kind) {
                case GRAVITY -> {
                    if (t % 3 == 0) f.level.sendParticles(f.repel ? ParticleTypes.CLOUD : ParticleTypes.PORTAL,
                            c.x, c.y, c.z, (int) (f.radius * 3), f.radius / 2, f.radius / 3, f.radius / 2, 0.05);
                    for (LivingEntity e : Powers.foes(p, c, f.radius, false)) {
                        Vec3 v = c.subtract(e.position());
                        if (v.lengthSqr() < 0.5 && !f.repel) continue;
                        e.setDeltaMovement(e.getDeltaMovement().scale(0.6).add(v.normalize().scale(f.repel ? -0.35 : 0.25)));
                        e.hurtMarked = true;
                    }
                }
                case BLACK_HOLE -> {
                    f.level.sendParticles(ParticleTypes.SQUID_INK, c.x, c.y, c.z, 8, 0.6, 0.6, 0.6, 0);
                    if (t % 2 == 0) f.level.sendParticles(ParticleTypes.REVERSE_PORTAL, c.x, c.y, c.z, 20, 4, 3, 4, 0.2);
                    for (LivingEntity e : Powers.foes(p, c, f.radius, false)) {
                        Vec3 v = c.subtract(e.position());
                        double dist = v.length();
                        e.setDeltaMovement(v.normalize().scale(dist < 1.5 ? 0.05 : 0.3));
                        e.hurtMarked = true;
                        e.resetFallDistance();
                        if (dist < 2 && t % 20 == 0) {
                            Powers.hurt(p, e, 2);
                            Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 2, 2);
                        }
                    }
                }
                case LOW_GRAVITY -> {
                    if (t % 4 == 0) f.level.sendParticles(ParticleTypes.END_ROD, c.x, c.y + 0.5, c.z, 6, f.radius / 2, 1, f.radius / 2, 0.01);
                    if (t % 10 == 0) for (LivingEntity e : f.level.getEntitiesOfClass(LivingEntity.class,
                            new net.minecraft.world.phys.AABB(c, c).inflate(f.radius), e -> e.position().distanceTo(c) <= f.radius))
                        Powers.effect(e, MobEffects.SLOW_FALLING, 2, 0);
                }
            }
        }
        MODS.removeIf(m -> {
            if (!m.entity().isRemoved() && m.until() > t) return false;
            AttributeInstance inst = m.entity().getAttribute(m.attribute());
            if (inst != null) inst.removeModifier(m.id());
            return true;
        });
    }
}
