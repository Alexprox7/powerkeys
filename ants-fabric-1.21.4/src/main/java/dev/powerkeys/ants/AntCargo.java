package dev.powerkeys.ants;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Clearable;
import net.minecraft.world.ContainerHelper;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/**
 * What a giant ant holds in its mandibles: one whole mob (saved like a chunk saves it: inventory, armor, trades, name,
 * effects) or one whole block with its contents, double chests, doors and beds included. Our own logic, so Carry On's
 * blacklists do not apply; only the safety rules below.
 */
final class AntCargo {
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE; // no neighbour reactions mid-move

    private AntCargo() {}

    /** Mobs the mandibles may take: never players, bosses, anything a player rides, or another ant already carrying. */
    static boolean canGrab(GiantAnt ant, Entity e) {
        return e instanceof LivingEntity && !(e instanceof Player) && !(e instanceof EnderDragon) && !(e instanceof WitherBoss)
                && e != ant && !ant.hasPassenger(e) && e.isAlive() && !e.hasPassenger(p -> p instanceof Player)
                && !(e instanceof GiantAnt other && other.isCarrying());
    }

    static CompoundTag takeMob(Entity e) {
        e.ejectPassengers();
        e.stopRiding();
        CompoundTag tag = new CompoundTag();
        if (!e.save(tag)) return null;
        e.discard();
        return tag;
    }

    /** Puts a carried mob back alive at {@code at}; false if it cannot be rebuilt (then the ant keeps it). */
    static boolean releaseMob(ServerLevel level, CompoundTag tag, Vec3 at, float yRot) {
        Optional<Entity> made = EntityType.create(tag, level, EntitySpawnReason.LOAD);
        if (made.isEmpty()) return false;
        Entity e = made.get();
        e.moveTo(at.x, at.y, at.z, yRot, 0);
        e.setDeltaMovement(Vec3.ZERO);
        return level.addFreshEntity(e);
    }

    /** Every block that moves together with the one at {@code pos}: both chest halves, both door/plant halves, both bed parts. */
    static List<BlockPos> parts(net.minecraft.world.level.BlockGetter level, BlockState state, BlockPos pos) {
        List<BlockPos> parts = new ArrayList<>(List.of(pos));
        BlockPos other = null;
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            other = pos.relative(ChestBlock.getConnectedDirection(state));
        } else if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            other = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
        } else if (state.getBlock() instanceof BedBlock) {
            other = pos.relative(BedBlock.getConnectedDirection(state));
        }
        if (other != null && level.getBlockState(other).is(state.getBlock())) parts.add(other); // a half without its partner moves alone
        return parts;
    }

    static boolean canGrab(ServerLevel level, ServerPlayer rider, BlockPos pos) {
        for (BlockPos p : parts(level, level.getBlockState(pos), pos)) {
            BlockState s = level.getBlockState(p);
            if (s.isAir() || s.getDestroySpeed(level, p) < 0 || !level.mayInteract(rider, p) || s.is(Blocks.MOVING_PISTON)) return false;
        }
        return rider.mayBuild();
    }

    /** Lifts the block (and its other halves) with contents; returns the saved list. Contents never spill. */
    static ListTag takeBlocks(ServerLevel level, BlockPos pos) {
        ListTag list = new ListTag();
        List<BlockPos> parts = parts(level, level.getBlockState(pos), pos);
        for (BlockPos p : parts) {
            CompoundTag t = new CompoundTag();
            BlockState s = level.getBlockState(p);
            t.put("State", NbtUtils.writeBlockState(s));
            t.putIntArray("Off", new int[] {p.getX() - pos.getX(), p.getY() - pos.getY(), p.getZ() - pos.getZ()});
            BlockEntity be = level.getBlockEntity(p);
            if (be != null) {
                t.put("BE", be.saveWithoutMetadata(level.registryAccess()));
                Clearable.tryClear(be); // emptied before removal, so the chest cannot drop what we keep
            }
            list.add(t);
        }
        for (BlockPos p : parts) level.setBlock(p, s(level, p).getFluidState().createLegacyBlock(), QUIET);
        for (BlockPos p : parts) level.updateNeighborsAt(p, Blocks.AIR);
        return list;
    }

    private static BlockState s(ServerLevel level, BlockPos p) {
        return level.getBlockState(p);
    }

    static BlockState state(ServerLevel level, CompoundTag part) {
        return NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), part.getCompound("State"));
    }

    /** Rotation that turns something picked up facing {@code from} so it keeps its look relative to the ant now facing {@code to}. */
    static Rotation turn(Direction from, Direction to) {
        return Rotation.values()[(to.get2DDataValue() - from.get2DDataValue() + 4) % 4];
    }

    /** Places the carried blocks at {@code at}, all or nothing. */
    static boolean placeBlocks(ServerLevel level, ServerPlayer rider, ListTag list, BlockPos at, Rotation rot) {
        List<BlockPos> targets = new ArrayList<>();
        for (Tag t : list) {
            int[] o = ((CompoundTag) t).getIntArray("Off");
            BlockPos p = at.offset(new BlockPos(o[0], o[1], o[2]).rotate(rot));
            BlockState here = level.getBlockState(p);
            if (!here.canBeReplaced() || rider != null && !level.mayInteract(rider, p)) return false;
            targets.add(p);
        }
        for (int i = 0; i < list.size(); i++) {
            CompoundTag part = list.getCompound(i);
            level.setBlock(targets.get(i), state(level, part).rotate(rot), QUIET);
        }
        for (int i = 0; i < list.size(); i++) {
            CompoundTag part = list.getCompound(i);
            BlockEntity be = level.getBlockEntity(targets.get(i));
            if (be != null && part.contains("BE")) {
                be.loadWithComponents(part.getCompound("BE"), level.registryAccess());
                be.setChanged();
            }
        }
        for (BlockPos p : targets) level.updateNeighborsAt(p, level.getBlockState(p).getBlock());
        return true;
    }

    /** Last resort when nothing can be placed (the ant died somewhere cramped): the blocks and their contents drop. */
    static void dropBlocks(ServerLevel level, ListTag list, BlockPos at) {
        for (Tag t : list) {
            CompoundTag part = (CompoundTag) t;
            BlockState s = state(level, part);
            if (s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && s.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER
                    || s.getBlock() instanceof BedBlock && s.getValue(BedBlock.PART) == BedPart.HEAD) continue; // one item per door / bed
            Block.popResource(level, at, new ItemStack(s.getBlock()));
            if (part.contains("BE")) {
                NonNullList<ItemStack> items = NonNullList.withSize(54, ItemStack.EMPTY);
                ContainerHelper.loadAllItems(part.getCompound("BE"), items, level.registryAccess());
                for (ItemStack it : items) if (!it.isEmpty()) Block.popResource(level, at, it);
            }
        }
    }
}
