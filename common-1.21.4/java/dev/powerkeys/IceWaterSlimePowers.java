package dev.powerkeys;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** SVM Powers 1.76 Ice, Water and Slime families, without mana. "Hold" variants are triggered by sneaking. */
final class IceWaterSlimePowers {
    private static final class State {
        boolean slide, flowing, slimyLegs;
        int freezeUntil, tongueLeft, whirlEnd;
        Vec3 tongueTip = Vec3.ZERO, whirlAt = Vec3.ZERO;
    }

    private enum Kind { ICE, DROPLET, SLIME }

    private record Shot(Snowball ball, UUID owner, Kind kind, Vec3[] last, int[] age) {}

    private static final Map<UUID, State> STATES = new HashMap<>();
    private static final List<Shot> SHOTS = new ArrayList<>();

    private IceWaterSlimePowers() {}

    private static State st(ServerPlayer p) {
        return STATES.computeIfAbsent(p.getUUID(), k -> new State());
    }

    static void forget(UUID player) {
        STATES.remove(player);
        SHOTS.removeIf(s -> {
            if (s.owner().equals(player)) s.ball().discard();
            return s.owner().equals(player);
        });
    }

    private static BlockHitResult cursor(ServerPlayer p, double range) {
        Vec3 eye = p.getEyePosition();
        return p.serverLevel().clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
    }

    private static void toggled(ServerPlayer p, String action, boolean on) {
        Companions.msg(p, Component.translatable("msg.powerkeys.toggle", Component.translatable("menu.powerkeys." + action),
                on ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF));
    }

    /** Temporary block, but never inside the caster or a friendly creature (it would suffocate them). */
    private static void placeSafe(ServerPlayer p, BlockPos pos, BlockState state, int lifetime) {
        ServerLevel l = p.serverLevel();
        if (!l.getEntitiesOfClass(LivingEntity.class, new AABB(pos),
                e -> e == p || e instanceof Player || Companions.isFriendly(e, p.getUUID())).isEmpty()) return;
        WorldBuildPowers.place(l, pos, state, lifetime, true);
    }

    private static void shoot(ServerPlayer p, Kind kind, Item item, Vec3 from, Vec3 direction, float speed) {
        Snowball ball = new Snowball(p.serverLevel(), p, new ItemStack(item));
        ball.setPos(from.x, from.y, from.z);
        ball.shoot(direction.x, direction.y, direction.z, speed, 0.5f);
        p.serverLevel().addFreshEntity(ball);
        SHOTS.add(new Shot(ball, p.getUUID(), kind, new Vec3[] {ball.position()}, new int[] {0}));
    }

    // ---- Ice -----------------------------------------------------------------------------------

    /** Packed-ice berg 4 blocks ahead (radius 2, sneak 3) for 30 s; mobs caught take 3 freeze damage and Slowness V 3 s. */
    static void iceberg(ServerPlayer p) {
        BlockHitResult hit = cursor(p, 4);
        Vec3 center = hit.getType() == HitResult.Type.MISS ? p.getEyePosition().add(p.getLookAngle().scale(4)) : hit.getLocation();
        int r = p.isShiftKeyDown() ? 3 : 2;
        BlockPos c = BlockPos.containing(center);
        for (BlockPos pos : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r)))
            if (pos.distSqr(c) <= r * r) placeSafe(p, pos.immutable(), Blocks.PACKED_ICE.defaultBlockState(), 600);
        for (LivingEntity e : Powers.foes(p, center, r + 1, false)) {
            e.hurtServer(p.serverLevel(), p.damageSources().freeze(), 3);
            Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 3, 4);
        }
        Powers.particles(p.serverLevel(), ParticleTypes.SNOWFLAKE, center, 40, r, 0.05);
        Powers.sound(p, SoundEvents.GLASS_PLACE, 1f, 0.6f);
    }

    /** Breaks every ice block within 2 blocks of the cursor (24 blocks). */
    static void shatterIce(ServerPlayer p) {
        BlockHitResult hit = cursor(p, 24);
        if (hit.getType() == HitResult.Type.MISS) return;
        ServerLevel l = p.serverLevel();
        BlockPos c = hit.getBlockPos();
        for (BlockPos pos : BlockPos.betweenClosed(c.offset(-2, -2, -2), c.offset(2, 2, 2)))
            if (l.getBlockState(pos).is(BlockTags.ICE)) l.destroyBlock(pos, false);
        Powers.particles(l, ParticleTypes.SNOWFLAKE, Vec3.atCenterOf(c), 30, 1.5, 0.1);
    }

    /** Permanent 3x3 wall of ice two blocks ahead, only into air (a building power, like SVM). */
    static void iceCreation(ServerPlayer p) {
        WorldBuildPowers.wall(p, Blocks.ICE.defaultBlockState(), 1, 3, 0);
        Powers.sound(p, SoundEvents.GLASS_PLACE, 1f, 1.2f);
    }

    /** Pulls the ice block at the cursor (24 blocks) out and throws it where you look: 8 damage around the impact. */
    static void launchIce(ServerPlayer p) {
        BlockHitResult hit = cursor(p, 24);
        ServerLevel l = p.serverLevel();
        if (hit.getType() == HitResult.Type.MISS || !l.getBlockState(hit.getBlockPos()).is(BlockTags.ICE)) {
            Companions.msg(p, Component.translatable("msg.powerkeys.need_ice"));
            return;
        }
        BlockPos pos = hit.getBlockPos();
        l.removeBlock(pos, false);
        Vec3 from = Vec3.atCenterOf(pos);
        Vec3 aim = p.getEyePosition().add(p.getLookAngle().scale(48)).subtract(from).normalize();
        shoot(p, Kind.ICE, Items.PACKED_ICE, from, aim, 1.8f);
        Powers.sound(p, SoundEvents.GLASS_BREAK, 1f, 1.3f);
    }

    /** Toggle: Speed II while standing on any ice. */
    static void iceSlide(ServerPlayer p) {
        State s = st(p);
        s.slide = !s.slide;
        toggled(p, "ice_slide", s.slide);
    }

    /** The next melee hit within 30 s freezes the mob for about 7 s. */
    static void freeze(ServerPlayer p) {
        st(p).freezeUntil = Powers.now(p) + 600;
        Powers.sound(p, SoundEvents.PLAYER_HURT_FREEZE, 1f, 1.2f);
        Companions.msg(p, Component.translatable("msg.powerkeys.ice_freeze"));
    }

    static void onMeleeHit(ServerPlayer p, LivingEntity target) {
        State s = STATES.get(p.getUUID());
        if (s == null || s.freezeUntil <= Powers.now(p)) return;
        s.freezeUntil = 0;
        Powers.effect(target, MobEffects.MOVEMENT_SLOWDOWN, 7, 9);
        Powers.effect(target, MobEffects.WEAKNESS, 7, 2);
        target.setTicksFrozen(target.getTicksRequiredToFreeze() + 160);
        Powers.particles(p.serverLevel(), ParticleTypes.SNOWFLAKE, target.position().add(0, 1, 0), 30, 0.5, 0.05);
    }

    /** Ice bridge that grows 40 blocks following where you look, one block per tick; again = stop. */
    static void icyTongue(ServerPlayer p) {
        State s = st(p);
        if (s.tongueLeft > 0) {
            s.tongueLeft = 0;
            return;
        }
        s.tongueLeft = 40;
        s.tongueTip = Vec3.atCenterOf(p.blockPosition().below());
    }

    // ---- Water ---------------------------------------------------------------------------------

    /** Water source on the face you look at (24 blocks); it evaporates in the Nether. */
    static void waterCreation(ServerPlayer p) {
        BlockHitResult hit = cursor(p, 24);
        if (hit.getType() == HitResult.Type.MISS) return;
        ServerLevel l = p.serverLevel();
        BlockPos pos = hit.getBlockPos().relative(hit.getDirection());
        if (l.dimensionType().ultraWarm()) {
            Powers.particles(l, ParticleTypes.LARGE_SMOKE, Vec3.atCenterOf(pos), 8, 0.4, 0.01);
            Powers.sound(p, SoundEvents.FIRE_EXTINGUISH, 0.5f, 2.6f);
        } else if (l.getBlockState(pos).isAir()) {
            l.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
            Powers.sound(p, SoundEvents.BUCKET_EMPTY, 1f, 1f);
        }
    }

    /** Removes water within 6 blocks (waterlogged blocks are left alone). */
    static void collect(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        for (BlockPos pos : BlockPos.betweenClosed(p.blockPosition().offset(-6, -6, -6), p.blockPosition().offset(6, 6, 6)))
            if (l.getBlockState(pos).is(Blocks.WATER)) l.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        Powers.particles(l, ParticleTypes.SPLASH, p.position().add(0, 1, 0), 60, 3, 0.1);
        Powers.sound(p, SoundEvents.BUCKET_FILL, 1f, 0.8f);
    }

    /** Toggle: Dolphin's Grace in water, and jump out of the water at the surface. */
    static void flowingMovement(ServerPlayer p) {
        State s = st(p);
        s.flowing = !s.flowing;
        toggled(p, "water_flowing_movement", s.flowing);
    }

    /** Whirlpool at the cursor for 6 s pulling foes in; sneaking in water dashes you where you look. */
    static void manipulation(ServerPlayer p) {
        if (p.isShiftKeyDown() && p.isInWater()) {
            FireExplosionPowers.launch(p, p.getLookAngle().scale(1.5));
            Powers.particles(p.serverLevel(), ParticleTypes.BUBBLE, p.position(), 30, 0.5, 0.1);
            return;
        }
        BlockHitResult hit = cursor(p, 24);
        State s = st(p);
        s.whirlAt = hit.getType() == HitResult.Type.MISS ? p.getEyePosition().add(p.getLookAngle().scale(8)) : hit.getLocation();
        s.whirlEnd = Powers.now(p) + 120;
        Powers.sound(p, SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 1f, 1f);
    }

    /** Small water projectile: 4 damage, puts out fire. */
    static void waterDroplet(ServerPlayer p) {
        shoot(p, Kind.DROPLET, Items.HEART_OF_THE_SEA, Powers.ahead(p, 1), p.getLookAngle(), 2f);
        Powers.sound(p, SoundEvents.BUCKET_EMPTY, 0.6f, 1.6f);
    }

    /** Every water source within 6 blocks grows one block upward for 30 s. */
    static void risingWater(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        List<BlockPos> above = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(p.blockPosition().offset(-6, -3, -6), p.blockPosition().offset(6, 3, 6))) {
            if (above.size() >= 200) break;
            if (l.getFluidState(pos).isSource() && l.getBlockState(pos).is(Blocks.WATER) && l.getBlockState(pos.above()).isAir())
                above.add(pos.above().immutable());
        }
        for (BlockPos pos : above) WorldBuildPowers.place(l, pos, Blocks.WATER.defaultBlockState(), 600, false);
        Powers.sound(p, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 1f, 1f);
    }

    // ---- Slime ---------------------------------------------------------------------------------

    /** Slime ball: 5 damage and Slowness 2 s (SVM values); on a block it leaves a slime block for 20 s. */
    static void slimeSpit(ServerPlayer p) {
        shoot(p, Kind.SLIME, Items.SLIME_BALL, Powers.ahead(p, 1), p.getLookAngle(), 1.6f);
        Powers.sound(p, SoundEvents.SLIME_SQUISH, 1f, 1.2f);
    }

    /** Eight slime balls lobbed all around you. */
    static void slimyRain(ServerPlayer p) {
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            shoot(p, Kind.SLIME, Items.SLIME_BALL, p.position().add(0, 2.2, 0), new Vec3(Math.cos(a), 1.2, Math.sin(a)), 0.9f);
        }
        Powers.sound(p, SoundEvents.SLIME_JUMP, 1f, 0.8f);
    }

    private static BlockPos slimeAtCursor(ServerPlayer p, double range) {
        BlockHitResult hit = cursor(p, range);
        if (hit.getType() != HitResult.Type.MISS && p.serverLevel().getBlockState(hit.getBlockPos()).is(Blocks.SLIME_BLOCK)) return hit.getBlockPos();
        Companions.msg(p, Component.translatable("msg.powerkeys.need_slime"));
        return null;
    }

    /** Teleports you on top of the slime block you look at (48 blocks). */
    static void slimyShift(ServerPlayer p) {
        BlockPos pos = slimeAtCursor(p, 48);
        if (pos == null) return;
        if (p.isPassenger()) p.stopRiding();
        p.teleportTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
        p.resetFallDistance();
        Powers.sound(p, SoundEvents.SLIME_BLOCK_FALL, 1f, 1f);
    }

    /** Blows up the slime block you look at (48 blocks); the blast spares you and your companions. */
    static void explosiveSlime(ServerPlayer p) {
        BlockPos pos = slimeAtCursor(p, 48);
        if (pos == null) return;
        p.serverLevel().removeBlock(pos, false);
        FireExplosionPowers.blast(p, Vec3.atCenterOf(pos), 3f);
    }

    /** 3x3 slime wall two blocks ahead for 20 s. */
    static void slimeBarrier(ServerPlayer p) {
        WorldBuildPowers.wall(p, Blocks.SLIME_BLOCK.defaultBlockState(), 1, 3, 400);
        Powers.sound(p, SoundEvents.SLIME_BLOCK_PLACE, 1f, 1f);
    }

    /** Toggle: Jump Boost V, no fall damage, Dolphin's Grace in water. */
    static void slimyLegs(ServerPlayer p) {
        State s = st(p);
        s.slimyLegs = !s.slimyLegs;
        if (!s.slimyLegs) p.removeEffect(MobEffects.JUMP);
        toggled(p, "slime_slimy_legs", s.slimyLegs);
    }

    /** Slime block on the face you look at, if another slime block is within 3 blocks of it (30 s). */
    static void slimeExtension(ServerPlayer p) {
        BlockHitResult hit = cursor(p, 24);
        if (hit.getType() == HitResult.Type.MISS) return;
        ServerLevel l = p.serverLevel();
        BlockPos pos = hit.getBlockPos().relative(hit.getDirection());
        for (BlockPos near : BlockPos.betweenClosed(pos.offset(-3, -3, -3), pos.offset(3, 3, 3))) {
            if (l.getBlockState(near).is(Blocks.SLIME_BLOCK)) {
                placeSafe(p, pos, Blocks.SLIME_BLOCK.defaultBlockState(), 600);
                Powers.sound(p, SoundEvents.SLIME_BLOCK_PLACE, 1f, 1.2f);
                return;
            }
        }
        Companions.msg(p, Component.translatable("msg.powerkeys.need_slime"));
    }

    /** Turns the slime block you look at into a fast slime guardian (expires like summoned guardians). */
    static void livingSlime(ServerPlayer p) {
        BlockPos pos = slimeAtCursor(p, 24);
        if (pos == null) return;
        ServerLevel l = p.serverLevel();
        l.removeBlock(pos, false);
        Mob m = Powers.spawn(l, EntityType.SLIME, pos);
        if (m == null) return;
        if (m instanceof Slime slime) slime.setSize(2, true);
        Powers.guardian(m, p);
        Powers.effect(m, MobEffects.MOVEMENT_SPEED, 600, 1);
        Powers.effect(m, MobEffects.JUMP, 600, 1);
        Powers.sound(p, SoundEvents.SLIME_SQUISH, 1f, 0.6f);
    }

    // ---- tick ----------------------------------------------------------------------------------

    private static void impact(ServerLevel l, Shot shot, ServerPlayer owner) {
        Vec3 at = shot.last()[0];
        double r = shot.kind() == Kind.ICE ? 2.25 : 1.5;
        List<LivingEntity> hit = Powers.foes(owner, at, r, false);
        ParticleOptions particle = switch (shot.kind()) {
            case ICE -> ParticleTypes.SNOWFLAKE;
            case DROPLET -> ParticleTypes.SPLASH;
            case SLIME -> ParticleTypes.ITEM_SLIME;
        };
        Powers.particles(l, particle, at, 15, 0.4, 0.1);
        for (LivingEntity e : hit) {
            switch (shot.kind()) {
                case ICE -> {
                    Powers.hurt(owner, e, 8);
                    Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 3, 2);
                }
                case DROPLET -> {
                    Powers.hurt(owner, e, 4);
                    e.clearFire();
                }
                case SLIME -> {
                    Powers.hurt(owner, e, 5);
                    Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 2, 0);
                }
            }
        }
        if (shot.kind() == Kind.SLIME && hit.isEmpty()) placeSafe(owner, BlockPos.containing(at), Blocks.SLIME_BLOCK.defaultBlockState(), 400);
    }

    static void tick(MinecraftServer server) {
        int t = server.getTickCount();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            State s = STATES.get(p.getUUID());
            if (s == null || !p.isAlive()) continue;
            ServerLevel l = p.serverLevel();
            if (s.slide && t % 10 == 0 && p.getBlockStateOn().is(BlockTags.ICE)) Powers.effect(p, MobEffects.MOVEMENT_SPEED, 1, 1);
            if (s.flowing && p.isInWater()) {
                if (t % 10 == 0) Powers.effect(p, MobEffects.DOLPHINS_GRACE, 2, 0);
                if (!p.isUnderWater() && p.getLastClientInput().jump() && p.getDeltaMovement().y < 0.3)
                    FireExplosionPowers.launch(p, p.getDeltaMovement().multiply(1.5, 0, 1.5).add(0, 0.7, 0));
            }
            if (s.slimyLegs) {
                if (t % 10 == 0) {
                    Powers.effect(p, MobEffects.JUMP, 2, 4);
                    if (p.isInWater()) Powers.effect(p, MobEffects.DOLPHINS_GRACE, 2, 0);
                }
                p.resetFallDistance();
            }
            if (s.tongueLeft > 0) {
                s.tongueLeft--;
                Vec3 look = p.getLookAngle();
                Vec3 step = new Vec3(look.x, Math.max(-0.5, Math.min(0.5, look.y)), look.z).normalize();
                s.tongueTip = s.tongueTip.add(step);
                placeSafe(p, BlockPos.containing(s.tongueTip), Blocks.PACKED_ICE.defaultBlockState(), 400);
            }
            if (s.whirlEnd > t && t % 2 == 0) {
                l.sendParticles(ParticleTypes.BUBBLE_POP, s.whirlAt.x, s.whirlAt.y, s.whirlAt.z, 10, 2, 0.5, 2, 0.1);
                l.sendParticles(ParticleTypes.SPLASH, s.whirlAt.x, s.whirlAt.y + 0.5, s.whirlAt.z, 10, 2, 0.3, 2, 0.1);
                for (LivingEntity e : Powers.foes(p, s.whirlAt, 5, false)) {
                    Vec3 pull = s.whirlAt.subtract(e.position());
                    Vec3 swirl = new Vec3(-pull.z, 0, pull.x).normalize().scale(0.15);
                    e.setDeltaMovement(pull.normalize().scale(0.25).add(swirl).add(0, -0.05, 0));
                    e.hurtMarked = true;
                    if (t % 20 == 0) Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 2, 1);
                }
            }
        }
        for (Iterator<Shot> it = SHOTS.iterator(); it.hasNext(); ) {
            Shot shot = it.next();
            Snowball b = shot.ball();
            ServerLevel l = (ServerLevel) b.level();
            ServerPlayer owner = server.getPlayerList().getPlayer(shot.owner());
            boolean near = !b.isRemoved() && !l.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(1),
                    e -> !(e instanceof Player) && !Companions.isFriendly(e, shot.owner())).isEmpty();
            if (b.isRemoved() || near || ++shot.age()[0] > 100) {
                b.discard();
                if (owner != null && owner.level() == l) impact(l, shot, owner);
                it.remove();
            } else {
                shot.last()[0] = b.position();
                if (shot.kind() == Kind.DROPLET) l.sendParticles(ParticleTypes.DRIPPING_WATER, b.getX(), b.getY(), b.getZ(), 2, 0.05, 0.05, 0.05, 0);
            }
        }
    }
}
