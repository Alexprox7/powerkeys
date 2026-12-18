package dev.powerkeys;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** SVM Powers 1.76 Fire and Explosion families, without mana. "Hold" variants are triggered by sneaking. */
final class FireExplosionPowers {
    private static final class State {
        int fireArmsEnd, barrageLeft, nextBarrage, rayAt, blazeEnd, smokeEnd, trainEnd;
        Vec3 smokeAt = Vec3.ZERO;
    }

    private record Bomb(Snowball ball, UUID owner, float power, Vec3[] last, int[] age) {}

    private static final Map<UUID, State> STATES = new HashMap<>();
    private static final List<Bomb> BOMBS = new ArrayList<>();

    private FireExplosionPowers() {}

    private static State st(ServerPlayer p) {
        return STATES.computeIfAbsent(p.getUUID(), k -> new State());
    }

    static void forget(UUID player) {
        STATES.remove(player);
        BOMBS.removeIf(b -> {
            if (b.owner().equals(player)) b.ball().discard();
            return b.owner().equals(player);
        });
    }

    private static Vec3 flatLook(ServerPlayer p) {
        Vec3 look = p.getLookAngle().multiply(1, 0, 1);
        return look.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0, p.getYRot()) : look.normalize();
    }

    static void launch(ServerPlayer p, Vec3 velocity) {
        p.setDeltaMovement(velocity);
        p.hurtMarked = true;
        p.currentImpulseImpactPos = p.position();
        p.setIgnoreFallDamageFromCurrentImpulse(true);
    }

    /** Explosion that spares the caster and their companions and never breaks blocks. */
    static void blast(ServerPlayer p, Vec3 at, float radius) {
        UUID id = p.getUUID();
        p.serverLevel().explode(p, p.damageSources().explosion(p, p), new ExplosionDamageCalculator() {
            @Override
            public boolean shouldDamageEntity(Explosion explosion, Entity target) {
                return target != p && !Companions.isFriendly(target, id);
            }

            @Override
            public float getKnockbackMultiplier(Entity target) {
                return target == p || Companions.isFriendly(target, id) ? 0 : 1;
            }
        }, at.x, at.y, at.z, radius, false, Level.ExplosionInteraction.NONE);
    }

    // ---- Fire ----------------------------------------------------------------------------------

    /** Smelts the whole stack in the main hand; with nothing smeltable, lights fire at the cursor (24 blocks). */
    static void flame(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        ItemStack hand = p.getMainHandItem();
        SingleRecipeInput input = new SingleRecipeInput(hand);
        Optional<RecipeHolder<SmeltingRecipe>> recipe = hand.isEmpty() ? Optional.empty()
                : p.server.getRecipeManager().getRecipeFor(RecipeType.SMELTING, input, l);
        if (recipe.isPresent()) {
            ItemStack one = recipe.get().value().assemble(input, l.registryAccess());
            int total = one.getCount() * hand.getCount();
            p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            while (total > 0) {
                int n = Math.min(total, one.getMaxStackSize());
                p.getInventory().placeItemBackInInventory(one.copyWithCount(n));
                total -= n;
            }
            Powers.sound(p, SoundEvents.FURNACE_FIRE_CRACKLE, 1f, 1f);
            Powers.particles(l, ParticleTypes.FLAME, Powers.ahead(p, 0.8), 10, 0.15, 0.02);
            return;
        }
        Vec3 eye = p.getEyePosition();
        BlockHitResult hit = l.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(24)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (hit.getType() == HitResult.Type.MISS) return;
        BlockPos at = hit.getBlockPos().relative(hit.getDirection());
        if (l.getBlockState(at).isAir() && BaseFireBlock.canBePlacedAt(l, at, hit.getDirection().getOpposite())) {
            l.setBlockAndUpdate(at, BaseFireBlock.getState(l, at));
            Powers.sound(p, SoundEvents.FIRECHARGE_USE, 1f, 1f);
        }
    }

    /** 45 s: melee hits and the caster's arrows set targets on fire. */
    static void fireArms(ServerPlayer p) {
        st(p).fireArmsEnd = Powers.now(p) + 900;
        Powers.particles(p.serverLevel(), ParticleTypes.FLAME, p.position().add(0, 0.7, 0), 30, 0.25, 0.2);
        Powers.sound(p, SoundEvents.BLAZE_HURT, 1f, 0.73f);
        Companions.msg(p, Component.translatable("msg.powerkeys.fire_arms"));
    }

    static void onMeleeHit(ServerPlayer p, LivingEntity target) {
        State s = STATES.get(p.getUUID());
        if (s != null && s.fireArmsEnd > Powers.now(p)) target.igniteForSeconds(5);
    }

    /** Five fast small fireballs in a row; pressing again adds five more (max 15 queued). */
    static void flamingBarrage(ServerPlayer p) {
        State s = st(p);
        s.barrageLeft = Math.min(15, s.barrageLeft + 5);
        if (s.nextBarrage < Powers.now(p)) s.nextBarrage = Powers.now(p);
    }

    /** Puts out fire blocks within 8 blocks, the caster and nearby companions. */
    static void extinguish(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        for (BlockPos pos : BlockPos.betweenClosed(p.blockPosition().offset(-8, -8, -8), p.blockPosition().offset(8, 8, 8))) {
            if (l.getBlockState(pos).getBlock() instanceof BaseFireBlock) l.removeBlock(pos, false);
        }
        p.clearFire();
        for (Mob m : Companions.owned(p, 8)) m.clearFire();
        Powers.particles(l, ParticleTypes.CLOUD, p.position().add(0, 1, 0), 30, 2, 0.05);
        Powers.sound(p, SoundEvents.FIRE_EXTINGUISH, 1f, 1.4f);
    }

    /** After half a second, a 24-block blazing ray: 6 damage and 8 s of fire. */
    static void burningRay(ServerPlayer p) {
        st(p).rayAt = Powers.now(p) + 10;
        Powers.effect(p, MobEffects.MOVEMENT_SLOWDOWN, 1, 5);
        Powers.sound(p, SoundEvents.BLAZE_AMBIENT, 1.25f, 1.6f);
    }

    /** 10 s flaming barrier 2.5 blocks ahead: burns incoming projectiles and sets mobs in it on fire. */
    static void blaze(ServerPlayer p) {
        st(p).blazeEnd = Powers.now(p) + 200;
        Powers.sound(p, SoundEvents.BLAZE_SHOOT, 1f, 0.6f);
    }

    /** Flame-propelled jump, no fall damage on landing. */
    static void fireLeap(ServerPlayer p) {
        Vec3 forward = flatLook(p).scale(0.4);
        launch(p, new Vec3(forward.x, 1.4, forward.z));
        Powers.particles(p.serverLevel(), ParticleTypes.FLAME, p.position(), 40, 0.6, 0.3);
        Powers.sound(p, SoundEvents.BLAZE_SHOOT, 1f, 0.5f);
    }

    // ---- Explosion -----------------------------------------------------------------------------

    /** Explosion at the first mob or block within 6 blocks; sneaking makes it bigger. */
    static void explosion(ServerPlayer p) {
        Vec3 start = p.getEyePosition();
        Vec3 end = start.add(p.getLookAngle().scale(6));
        BlockHitResult block = p.serverLevel().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (block.getType() != HitResult.Type.MISS) end = block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, start, end, p.getBoundingBox().expandTowards(end.subtract(start)).inflate(1),
                e -> e instanceof LivingEntity && e.isAlive() && e.isPickable() && !Companions.isFriendly(e, p.getUUID()),
                start.distanceToSqr(end));
        blast(p, hit == null ? end : hit.getLocation(), p.isShiftKeyDown() ? 4f : 2.5f);
    }

    /** Projectile that explodes on impact; sneaking charges a bigger blast. */
    static void explosiveBullet(ServerPlayer p) {
        Snowball ball = new Snowball(p.serverLevel(), p, new ItemStack(Items.FIRE_CHARGE));
        ball.shootFromRotation(p, p.getXRot(), p.getYRot(), 0f, 2f, 0.5f);
        p.serverLevel().addFreshEntity(ball);
        BOMBS.add(new Bomb(ball, p.getUUID(), p.isShiftKeyDown() ? 3.5f : 2f, new Vec3[] {ball.position()}, new int[] {0}));
        Powers.sound(p, SoundEvents.FIRECHARGE_USE, 1f, 1.3f);
    }

    /** Explosion behind the caster that throws them forward. */
    static void explosiveDash(ServerPlayer p) {
        Vec3 forward = flatLook(p);
        blast(p, p.position().subtract(forward).add(0, 0.5, 0), 1.5f);
        launch(p, forward.scale(2.2).add(0, 0.25, 0));
        p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        Powers.effect(p, MobEffects.DAMAGE_BOOST, 1, 1);
        Powers.effect(p, MobEffects.MOVEMENT_SPEED, 1, 2);
    }

    /** 10 s smoke cloud 3 blocks ahead: mobs inside are slowed and blinded. */
    static void smokeBarrier(ServerPlayer p) {
        State s = st(p);
        s.smokeEnd = Powers.now(p) + 200;
        s.smokeAt = p.position().add(flatLook(p).scale(3)).add(0, 1, 0);
        Powers.sound(p, SoundEvents.GENERIC_EXTINGUISH_FIRE, 1f, 1.4f);
    }

    /** 3 s of explosions behind the caster pushing them forward; pressing again stops it. */
    static void explosiveTrain(ServerPlayer p) {
        State s = st(p);
        s.trainEnd = s.trainEnd > Powers.now(p) ? 0 : Powers.now(p) + 60;
    }

    // ---- tick ----------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        int t = server.getTickCount();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            State s = STATES.get(p.getUUID());
            if (s == null || !p.isAlive()) continue;
            ServerLevel l = p.serverLevel();
            if (s.fireArmsEnd > t && t % 5 == 0) {
                if (t % 10 == 0) Powers.particles(l, ParticleTypes.FLAME, p.position().add(0, 1, 0), 2, 0.4, 0.01);
                for (AbstractArrow arrow : l.getEntitiesOfClass(AbstractArrow.class, p.getBoundingBox().inflate(32),
                        a -> a.getOwner() == p && !a.isOnFire())) arrow.igniteForSeconds(100);
            }
            if (s.barrageLeft > 0 && t >= s.nextBarrage) {
                Vec3 look = p.getLookAngle();
                SmallFireball ball = new SmallFireball(l, p, look);
                Vec3 at = Powers.ahead(p, 1.2);
                ball.setPos(at.x, at.y, at.z);
                ball.setDeltaMovement(look.scale(2));
                l.addFreshEntity(ball);
                Powers.sound(p, SoundEvents.BLAZE_SHOOT, 0.6f, 1.4f);
                s.barrageLeft--;
                s.nextBarrage = t + 3;
            }
            if (s.rayAt != 0 && t >= s.rayAt) {
                s.rayAt = 0;
                for (LivingEntity e : Powers.beam(p, 24, false, ParticleTypes.FLAME, 0.4)) {
                    Powers.hurt(p, e, 6);
                    e.igniteForSeconds(8);
                }
                Powers.sound(p, SoundEvents.BLAZE_SHOOT, 1f, 0.8f);
            }
            if (s.blazeEnd > t) {
                Vec3 center = p.position().add(flatLook(p).scale(2.5)).add(0, 1, 0);
                if (t % 2 == 0) l.sendParticles(ParticleTypes.FLAME, center.x, center.y, center.z, 8, 1.2, 1, 1.2, 0.01);
                for (Projectile proj : l.getEntitiesOfClass(Projectile.class, new AABB(center, center).inflate(2.5),
                        e -> e.getOwner() != p && !(e.getOwner() != null && Companions.isFriendly(e.getOwner(), p.getUUID())))) {
                    Powers.particles(l, ParticleTypes.SMOKE, proj.position(), 8, 0.2, 0.05);
                    proj.discard();
                }
                if (t % 10 == 0) for (LivingEntity e : Powers.foes(p, center, 2.5, false)) e.igniteForSeconds(4);
            }
            if (s.smokeEnd > t) {
                if (t % 2 == 0) l.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, s.smokeAt.x, s.smokeAt.y, s.smokeAt.z, 6, 2, 1, 2, 0.01);
                if (t % 10 == 0) for (LivingEntity e : Powers.foes(p, s.smokeAt, 4, false)) {
                    Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 2, 2);
                    Powers.effect(e, MobEffects.BLINDNESS, 2, 0);
                }
            }
            if (s.trainEnd > t && t % 5 == 0) {
                Vec3 look = p.getLookAngle();
                blast(p, p.position().subtract(look.scale(1.2)).add(0, 0.5, 0), 2f);
                launch(p, look.scale(1.3).add(0, Math.max(0, 0.2 - look.y * 0.2), 0));
            }
        }
        for (Iterator<Bomb> it = BOMBS.iterator(); it.hasNext(); ) {
            Bomb bomb = it.next();
            Snowball b = bomb.ball();
            ServerLevel l = (ServerLevel) b.level();
            ServerPlayer owner = l.getServer().getPlayerList().getPlayer(bomb.owner());
            boolean near = !b.isRemoved() && !l.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(1),
                    e -> !(e instanceof Player) && !Companions.isFriendly(e, bomb.owner())).isEmpty();
            if (b.isRemoved() || near || ++bomb.age()[0] > 100) {
                b.discard();
                if (owner != null && owner.level() == l) blast(owner, bomb.last()[0], bomb.power());
                it.remove();
            } else {
                bomb.last()[0] = b.position();
                l.sendParticles(ParticleTypes.SMOKE, b.getX(), b.getY(), b.getZ(), 2, 0.05, 0.05, 0.05, 0.01);
            }
        }
    }
}
