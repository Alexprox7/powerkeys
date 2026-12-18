package dev.powerkeys.ants;

import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * Queen: a giant ant with more. Wild, she never leaves her chamber and her bite ignores armour (Steel Mandibles add
 * their weapon enchantments). Conquest: with every soldier of the nest dead, feed her 8 sugar and 4 honey bottles.
 * Then she is yours and has every giant ant power (saddle, chests, armour, digging, climbing, carrying, home,
 * bridge, caravan), plus: 150 health, the armour-piercing bite with formic acid, she heals and feeds you when you
 * stand near her, and lays a giant ant egg every in-game day (up to 3 waiting; sneak with an empty hand to take them).
 */
public class QueenAnt extends GiantAnt {
    public static final ResourceKey<DamageType> BITE = ResourceKey.create(Registries.DAMAGE_TYPE, AntsMod.id("queen_bite"));
    private static final int SUGAR_NEEDED = 8, HONEY_NEEDED = 4, EGG_TICKS = 24000, MAX_EGGS = 3;
    private BlockPos nest;
    private int sugarFed, honeyFed, eggs, eggTimer;

    public QueenAnt(EntityType<? extends QueenAnt> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createQueenAttributes() {
        return GiantAnt.createAttributes()
                .add(Attributes.MAX_HEALTH, AntKind.QUEEN.health)
                .add(Attributes.ATTACK_DAMAGE, AntKind.QUEEN.bite)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 24);
    }

    @Override
    protected void registerGoals() { // not the horse's (no panicking, no bucking): she fights back
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.2, false));
        goalSelector.addGoal(2, new CaravanGoal(this));
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.6));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
    }

    public void setNest(BlockPos nest) {
        this.nest = nest;
        if (!isTamed()) restrictTo(nest, 3);
    }

    public BlockPos nest() {
        return nest;
    }

    public boolean isOwnedBy(Player p) {
        return isTamed() && p.getUUID().equals(getOwnerUUID());
    }

    @Override
    public boolean canMate(Animal other) {
        return false;
    }

    @Override
    public boolean considersEntityAsAlly(Entity other) {
        return other instanceof WildAnt w && nest != null && nest.equals(w.nest()) || super.considersEntityAsAlly(other);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        boolean hurt = super.hurtServer(level, source, amount);
        if (hurt && !isTamed() && nest != null && source.getEntity() instanceof LivingEntity attacker) // her colony answers
            for (WildAnt mate : level.getEntitiesOfClass(WildAnt.class, getBoundingBox().inflate(16), m -> nest.equals(m.nest()) && m.getTarget() == null))
                mate.setTarget(attacker);
        return hurt;
    }

    private boolean soldiersLeft() {
        return nest != null && !level().getEntitiesOfClass(WildAnt.class, new AABB(nest).inflate(40),
                a -> a.isAlive() && a.kind == AntKind.SOLDIER && nest.equals(a.nest())).isEmpty();
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        boolean server = !level().isClientSide;
        if (isOwnedBy(player)) {
            if (held.isEmpty() && player.isSecondaryUseActive() && !isVehicle()) { // sneak + empty hand: her eggs (none waiting: sit / stand)
                if (eggs > 0) {
                    if (server) {
                        player.getInventory().placeItemBackInInventory(new ItemStack(AntsMod.GIANT_ANT_EGG, eggs));
                        eggs = 0;
                        playSound(SoundEvents.TURTLE_LAY_EGG, 1, 1);
                    }
                    return InteractionResult.SUCCESS;
                }
                if (server) player.displayClientMessage(Component.translatable("msg.powerkeys_ants.no_eggs", (EGG_TICKS - eggTimer) / 1200 + 1), true);
            }
            return super.mobInteract(player, hand); // every giant ant interaction: mandibles, sugar, saddle, ride, chest...
        }
        boolean sugar = held.is(Items.SUGAR), honey = held.is(Items.HONEY_BOTTLE);
        if (!isTamed() && (sugar || honey)) {
            if (!server) return InteractionResult.SUCCESS;
            if (soldiersLeft()) {
                player.displayClientMessage(Component.translatable("msg.powerkeys_ants.soldiers_guard"), true);
                return InteractionResult.FAIL;
            }
            if (sugar && sugarFed < SUGAR_NEEDED) sugarFed++;
            else if (honey && honeyFed < HONEY_NEEDED) honeyFed++;
            else return InteractionResult.PASS;
            if (!player.getAbilities().instabuild) {
                if (honey) player.getInventory().placeItemBackInInventory(new ItemStack(Items.GLASS_BOTTLE));
                held.shrink(1);
            }
            playSound(SoundEvents.HONEY_DRINK.value(), 1, 0.7F);
            ServerLevel sl = (ServerLevel) level();
            if (sugarFed >= SUGAR_NEEDED && honeyFed >= HONEY_NEEDED) {
                tameWithName(player);
                clearRestriction();
                setSitting(true); // she stays in her chamber until you make her stand (sneak + empty hand)
                setTarget(null);
                setPersistenceRequired();
                sl.sendParticles(ParticleTypes.HEART, getX(), getY() + 1.4, getZ(), 12, 0.8, 0.4, 0.8, 0);
                player.displayClientMessage(Component.translatable("msg.powerkeys_ants.queen_conquered"), false);
            } else {
                sl.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 1.2, getZ(), 5, 0.6, 0.3, 0.6, 0);
                player.displayClientMessage(Component.translatable("msg.powerkeys_ants.queen_feeding", sugarFed, SUGAR_NEEDED, honeyFed, HONEY_NEEDED), true);
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS; // a wild queen cannot be ridden or tamed by riding: only conquered
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide || !isTamed()) return;
        if (eggs < MAX_EGGS && ++eggTimer >= EGG_TICKS) {
            eggTimer = 0;
            eggs++;
        }
        Player p = level().getPlayerByUUID(getOwnerUUID());
        if (p != null && tickCount % 40 == 0 && distanceToSqr(p) < 6 * 6) { // trophallaxis: she shares food
            if (p.getHealth() < p.getMaxHealth()) p.heal(1);
            p.getFoodData().eat(1, 0.3F);
            if (getTarget() == p) setTarget(null);
        }
    }

    /** The queen's bite: armour does nothing against it; mandible enchantments (Sharpness, Fire Aspect...) add to it. */
    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        DamageSource bite = new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(BITE), this);
        ItemStack weapon = getMainHandItem();
        float damage = EnchantmentHelper.modifyDamage(level, weapon, target, bite, (float) getAttributeValue(Attributes.ATTACK_DAMAGE));
        boolean hit = target.hurtServer(level, bite, damage);
        if (hit) {
            if (target instanceof LivingEntity victim) victim.addEffect(new MobEffectInstance(MobEffects.WITHER, 30, 0), this); // formic acid too
            EnchantmentHelper.doPostAttackEffectsWithItemSource(level, target, bite, weapon);
            if (!weapon.isEmpty()) weapon.hurtAndBreak(1, this, EquipmentSlot.MAINHAND);
            setLastHurtMob(target);
            playSound(SoundEvents.SPIDER_HURT, 1, 0.5F);
        }
        return hit;
    }

    @Override
    public void setTarget(LivingEntity target) {
        super.setTarget(target instanceof Player p && isOwnedBy(p) || isVehicle() ? null : target);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (nest != null) tag.putLong("Nest", nest.asLong());
        tag.putInt("SugarFed", sugarFed);
        tag.putInt("HoneyFed", honeyFed);
        tag.putInt("Eggs", eggs);
        tag.putInt("EggTimer", eggTimer);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (getOwnerUUID() != null && !tag.contains("Tame")) setTamed(true); // conquered before she became rideable
        if (tag.contains("Nest")) setNest(BlockPos.of(tag.getLong("Nest")));
        sugarFed = tag.getInt("SugarFed");
        honeyFed = tag.getInt("HoneyFed");
        eggs = tag.getInt("Eggs");
        eggTimer = tag.getInt("EggTimer");
    }
}
