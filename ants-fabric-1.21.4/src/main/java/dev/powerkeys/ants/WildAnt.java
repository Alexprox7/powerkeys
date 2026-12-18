package dev.powerkeys.ants;

import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Endermite;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Tiny and worker ants are hostile, red and brown ones neutral (they hunt illagers and other arthropods, never each
 * other), soldiers guard a wild nest. Ants from a nest remember it; workers carry dropped items home, into the
 * chamber chest once the queen is yours.
 */
public class WildAnt extends PathfinderMob {
    public final AntKind kind;
    protected BlockPos nest;

    public WildAnt(EntityType<? extends WildAnt> type, Level level, AntKind kind) {
        super(type, level);
        this.kind = kind;
        setDropChance(EquipmentSlot.MAINHAND, 2.0F); // whatever a worker carries, or the queen's mandibles, drops
        if (!level.isClientSide) addAntGoals(); // here, not in registerGoals: the Mob constructor calls that before kind is set
    }

    public static AttributeSupplier.Builder attributes(AntKind k) {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, k.health).add(Attributes.MOVEMENT_SPEED, k.speed)
                .add(Attributes.ATTACK_DAMAGE, k.bite).add(Attributes.FOLLOW_RANGE, 20).add(Attributes.STEP_HEIGHT, 1.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, k == AntKind.QUEEN ? 1.0 : 0.0);
    }

    /** Natural spawns: on solid ground; the neutral ones only in daylight-bright spots, never in Peaceful for the hostile. */
    public static boolean checkSpawnRules(EntityType<? extends Mob> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
        if (!Mob.checkMobSpawnRules(type, level, reason, pos, random)) return false;
        boolean hostile = type == AntsMod.TINY_ANT || type == AntsMod.WORKER_ANT;
        return hostile ? level.getDifficulty() != Difficulty.PEACEFUL : level.getRawBrightness(pos, 0) > 8;
    }

    public void setNest(BlockPos nest) {
        this.nest = nest;
        if (kind == AntKind.QUEEN) restrictTo(nest, 3);
    }

    public BlockPos nest() {
        return nest;
    }

    public QueenAnt queen() {
        if (nest == null) return null;
        List<QueenAnt> q = level().getEntitiesOfClass(QueenAnt.class, new AABB(nest).inflate(64), a -> nest.equals(a.nest())); // she may be out riding
        return q.isEmpty() ? null : q.get(0);
    }

    /** True when {@code p} rules this ant's nest (conquered its queen): the colony leaves them alone. */
    public boolean nestOwnedBy(Player p) {
        QueenAnt q = queen();
        return q != null && q.isOwnedBy(p);
    }

    private static boolean isPrey(LivingEntity e) {
        return e instanceof AbstractIllager || e instanceof Spider || e instanceof Silverfish || e instanceof Endermite
                || e instanceof WildAnt w && (w.kind == AntKind.TINY || w.kind == AntKind.WORKER);
    }

    private void addAntGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MeleeAttackGoal(this, kind == AntKind.QUEEN ? 1.0 : 1.25, false));
        if (kind == AntKind.WORKER) {
            goalSelector.addGoal(2, new CarryHomeGoal(this));
            goalSelector.addGoal(3, new ForageGoal(this));
        }
        if (kind != AntKind.QUEEN) goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        switch (kind) {
            case TINY, WORKER -> targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true, (p, l) -> !nestOwnedBy((Player) p)));
            case RED, BROWN -> targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Mob.class, 10, true, false, (e, l) -> isPrey(e)));
            case SOLDIER -> targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                    (p, l) -> nest != null && p.blockPosition().closerThan(nest, 14) && !nestOwnedBy((Player) p)));
            default -> {}
        }
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        boolean hurt = super.hurtServer(level, source, amount);
        if (hurt && source.getEntity() instanceof LivingEntity attacker && !(attacker instanceof Player p && nestOwnedBy(p))) {
            // the colony answers: nest mates (or the same kind, for strays) within 12 blocks join in
            for (WildAnt mate : level.getEntitiesOfClass(WildAnt.class, getBoundingBox().inflate(12),
                    m -> m != this && m.getTarget() == null && (nest != null ? nest.equals(m.nest) : m.kind == kind))) mate.setTarget(attacker);
        }
        return hurt;
    }

    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        boolean hit = super.doHurtTarget(level, target);
        if (hit && kind == AntKind.TINY && target instanceof LivingEntity l) l.addEffect(new MobEffectInstance(MobEffects.POISON, 40, 0), this);
        return hit;
    }

    @Override
    public boolean considersEntityAsAlly(Entity other) {
        return other instanceof WildAnt w && (w.kind == kind || nest != null && nest.equals(w.nest)) || super.considersEntityAsAlly(other);
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return kind.hostile && nest == null;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return nest == null && kind.hostile;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (nest != null) tag.putLong("Nest", nest.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Nest")) setNest(BlockPos.of(tag.getLong("Nest")));
    }

    @Override
    protected SoundEvent getAmbientSound() { return SoundEvents.SILVERFISH_AMBIENT; }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.SILVERFISH_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.SILVERFISH_DEATH; }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) { playSound(SoundEvents.SILVERFISH_STEP, 0.15F, 1.0F); }

    @Override
    public float getVoicePitch() { return (kind == AntKind.QUEEN ? 0.5F : kind == AntKind.TINY ? 1.6F : 1.0F) + random.nextFloat() * 0.1F; }

    /** Worker with empty mandibles: fetch a dropped item lying near the nest (not ones already in the chamber). */
    static final class ForageGoal extends Goal {
        private final WildAnt ant;
        private ItemEntity item;

        ForageGoal(WildAnt ant) { this.ant = ant; setFlags(EnumSet.of(Flag.MOVE)); }

        @Override
        public boolean canUse() {
            if (ant.nest == null || !ant.getMainHandItem().isEmpty() || ant.getTarget() != null || ant.random.nextInt(10) != 0) return false;
            List<ItemEntity> items = ant.level().getEntitiesOfClass(ItemEntity.class, ant.getBoundingBox().inflate(10),
                    i -> i.isAlive() && !i.position().closerThan(ant.nest.getCenter(), 4) && i.position().closerThan(ant.nest.getCenter(), 28));
            item = items.isEmpty() ? null : items.get(0);
            return item != null;
        }

        @Override
        public boolean canContinueToUse() { return item.isAlive() && ant.getMainHandItem().isEmpty() && ant.getTarget() == null; }

        @Override
        public void tick() {
            if (ant.distanceToSqr(item) < 2.0) {
                ant.setItemSlot(EquipmentSlot.MAINHAND, item.getItem().copy());
                item.discard();
            } else if (ant.getNavigation().isDone() || ant.tickCount % 20 == 0) ant.getNavigation().moveTo(item, 1.1);
        }
    }

    /** Worker holding something: bring it to the chamber; into a chest there if the queen is tamed, else on the floor. */
    static final class CarryHomeGoal extends Goal {
        private final WildAnt ant;

        CarryHomeGoal(WildAnt ant) { this.ant = ant; setFlags(EnumSet.of(Flag.MOVE)); }

        @Override
        public boolean canUse() { return ant.nest != null && !ant.getMainHandItem().isEmpty() && ant.getTarget() == null; }

        @Override
        public void tick() {
            if (ant.position().closerThan(ant.nest.getCenter(), 2.5)) {
                ItemStack stack = ant.getMainHandItem().copy();
                ant.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                QueenAnt q = ant.queen();
                if (q != null && q.isTamed()) stack = intoChest(ant.level(), ant.nest, stack);
                if (!stack.isEmpty()) ant.spawnAtLocation((ServerLevel) ant.level(), stack);
            } else if (ant.getNavigation().isDone() || ant.tickCount % 20 == 0) {
                ant.getNavigation().moveTo(ant.nest.getX() + 0.5, ant.nest.getY(), ant.nest.getZ() + 0.5, 1.1);
            }
        }

        private static ItemStack intoChest(Level level, BlockPos nest, ItemStack stack) {
            for (BlockPos p : BlockPos.betweenClosed(nest.offset(-4, -1, -4), nest.offset(4, 3, 4))) {
                BlockEntity be = level.getBlockEntity(p);
                if (!(be instanceof Container c)) continue;
                for (int i = 0; i < c.getContainerSize() && !stack.isEmpty(); i++) {
                    ItemStack slot = c.getItem(i);
                    if (slot.isEmpty()) { c.setItem(i, stack.copy()); stack.setCount(0); }
                    else if (ItemStack.isSameItemSameComponents(slot, stack) && slot.getCount() < slot.getMaxStackSize()) {
                        int n = Math.min(stack.getCount(), slot.getMaxStackSize() - slot.getCount());
                        slot.grow(n); stack.shrink(n);
                    }
                }
                c.setChanged();
                if (stack.isEmpty()) break;
            }
            return stack;
        }
    }
}
