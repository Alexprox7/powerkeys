package dev.powerkeys;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** SVM Powers 1.76 Lightning, Harpie and Phase families, without mana. "Hold" variants are triggered by sneaking. */
final class LightningHarpiePhasePowers {
    private static final class State {
        final List<Vec3> lightningMarks = new ArrayList<>();
        boolean wings, jumpWasDown;
        int airJumps, zoneEnd, grabEnd, phaseEnd;
        UUID grabbed;
        GameType phaseFrom;
        Vec3 phaseStart;
    }

    /** Saved on the player (survives a crash) while phasing; holds the game mode to restore. */
    private static final String PHASE_TAG = "powerkeys.phase.";
    private static final Map<UUID, State> STATES = new HashMap<>();

    private LightningHarpiePhasePowers() {}

    private static State st(ServerPlayer p) {
        return STATES.computeIfAbsent(p.getUUID(), k -> new State());
    }

    /** Logout or Disattiva tutto: never leave the player stuck in spectator. */
    static void forget(ServerPlayer p) {
        endPhase(p);
        STATES.remove(p.getUUID());
    }

    private static Vec3 cursorPoint(ServerPlayer p, double range) {
        Vec3 eye = p.getEyePosition();
        BlockHitResult hit = p.serverLevel().clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.MISS ? null : hit.getLocation();
    }

    private static void bolt(ServerPlayer p, Vec3 at) {
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(p.serverLevel(), EntitySpawnReason.TRIGGERED);
        if (bolt == null) return;
        bolt.moveTo(at.x, at.y, at.z);
        bolt.setCause(p);
        p.serverLevel().addFreshEntity(bolt);
    }

    // ---- Lightning -----------------------------------------------------------------------------

    /** Real lightning on the block you look at (64 blocks). */
    static void lightning(ServerPlayer p) {
        Vec3 at = cursorPoint(p, 64);
        if (at != null) bolt(p, at);
    }

    /** Electric string ahead (20 blocks): 6 damage, sneak 10; Slowness IV 3 s (SVM). */
    static void electricString(ServerPlayer p) {
        float damage = p.isShiftKeyDown() ? 10 : 6;
        for (LivingEntity e : Powers.beam(p, 20, false, ParticleTypes.ELECTRIC_SPARK, 0.3)) {
            Powers.hurt(p, e, damage);
            Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 3, 3);
        }
        Powers.sound(p, SoundEvents.TRIDENT_THUNDER.value(), 0.4f, 1.8f);
    }

    /** 20 s: Speed IV, Haste II, Strength I (SVM charge-up, stronger stage). */
    static void chargeUp(ServerPlayer p) {
        Powers.effect(p, MobEffects.MOVEMENT_SPEED, 20, 3);
        Powers.effect(p, MobEffects.DIG_SPEED, 20, 1);
        Powers.effect(p, MobEffects.DAMAGE_BOOST, 20, 0);
        Powers.particles(p.serverLevel(), ParticleTypes.ELECTRIC_SPARK, p.position().add(0, 1, 0), 40, 0.6, 0.3);
        Powers.sound(p, SoundEvents.BEACON_ACTIVATE, 1f, 1.8f);
    }

    /** 8 s: foes within 5 blocks take 2 damage and Slowness II every half second; hostile projectiles there are destroyed. */
    static void electricZone(ServerPlayer p) {
        st(p).zoneEnd = Powers.now(p) + 160;
        Powers.sound(p, SoundEvents.BEACON_POWER_SELECT, 1f, 2f);
    }

    /** Marks the block you look at as a lightning spot (up to 8). */
    static void placeLightning(ServerPlayer p) {
        Vec3 at = cursorPoint(p, 64);
        if (at == null) return;
        State s = st(p);
        if (s.lightningMarks.size() >= 8) s.lightningMarks.remove(0);
        s.lightningMarks.add(at);
        Powers.particles(p.serverLevel(), ParticleTypes.END_ROD, at.add(0, 0.5, 0), 15, 0.2, 0.05);
        Companions.msg(p, Component.translatable("msg.powerkeys.lightning_marked", s.lightningMarks.size()));
    }

    /** Lightning on every placed spot, then clears them. */
    static void summonLightnings(ServerPlayer p) {
        State s = st(p);
        if (s.lightningMarks.isEmpty()) {
            Companions.msg(p, Component.translatable("msg.powerkeys.no_lightning_marks"));
            return;
        }
        for (Vec3 at : s.lightningMarks) bolt(p, at);
        s.lightningMarks.clear();
    }

    /** Massive blast (32 blocks): 20 damage, Slowness V 3 s (SVM), and an explosion where it stops; never breaks blocks. */
    static void blast(ServerPlayer p) {
        List<LivingEntity> hit = Powers.beam(p, 32, false, ParticleTypes.ELECTRIC_SPARK, 0.2);
        for (LivingEntity e : hit) {
            Powers.hurt(p, e, 20);
            Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 3, 4);
        }
        Vec3 end = cursorPoint(p, 32);
        if (end != null) FireExplosionPowers.blast(p, end, 3f);
        Powers.sound(p, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.8f, 1.5f);
    }

    // ---- Harpie --------------------------------------------------------------------------------

    /** Toggle wings: two extra jumps in mid-air (reset on landing) and gliding while falling; sneak to drop. */
    static void wings(ServerPlayer p) {
        State s = st(p);
        s.wings = !s.wings;
        if (!s.wings) p.removeEffect(MobEffects.SLOW_FALLING);
        Companions.msg(p, Component.translatable("msg.powerkeys.toggle", Component.translatable("menu.powerkeys.harpie_wings"),
                s.wings ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF));
    }

    /** Fast feather (an arrow that cannot be picked up). */
    static void razorFeather(ServerPlayer p) {
        Arrow feather = new Arrow(p.serverLevel(), p, new ItemStack(Items.ARROW), null);
        feather.pickup = AbstractArrow.Pickup.DISALLOWED;
        feather.shootFromRotation(p, p.getXRot(), p.getYRot(), 0f, 3f, 0.5f);
        p.serverLevel().addFreshEntity(feather);
        Powers.particles(p.serverLevel(), ParticleTypes.WHITE_ASH, Powers.ahead(p, 1), 10, 0.2, 0.02);
        Powers.sound(p, SoundEvents.PHANTOM_FLAP, 1f, 1.6f);
    }

    /** Strong launch upward, no fall damage. */
    static void ultraJump(ServerPlayer p) {
        FireExplosionPowers.launch(p, p.getDeltaMovement().multiply(1, 0, 1).add(0, 2.0, 0));
        Powers.particles(p.serverLevel(), ParticleTypes.POOF, p.position(), 20, 0.5, 0.05);
        Powers.sound(p, SoundEvents.PHANTOM_FLAP, 1f, 0.8f);
    }

    /** Mobs within 5 blocks float up (Levitation as in SVM). */
    static void featherLift(ServerPlayer p) {
        for (LivingEntity e : Powers.foes(p, p.position(), 5, false)) {
            Powers.effect(e, MobEffects.LEVITATION, 1, 22);
            Powers.particles(p.serverLevel(), ParticleTypes.POOF, e.position(), 8, 0.3, 0.02);
        }
        Powers.sound(p, SoundEvents.PHANTOM_FLAP, 1f, 1f);
    }

    /** Holds the nearest mob within 4 blocks in front of you for 5 s (SVM); again = throw it. */
    static void grab(ServerPlayer p) {
        State s = st(p);
        if (s.grabEnd > Powers.now(p) && s.grabbed != null) {
            if (p.serverLevel().getEntity(s.grabbed) instanceof LivingEntity e) {
                e.setDeltaMovement(p.getLookAngle().scale(1.5));
                e.hurtMarked = true;
            }
            s.grabEnd = 0;
            return;
        }
        Vec3 front = Powers.ahead(p, 1);
        LivingEntity best = null;
        for (LivingEntity e : Powers.foes(p, front, 4, false)) {
            if (best == null || e.distanceToSqr(front) < best.distanceToSqr(front)) best = e;
        }
        if (best == null) {
            Companions.msg(p, Component.translatable("msg.powerkeys.no_target"));
            return;
        }
        s.grabbed = best.getUUID();
        s.grabEnd = Powers.now(p) + 100;
    }

    // ---- Phase ---------------------------------------------------------------------------------

    private static void phase(ServerPlayer p, int ticks) {
        State s = st(p);
        if (s.phaseEnd > Powers.now(p)) return;
        if (p.isPassenger()) p.stopRiding();
        s.phaseFrom = p.gameMode.getGameModeForPlayer();
        s.phaseStart = p.position();
        s.phaseEnd = Powers.now(p) + ticks;
        p.addTag(PHASE_TAG + s.phaseFrom.getName());
        p.setGameMode(GameType.SPECTATOR);
        Powers.particles(p.serverLevel(), ParticleTypes.REVERSE_PORTAL, p.position().add(0, 1, 0), 30, 0.4, 0.05);
        Powers.sound(p, SoundEvents.ILLUSIONER_MIRROR_MOVE, 1f, 1.2f);
    }

    /** Restores the game mode; if you end up inside blocks you go back to where the phase started. */
    private static void endPhase(ServerPlayer p) {
        State s = STATES.get(p.getUUID());
        String tag = p.getTags().stream().filter(t -> t.startsWith(PHASE_TAG)).findFirst().orElse(null);
        if (tag == null) return;
        p.removeTag(tag);
        GameType back = s != null && s.phaseFrom != null ? s.phaseFrom : GameType.byName(tag.substring(PHASE_TAG.length()), GameType.SURVIVAL);
        p.setGameMode(back);
        if (s != null) {
            s.phaseEnd = 0;
            if (!p.serverLevel().noCollision(p) && s.phaseStart != null) p.teleportTo(s.phaseStart.x, s.phaseStart.y, s.phaseStart.z);
        }
        p.resetFallDistance();
    }

    /** Walk through walls, untouchable: 1 s. */
    static void quickPhase(ServerPlayer p) {
        phase(p, 20);
    }

    /** Walk through walls, untouchable: 3 s. */
    static void normalPhase(ServerPlayer p) {
        phase(p, 60);
    }

    /** Walk through walls, untouchable: 6 s. */
    static void fullPhase(ServerPlayer p) {
        phase(p, 120);
    }

    /** 60 s Night Vision and removes Blindness and Darkness. */
    static void clearEyes(ServerPlayer p) {
        p.removeEffect(MobEffects.BLINDNESS);
        p.removeEffect(MobEffects.DARKNESS);
        Powers.effect(p, MobEffects.NIGHT_VISION, 60, 0);
    }

    // ---- tick ----------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        int t = server.getTickCount();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            State s = STATES.get(p.getUUID());
            if (s == null || s.phaseEnd <= t) {
                // phase over, or a phase interrupted by a crash/restart: give the game mode back
                if (p.getTags().stream().anyMatch(tag -> tag.startsWith(PHASE_TAG))) endPhase(p);
            } else if (s.phaseStart != null && p.position().distanceTo(s.phaseStart) > 40) {
                p.teleportTo(s.phaseStart.x, s.phaseStart.y, s.phaseStart.z); // SVM keeps phasing within 40 blocks
            }
            if (s == null || !p.isAlive()) continue;
            ServerLevel l = p.serverLevel();
            if (s.wings) {
                boolean jump = p.getLastClientInput().jump();
                if (p.onGround()) s.airJumps = 0;
                else if (jump && !s.jumpWasDown && s.airJumps < 2) {
                    s.airJumps++;
                    Vec3 forward = p.getLookAngle().multiply(1, 0, 1).scale(0.6);
                    FireExplosionPowers.launch(p, new Vec3(forward.x, 0.8, forward.z));
                    l.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY(), p.getZ(), 8, 0.4, 0.1, 0.4, 0.02);
                }
                s.jumpWasDown = jump;
                if (!p.onGround() && p.getDeltaMovement().y < -0.2 && !p.isShiftKeyDown()) Powers.effect(p, MobEffects.SLOW_FALLING, 1, 0);
                else if (p.isShiftKeyDown()) p.removeEffect(MobEffects.SLOW_FALLING);
            }
            if (s.zoneEnd > t && t % 10 == 0) {
                l.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY() + 1, p.getZ(), 30, 3, 1, 3, 0.1);
                for (LivingEntity e : Powers.foes(p, p.position(), 5, false)) {
                    Powers.hurt(p, e, 2);
                    Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 1, 1);
                }
                for (Projectile proj : l.getEntitiesOfClass(Projectile.class, new AABB(p.position(), p.position()).inflate(5),
                        e -> e.getOwner() != p && !(e.getOwner() != null && Companions.isFriendly(e.getOwner(), p.getUUID())))) proj.discard();
            }
            if (s.grabEnd > t && s.grabbed != null) {
                if (l.getEntity(s.grabbed) instanceof LivingEntity e && e.isAlive()) {
                    Vec3 at = p.getEyePosition().add(p.getLookAngle().scale(2.5)).subtract(0, e.getBbHeight() / 2, 0);
                    if (l.noCollision(e, e.getBoundingBox().move(at.subtract(e.position())))) e.teleportTo(at.x, at.y, at.z);
                    e.setDeltaMovement(Vec3.ZERO);
                    e.resetFallDistance();
                } else {
                    s.grabEnd = 0;
                }
            }
        }
    }
}
