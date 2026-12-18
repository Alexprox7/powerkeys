package dev.powerkeys.ants;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Wild ant nest (new chunks only): a mound with a 1x1 entrance shaft, a 2x2 tunnel and a 7x7 chamber about 11 blocks
 * down, lit by a shroomlight, with a chest, the queen, 2 soldiers and 3 workers.
 */
public class AntNestFeature extends Feature<NoneFeatureConfiguration> {
    private static final int DEPTH = 11, CHAMBER_X = 8;

    public AntNestFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        RandomSource r = ctx.random();
        BlockPos o = ctx.origin();
        BlockState ground = level.getBlockState(o.below());
        if (!(ground.is(BlockTags.SAND) || ground.is(BlockTags.DIRT)) || o.getY() - DEPTH - 2 <= level.getMinY()) return false;
        BlockState mound = ground.is(Blocks.RED_SAND) ? Blocks.RED_SAND.defaultBlockState()
                : ground.is(BlockTags.SAND) ? Blocks.SAND.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState();
        BlockPos floor = o.offset(CHAMBER_X, -DEPTH, 0);
        // the whole dig must be dry ground: no caves full of water or lava
        for (BlockPos p : BlockPos.betweenClosed(o.offset(-1, -DEPTH - 1, -4), floor.offset(4, 5, 4)))
            if (!level.getFluidState(p).isEmpty()) return false;

        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            double d = Math.sqrt(dx * dx + dz * dz);
            int h = (int) Math.round(2.4 - d * 0.7);
            for (int y = 0; y < h; y++) if (level.getBlockState(o.offset(dx, y, dz)).canBeReplaced()) set(level, o.offset(dx, y, dz), mound);
        }
        for (int y = 2; y > -DEPTH; y--) set(level, o.offset(0, y, 0), Blocks.AIR.defaultBlockState()); // entrance shaft
        for (int x = 0; x < CHAMBER_X - 3; x++) for (int y = 1; y <= 2; y++) for (int z = 0; z <= 1; z++)
            set(level, floor.offset(x - CHAMBER_X, y, z), Blocks.AIR.defaultBlockState()); // 2x2 tunnel
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            set(level, floor.offset(x, 0, z), Blocks.COARSE_DIRT.defaultBlockState());
            for (int y = 1; y <= 4; y++) set(level, floor.offset(x, y, z), Blocks.AIR.defaultBlockState());
        }
        // sand or gravel over anything we dug would cave in: harden every ceiling and wall into its stone
        for (BlockPos p : BlockPos.betweenClosed(o.offset(-1, -DEPTH - 1, -4), floor.offset(4, 6, 4))) {
            BlockState s = level.getBlockState(p);
            if (s.getBlock() instanceof FallingBlock && !p.equals(o.below())) set(level, p, s.is(Blocks.RED_SAND) ? Blocks.RED_SANDSTONE.defaultBlockState()
                    : s.is(BlockTags.SAND) ? Blocks.SANDSTONE.defaultBlockState() : Blocks.STONE.defaultBlockState());
        }
        set(level, floor.offset(0, 5, 0), Blocks.SHROOMLIGHT.defaultBlockState());
        BlockPos chestPos = floor.offset(3, 1, -3);
        set(level, chestPos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, net.minecraft.core.Direction.WEST));
        if (level.getBlockEntity(chestPos) instanceof Container c) {
            c.setItem(0, new ItemStack(Items.SUGAR, 2 + r.nextInt(5)));
            c.setItem(4, new ItemStack(Items.WHEAT_SEEDS, 3 + r.nextInt(8)));
            if (r.nextInt(3) == 0) c.setItem(9, new ItemStack(Items.HONEYCOMB, 1 + r.nextInt(3)));
        }

        BlockPos nest = floor.above();
        QueenAnt queen = AntsMod.QUEEN_ANT.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
        if (queen != null) {
            queen.moveTo(nest.getX() + 0.5, nest.getY(), nest.getZ() + 0.5, r.nextFloat() * 360, 0);
            queen.setNest(nest);
            queen.setPersistenceRequired();
            level.addFreshEntity(queen);
        }
        for (int i = 0; i < 2; i++) spawn(level, AntsMod.SOLDIER_ANT, nest.offset(r.nextInt(5) - 2, 0, r.nextInt(5) - 2), nest, r);
        for (int i = 0; i < 3; i++) spawn(level, AntsMod.WORKER_ANT, nest.offset(r.nextInt(5) - 2, 0, r.nextInt(5) - 2), nest, r);
        return true;
    }

    private static void set(WorldGenLevel level, BlockPos p, BlockState s) {
        level.setBlock(p, s, Block.UPDATE_CLIENTS);
    }

    private static void spawn(WorldGenLevel level, EntityType<? extends WildAnt> type, BlockPos at, BlockPos nest, RandomSource r) {
        WildAnt ant = type.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
        if (ant == null) return;
        ant.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, r.nextFloat() * 360, 0);
        ant.setNest(nest);
        ant.setPersistenceRequired();
        level.addFreshEntity(ant);
    }
}
