package dev.powerkeys.ants;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * Giant ant: tamed by riding it like a donkey, normal saddle, chest. Sneak + empty hand (owner) = sit / stand.
 * Fixed stats (no horse-style randomizing): 40 health, a bit slower than a fast horse, steps up full blocks.
 */
public class GiantAnt extends AbstractChestedHorse {
    private static final EntityDataAccessor<Boolean> SITTING = SynchedEntityData.defineId(GiantAnt.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> LOW = SynchedEntityData.defineId(GiantAnt.class, EntityDataSerializers.BOOLEAN);
    /** Ticks of sugar boost left: faster, higher jumps, endless climbing. */
    private static final EntityDataAccessor<Integer> SUGAR = SynchedEntityData.defineId(GiantAnt.class, EntityDataSerializers.INT);
    /** What the mandibles hold, for drawing it: the first block, or the whole mob's save data. */
    private static final EntityDataAccessor<Optional<BlockState>> CARGO_BLOCK = SynchedEntityData.defineId(GiantAnt.class, EntityDataSerializers.OPTIONAL_BLOCK_STATE);
    private static final EntityDataAccessor<CompoundTag> CARGO_MOB = SynchedEntityData.defineId(GiantAnt.class, EntityDataSerializers.COMPOUND_TAG);
    /** Walking on the ceiling, upside down (experimental, AntsConfig.ceilingWalking). */
    private static final EntityDataAccessor<Boolean> CEILING = SynchedEntityData.defineId(GiantAnt.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> HOMING = SynchedEntityData.defineId(GiantAnt.class, EntityDataSerializers.BOOLEAN);
    /** Next pheromone-trail point while going home: the rider's client steers toward it. */
    private static final EntityDataAccessor<BlockPos> WAYPOINT = SynchedEntityData.defineId(GiantAnt.class, EntityDataSerializers.BLOCK_POS);
    /** A summoned ant lying across a gap as part of a living bridge (no AI, untouchable, gone after BRIDGE_TICKS). */
    private static final EntityDataAccessor<Boolean> BRIDGE = SynchedEntityData.defineId(GiantAnt.class, EntityDataSerializers.BOOLEAN);
    private static final int TRAIL_MAX = 2000, BRIDGE_TICKS = 400, BRIDGE_MAX = 12;
    private static final EntityDimensions LOW_SIZE = EntityDimensions.scalable(0.95F, 0.7F);
    private static final Map<Item, Item> CRUSH_SMELT = Map.of(Items.RAW_IRON, Items.IRON_INGOT, Items.RAW_GOLD, Items.GOLD_INGOT,
            Items.RAW_COPPER, Items.COPPER_INGOT, Items.RAW_IRON_BLOCK, Items.IRON_BLOCK, Items.RAW_GOLD_BLOCK, Items.GOLD_BLOCK,
            Items.RAW_COPPER_BLOCK, Items.COPPER_BLOCK, Items.ANCIENT_DEBRIS, Items.NETHERITE_SCRAP);

    /** Dig key held by the rider (server copy, from the "dig_on"/"dig_off" actions). */
    private boolean digHeld;
    /** Same key on the rider's own client, where climbing is decided: digging into a wall must not climb it. */
    public static boolean localDigHeld;
    /** Jump key on the rider's own client (winged ant: rise while flying). */
    public static boolean localJumpHeld, localSprintHeld;
    /** Set by the client: sends a rider action to the server (the ceiling walk is decided where the ant moves). */
    public static java.util.function.Consumer<String> sendAction = a -> {};
    private BlockPos digPos;
    /** Rider's client: hanging below a face that starts just above (an overhang's side): rise, don't move forward. */
    private boolean reachingUp;
    /** Carried blocks with contents (see AntCargo) and which way the ant faced when it took them. */
    private ListTag cargoBlocks = new ListTag();
    /** Den and pheromone trail (oldest first): going home walks the trail backwards, so it finds the way through tunnels too. */
    private BlockPos home;
    private final ArrayDeque<BlockPos> trail = new ArrayDeque<>();
    private int bridgeLife, bridgeAge, bridgeDelay, bridgeIndex, bridgeCount;
    /** Where a bridge ant came up: it goes back there and digs itself in when the bridge ends. */
    private Vec3 bridgeOrigin;
    private BlockPos bridgeBarrier;
    /** Where a bridge ant comes up out of the ground (null once it lies in place), and how it lies there. */
    private Vec3 bridgeFrom;
    private float bridgeYaw;
    private Direction cargoFacing = Direction.NORTH;
    /** Client only: the carried mob rebuilt for drawing, and the data it was built from. */
    public Entity clientCargo;
    public CompoundTag clientCargoTag;
    private float digProgress;

    public GiantAnt(EntityType<? extends GiantAnt> type, Level level) {
        super(type, level);
        setDropChance(EquipmentSlot.MAINHAND, 2.0F); // Steel Mandibles always drop
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createBaseChestedHorseAttributes()
                .add(Attributes.MAX_HEALTH, 40)
                .add(Attributes.ATTACK_DAMAGE, 5)
                .add(Attributes.MOVEMENT_SPEED, 0.28)
                .add(Attributes.JUMP_STRENGTH, 0.6)
                .add(Attributes.STEP_HEIGHT, 1.0)
                .add(Attributes.SAFE_FALL_DISTANCE, 5);
    }

    @Override
    protected void randomizeAttributes(RandomSource random) {
        // every giant ant is the same: the attribute defaults above
    }

    public static boolean checkSpawnRules(EntityType<? extends GiantAnt> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
        BlockState below = level.getBlockState(pos.below());
        return (below.is(BlockTags.SAND) || below.is(BlockTags.ANIMALS_SPAWNABLE_ON)) && level.getRawBrightness(pos, 0) > 8;
    }

    // ---- sitting ----

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SITTING, false);
        builder.define(LOW, false);
        builder.define(SUGAR, 0);
        builder.define(CARGO_BLOCK, Optional.empty());
        builder.define(CARGO_MOB, new CompoundTag());
        builder.define(HOMING, false);
        builder.define(CEILING, false);
        builder.define(WAYPOINT, BlockPos.ZERO);
        builder.define(BRIDGE, false);
    }

    public boolean isSitting() {
        return entityData.get(SITTING);
    }

    public void setSitting(boolean sitting) {
        entityData.set(SITTING, sitting);
        if (sitting) getNavigation().stop();
    }

    @Override
    public boolean isImmobile() {
        return super.isImmobile() || isSitting() && !isVehicle();
    }

    @Override
    protected void doPlayerRide(Player player) {
        setSitting(false);
        super.doPlayerRide(player);
    }

    // ---- low pose: 0.7 high, rider lying flat (PlayerPoseMixin) ----

    public boolean isLow() {
        return entityData != null && entityData.get(LOW); // null while the Entity constructor asks for dimensions
    }

    protected void setLow(boolean low) {
        entityData.set(LOW, low);
        refreshDimensions();
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (LOW.equals(key)) refreshDimensions();
    }

    @Override
    public EntityDimensions getDefaultDimensions(Pose pose) {
        return isLow() ? LOW_SIZE : super.getDefaultDimensions(pose);
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
        if (isOnCeiling()) return new Vec3(0, -0.65, 0); // the rider clings under the belly
        return isLow() ? new Vec3(0, 0.25, 0) : super.getPassengerAttachmentPoint(passenger, dimensions, scale);
    }

    public boolean hasSteel() {
        return getMainHandItem().is(AntsMod.STEEL_MANDIBLES);
    }

    /** Keys pressed by the rider: "low" toggles the low pose, "sugar" feeds one sugar from the rider's inventory. */
    public void onRiderAction(ServerPlayer rider, String action) {
        if (getControllingPassenger() != rider) return;
        if (action.equals("low")) {
            if (!isLow()) setLow(true);
            else if (level().noCollision(this, getType().getDimensions().makeBoundingBox(position()).expandTowards(0, 1.8, 0))) setLow(false);
            else rider.displayClientMessage(Component.translatable("msg.powerkeys_ants.no_room"), true);
        } else if (action.equals("ceiling_on") || action.equals("ceiling_off")) {
            entityData.set(CEILING, action.equals("ceiling_on") && AntsConfig.ceilingWalking);
        } else if (action.equals("dig_on") || action.equals("dig_off")) {
            digHeld = action.equals("dig_on");
        } else if (action.equals("home")) {
            if (isHoming()) stopHoming(rider, "msg.powerkeys_ants.home_stopped");
            else if (home == null) rider.displayClientMessage(Component.translatable("msg.powerkeys_ants.no_home"), true);
            else {
                entityData.set(HOMING, true);
                rider.displayClientMessage(Component.translatable("msg.powerkeys_ants.home_going"), true);
            }
        } else if (action.equals("bridge")) {
            buildBridge(rider);
        } else if (action.equals("grab")) {
            if (isCarrying()) putDown(rider);
            else grab(rider);
        } else if (action.equals("sugar")) {
            if (!takeSugar(rider)) {
                rider.displayClientMessage(Component.translatable("msg.powerkeys_ants.no_sugar"), true);
                return;
            }
            entityData.set(SUGAR, 600);
            addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 600, 1));
            heal(2);
            playSound(SoundEvents.HORSE_EAT, 1, 1.4F);
            ((ServerLevel) level()).sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 0.8, getZ(), 10, 0.6, 0.3, 0.6, 0);
        }
    }

    public boolean isOnCeiling() {
        return entityData.get(CEILING);
    }

    private void setCeiling(boolean on, Player rider) {
        if (on == isOnCeiling()) return;
        entityData.set(CEILING, on); // locally at once, the server copy follows
        sendAction.accept(on ? "ceiling_on" : "ceiling_off");
        if (on) turnAround(rider); // over the top of the wall: forward carries on along the ceiling, back the way you came
    }

    private void turnAround(Player rider) {
        float yaw = rider.getYRot() + 180;
        rider.setYRot(yaw);
        rider.yRotO = yaw;
        rider.setYHeadRot(yaw);
        setYRot(yaw);
        yRotO = yaw;
        setYBodyRot(yaw);
    }

    public boolean isSugarRushing() {
        return entityData.get(SUGAR) > 0;
    }

    static boolean takeSugar(Player p) {
        if (p.getAbilities().instabuild) return true;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(Items.SUGAR)) { s.shrink(1); return true; }
        }
        return false;
    }

    // ---- no jumping: it steps up one block, anything taller it climbs; it clings to walls and ceilings without tiring ----

    @Override
    public boolean canJump() {
        return false;
    }

    private boolean climbs(Player rider) {
        return !isLow() && !(rider.isLocalPlayer() && localDigHeld);
    }

    @Override
    protected void tickRidden(Player rider, Vec3 input) {
        super.tickRidden(rider, input);
        if (isHoming()) { // steer along the pheromone trail
            BlockPos w = waypoint();
            float yaw = (float) (Math.toDegrees(Math.atan2(w.getZ() + 0.5 - getZ(), w.getX() + 0.5 - getX())) - 90);
            setYRot(yaw);
            yRotO = yaw;
            setYBodyRot(yaw);
            setYHeadRot(yaw);
        }
        reachingUp = false;
        if (inFlight()) return;
        if (isOnCeiling()) { // upside down, pressed against the roof, walking at ground speed; Z (low pose) lets go
            boolean roof = !level().noCollision(this, getBoundingBox().move(0, 0.25, 0));
            Vec3 back = Vec3.directionFromRotation(0, getYRot()).scale(-0.6);
            if (!roof && !isLow() && !level().noCollision(this, getBoundingBox().move(back.x, 0.6, back.z))) {
                // past the edge of the overhang: swing round onto its side face, facing it, and carry on climbing up
                Vec3 toWall = back.normalize();
                for (double d = 0; d <= 0.6; d += 0.05) // flush against the face first, so climbing does not slip back under
                    if (!level().noCollision(this, getBoundingBox().move(toWall.x * d, 0.6, toWall.z * d))) {
                        setPos(position().add(toWall.scale(Math.max(0, d - 0.05))));
                        break;
                    }
                setCeiling(false, rider);
                turnAround(rider);
                setDeltaMovement(0, 0.22, 0);
                return;
            }
            if (!roof || isLow()) {
                setCeiling(false, rider);
            } else {
                Vec3 v = getDeltaMovement();
                setDeltaMovement(v.x, 0.12, v.z);
                setOnGround(true);
                resetFallDistance();
                return;
            }
        }
        if (verticalCollision && !verticalCollisionBelow && horizontalCollision && rider.zza > 0 && climbs(rider) && AntsConfig.ceilingWalking) {
            setCeiling(true, rider); // the wall ends in a roof: carry on over it
            return;
        }
        Vec3 ahead = Vec3.directionFromRotation(0, getYRot()).scale(0.15);
        boolean faceHere = !level().noCollision(this, getBoundingBox().move(ahead));
        boolean faceAbove = !onGround() && !level().noCollision(this, getBoundingBox().move(ahead.x * 2.5, 0.8, ahead.z * 2.5));
        boolean wall = horizontalCollision || !onGround() && faceHere || faceAbove;
        reachingUp = faceAbove && !horizontalCollision && !faceHere && climbs(rider); // a face starting just above: rise straight up to it
        if (wall && climbs(rider) && (!onGround() || rider.zza > 0 || isHoming())) {
            Vec3 v = getDeltaMovement(); // forward climbs, nothing held clings, back slides down
            double up = rider.zza > 0 || isHoming() ? 0.22 : rider.zza < 0 ? -0.15 : 0;
            setDeltaMovement(v.x, up, v.z);
            resetFallDistance();
        }
    }

    // ---- digger: forward in low pose digs 1x1 at diamond-pickaxe speed; Steel Mandibles standing dig 3x3, much faster ----

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (isBridge()) {
            tickBridge();
            return;
        }
        tickTrail();
        int sugar = entityData.get(SUGAR);
        if (sugar > 0) entityData.set(SUGAR, sugar - 1);
        if (getControllingPassenger() instanceof ServerPlayer rider) tickDigging(rider);
        else {
            if (isOnCeiling()) entityData.set(CEILING, false); // nobody steering: it lets go
            digHeld = false;
            stopDigging();
        }
    }

    /** The winged ant does not dig. */
    protected boolean canDig() {
        return true;
    }

    /** The winged ant in the air: no climbing or ceiling logic. */
    protected boolean inFlight() {
        return false;
    }

    private void tickDigging(ServerPlayer rider) {
        if (!canDig() || !digHeld || !rider.mayBuild() || !isLow() && !hasSteel()) {
            stopDigging();
            return;
        }
        // any direction: the block the rider looks at (when the ant can reach it), else the next block along the look
        Vec3 eye = rider.getEyePosition(), look = rider.getLookAngle();
        BlockHitResult hit = level().clip(new ClipContext(eye, eye.add(look.scale(5)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, rider));
        BlockPos front;
        Direction.Axis axis;
        if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().getCenter().distanceTo(getBoundingBox().getCenter()) < 2.6) {
            front = hit.getBlockPos();
            axis = hit.getDirection().getAxis();
        } else {
            Direction d = Direction.getApproximateNearest(look);
            front = BlockPos.containing(getBoundingBox().getCenter()).relative(d);
            axis = d.getAxis();
        }
        List<BlockPos> face = new ArrayList<>();
        if (isLow()) face.add(front);
        else if (axis == Direction.Axis.Y) { // straight down or up: a 3x3 shaft
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) face.add(front.offset(a, 0, b));
        } else { // sideways: 3 wide, 3 tall from the ant's feet (room for the rider), or centred when aiming higher or lower
            Direction across = Direction.get(Direction.AxisDirection.POSITIVE, axis == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
            int bottom = front.getY() == blockPosition().getY() ? 0 : -1;
            for (int side = -1; side <= 1; side++) for (int up = bottom; up <= bottom + 2; up++) face.add(front.relative(across, side).above(up));
        }
        face.removeIf(pos -> !diggable(rider, pos));
        if (face.isEmpty()) {
            stopDigging();
            return;
        }
        if (!front.equals(digPos)) {
            stopDigging();
            digPos = front;
        }
        float hardest = 0;
        for (BlockPos pos : face) hardest = Math.max(hardest, level().getBlockState(pos).getDestroySpeed(level(), pos));
        digProgress += hardest <= 0 ? 1 : digSpeed() / hardest / 30F;
        if (digProgress < 1) {
            level().destroyBlockProgress(getId(), front, (int) (digProgress * 10) - 1);
            return;
        }
        ItemStack tool = digTool();
        for (BlockPos pos : face) dig(rider, pos, tool);
        stopDigging();
    }

    private void stopDigging() {
        if (digPos != null) level().destroyBlockProgress(getId(), digPos, -1);
        digPos = null;
        digProgress = 0;
    }

    private boolean diggable(ServerPlayer rider, BlockPos pos) {
        BlockState state = level().getBlockState(pos);
        return !state.isAir() && state.getFluidState().isEmpty() && !state.hasBlockEntity() && state.getDestroySpeed(level(), pos) >= 0
                && (state.is(BlockTags.MINEABLE_WITH_PICKAXE) || state.is(BlockTags.MINEABLE_WITH_SHOVEL)) && level().mayInteract(rider, pos);
    }

    /** Diamond pickaxe speed (8); Steel Mandibles 40, plus Efficiency like a real tool. */
    private float digSpeed() {
        if (!hasSteel()) return 8;
        var efficiency = level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY);
        int lvl = EnchantmentHelper.getItemEnchantmentLevel(efficiency, getMainHandItem());
        return 40 + (lvl > 0 ? lvl * lvl + 1 : 0);
    }

    /** A diamond pickaxe carrying the mandibles' enchantments, minus Silk Touch (the crushing always smelts). */
    private ItemStack digTool() {
        ItemStack tool = new ItemStack(Items.DIAMOND_PICKAXE);
        if (hasSteel()) {
            tool.set(DataComponents.ENCHANTMENTS, getMainHandItem().getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY));
            EnchantmentHelper.updateEnchantments(tool, e -> e.removeIf(h -> h.is(Enchantments.SILK_TOUCH)));
        }
        return tool;
    }

    private void dig(ServerPlayer rider, BlockPos pos, ItemStack tool) {
        ServerLevel level = (ServerLevel) level();
        BlockState state = level.getBlockState(pos);
        List<ItemStack> drops = Block.getDrops(state, level, pos, null, rider, tool);
        state.spawnAfterBreak(level, pos, tool, true); // ore experience
        level.destroyBlock(pos, false, this);
        for (ItemStack drop : drops) {
            Item smelted = CRUSH_SMELT.get(drop.getItem());
            store(smelted == null ? drop : new ItemStack(smelted, drop.getCount()));
        }
        if (hasSteel()) getMainHandItem().hurtAndBreak(1, level, rider, item -> {});
    }

    /** Into the ant's chest if it has one, otherwise on the ground. */
    private void store(ItemStack stack) {
        if (hasChest() && inventory.getContainerSize() < getInventorySize()) createInventory(); // chest set without the usual interaction
        if (hasChest()) {
            for (int i = INV_BASE_COUNT; i < inventory.getContainerSize() && !stack.isEmpty(); i++) {
                ItemStack slot = inventory.getItem(i);
                if (ItemStack.isSameItemSameComponents(slot, stack)) {
                    int n = Math.min(stack.getCount(), slot.getMaxStackSize() - slot.getCount());
                    slot.grow(n);
                    stack.shrink(n);
                }
            }
            for (int i = INV_BASE_COUNT; i < inventory.getContainerSize() && !stack.isEmpty(); i++) {
                if (inventory.getItem(i).isEmpty()) {
                    inventory.setItem(i, stack.copy());
                    stack.setCount(0);
                }
            }
        }
        if (!stack.isEmpty()) Block.popResource(level(), blockPosition(), stack);
    }

    // ---- mandibles: grab the mob or block you look at, press again to put it down where you look ----

    public boolean isCarrying() {
        return !entityData.get(CARGO_MOB).isEmpty() || entityData.get(CARGO_BLOCK).isPresent();
    }

    /** The mandibles' safety rules (no players, bosses, player-ridden mobs, ants already carrying). */
    public boolean canCarry(Entity e) {
        return AntCargo.canGrab(this, e);
    }

    public Optional<BlockState> cargoBlock() {
        return entityData.get(CARGO_BLOCK);
    }

    public CompoundTag cargoMob() {
        return entityData.get(CARGO_MOB);
    }

    private HitResult aim(ServerPlayer rider) {
        Vec3 eye = rider.getEyePosition();
        Vec3 end = eye.add(rider.getLookAngle().scale(5));
        BlockHitResult block = level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, rider));
        EntityHitResult mob = ProjectileUtil.getEntityHitResult(level(), rider, eye, block.getType() == HitResult.Type.MISS ? end : block.getLocation(),
                rider.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1), e -> AntCargo.canGrab(this, e), 0.3F);
        return mob != null ? mob : block;
    }

    private void grab(ServerPlayer rider) {
        ServerLevel level = (ServerLevel) level();
        HitResult hit = aim(rider);
        if (hit instanceof EntityHitResult eh) {
            CompoundTag tag = AntCargo.takeMob(eh.getEntity());
            if (tag != null) entityData.set(CARGO_MOB, tag);
        } else if (hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK && AntCargo.canGrab(level, rider, bh.getBlockPos())) {
            cargoBlocks = AntCargo.takeBlocks(level, bh.getBlockPos());
            cargoFacing = Direction.fromYRot(getYRot());
            entityData.set(CARGO_BLOCK, Optional.of(AntCargo.state(level, cargoBlocks.getCompound(0))));
        } else {
            rider.displayClientMessage(Component.translatable("msg.powerkeys_ants.nothing_to_grab"), true);
            return;
        }
        playSound(SoundEvents.ARMOR_EQUIP_CHAIN.value(), 1, 0.7F);
    }

    private void putDown(ServerPlayer rider) {
        ServerLevel level = (ServerLevel) level();
        HitResult hit = aim(rider);
        BlockPos at = hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK
                ? bh.getBlockPos().relative(bh.getDirection()) : blockPosition().relative(Direction.fromYRot(getYRot()), 2);
        boolean done;
        if (!cargoMob().isEmpty()) {
            done = AntCargo.releaseMob(level, cargoMob(), Vec3.atBottomCenterOf(at), getYRot() + 180);
            if (done) entityData.set(CARGO_MOB, new CompoundTag());
        } else {
            done = AntCargo.placeBlocks(level, rider, cargoBlocks, at, AntCargo.turn(cargoFacing, Direction.fromYRot(getYRot())));
            if (done) clearCargoBlocks();
        }
        if (done) playSound(SoundEvents.ARMOR_EQUIP_CHAIN.value(), 1, 1.2F);
        else {
            playSound(SoundEvents.VILLAGER_NO, 1, 1);
            rider.displayClientMessage(Component.translatable("msg.powerkeys_ants.no_room_place"), true);
        }
    }

    private void clearCargoBlocks() {
        cargoBlocks = new ListTag();
        entityData.set(CARGO_BLOCK, Optional.empty());
    }

    /** Dying ant: the mob walks away alive, blocks are set down where it fell (or drop with their contents). */
    @Override
    protected void dropEquipment(ServerLevel level) {
        super.dropEquipment(level);
        if (!cargoMob().isEmpty() && AntCargo.releaseMob(level, cargoMob(), position(), getYRot())) entityData.set(CARGO_MOB, new CompoundTag());
        if (!cargoBlocks.isEmpty()) {
            if (!AntCargo.placeBlocks(level, null, cargoBlocks, blockPosition(), Rotation.NONE)) AntCargo.dropBlocks(level, cargoBlocks, blockPosition());
            clearCargoBlocks();
        }
    }

    // ---- caravan, pheromone trail home, living bridge ----

    @Override
    protected void registerGoals() {
        super.registerGoals();
        goalSelector.addGoal(2, new CaravanGoal(this));
    }

    /** In {@code owner}'s caravan: tamed by them, standing, free, not on a trip home. */
    boolean inCaravanOf(Player owner) {
        return isTamed() && owner.getUUID().equals(getOwnerUUID()) && !isSitting() && !isVehicle() && !isHoming() && !isBridge() && !isLeashed();
    }

    public boolean isHoming() {
        return entityData.get(HOMING);
    }

    public BlockPos waypoint() {
        return entityData.get(WAYPOINT);
    }

    private void setHome(Player who) {
        home = blockPosition();
        trail.clear();
        if (who != null) who.displayClientMessage(Component.translatable("msg.powerkeys_ants.home_set"), true);
    }

    private void stopHoming(Player who, String msg) {
        entityData.set(HOMING, false);
        getNavigation().stop();
        if (who != null) who.displayClientMessage(Component.translatable(msg), true);
    }

    private void tickTrail() {
        if (isHoming()) {
            BlockPos target = trail.isEmpty() ? home : trail.peekLast();
            if (target == null) { stopHoming(null, ""); return; }
            if (Vec3.atBottomCenterOf(target).distanceToSqr(position().x, target.getY(), position().z) < 1.5 * 1.5) {
                if (trail.isEmpty()) {
                    stopHoming(getControllingPassenger() instanceof Player p ? p : null, "msg.powerkeys_ants.home_arrived");
                    return;
                }
                trail.pollLast();
                return;
            }
            if (!target.equals(waypoint())) entityData.set(WAYPOINT, target);
            if (getControllingPassenger() == null && (tickCount % 20 == 0 || getNavigation().isDone()))
                getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.4);
            return;
        }
        if (home == null || !onGround()) return;
        BlockPos here = blockPosition();
        if (!trail.isEmpty() && trail.peekLast().distSqr(here) < 2 * 2) return;
        // walking back over an old stretch erases the loop, so the way home stays the shortest one we know
        var it = trail.descendingIterator();
        int drop = 0;
        while (it.hasNext()) {
            drop++;
            if (it.next().distSqr(here) < 2 * 2) {
                for (int i = 0; i < drop; i++) trail.pollLast();
                break;
            }
        }
        trail.addLast(here);
        if (trail.size() > TRAIL_MAX) trail.pollFirst(); // past the oldest point it heads straight for the den
    }

    /** Rider's client: while going home the ant walks itself toward the synced waypoint. */
    @Override
    protected Vec3 getRiddenInput(Player rider, Vec3 input) {
        if (reachingUp) return Vec3.ZERO; // straight up, not back under the overhang
        return isHoming() ? new Vec3(0, 0, 1) : super.getRiddenInput(rider, input);
    }

    public boolean isBridge() {
        return entityData.get(BRIDGE);
    }

    /** Ants lie across the gap ahead (up to 12 blocks) on invisible barriers; everything melts away after 20 s. */
    private void buildBridge(ServerPlayer rider) {
        ServerLevel level = (ServerLevel) level();
        Direction f = Direction.fromYRot(getYRot());
        BlockPos base = blockPosition().below();
        int start = 1; // the gap may begin a few blocks ahead: no need to stand right on the edge
        while (start <= 5 && level.getBlockState(base.relative(f, start)).isFaceSturdy(level, base.relative(f, start), Direction.UP)) start++;
        if (!level.getEntitiesOfClass(GiantAnt.class, new AABB(base.relative(f, start)).inflate(BRIDGE_MAX + 4), GiantAnt::isBridge).isEmpty()) {
            rider.displayClientMessage(Component.translatable("msg.powerkeys_ants.bridge_exists"), true);
            playSound(SoundEvents.VILLAGER_NO, 0.6F, 1.4F);
            return;
        }
        List<BlockPos> gap = new ArrayList<>();
        boolean landed = false;
        for (int i = start; i <= start + BRIDGE_MAX && !landed; i++) {
            BlockPos p = base.relative(f, i);
            if (level.getBlockState(p).isFaceSturdy(level, p, Direction.UP)) landed = true;
            else if (level.getBlockState(p).isAir() && level.mayInteract(rider, p)) gap.add(p);
            else break;
        }
        if (!landed || gap.isEmpty()) {
            rider.displayClientMessage(Component.translatable("msg.powerkeys_ants.no_gap"), true);
            playSound(SoundEvents.VILLAGER_NO, 0.6F, 1.4F);
            return;
        }
        for (int i = 0; i < gap.size(); i++) {
            GiantAnt b = AntsMod.GIANT_ANT.create(level, EntitySpawnReason.MOB_SUMMONED);
            if (b == null) continue;
            b.makeBridge(gap.get(i), f.toYRot() + 90 + (random.nextFloat() - 0.5F) * 24, emergeSpot(level, f), i * 4);
            b.bridgeIndex = i;
            b.bridgeCount = gap.size();
            level.addFreshEntity(b);
        }
        playSound(SoundEvents.SILVERFISH_AMBIENT, 1.5F, 0.5F);
        rider.displayClientMessage(Component.translatable("msg.powerkeys_ants.bridge_built"), true);
    }

    /** A spot of open ground near the rider, on this side of the gap, where an ant can dig its way up. */
    private Vec3 emergeSpot(ServerLevel level, Direction toGap) {
        for (int tries = 0; tries < 20; tries++) {
            BlockPos p = blockPosition().relative(toGap, -1 - random.nextInt(4)).relative(toGap.getClockWise(), random.nextInt(9) - 4);
            for (int dy = 2; dy >= -2; dy--) {
                BlockPos at = p.above(dy);
                if (level.getBlockState(at).isAir() && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP))
                    return Vec3.atBottomCenterOf(at);
            }
        }
        return position();
    }

    private static final int RISE_TICKS = 20;
    private static final double BRIDGE_WALK = 0.25, BURIED = 1.1;

    private void makeBridge(BlockPos barrier, float yaw, Vec3 from, int delay) {
        bridgeBarrier = barrier;
        bridgeYaw = yaw;
        bridgeFrom = from;
        bridgeOrigin = from;
        bridgeDelay = delay;
        bridgeLife = BRIDGE_TICKS;
        entityData.set(BRIDGE, true);
        setLow(true);
        setNoAi(true);
        setNoGravity(true);
        setInvulnerable(true);
        setSilent(true);
        setInvisible(true); // still underground
        noPhysics = true;
        moveTo(from.x, from.y - BURIED, from.z, yaw, 0);
    }

    private Vec3 bridgeSlot() {
        return new Vec3(bridgeBarrier.getX() + 0.5, bridgeBarrier.getY() + 0.3, bridgeBarrier.getZ() + 0.5); // back flush with the walking surface
    }

    /** Comes up out of the ground (dust and digging sounds), walks to its place over the gap, lies down, melts away. */
    private void tickBridge() {
        noPhysics = true;
        ServerLevel level = (ServerLevel) level();
        if (bridgeFrom != null) {
            int t = ++bridgeAge - bridgeDelay;
            if (t <= 0) return;
            if (t <= RISE_TICKS) {
                setInvisible(false);
                setPos(bridgeFrom.x, bridgeFrom.y - BURIED * (1 - (double) t / RISE_TICKS), bridgeFrom.z);
                BlockState ground = level.getBlockState(BlockPos.containing(bridgeFrom).below());
                if (t % 2 == 0) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), bridgeFrom.x, bridgeFrom.y + 0.1, bridgeFrom.z, 8, 0.4, 0.05, 0.4, 0.1);
                if (t % 6 == 1) level.playSound(null, bridgeFrom.x, bridgeFrom.y, bridgeFrom.z, ground.getSoundType().getHitSound(), SoundSource.NEUTRAL, 0.8F, 0.8F);
                return;
            }
            Vec3 slot = bridgeSlot(), to = slot.subtract(position());
            if (to.length() > BRIDGE_WALK) {
                Vec3 step = to.normalize().scale(BRIDGE_WALK);
                float yaw = (float) Math.toDegrees(Math.atan2(step.z, step.x)) - 90;
                setPos(getX() + step.x, getY() + step.y, getZ() + step.z);
                setYRot(yaw);
                setYBodyRot(yaw);
                setYHeadRot(yaw);
                return;
            }
            bridgeFrom = null; // in place: lie across the gap and hold up the rider
            setPos(slot.x, slot.y, slot.z);
            setYRot(bridgeYaw);
            setYBodyRot(bridgeYaw);
            setYHeadRot(bridgeYaw);
            if (level.getBlockState(bridgeBarrier).isAir()) level.setBlock(bridgeBarrier, Blocks.BARRIER.defaultBlockState(), Block.UPDATE_ALL);
            return;
        }
        if (--bridgeLife > 0) return;
        // the bridge ends: from the far end back, each ant gets up, walks home over the others and digs itself in
        int t = -bridgeLife - (bridgeCount - 1 - bridgeIndex) * 6;
        if (t < 0) return;
        if (t == 0) {
            if (level.getBlockState(bridgeBarrier).is(Blocks.BARRIER)) level.removeBlock(bridgeBarrier, false);
            if (bridgeOrigin == null) bridgeOrigin = position();
        }
        Vec3 to = bridgeOrigin.subtract(position());
        if (to.horizontalDistance() > BRIDGE_WALK) {
            Vec3 step = new Vec3(to.x, to.y > 0 ? Math.min(to.y, 0.1) : 0, to.z).normalize().scale(BRIDGE_WALK);
            float yaw = (float) Math.toDegrees(Math.atan2(step.z, step.x)) - 90;
            setPos(getX() + step.x, getY() + step.y, getZ() + step.z);
            setYRot(yaw);
            setYBodyRot(yaw);
            setYHeadRot(yaw);
            return;
        }
        double sunk = bridgeOrigin.y - getY();
        if (sunk < BURIED) { // the rise, backwards
            setPos(bridgeOrigin.x, getY() - BURIED / RISE_TICKS, bridgeOrigin.z);
            BlockState ground = level.getBlockState(BlockPos.containing(bridgeOrigin).below());
            if (tickCount % 2 == 0) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), bridgeOrigin.x, bridgeOrigin.y + 0.1, bridgeOrigin.z, 8, 0.4, 0.05, 0.4, 0.1);
            if (tickCount % 6 == 0) level.playSound(null, bridgeOrigin.x, bridgeOrigin.y, bridgeOrigin.z, ground.getSoundType().getHitSound(), SoundSource.NEUTRAL, 0.8F, 0.8F);
            return;
        }
        discard();
    }

    @Override
    public boolean isPushable() {
        return !isBridge() && super.isPushable();
    }

    // ---- formic acid: every bite of the ant (PowerKeys mount attack, or its own) withers for 1.5 s ----

    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        boolean hit = super.doHurtTarget(level, target);
        if (hit && target instanceof LivingEntity victim) {
            victim.addEffect(new MobEffectInstance(MobEffects.WITHER, 30, 0), this);
            level.sendParticles(ParticleTypes.SNEEZE, victim.getX(), victim.getY(0.5), victim.getZ(), 12, 0.3, 0.3, 0.3, 0.02);
        }
        return hit;
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (isBridge()) return InteractionResult.PASS;
        ItemStack held = player.getItemInHand(hand);
        if (isTamed() && !isVehicle() && player.getUUID().equals(getOwnerUUID())) {
            if (held.is(Items.SUGAR) && !player.isSecondaryUseActive()) { // sugar by hand marks the den: where it goes home to
                if (!level().isClientSide) {
                    setHome(player);
                    heal(1);
                    if (!player.getAbilities().instabuild) held.shrink(1);
                    playSound(SoundEvents.HORSE_EAT, 1, 1.4F);
                    ((ServerLevel) level()).sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 0.8, getZ(), 8, 0.5, 0.3, 0.5, 0);
                }
                return InteractionResult.SUCCESS;
            }
            if (held.is(AntsMod.STEEL_MANDIBLES)) {
                if (!level().isClientSide) {
                    ItemStack old = getMainHandItem();
                    setItemSlot(EquipmentSlot.MAINHAND, player.getAbilities().instabuild ? held.copyWithCount(1) : held.split(1));
                    if (!old.isEmpty()) player.getInventory().placeItemBackInInventory(old);
                    playSound(SoundEvents.ARMOR_EQUIP_NETHERITE.value(), 1, 1);
                }
                return InteractionResult.SUCCESS;
            }
            if (held.is(Items.SHEARS) && hasSteel()) {
                if (!level().isClientSide) {
                    player.getInventory().placeItemBackInInventory(getMainHandItem());
                    setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                    playSound(SoundEvents.SHEEP_SHEAR, 1, 0.8F);
                }
                return InteractionResult.SUCCESS;
            }
        }
        if (isTamed() && !isBaby() && !isVehicle() && player.isSecondaryUseActive() && player.getItemInHand(hand).isEmpty()
                && player.getUUID().equals(getOwnerUUID())) {
            if (!level().isClientSide) setSitting(!isSitting());
            return InteractionResult.SUCCESS;
        }
        return super.mobInteract(player, hand);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Sitting", isSitting());
        tag.putBoolean("Low", isLow());
        if (!cargoMob().isEmpty()) tag.put("CargoMob", cargoMob());
        if (home != null) tag.putLong("Home", home.asLong());
        tag.putLongArray("Trail", trail.stream().mapToLong(BlockPos::asLong).toArray());
        tag.putBoolean("Homing", isHoming());
        if (isBridge()) {
            tag.putInt("BridgeLife", bridgeLife);
            tag.putLong("BridgeBarrier", bridgeBarrier.asLong());
            tag.putFloat("BridgeYaw", bridgeYaw);
            tag.putInt("BridgeIndex", bridgeIndex);
            tag.putInt("BridgeCount", bridgeCount);
            if (bridgeOrigin != null) {
                tag.putDouble("BridgeOriginX", bridgeOrigin.x);
                tag.putDouble("BridgeOriginY", bridgeOrigin.y);
                tag.putDouble("BridgeOriginZ", bridgeOrigin.z);
            }
            if (bridgeFrom != null) {
                tag.putInt("BridgeAge", bridgeAge);
                tag.putInt("BridgeDelay", bridgeDelay);
                tag.putDouble("BridgeFromX", bridgeFrom.x);
                tag.putDouble("BridgeFromY", bridgeFrom.y);
                tag.putDouble("BridgeFromZ", bridgeFrom.z);
            }
        }
        if (!cargoBlocks.isEmpty()) {
            tag.put("CargoBlocks", cargoBlocks);
            tag.putInt("CargoFacing", cargoFacing.get2DDataValue());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setSitting(tag.getBoolean("Sitting"));
        setLow(tag.getBoolean("Low"));
        entityData.set(CARGO_MOB, tag.getCompound("CargoMob"));
        home = tag.contains("Home") ? BlockPos.of(tag.getLong("Home")) : null;
        trail.clear();
        for (long l : tag.getLongArray("Trail")) trail.addLast(BlockPos.of(l));
        entityData.set(HOMING, tag.getBoolean("Homing") && home != null);
        if (tag.contains("BridgeLife")) {
            bridgeLife = tag.getInt("BridgeLife");
            bridgeBarrier = BlockPos.of(tag.getLong("BridgeBarrier"));
            bridgeYaw = tag.getFloat("BridgeYaw");
            bridgeIndex = tag.getInt("BridgeIndex");
            bridgeCount = Math.max(1, tag.getInt("BridgeCount"));
            if (tag.contains("BridgeOriginX"))
                bridgeOrigin = new Vec3(tag.getDouble("BridgeOriginX"), tag.getDouble("BridgeOriginY"), tag.getDouble("BridgeOriginZ"));
            if (tag.contains("BridgeFromX")) {
                bridgeAge = tag.getInt("BridgeAge");
                bridgeDelay = tag.getInt("BridgeDelay");
                bridgeFrom = new Vec3(tag.getDouble("BridgeFromX"), tag.getDouble("BridgeFromY"), tag.getDouble("BridgeFromZ"));
            }
            entityData.set(BRIDGE, true);
            noPhysics = true;
        }
        cargoBlocks = tag.getList("CargoBlocks", Tag.TAG_COMPOUND);
        cargoFacing = Direction.from2DDataValue(tag.getInt("CargoFacing"));
        if (!cargoBlocks.isEmpty() && level() instanceof ServerLevel sl) entityData.set(CARGO_BLOCK, Optional.of(AntCargo.state(sl, cargoBlocks.getCompound(0))));
    }

    // ---- food: sugar and apple (horse code), melon slice and glistering melon (ours) ----

    @Override
    public boolean isFood(ItemStack stack) {
        return stack.is(Items.SUGAR) || stack.is(Items.APPLE) || stack.is(Items.MELON_SLICE) || stack.is(Items.GLISTERING_MELON_SLICE);
    }

    @Override
    protected boolean handleEating(Player player, ItemStack stack) {
        boolean melon = stack.is(Items.MELON_SLICE), glistering = stack.is(Items.GLISTERING_MELON_SLICE);
        if (!melon && !glistering) return super.handleEating(player, stack);
        boolean used = false;
        if (getHealth() < getMaxHealth()) { heal(glistering ? 6 : 2); used = true; }
        if (!isTamed() && getTemper() < getMaxTemper()) { modifyTemper(glistering ? 10 : 3); used = true; }
        if (glistering && isTamed() && getAge() == 0 && canFallInLove()) { setInLove(player); used = true; }
        if (used) {
            gameEvent(GameEvent.EAT);
            playSound(SoundEvents.HORSE_EAT, 1, 1.3F);
        }
        return used;
    }

    @Override
    public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
        return ((EntityType<? extends GiantAnt>) getType()).create(level, EntitySpawnReason.BREEDING); // winged parents, winged young
    }

    // ---- chitin and armor: less fall damage by armor material, 20% less melee damage (plus the armor's own points) ----

    @Override
    public boolean canUseSlot(EquipmentSlot slot) {
        return slot == EquipmentSlot.BODY ? isAlive() && !isBaby() && isTamed() : super.canUseSlot(slot);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        ItemStack armor = getBodyArmorItem();
        float kept = armor.is(Items.DIAMOND_HORSE_ARMOR) ? 0.25F
                : armor.is(Items.IRON_HORSE_ARMOR) || armor.is(Items.GOLDEN_HORSE_ARMOR) ? 0.4F
                : armor.is(Items.LEATHER_HORSE_ARMOR) ? 0.55F : 0.7F;
        return super.causeFallDamage(distance, multiplier * kept, source);
    }

    /** The rider's own crosshair goes through the ant (no hitting your own mount in first person). */
    @Override
    public boolean isPickable() {
        return !isBridge() && super.isPickable() && !(level().isClientSide && hasPassenger(e -> e instanceof Player p && p.isLocalPlayer()));
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.getEntity() != null && source.getEntity() == getControllingPassenger() && source.getDirectEntity() == source.getEntity()) return false;
        boolean melee = source.getEntity() instanceof LivingEntity && source.getDirectEntity() == source.getEntity()
                && !source.is(DamageTypeTags.IS_PROJECTILE) && !source.is(DamageTypeTags.IS_EXPLOSION);
        return super.hurtServer(level, source, melee ? amount * 0.8F : amount);
    }

    // ---- sounds ----

    @Override
    protected SoundEvent getAmbientSound() { return SoundEvents.SILVERFISH_AMBIENT; }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.SPIDER_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.SPIDER_DEATH; }

    @Override
    protected SoundEvent getAngrySound() { return SoundEvents.SPIDER_AMBIENT; }

    @Override
    protected SoundEvent getEatingSound() { return SoundEvents.HORSE_EAT; }

    @Override
    public float getVoicePitch() { return 0.6F + random.nextFloat() * 0.2F; }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.SPIDER_STEP, 0.15F, 1.2F);
    }

    @Override
    protected void playJumpSound() {
        playSound(SoundEvents.SPIDER_STEP, 0.4F, 0.8F);
    }
}
