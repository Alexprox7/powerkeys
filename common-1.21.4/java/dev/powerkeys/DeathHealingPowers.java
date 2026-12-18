package dev.powerkeys;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** SVM Powers 1.76 Healing and Death families, without mana. "Hold" variants are triggered by sneaking. */
final class DeathHealingPowers {
    private static final class State {
        final Set<UUID> marks = new HashSet<>();
        int immortalEnd, drainEnd, reaperEnd, hauntEnd;
        UUID haunted;
    }

    private static final String SCYTHE_TAG = "powerkeys_death_scythe";
    private static final Map<UUID, State> STATES = new HashMap<>();

    private DeathHealingPowers() {}

    private static State st(ServerPlayer p) {
        return STATES.computeIfAbsent(p.getUUID(), k -> new State());
    }

    static void forget(UUID player) {
        STATES.remove(player);
    }

    /** First living thing the caster looks at, friend or foe, within range. */
    static LivingEntity looked(ServerPlayer p, double range, boolean foesOnly) {
        Vec3 start = p.getEyePosition();
        Vec3 end = start.add(p.getLookAngle().scale(range));
        BlockHitResult block = p.serverLevel().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (block.getType() != HitResult.Type.MISS) end = block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, start, end, p.getBoundingBox().expandTowards(end.subtract(start)).inflate(1),
                e -> e instanceof LivingEntity && e.isAlive() && e.isPickable() && (!foesOnly || !Companions.isFriendly(e, p.getUUID())),
                start.distanceToSqr(end));
        return hit == null ? null : (LivingEntity) hit.getEntity();
    }

    private static void trail(ServerLevel l, Vec3 from, Vec3 to, ParticleOptions particle) {
        for (int i = 1; i <= 12; i++) {
            Vec3 at = from.lerp(to, i / 12.0);
            l.sendParticles(particle, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        }
    }

    private static LivingEntity entity(ServerPlayer p, UUID id) {
        return p.serverLevel().getEntity(id) instanceof LivingEntity e && e.isAlive() && e.distanceTo(p) < 100 ? e : null;
    }

    // ---- Healing -------------------------------------------------------------------------------

    /** Sneaking Heal: 10 HP to the mob (or player) you look at within 16 blocks. */
    static void healTarget(ServerPlayer p) {
        LivingEntity target = looked(p, 16, false);
        if (target == null) {
            Companions.msg(p, Component.translatable("msg.powerkeys.no_target"));
            return;
        }
        target.heal(10);
        trail(p.serverLevel(), p.getEyePosition(), target.getEyePosition(), ParticleTypes.HEART);
        Powers.sound(p, SoundEvents.AMETHYST_BLOCK_CHIME, 1f, 1.5f);
    }

    /** Toggles a mark on the mob you look at (24 blocks); sneaking clears every mark. */
    static void marking(ServerPlayer p) {
        State s = st(p);
        if (p.isShiftKeyDown()) {
            s.marks.clear();
            Companions.msg(p, Component.translatable("msg.powerkeys.marks_cleared"));
            return;
        }
        LivingEntity target = looked(p, 24, false);
        if (target == null) {
            Companions.msg(p, Component.translatable("msg.powerkeys.no_target"));
            return;
        }
        boolean added = s.marks.add(target.getUUID());
        if (!added) s.marks.remove(target.getUUID());
        if (added) Powers.effect(target, MobEffects.GLOWING, 3, 0);
        Powers.particles(p.serverLevel(), added ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.SMOKE, target.getEyePosition(), 10, 0.4, 0);
        Companions.msg(p, Component.translatable(added ? "msg.powerkeys.marked" : "msg.powerkeys.unmarked", s.marks.size()));
    }

    /** 6 HP to every marked mob within 100 blocks. */
    static void healthSpread(ServerPlayer p) {
        for (UUID id : st(p).marks) {
            LivingEntity e = entity(p, id);
            if (e == null) continue;
            e.heal(6);
            trail(p.serverLevel(), p.getEyePosition(), e.getEyePosition(), ParticleTypes.HEART);
        }
        Powers.sound(p, SoundEvents.AMETHYST_BLOCK_CHIME, 1f, 1.2f);
    }

    /** Regeneration II for 60 s to every marked mob within 100 blocks (SVM values). */
    static void helpingHand(ServerPlayer p) {
        for (UUID id : st(p).marks) {
            LivingEntity e = entity(p, id);
            if (e == null) continue;
            Powers.effect(e, MobEffects.REGENERATION, 60, 1);
            trail(p.serverLevel(), p.getEyePosition(), e.getEyePosition(), ParticleTypes.COMPOSTER);
        }
        Powers.sound(p, SoundEvents.AMETHYST_BLOCK_CHIME, 1f, 0.9f);
    }

    /** 60 s: Regeneration IV, and every hit taken heals 4 HP right after. */
    static void immortality(ServerPlayer p) {
        st(p).immortalEnd = Powers.now(p) + 1200;
        Powers.effect(p, MobEffects.REGENERATION, 60, 3);
        Powers.particles(p.serverLevel(), ParticleTypes.TOTEM_OF_UNDYING, p.position().add(0, 1, 0), 40, 1, 0.3);
        Powers.sound(p, SoundEvents.BEACON_POWER_SELECT, 1f, 1.5f);
        Companions.msg(p, Component.translatable("msg.powerkeys.immortality"));
    }

    /** Called after the player took damage (LivingEntityMixin). */
    static void onPlayerHurt(ServerPlayer p) {
        State s = STATES.get(p.getUUID());
        if (s != null && s.immortalEnd > Powers.now(p) && p.isAlive()) p.heal(4);
    }

    // ---- Death ---------------------------------------------------------------------------------

    private static boolean isScythe(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.contains(SCYTHE_TAG);
    }

    /** Gives the Death Scythe in the empty main hand; using it again takes every scythe back. */
    static void summonScythe(ServerPlayer p) {
        var inv = p.getInventory();
        boolean removed = false;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (isScythe(inv.getItem(i))) {
                inv.setItem(i, ItemStack.EMPTY);
                removed = true;
            }
        }
        if (removed) {
            Powers.sound(p, SoundEvents.SOUL_ESCAPE.value(), 1f, 0.8f);
            return;
        }
        if (!p.getMainHandItem().isEmpty()) {
            Companions.msg(p, Component.translatable("msg.powerkeys.hand_full"));
            return;
        }
        ItemStack scythe = new ItemStack(Items.NETHERITE_HOE);
        scythe.set(DataComponents.ITEM_NAME, Component.translatable("item.powerkeys.death_scythe"));
        scythe.set(DataComponents.UNBREAKABLE, new Unbreakable(false));
        scythe.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 11, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -3.0, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build());
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(SCYTHE_TAG, true);
        scythe.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, scythe);
        Powers.sound(p, SoundEvents.SOUL_ESCAPE.value(), 1f, 0.5f);
    }

    /** 5 s: every half second each foe within 5 blocks (8 in Unsealed Reaper) loses 1 HP, you heal 0.5 per foe. Again = stop. */
    static void lifeDrain(ServerPlayer p) {
        State s = st(p);
        s.drainEnd = s.drainEnd > Powers.now(p) ? 0 : Powers.now(p) + 100;
    }

    /** Heavy cut on foes within 2.5 blocks ahead: 10 damage (sneak 16, x1.5 in Unsealed Reaper), Weakness and Slowness IV 2 s. */
    static void cleavingCut(ServerPlayer p) {
        State s = st(p);
        float damage = (p.isShiftKeyDown() ? 16 : 10) * (s.reaperEnd > Powers.now(p) ? 1.5f : 1);
        Vec3 center = p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize().scale(1.5)).add(0, 1, 0);
        for (LivingEntity e : Powers.foes(p, center, 2.5, false)) {
            Powers.hurt(p, e, damage);
            Powers.effect(e, MobEffects.WEAKNESS, 2, 3);
            Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 2, 3);
        }
        Powers.particles(p.serverLevel(), ParticleTypes.SWEEP_ATTACK, center, 3, 1, 0);
        Powers.sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1f, 0.6f);
    }

    /** Haunts the mob you look at (100 blocks) for 120 s: you get Strength I near it, hitting other mobs within 40 blocks hurts you. */
    static void mementoMori(ServerPlayer p) {
        LivingEntity target = looked(p, 100, true);
        if (target == null) {
            Companions.msg(p, Component.translatable("msg.powerkeys.no_target"));
            return;
        }
        State s = st(p);
        s.haunted = target.getUUID();
        s.hauntEnd = Powers.now(p) + 2400;
        Powers.effect(target, MobEffects.MOVEMENT_SLOWDOWN, 2, 4);
        Powers.effect(target, MobEffects.GLOWING, 120, 0);
        trail(p.serverLevel(), p.getEyePosition(), target.getEyePosition(), ParticleTypes.SOUL);
        Powers.sound(p, SoundEvents.WARDEN_HEARTBEAT, 1.5f, 0.6f);
    }

    /** 200 s (SVM duration): Strength II, Speed III, foes within 25 blocks weakened; boosts Life Drain and Cleaving Cut. */
    static void unsealedReaper(ServerPlayer p) {
        st(p).reaperEnd = Powers.now(p) + 4000;
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(p.serverLevel(), EntitySpawnReason.TRIGGERED);
        if (bolt != null) {
            bolt.moveTo(p.getX(), p.getY() + 7, p.getZ());
            bolt.setVisualOnly(true);
            p.serverLevel().addFreshEntity(bolt);
        }
        Companions.msg(p, Component.translatable("msg.powerkeys.unsealed_reaper"));
    }

    /** Turns you toward the haunted mob, or the nearest non-friendly mob within 100 blocks. */
    static void deathCompass(ServerPlayer p) {
        State s = STATES.get(p.getUUID());
        LivingEntity target = s != null && s.hauntEnd > Powers.now(p) && s.haunted != null ? entity(p, s.haunted) : null;
        if (target == null) {
            double best = Double.MAX_VALUE;
            for (LivingEntity e : Powers.foes(p, p.position(), 100, false)) {
                double d = e.distanceToSqr(p);
                if (d < best) {
                    best = d;
                    target = e;
                }
            }
        }
        if (target == null) {
            Companions.msg(p, Component.translatable("msg.powerkeys.no_target"));
            return;
        }
        p.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
        trail(p.serverLevel(), p.getEyePosition(), p.getEyePosition().add(target.getEyePosition().subtract(p.getEyePosition()).normalize().scale(4)), ParticleTypes.SOUL_FIRE_FLAME);
        Companions.msg(p, Component.translatable("msg.powerkeys.death_compass", target.getDisplayName(), (int) target.distanceTo(p)));
    }

    /** Called after a player's melee hit landed. */
    static void onMeleeHit(ServerPlayer p, LivingEntity target) {
        if (isScythe(p.getMainHandItem()))
            for (LivingEntity e : Powers.foes(p, p.position(), 5, false)) Powers.effect(e, MobEffects.WITHER, 5, 1);
        State s = STATES.get(p.getUUID());
        if (s == null || s.hauntEnd <= Powers.now(p) || s.haunted == null || target.getUUID().equals(s.haunted)) return;
        LivingEntity haunted = entity(p, s.haunted);
        if (haunted == null || haunted.distanceTo(p) > 40) return;
        p.hurtServer(p.serverLevel(), p.damageSources().cramming(), 4);
        Powers.effect(p, MobEffects.MOVEMENT_SLOWDOWN, 5, 2);
        Powers.effect(p, MobEffects.WEAKNESS, 5, 0);
    }

    // ---- tick ----------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        int t = server.getTickCount();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            State s = STATES.get(p.getUUID());
            if (s == null || !p.isAlive()) continue;
            ServerLevel l = p.serverLevel();
            boolean reaper = s.reaperEnd > t;
            if (s.drainEnd > t && t % 10 == 0) {
                Powers.effect(p, MobEffects.MOVEMENT_SLOWDOWN, 1, 0);
                for (LivingEntity e : Powers.foes(p, p.position(), reaper ? 8 : 5, false)) {
                    e.hurtServer(l, p.damageSources().wither(), 1);
                    Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 1, 3);
                    trail(l, e.getEyePosition(), p.position().add(0, 1, 0), ParticleTypes.DAMAGE_INDICATOR);
                    p.heal(0.5f);
                }
            }
            if (reaper && t % 20 == 0) {
                Powers.effect(p, MobEffects.DAMAGE_BOOST, 2, 1);
                Powers.effect(p, MobEffects.MOVEMENT_SPEED, 2, 2);
                for (LivingEntity e : Powers.foes(p, p.position(), 25, false)) Powers.effect(e, MobEffects.WEAKNESS, 2, 1);
                l.sendParticles(ParticleTypes.SOUL, p.getX(), p.getY() + 1, p.getZ(), 4, 0.5, 0.8, 0.5, 0.02);
            }
            if (s.hauntEnd > t && s.haunted != null && t % 20 == 0) {
                LivingEntity haunted = entity(p, s.haunted);
                if (haunted == null) s.hauntEnd = 0;
                else if (haunted.distanceTo(p) <= 40) Powers.effect(p, MobEffects.DAMAGE_BOOST, 2, 0);
            }
            if (s.immortalEnd > t && t % 10 == 0)
                l.sendParticles(ParticleTypes.HEART, p.getX(), p.getY() + 2, p.getZ(), 1, 0.3, 0.2, 0.3, 0);
        }
    }
}
