package dev.powerkeys;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Temporary structures restore their original block only if they are still ours. */
final class WorldBuildPowers {
    private record Temporary(BlockState original, BlockState placed, long expires) {}

    private static final Map<ServerLevel, Map<BlockPos, Temporary>> BLOCKS = new HashMap<>();

    private WorldBuildPowers() {}

    static void iceBridge(ServerPlayer p) {
        Vec3 direction = new Vec3(p.getLookAngle().x, 0, p.getLookAngle().z).normalize();
        if (direction.lengthSqr() < 0.01) direction = new Vec3(0, 0, 1);
        int y = p.blockPosition().getY() - 1;
        for (int i = 1; i <= 14; i++) {
            BlockPos pos = BlockPos.containing(p.getX() + direction.x * i, y, p.getZ() + direction.z * i);
            place(p.serverLevel(), pos, Blocks.PACKED_ICE.defaultBlockState(), 400, true);
        }
        p.serverLevel().playSound(null, p.blockPosition(), net.minecraft.sounds.SoundEvents.GLASS_PLACE,
                net.minecraft.sounds.SoundSource.PLAYERS, 1, 0.8f);
    }

    static void leafBarrier(ServerPlayer p) {
        wall(p, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true), 2, 3, 400);
        p.serverLevel().playSound(null, p.blockPosition(), net.minecraft.sounds.SoundEvents.AZALEA_LEAVES_PLACE,
                net.minecraft.sounds.SoundSource.PLAYERS, 1, 0.9f);
    }

    /** Wall two blocks ahead, (2*half+1) wide; lifetime 0 = permanent (only into air). */
    static void wall(ServerPlayer p, BlockState state, int half, int height, int lifetime) {
        Vec3 look = p.getLookAngle();
        double length = Math.sqrt(look.x * look.x + look.z * look.z);
        if (length < 0.01) return;
        double dx = look.x / length, dz = look.z / length;
        BlockPos feet = p.blockPosition();
        for (int across = -half; across <= half; across++) {
            int x = (int) Math.floor(p.getX() + dx * 2 - dz * across);
            int z = (int) Math.floor(p.getZ() + dz * 2 + dx * across);
            for (int up = 0; up < height; up++) {
                BlockPos pos = new BlockPos(x, feet.getY() + up, z);
                if (lifetime > 0) place(p.serverLevel(), pos, state, lifetime, false);
                else if (p.serverLevel().getBlockState(pos).isAir()) p.serverLevel().setBlockAndUpdate(pos, state);
            }
        }
    }

    static void cobweb(ServerLevel level, BlockPos pos) {
        place(level, pos, Blocks.COBWEB.defaultBlockState(), 100, false);
    }

    static void place(ServerLevel level, BlockPos pos, BlockState placed, int lifetime, boolean allowWater) {
        BlockState current = level.getBlockState(pos);
        Map<BlockPos, Temporary> tracked = BLOCKS.computeIfAbsent(level, ignored -> new HashMap<>());
        Temporary existing = tracked.get(pos);
        if (existing != null && current.equals(existing.placed())) {
            tracked.put(pos, new Temporary(existing.original(), placed, level.getGameTime() + lifetime));
            level.setBlockAndUpdate(pos, placed);
            return;
        }
        boolean sourceWater = current.getFluidState().is(FluidTags.WATER) && current.getFluidState().isSource();
        if (!current.isAir() && !(allowWater && sourceWater)) return;
        tracked.put(pos.immutable(), new Temporary(current, placed, level.getGameTime() + lifetime));
        level.setBlockAndUpdate(pos, placed);
    }

    /** Takes down our temporary blocks near a point right away (test run: a clean field for the next power). */
    static void restoreNear(ServerLevel level, net.minecraft.world.phys.Vec3 center, double radius) {
        Map<BlockPos, Temporary> tracked = BLOCKS.get(level);
        if (tracked == null) return;
        tracked.entrySet().removeIf(entry -> {
            if (!entry.getKey().closerToCenterThan(center, radius)) return false;
            if (level.getBlockState(entry.getKey()).equals(entry.getValue().placed()))
                level.setBlockAndUpdate(entry.getKey(), entry.getValue().original());
            return true;
        });
    }

    static void tick(MinecraftServer server) {
        Iterator<Map.Entry<ServerLevel, Map<BlockPos, Temporary>>> worlds = BLOCKS.entrySet().iterator();
        while (worlds.hasNext()) {
            var world = worlds.next();
            ServerLevel level = world.getKey();
            Iterator<Map.Entry<BlockPos, Temporary>> blocks = world.getValue().entrySet().iterator();
            while (blocks.hasNext()) {
                var entry = blocks.next();
                Temporary temporary = entry.getValue();
                if (level.getGameTime() < temporary.expires()) continue;
                if (level.getBlockState(entry.getKey()).equals(temporary.placed()))
                    level.setBlockAndUpdate(entry.getKey(), temporary.original());
                blocks.remove();
            }
            if (world.getValue().isEmpty()) worlds.remove();
        }
    }
}
