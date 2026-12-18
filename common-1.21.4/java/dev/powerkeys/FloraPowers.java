package dev.powerkeys;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * SVM Powers 1.76 Flora family (the parts not already in Powers), without mana.
 * Climates are all unlocked from the start (SVM unlocks them by exploring).
 */
final class FloraPowers {
    /** Climate: items Item Creation cycles through, the sapling Tree Growth uses, and the action Climate Ability runs. */
    private enum Climate {
        PLAINS(Blocks.OAK_SAPLING, TreeGrower.OAK, "flora_flower_field", Items.WHEAT_SEEDS, Items.SHORT_GRASS, Items.SUGAR_CANE, Items.STICK, Items.DANDELION, Items.POPPY),
        FOREST(Blocks.BIRCH_SAPLING, TreeGrower.BIRCH, "flora_roots", Items.OAK_SAPLING, Items.BIRCH_SAPLING, Items.SPRUCE_SAPLING, Items.APPLE, Items.SWEET_BERRIES, Items.FERN),
        JUNGLE(Blocks.JUNGLE_SAPLING, TreeGrower.JUNGLE, "flora_vine", Items.JUNGLE_SAPLING, Items.BAMBOO, Items.COCOA_BEANS, Items.MELON_SEEDS, Items.VINE),
        DESERT(Blocks.ACACIA_SAPLING, TreeGrower.ACACIA, "flora_cacti_grenade", Items.CACTUS, Items.DEAD_BUSH, Items.ACACIA_SAPLING),
        SWAMP(Blocks.OAK_SAPLING, TreeGrower.OAK, "flora_spore_cloud", Items.BROWN_MUSHROOM, Items.RED_MUSHROOM, Items.LILY_PAD, Items.GLOW_LICHEN),
        OCEAN(Blocks.OAK_SAPLING, TreeGrower.OAK, "flora_kelp_slap", Items.KELP, Items.SEAGRASS, Items.SEA_PICKLE),
        NETHER(Blocks.OAK_SAPLING, TreeGrower.OAK, "flora_warped_fungus", Items.WARPED_FUNGUS, Items.CRIMSON_FUNGUS, Items.NETHER_WART, Items.WEEPING_VINES),
        CHERRY(Blocks.CHERRY_SAPLING, TreeGrower.CHERRY, "flora_petals_of_peace", Items.CHERRY_SAPLING, Items.PINK_PETALS, Items.SPORE_BLOSSOM),
        MANGROVE(Blocks.MANGROVE_PROPAGULE, TreeGrower.MANGROVE, "flora_mangrove_tower", Items.MANGROVE_PROPAGULE, Items.MOSS_BLOCK, Items.AZALEA);

        final Block sapling;
        final TreeGrower tree;
        final String ability;
        final Item[] items;

        Climate(Block sapling, TreeGrower tree, String ability, Item... items) {
            this.sapling = sapling;
            this.tree = tree;
            this.ability = ability;
            this.items = items;
        }
    }

    private static final class State {
        Climate climate = Climate.PLAINS;
        int item;
        int gardenEnd, fieldEnd, grassStepEnd, vineLeft, branchesLeft, nextBranch;
        Vec3 gardenAt = Vec3.ZERO, fieldAt = Vec3.ZERO, vineTip = Vec3.ZERO;
        Set<UUID> inGarden = new HashSet<>();
        final Set<UUID> vineHit = new HashSet<>();
        final List<Object[]> fungi = new ArrayList<>(); // {Vec3 spot, Integer end}
        BlockPos heart;
        ServerLevel heartLevel;
    }

    private enum Kind { CACTUS, KELP }

    private record Shot(Snowball ball, UUID owner, Kind kind, Vec3[] last, int[] age) {}

    private static final Map<UUID, State> STATES = new HashMap<>();
    private static final List<Shot> SHOTS = new ArrayList<>();
    private static final Block[] FLOWERS = {Blocks.POPPY, Blocks.DANDELION, Blocks.CORNFLOWER, Blocks.OXEYE_DAISY, Blocks.ALLIUM, Blocks.AZURE_BLUET};

    private FloraPowers() {}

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

    private static void shoot(ServerPlayer p, Kind kind, Item item, float speed) {
        Snowball ball = new Snowball(p.serverLevel(), p, new ItemStack(item));
        ball.shootFromRotation(p, p.getXRot(), p.getYRot(), 0f, speed, 0.5f);
        p.serverLevel().addFreshEntity(ball);
        SHOTS.add(new Shot(ball, p.getUUID(), kind, new Vec3[] {ball.position()}, new int[] {0}));
    }

    // ---- climates ------------------------------------------------------------------------------

    /** Next climate (sneak: previous). */
    static void climateSelection(ServerPlayer p) {
        State s = st(p);
        Climate[] all = Climate.values();
        s.climate = all[Math.floorMod(s.climate.ordinal() + (p.isShiftKeyDown() ? -1 : 1), all.length)];
        s.item = 0;
        Companions.msg(p, Component.translatable("msg.powerkeys.flora_climate", Component.translatable("climate.powerkeys." + s.climate.name().toLowerCase())));
    }

    /** Gives one item of the selected climate; sneaking switches to the next item instead. */
    static void itemCreation(ServerPlayer p) {
        State s = st(p);
        Item[] items = s.climate.items;
        if (p.isShiftKeyDown()) {
            s.item = (s.item + 1) % items.length;
            Companions.msg(p, Component.translatable("msg.powerkeys.flora_item", items[s.item].getName(new ItemStack(items[s.item]))));
            return;
        }
        p.getInventory().placeItemBackInInventory(new ItemStack(items[s.item % items.length]));
        Powers.sound(p, SoundEvents.AZALEA_LEAVES_PLACE, 1f, 1.2f);
    }

    /** Runs the selected climate's signature ability. */
    static void climateAbility(ServerPlayer p) {
        ServerActions.handle(p, new ActionPayload(st(p).climate.ability, ""));
    }

    // ---- growth --------------------------------------------------------------------------------

    /** Grows the crop or plant at the cursor (24 blocks) to full size. */
    static void cropGrowth(ServerPlayer p) {
        BlockHitResult hit = cursor(p, 24);
        if (hit.getType() == HitResult.Type.MISS) return;
        ServerLevel l = p.serverLevel();
        BlockPos pos = hit.getBlockPos();
        BlockState state = l.getBlockState(pos);
        if (state.getBlock() instanceof CropBlock crop) {
            l.setBlockAndUpdate(pos, crop.getStateForAge(crop.getMaxAge()));
        } else if (state.is(Blocks.SUGAR_CANE) || state.is(Blocks.CACTUS) || state.is(Blocks.BAMBOO)) {
            BlockPos top = pos;
            while (l.getBlockState(top.above()).is(state.getBlock())) top = top.above();
            for (int i = 1; i <= 2 && l.getBlockState(top.above(i)).isAir(); i++) l.setBlockAndUpdate(top.above(i), state.getBlock().defaultBlockState());
        } else if (state.getBlock() instanceof BonemealableBlock b) {
            for (int i = 0; i < 4 && b.isValidBonemealTarget(l, pos, l.getBlockState(pos)); i++)
                b.performBonemeal(l, l.getRandom(), pos, l.getBlockState(pos));
        } else {
            return;
        }
        Powers.particles(l, ParticleTypes.HAPPY_VILLAGER, Vec3.atCenterOf(pos), 15, 0.5, 0);
        Powers.sound(p, SoundEvents.BONE_MEAL_USE, 1f, 1f);
    }

    private static boolean growTree(ServerLevel l, BlockPos pos, Climate climate) {
        if (!l.getBlockState(pos).canBeReplaced() || !l.getBlockState(pos.below()).is(BlockTags.DIRT)) return false;
        return climate.tree.growTree(l, l.getChunkSource().getGenerator(), pos, climate.sapling.defaultBlockState(), l.getRandom());
    }

    /** A tree of the selected climate on the ground at the cursor (needs dirt or grass under it). */
    static void treeGrowth(ServerPlayer p) {
        BlockHitResult hit = cursor(p, 24);
        if (hit.getType() == HitResult.Type.MISS) return;
        if (growTree(p.serverLevel(), hit.getBlockPos().above(), st(p).climate)) Powers.sound(p, SoundEvents.BONE_MEAL_USE, 1f, 0.6f);
        else Companions.msg(p, Component.translatable("msg.powerkeys.blocked"));
    }

    /** Fells the tree at the cursor: every connected log (up to 96) drops as items. */
    static void breakLogs(ServerPlayer p) {
        BlockHitResult hit = cursor(p, 24);
        ServerLevel l = p.serverLevel();
        if (hit.getType() == HitResult.Type.MISS || !l.getBlockState(hit.getBlockPos()).is(BlockTags.LOGS)) return;
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(hit.getBlockPos()));
        Set<BlockPos> seen = new HashSet<>(todo);
        int broken = 0;
        while (!todo.isEmpty() && broken < 96) {
            BlockPos pos = todo.poll();
            l.destroyBlock(pos, true, p);
            broken++;
            for (BlockPos n : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
                if (!seen.contains(n) && l.getBlockState(n).is(BlockTags.LOGS)) {
                    seen.add(n.immutable());
                    todo.add(n.immutable());
                }
            }
        }
    }

    /** Five trees of the selected climate and bone meal on the ground within 10 blocks; nearby mobs are slowed. */
    static void forestify(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        int planted = 0;
        for (int i = 0; i < 40 && planted < 5; i++) {
            int x = p.getBlockX() + l.getRandom().nextInt(21) - 10, z = p.getBlockZ() + l.getRandom().nextInt(21) - 10;
            if (Math.abs(x - p.getBlockX()) < 3 && Math.abs(z - p.getBlockZ()) < 3) continue;
            BlockPos top = l.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
            if (Math.abs(top.getY() - p.getBlockY()) <= 6 && growTree(l, top, st(p).climate)) planted++;
        }
        Powers.floraBloom(p);
        for (LivingEntity e : Powers.foes(p, p.position(), 20, false)) Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 5, 3);
        Powers.sound(p, SoundEvents.BONE_MEAL_USE, 1.5f, 0.5f);
    }

    /** 8 s at your spot (radius 5): you and companions get Regeneration II, foes Slowness III; flowers grow around. */
    static void flowerField(ServerPlayer p) {
        State s = st(p);
        s.fieldAt = p.position();
        s.fieldEnd = Powers.now(p) + 160;
        ServerLevel l = p.serverLevel();
        for (int i = 0; i < 24; i++) {
            BlockPos pos = p.blockPosition().offset(l.getRandom().nextInt(11) - 5, l.getRandom().nextInt(3) - 1, l.getRandom().nextInt(11) - 5);
            if (l.getBlockState(pos).isAir() && l.getBlockState(pos.below()).is(Blocks.GRASS_BLOCK))
                l.setBlockAndUpdate(pos, FLOWERS[l.getRandom().nextInt(FLOWERS.length)].defaultBlockState());
        }
        Powers.sound(p, SoundEvents.AZALEA_LEAVES_PLACE, 1f, 1.4f);
    }

    /** 75 s (SVM): Speed II on grass blocks, Speed III inside short or tall grass. */
    static void grassStep(ServerPlayer p) {
        st(p).grassStepEnd = Powers.now(p) + 1500;
        Companions.msg(p, Component.translatable("msg.powerkeys.flora_grass_step"));
    }

    // ---- attacks -------------------------------------------------------------------------------

    /** Garden Heart here for 60 s (radius 12): mobs inside glow; a mob that leaves takes 10 damage. */
    static void inescapableGarden(ServerPlayer p) {
        State s = st(p);
        s.gardenAt = p.position();
        s.gardenEnd = Powers.now(p) + 1200;
        s.inGarden = new HashSet<>();
        Powers.sound(p, SoundEvents.CREAKING_HEART_IDLE, 1.5f, 0.8f);
    }

    /** Vine (24 blocks): a mob hit is pulled to you, a block hit pulls you to it. */
    static void vine(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        Vec3 start = p.getEyePosition();
        Vec3 end = start.add(p.getLookAngle().scale(24));
        BlockHitResult block = l.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (block.getType() != HitResult.Type.MISS) end = block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, start, end, p.getBoundingBox().expandTowards(end.subtract(start)).inflate(1),
                e -> e instanceof LivingEntity && e.isAlive() && e.isPickable() && !Companions.isFriendly(e, p.getUUID()), start.distanceToSqr(end));
        Vec3 impact = hit == null ? end : hit.getLocation();
        for (int i = 1; i <= 20; i++) {
            Vec3 at = start.lerp(impact, i / 20.0);
            l.sendParticles(ParticleTypes.COMPOSTER, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        }
        if (hit != null) {
            LivingEntity e = (LivingEntity) hit.getEntity();
            e.setDeltaMovement(p.position().subtract(e.position()).normalize().scale(1.4).add(0, 0.3, 0));
            e.hurtMarked = true;
        } else if (block.getType() != HitResult.Type.MISS) {
            FireExplosionPowers.launch(p, impact.subtract(p.position()).normalize().scale(1.6).add(0, 0.3, 0));
        }
        Powers.sound(p, SoundEvents.VINE_PLACE, 1f, 0.8f);
    }

    /** Cactus that bursts on impact: 7.5 damage within 2 blocks and 8 spikes flying out (SVM values). */
    static void cactiGrenade(ServerPlayer p) {
        shoot(p, Kind.CACTUS, Items.CACTUS, 1.3f);
        Powers.sound(p, SoundEvents.SNOWBALL_THROW, 1f, 0.6f);
    }

    /** Spore cloud at the cursor for 8 s (radius 3): Poison II and Slowness to foes; grass under it becomes mycelium with mushrooms. */
    static void sporeCloud(ServerPlayer p) {
        BlockHitResult hit = cursor(p, 16);
        Vec3 at = hit.getType() == HitResult.Type.MISS ? p.getEyePosition().add(p.getLookAngle().scale(16)) : hit.getLocation();
        ServerLevel l = p.serverLevel();
        BlockPos c = BlockPos.containing(at);
        for (BlockPos pos : BlockPos.betweenClosed(c.offset(-2, -2, -2), c.offset(2, 1, 2))) {
            if (l.getBlockState(pos).is(Blocks.GRASS_BLOCK) && l.getBlockState(pos.above()).isAir()) {
                l.setBlockAndUpdate(pos, Blocks.MYCELIUM.defaultBlockState());
                if (l.getRandom().nextInt(4) == 0)
                    l.setBlockAndUpdate(pos.above(), (l.getRandom().nextBoolean() ? Blocks.RED_MUSHROOM : Blocks.BROWN_MUSHROOM).defaultBlockState());
            }
        }
        st(p).fungi.add(new Object[] {at, Powers.now(p) + 160, "spores"});
        Powers.sound(p, SoundEvents.SPORE_BLOSSOM_BREAK, 1.5f, 0.6f);
    }

    /** Warped fungus on the ground at the cursor for 30 s: mobs that step near it are slowed and turn on other mobs. */
    static void warpedFungus(ServerPlayer p) {
        BlockHitResult hit = cursor(p, 24);
        if (hit.getType() == HitResult.Type.MISS) return;
        BlockPos pos = hit.getBlockPos().above();
        WorldBuildPowers.place(p.serverLevel(), pos, Blocks.WARPED_FUNGUS.defaultBlockState(), 600, false);
        st(p).fungi.add(new Object[] {Vec3.atBottomCenterOf(pos), Powers.now(p) + 600, "fungus"});
        Powers.sound(p, SoundEvents.FUNGUS_PLACE, 1f, 1f);
    }

    /** Vine that grows 30 blocks where you keep looking, 7.5 damage to each mob it touches (SVM damage). */
    static void piercingVines(ServerPlayer p) {
        State s = st(p);
        s.vineLeft = 30;
        s.vineTip = p.getEyePosition();
        s.vineHit.clear();
    }

    /** Kelp projectile: 5 damage and a strong push. */
    static void kelpSlap(ServerPlayer p) {
        shoot(p, Kind.KELP, Items.KELP, 1.8f);
        Powers.sound(p, SoundEvents.WET_GRASS_PLACE, 1f, 1f);
    }

    /** Three branch thrusts half a second apart, aimed where you look: 8 damage and Slowness V 5 s (SVM values). */
    static void woodenBranch(ServerPlayer p) {
        State s = st(p);
        s.branchesLeft = 3;
        s.nextBranch = Powers.now(p);
    }

    /** Mobs within 8 blocks lose their target and get Slowness II and Weakness II for 10 s; petals bloom under them. */
    static void petalsOfPeace(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        for (LivingEntity e : Powers.foes(p, p.position(), 8, false)) {
            Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 10, 1);
            Powers.effect(e, MobEffects.WEAKNESS, 10, 1);
            if (e instanceof Mob m) m.setTarget(null);
            BlockPos at = e.blockPosition();
            if (l.getBlockState(at).isAir() && l.getBlockState(at.below()).is(Blocks.GRASS_BLOCK))
                l.setBlockAndUpdate(at, Blocks.PINK_PETALS.defaultBlockState());
            Powers.particles(l, ParticleTypes.CHERRY_LEAVES, e.position().add(0, 1, 0), 10, 0.5, 0.02);
        }
        Powers.sound(p, SoundEvents.CHERRY_LEAVES_PLACE, 1f, 1f);
    }

    /** 3x3 tower of mangrove roots, 6 high, for 60 s at the cursor; sneaking raises it under you. */
    static void mangroveTower(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        BlockPos base;
        if (p.isShiftKeyDown()) {
            base = p.blockPosition();
        } else {
            BlockHitResult hit = cursor(p, 24);
            if (hit.getType() == HitResult.Type.MISS) return;
            base = hit.getBlockPos().above();
        }
        for (int y = 0; y < 6; y++)
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++)
                    if (!p.isShiftKeyDown() || dx != 0 || dz != 0 || y > 0)
                        WorldBuildPowers.place(l, base.offset(dx, y, dz), Blocks.MANGROVE_ROOTS.defaultBlockState(), 1200, true);
        if (p.isShiftKeyDown()) {
            WorldBuildPowers.place(l, base, Blocks.MANGROVE_ROOTS.defaultBlockState(), 1200, true);
            p.teleportTo(base.getX() + 0.5, base.getY() + 6, base.getZ() + 0.5);
            p.resetFallDistance();
        }
        Powers.sound(p, SoundEvents.MANGROVE_ROOTS_PLACE, 1.5f, 0.8f);
    }

    /** Walks you through the moss wall in front (up to 16 blocks) if there is free space behind it. */
    static void phasingMoss(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        Vec3 dir = p.getLookAngle().multiply(1, 0, 1).normalize();
        Vec3 at = p.position();
        boolean inMoss = false;
        for (double d = 0.5; d <= 16; d += 0.25) {
            Vec3 probe = p.position().add(dir.scale(d));
            BlockPos feet = BlockPos.containing(probe), head = feet.above();
            boolean moss = isMoss(l.getBlockState(feet)) || isMoss(l.getBlockState(head));
            if (moss) {
                inMoss = true;
            } else if (inMoss && l.getBlockState(feet).getCollisionShape(l, feet).isEmpty() && l.getBlockState(head).getCollisionShape(l, head).isEmpty()) {
                at = Vec3.atBottomCenterOf(feet);
                break;
            } else if (!inMoss && !l.getBlockState(feet).getCollisionShape(l, feet).isEmpty()) {
                break;
            }
        }
        if (at == p.position()) {
            Companions.msg(p, Component.translatable("msg.powerkeys.need_moss"));
            return;
        }
        p.teleportTo(at.x, at.y, at.z);
        Powers.particles(l, ParticleTypes.SPORE_BLOSSOM_AIR, p.position().add(0, 1, 0), 20, 0.4, 0.02);
        Powers.sound(p, SoundEvents.MOSS_BREAK, 1f, 0.8f);
    }

    private static boolean isMoss(BlockState s) {
        return s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.PALE_MOSS_BLOCK) || s.is(Blocks.MOSS_CARPET) || s.is(Blocks.PALE_MOSS_CARPET);
    }

    /** Leaves in a cone ahead (8 blocks) push mobs away, Slowness II 2 s (SVM). */
    static void leafStorm(ServerPlayer p) {
        Vec3 look = p.getLookAngle();
        for (LivingEntity e : Powers.foes(p, p.position(), 8, false)) {
            Vec3 to = e.position().subtract(p.position());
            if (to.normalize().dot(look) < 0.5) continue;
            e.setDeltaMovement(to.multiply(1, 0, 1).normalize().scale(1.3).add(0, 0.4, 0));
            e.hurtMarked = true;
            Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 2, 1);
        }
        for (int i = 1; i <= 8; i++) Powers.particles(p.serverLevel(), ParticleTypes.CHERRY_LEAVES, p.getEyePosition().add(look.scale(i)), 6, 0.3 * i / 2, 0.05);
        Powers.sound(p, SoundEvents.AZALEA_LEAVES_BREAK, 1.5f, 0.8f);
    }

    /** Links you to the creaking heart you look at: within 32 blocks of it you get Resistance II at night. */
    static void heartOfTheCreaking(ServerPlayer p) {
        BlockHitResult hit = cursor(p, 24);
        if (hit.getType() == HitResult.Type.MISS || !p.serverLevel().getBlockState(hit.getBlockPos()).is(Blocks.CREAKING_HEART)) {
            Companions.msg(p, Component.translatable("msg.powerkeys.need_creaking_heart"));
            return;
        }
        State s = st(p);
        s.heart = hit.getBlockPos();
        s.heartLevel = p.serverLevel();
        Companions.msg(p, Component.translatable("msg.powerkeys.creaking_linked"));
    }

    // ---- tick ----------------------------------------------------------------------------------

    private static void impact(ServerLevel l, Shot shot, ServerPlayer owner) {
        Vec3 at = shot.last()[0];
        if (shot.kind() == Kind.KELP) {
            for (LivingEntity e : Powers.foes(owner, at, 1.5, false)) {
                Powers.hurt(owner, e, 5);
                e.setDeltaMovement(e.position().subtract(owner.position()).multiply(1, 0, 1).normalize().scale(1.2).add(0, 0.3, 0));
                e.hurtMarked = true;
            }
            Powers.particles(l, ParticleTypes.SPLASH, at, 15, 0.4, 0.1);
            return;
        }
        for (LivingEntity e : Powers.foes(owner, at, 2, false)) Powers.hurt(owner, e, 7.5f);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            Arrow spike = new Arrow(l, owner, new ItemStack(Items.ARROW), null);
            spike.pickup = AbstractArrow.Pickup.DISALLOWED;
            spike.setPos(at.x + Math.cos(a) * 0.6, at.y + 0.3, at.z + Math.sin(a) * 0.6);
            spike.shoot(Math.cos(a), 0.15, Math.sin(a), 1.2f, 0);
            l.addFreshEntity(spike);
        }
        Powers.particles(l, ParticleTypes.COMPOSTER, at, 20, 0.6, 0.1);
        l.playSound(null, at.x, at.y, at.z, SoundEvents.SWEET_BERRY_BUSH_BREAK, net.minecraft.sounds.SoundSource.PLAYERS, 1f, 0.7f);
    }

    static void tick(MinecraftServer server) {
        int t = server.getTickCount();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            State s = STATES.get(p.getUUID());
            if (s == null || !p.isAlive()) continue;
            ServerLevel l = p.serverLevel();
            if (s.grassStepEnd > t && t % 10 == 0) {
                BlockState in = l.getBlockState(p.blockPosition());
                if (in.is(Blocks.SHORT_GRASS) || in.is(Blocks.TALL_GRASS)) Powers.effect(p, MobEffects.MOVEMENT_SPEED, 1, 2);
                else if (p.getBlockStateOn().is(Blocks.GRASS_BLOCK)) Powers.effect(p, MobEffects.MOVEMENT_SPEED, 1, 1);
            }
            if (s.fieldEnd > t && t % 10 == 0) {
                l.sendParticles(ParticleTypes.CHERRY_LEAVES, s.fieldAt.x, s.fieldAt.y + 1, s.fieldAt.z, 10, 3, 0.5, 3, 0.01);
                if (p.position().distanceTo(s.fieldAt) <= 5) Powers.effect(p, MobEffects.REGENERATION, 2, 1);
                for (Mob m : Companions.owned(p, 32)) if (m.position().distanceTo(s.fieldAt) <= 5) Powers.effect(m, MobEffects.REGENERATION, 2, 1);
                for (LivingEntity e : Powers.foes(p, s.fieldAt, 5, false)) Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 1, 2);
            }
            if (s.gardenEnd > t && t % 5 == 0) {
                if (t % 20 == 0) for (int i = 0; i < 24; i++) {
                    double a = i * Math.PI / 12;
                    l.sendParticles(ParticleTypes.HAPPY_VILLAGER, s.gardenAt.x + Math.cos(a) * 12, s.gardenAt.y + 0.5, s.gardenAt.z + Math.sin(a) * 12, 1, 0, 0, 0, 0);
                }
                Set<UUID> now = new HashSet<>();
                for (LivingEntity e : Powers.foes(p, s.gardenAt, 12, false)) {
                    now.add(e.getUUID());
                    if (t % 20 == 0) Powers.effect(e, MobEffects.GLOWING, 2, 0);
                }
                for (UUID id : s.inGarden) {
                    if (!now.contains(id) && l.getEntity(id) instanceof LivingEntity e && e.isAlive() && e.position().distanceTo(s.gardenAt) < 24) {
                        Powers.hurt(p, e, 10);
                        Powers.particles(l, ParticleTypes.DAMAGE_INDICATOR, e.position().add(0, 1, 0), 8, 0.3, 0.1);
                    }
                }
                s.inGarden = now;
            }
            if (s.vineLeft > 0) {
                s.vineLeft--;
                s.vineTip = s.vineTip.add(p.getLookAngle());
                l.sendParticles(ParticleTypes.COMPOSTER, s.vineTip.x, s.vineTip.y, s.vineTip.z, 3, 0.1, 0.1, 0.1, 0);
                BlockPos tipBlock = BlockPos.containing(s.vineTip);
                if (!l.getBlockState(tipBlock).getCollisionShape(l, tipBlock).isEmpty()) s.vineLeft = 0;
                for (LivingEntity e : Powers.foes(p, s.vineTip, 1.2, false)) if (s.vineHit.add(e.getUUID())) Powers.hurt(p, e, 7.5f);
            }
            if (s.branchesLeft > 0 && t >= s.nextBranch) {
                for (LivingEntity e : Powers.beam(p, 8, false, ParticleTypes.COMPOSTER, 0.3)) {
                    Powers.hurt(p, e, 8);
                    Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 5, 4);
                }
                Powers.sound(p, SoundEvents.WOOD_HIT, 1f, 0.7f);
                s.branchesLeft--;
                s.nextBranch = t + 10;
            }
            for (Iterator<Object[]> it = s.fungi.iterator(); it.hasNext(); ) {
                Object[] f = it.next();
                Vec3 at = (Vec3) f[0];
                if ((Integer) f[1] <= t) {
                    it.remove();
                    continue;
                }
                if (t % 20 != 0) continue;
                if ("spores".equals(f[2])) {
                    l.sendParticles(ParticleTypes.SPORE_BLOSSOM_AIR, at.x, at.y + 1, at.z, 30, 2, 1, 2, 0.01);
                    for (LivingEntity e : Powers.foes(p, at, 3, false)) {
                        Powers.effect(e, MobEffects.POISON, 4, 1);
                        Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 2, 0);
                    }
                } else {
                    l.sendParticles(ParticleTypes.WARPED_SPORE, at.x, at.y + 0.5, at.z, 10, 1, 0.3, 1, 0.01);
                    List<LivingEntity> near = Powers.foes(p, at, 1.8, false);
                    for (LivingEntity e : near) {
                        Powers.effect(e, MobEffects.MOVEMENT_SLOWDOWN, 13, 1);
                        if (e instanceof Mob m) {
                            LivingEntity other = null;
                            for (LivingEntity o : Powers.foes(p, e.position(), 12, false))
                                if (o != e && (other == null || o.distanceToSqr(e) < other.distanceToSqr(e))) other = o;
                            if (other != null) m.setTarget(other);
                        }
                    }
                }
            }
            if (s.heart != null && t % 20 == 0) {
                if (s.heartLevel == l && l.isLoaded(s.heart) && !l.getBlockState(s.heart).is(Blocks.CREAKING_HEART)) s.heart = null;
                else if (s.heartLevel == l && l.isNight() && p.blockPosition().closerThan(s.heart, 32)) Powers.effect(p, MobEffects.DAMAGE_RESISTANCE, 2, 1);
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
            }
        }
    }
}
