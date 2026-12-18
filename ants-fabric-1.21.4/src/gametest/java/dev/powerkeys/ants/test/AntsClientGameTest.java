package dev.powerkeys.ants.test;

import dev.powerkeys.ants.AntsMod;
import dev.powerkeys.ants.GiantAnt;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/**
 * Automated in-game test of the giant ant (dev only, never shipped): run with {@code gradle runClientGameTest}.
 * Builds each scene with commands on a stone platform high in the air, drives the ant with simulated keys,
 * checks the server state. Lines start with [ANTS-TEST]; a failed check stops the run.
 */
public class AntsClientGameTest implements FabricClientGameTest {
    private static final int Y = 120;
    private static final List<String> failures = new ArrayList<>();

    private static void log(String s) { System.out.println("[ANTS-TEST] " + s); }

    private static void check(boolean ok, String what) {
        log((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failures.add(what);
    }

    private TestSingleplayerContext sp;
    private ClientGameTestContext ctx;

    private TestServerContext srv() { return sp.getServer(); }

    private void cmd(String c) { srv().runCommand(c); }

    private static ServerPlayer player(MinecraftServer s) { return s.getPlayerList().getPlayers().get(0); }

    private GiantAnt ant(int id) { return srv().computeOnServer(s -> (GiantAnt) s.overworld().getEntity(id)); }

    /** A tamed, saddled ant at (x, Y, z) facing east with the player on it; returns its entity id. */
    private int mountedAnt(int x, int z) {
        return mountedAnt(x, z, AntsMod.GIANT_ANT);
    }

    private int mountedAnt(int x, int z, net.minecraft.world.entity.EntityType<? extends GiantAnt> type) {
        int id = srv().computeOnServer(s -> {
            ServerLevel level = s.overworld();
            ServerPlayer p = player(s);
            p.stopRiding();
            GiantAnt a = type.create(level, EntitySpawnReason.COMMAND);
            a.moveTo(x + 0.5, Y, z + 0.5, -90, 0);
            a.tameWithName(p);
            a.equipSaddle(new ItemStack(Items.SADDLE), null);
            level.addFreshEntity(a);
            p.teleportTo(x + 0.5, Y, z + 0.5);
            p.startRiding(a, true);
            return a.getId();
        });
        ctx.waitTicks(5); // the teleport resets the client's view: turn east only after it lands
        face(-90, 0);
        ctx.waitTicks(5);
        return id;
    }

    private void face(float yaw, float pitch) {
        ctx.runOnClient(mc -> { mc.player.setYRot(yaw); mc.player.setXRot(pitch); });
    }

    /** PowerKeys (from dist): the Companion Horn binds to a companion, calls it from afar, and sends it home. */
    private void companionHorn() {
        int x = 30, z = 12;
        check(srv().computeOnServer(s -> s.getRecipeManager().byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE,
                net.minecraft.resources.ResourceLocation.parse("powerkeys:companion_horn_red"))).isPresent()), "horn recipe: goat horn + dye");
        cmd(String.format("tp @a %d %d %d -90 0", x, Y, z));
        cmd("clear @a");
        cmd("item replace entity @a weapon.mainhand with powerkeys:companion_horn");
        ctx.runOnClient(mc -> mc.player.getInventory().selected = 0);
        String uuid = srv().computeOnServer(s -> player(s).getUUID().toString());
        cmd(String.format("summon minecraft:wolf %d %d %d {NoAI:1b,CustomName:'\"Fido\"',Tags:[\"pk_owner:%s\",\"pk_companion\",\"pk_stay\",\"pk_home:%d,%d,%d,minecraft:overworld\"]}",
                x + 4, Y, z, uuid, x, Y, z + 6));
        ctx.waitTicks(5);
        java.util.function.Function<MinecraftServer, net.minecraft.world.entity.Entity> fido = s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.animal.Wolf.class,
                new net.minecraft.world.phys.AABB(new BlockPos(x, Y, z)).inflate(40)).stream().findFirst().orElse(null);
        lookAt(new Vec3(x + 4.5, Y + 0.4, z + 0.5));
        ctx.runOnClient(mc -> mc.options.keyShift.setDown(true)); // the simulated Shift key does not reach the sneak mapping here
        ctx.waitTicks(5);
        log("client: key " + ctx.computeOnClient(mc -> mc.options.keyShift.isDown() + " input " + mc.player.input.keyPresses.shift() + " player " + mc.player.isShiftKeyDown()));
        log("server sees sneaking: " + srv().computeOnServer(s -> player(s).isShiftKeyDown()) + ", flying " + srv().computeOnServer(s -> player(s).getAbilities().flying));
        ctx.getInput().holdKeyFor(o -> o.keyUse, 2);
        ctx.waitTicks(3);
        ctx.runOnClient(mc -> mc.options.keyShift.setDown(false));
        ctx.waitTicks(3);
        ItemStack horn = srv().computeOnServer(s -> player(s).getMainHandItem().copy());
        log("horn after binding: " + horn.getHoverName().getString() + " " + horn.getComponentsPatch());
        log("state: " + srv().computeOnServer(s -> "player " + player(s).position() + " vehicle " + player(s).getVehicle() + " sneaking " + player(s).isShiftKeyDown()
                + " wolf " + fido.apply(s).position() + " tags " + fido.apply(s).getTags()));
        log("client hit: " + ctx.computeOnClient(mc -> String.valueOf(mc.hitResult == null ? null : mc.hitResult.getType())));
        check(Boolean.TRUE.equals(horn.get(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE)) && horn.getHoverName().getString().contains("Fido"),
                "sneak + horn on a companion: the horn binds, glints and shows its name");

        srv().runOnServer(s -> fido.apply(s).teleportTo(x + 0.5, Y, z - 25));
        ctx.waitTicks(45); // horn cooldown
        face(-90, -60);
        ctx.getInput().holdKeyFor(o -> o.keyUse, 2);
        ctx.waitTicks(5);
        double near = srv().computeOnServer(s -> fido.apply(s).distanceTo(player(s)));
        log("companion distance after the call: " + near);
        check(near < 2, "horn used anywhere: the bound companion comes to you");

        cmd(String.format("tp @a %d %d %d", x, Y, z - 5));
        ctx.waitTicks(45);
        Vec3 at = srv().computeOnServer(s -> fido.apply(s).position());
        lookAt(at.add(0, 0.4, 0));
        ctx.getInput().holdKeyFor(o -> o.keyUse, 2);
        ctx.waitTicks(5);
        Vec3 home = srv().computeOnServer(s -> fido.apply(s).position());
        log("companion after pointing the horn at it: " + home);
        check(Math.abs(home.z - (z + 6.5)) < 0.6 && Math.abs(home.x - (x + 0.5)) < 0.6, "horn pointed at its companion: it goes home");
        srv().runOnServer(s -> fido.apply(s).discard());
        cmd("clear @a");
    }

    private void lookAt(Vec3 target) {
        ctx.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, target));
        ctx.waitTicks(2);
    }

    private void press(int glfwKey) {
        ctx.getInput().pressKey(glfwKey);
        ctx.waitTicks(3);
    }

    private static int count(GiantAnt a, Item item) {
        int n = 0;
        for (int i = 0; i < 15; i++) {
            ItemStack s = a.getSlot(500 + i).get();
            if (s.is(item)) n += s.getCount();
        }
        return n;
    }

    private static GiantAnt antOn(MinecraftServer s, int id) { return (GiantAnt) s.overworld().getEntity(id); }

    private Vec3 pos(int id) { return srv().computeOnServer(s -> s.overworld().getEntity(id).position()); }

    @Override
    public void runTest(ClientGameTestContext context) {
        if (Boolean.getBoolean("pk.compat")) return; // the -Pcompat run tests PowerKeys with other mods only
        ctx = context;
        sp = ctx.worldBuilder().create();
        try {
            sp.getClientWorld().waitForChunksRender();
            for (String c : new String[] {"gamemode creative @a", "time set day", "weather clear", "gamerule doDaylightCycle false",
                    "gamerule doMobSpawning false", "gamerule doWeatherCycle false"}) cmd(c);
            cmd(String.format("tp @a 0 %d 0", Y + 2));
            cmd(String.format("fill -20 %d -20 40 %d 20 minecraft:stone", Y - 1, Y - 1));
            ctx.waitTicks(20);
            sp.getClientWorld().waitForChunksRender();

            companionHorn();
            lowPoseAndFirstPerson();
            digging();
            climbing();
            sugarAndAcid();
            carrying();
            goingHome();
            livingBridge();
            caravan();
            ceilingWalk();
            wingedAnt();
            wildAnts();
            nestAndQueen();
            persistence();
        } catch (Throwable t) {
            log("ERROR " + t);
            t.printStackTrace();
            failures.add("exception: " + t);
        } finally {
            if (sp != null) sp.close();
        }
        log(failures.isEmpty() ? "ALL CHECKS PASSED" : "FAILED CHECKS: " + failures);
        if (!failures.isEmpty()) throw new AssertionError(failures.toString());
    }

    private void lowPoseAndFirstPerson() {
        int id = mountedAnt(0, 0);
        check(srv().computeOnServer(s -> player(s).getVehicle() instanceof GiantAnt), "player rides the giant ant");
        face(-90, 70); // looking down at the ant's back
        ctx.waitTicks(3);
        check(ctx.computeOnClient(mc -> !(mc.hitResult instanceof EntityHitResult e && e.getEntity() instanceof GiantAnt)),
                "first person: the crosshair passes through your own ant");
        check(srv().computeOnServer(s -> !s.overworld().getEntity(id).hurtServer(s.overworld(), player(s).damageSources().playerAttack(player(s)), 4)),
                "the rider's own blows do not hurt the ant");
        ctx.takeScreenshot("ants_01_first_person_see_through");
        face(-90, 0);
        press(GLFW.GLFW_KEY_Z);
        ctx.waitTicks(5);
        check(ant(id).isLow(), "Z: low pose on");
        check(srv().computeOnServer(s -> player(s).getPose() == Pose.SWIMMING), "low pose: rider lies flat");
        check(Math.abs(ant(id).getBbHeight() - 0.7F) < 0.01, "low pose: hitbox 0.7 high");
        ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        ctx.waitTicks(5);
        ctx.takeScreenshot("ants_02_low_pose_third_person");
        ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        press(GLFW.GLFW_KEY_Z);
        ctx.waitTicks(5);
        check(!ant(id).isLow(), "Z again: stands up");
    }

    private void digging() {
        int x = 0, z = 8;
        // a 5-long rock face with iron ore at the ant's feet level, straight ahead (east)
        cmd(String.format("fill %d %d %d %d %d %d minecraft:stone", x + 1, Y, z - 1, x + 5, Y + 2, z + 1));
        cmd(String.format("setblock %d %d %d minecraft:iron_ore", x + 1, Y, z));
        cmd(String.format("setblock %d %d %d minecraft:iron_ore", x + 2, Y, z));
        int id = mountedAnt(x, z);
        srv().runOnServer(s -> antOn(s, id).setChest(true));
        press(GLFW.GLFW_KEY_Z);
        ctx.getInput().holdKeyFor(o -> o.keyUp, 40); // forward without X: must not dig
        check(srv().computeOnServer(s -> s.overworld().getBlockState(new BlockPos(x + 1, Y, z)).is(Blocks.IRON_ORE)),
                "forward alone never breaks blocks");
        ctx.getInput().holdKey(GLFW.GLFW_KEY_R);
        ctx.getInput().holdKeyFor(o -> o.keyUp, 45); // two ores, still inside the tunnel
        ctx.getInput().releaseKey(GLFW.GLFW_KEY_R);
        ctx.waitTicks(5);
        check(srv().computeOnServer(s -> s.overworld().getBlockState(new BlockPos(x + 1, Y, z)).isAir()), "X + forward in low pose digs the ore ahead");
        GiantAnt a = ant(id);
        int ingots = count(a, Items.IRON_INGOT), cobble = count(a, Items.COBBLESTONE);
        log("chest after digging: iron ingots " + ingots + ", cobblestone " + cobble + ", ant x " + String.format("%.2f", a.getX()));
        check(ingots >= 2, "iron ore comes out smelted as ingots, into the ant's chest");
        check(a.getX() > x + 2.5, "the ant tunnels forward");
        check(srv().computeOnServer(s -> s.overworld().getBlockState(new BlockPos(x + 1, Y + 1, z)).is(Blocks.STONE)), "low pose digs 1x1 only");
        ctx.takeScreenshot("ants_03_tunnel");
        press(GLFW.GLFW_KEY_Z); // will not stand in a 1-high tunnel: must say so, stay low
        check(ant(id).isLow(), "no standing up inside a 1-high tunnel");

        // Steel Mandibles: standing, X digs 3x3
        int z2 = z + 6;
        cmd(String.format("fill %d %d %d %d %d %d minecraft:stone", x + 1, Y, z2 - 2, x + 3, Y + 3, z2 + 2));
        int id2 = mountedAnt(x, z2);
        srv().runOnServer(s -> antOn(s, id2).setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(AntsMod.STEEL_MANDIBLES)));
        ctx.waitTicks(2);
        check(ant(id2).hasSteel(), "Steel Mandibles equipped");
        ctx.getInput().holdKey(GLFW.GLFW_KEY_R);
        ctx.getInput().holdKeyFor(o -> o.keyUp, 30);
        ctx.getInput().releaseKey(GLFW.GLFW_KEY_R);
        boolean opened = srv().computeOnServer(s -> {
            for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy <= 2; dy++)
                if (!s.overworld().getBlockState(new BlockPos(x + 1, Y + dy, z2 + dz)).isAir()) return false;
            return true;
        });
        check(opened, "Steel Mandibles standing: X digs a 3x3 face");
        ctx.takeScreenshot("ants_04_steel_3x3");

        // any direction: low pose, look straight down, hold the RIGHT mouse button on the floor block
        int x3 = x + 8, z3 = z;
        cmd(String.format("fill %d %d %d %d %d %d minecraft:dirt", x3 - 1, Y - 4, z3 - 1, x3 + 1, Y - 1, z3 + 1));
        int id3 = mountedAnt(x3, z3);
        press(GLFW.GLFW_KEY_Z);
        face(-90, 90);
        ctx.waitTicks(3);
        ctx.getInput().holdKey(o -> o.keyUse);
        ctx.waitTicks(25);
        ctx.getInput().releaseKey(o -> o.keyUse);
        double down = pos(id3).y;
        log("right-click digging straight down: ant y " + down);
        check(srv().computeOnServer(s -> s.overworld().getBlockState(new BlockPos(x3, Y - 1, z3)).isAir()) && down < Y - 0.5,
                "holding right-click on a block digs it, in any direction (here straight down)");
        face(-90, 0);
        srv().runOnServer(s -> { player(s).stopRiding(); antOn(s, id3).discard(); player(s).teleportTo(x3 + 0.5, Y, z3 - 3.5); });
        cmd(String.format("fill %d %d %d %d %d %d minecraft:stone", x3 - 1, Y - 4, z3 - 1, x3 + 1, Y - 1, z3 + 1));
        cmd("kill @e[type=item]"); // the dug dirt (no chest on that ant)
    }

    private void climbing() {
        int x = 0, z = -8;
        cmd(String.format("fill %d %d %d %d %d %d minecraft:stone", x + 2, Y, z - 1, x + 2, Y + 5, z + 1));
        int id = mountedAnt(x, z);
        check(!ant(id).canJump(), "no jumping: it steps up one block and climbs the rest");
        double y0 = ant(id).getY();
        ctx.getInput().holdKeyFor(o -> o.keyUp, 12);
        double yMid = ant(id).getY();
        ctx.waitTicks(30);
        double yHeld = ant(id).getY();
        log("cling: y " + yMid + " after letting go " + yHeld);
        check(yMid > y0 + 1 && Math.abs(yHeld - yMid) < 0.3, "letting go of forward: it clings to the wall, no tiring");
        ctx.getInput().holdKey(o -> o.keyUp);
        double y1 = y0;
        for (int i = 0; i < 40; i++) { ctx.waitTicks(1); y1 = Math.max(y1, ant(id).getY()); } // it goes over the top and down the far side
        ctx.getInput().releaseKey(o -> o.keyUp);
        log("climb: y " + y0 + " -> " + y1);
        check(y1 > y0 + 2, "forward into a wall climbs it");
        check(srv().computeOnServer(s -> s.overworld().getBlockState(new BlockPos(x + 2, Y, z)).is(Blocks.STONE)), "climbing leaves the wall intact");
    }

    private void sugarAndAcid() {
        int id = mountedAnt(10, 0);
        srv().runOnServer(s -> player(s).getInventory().add(new ItemStack(Items.SUGAR, 4)));
        press(GLFW.GLFW_KEY_V);
        ctx.waitTicks(3);
        check(ant(id).isSugarRushing() && ant(id).hasEffect(MobEffects.MOVEMENT_SPEED), "V: sugar gives the boost");
        boolean withered = srv().computeOnServer(s -> {
            ServerLevel level = s.overworld();
            GiantAnt a = (GiantAnt) level.getEntity(id);
            Zombie zb = net.minecraft.world.entity.EntityType.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
            zb.moveTo(a.getX() + 1.5, Y, a.getZ(), 0, 0);
            zb.setNoAi(true);
            level.addFreshEntity(zb);
            boolean hit = a.doHurtTarget(level, zb);
            boolean w = hit && zb.hasEffect(MobEffects.WITHER);
            zb.discard();
            return w;
        });
        check(withered, "formic acid: a bite withers");
    }

    private void carrying() {
        int x = 10, z = 8;
        // double chest with items two blocks ahead
        cmd(String.format("setblock %d %d %d minecraft:chest[facing=west,type=right]", x + 2, Y, z));
        cmd(String.format("setblock %d %d %d minecraft:chest[facing=west,type=left]", x + 2, Y, z + 1));
        srv().runOnServer(s -> {
            ((Container) s.overworld().getBlockEntity(new BlockPos(x + 2, Y, z))).setItem(0, new ItemStack(Items.DIAMOND, 7));
            ((Container) s.overworld().getBlockEntity(new BlockPos(x + 2, Y, z + 1))).setItem(3, new ItemStack(Items.EMERALD, 5));
        });
        int id = mountedAnt(x, z);
        lookAt(new Vec3(x + 2.5, Y + 0.5, z + 0.5));
        press(GLFW.GLFW_KEY_G);
        ctx.waitTicks(3);
        check(ant(id).isCarrying(), "G: the ant grabs the chest");
        check(srv().computeOnServer(s -> s.overworld().getBlockState(new BlockPos(x + 2, Y, z)).isAir()
                && s.overworld().getBlockState(new BlockPos(x + 2, Y, z + 1)).isAir()), "both halves of the double chest are lifted");
        check(srv().computeOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new net.minecraft.world.phys.AABB(new BlockPos(x, Y, z)).inflate(6)).isEmpty()), "nothing spilled");
        ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        ctx.waitTicks(5);
        ctx.takeScreenshot("ants_05_carrying_chest");
        ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        // put it down three blocks to the side (look at the floor there)
        lookAt(new Vec3(x + 1.5, Y - 0.01, z - 2.5));
        press(GLFW.GLFW_KEY_G);
        ctx.waitTicks(3);
        check(!ant(id).isCarrying(), "G again: puts it down");
        int[] found = srv().computeOnServer(s -> {
            int d = 0, e = 0, chests = 0;
            for (BlockPos p : BlockPos.betweenClosed(x - 2, Y, z - 6, x + 5, Y + 1, z + 4)) {
                if (s.overworld().getBlockEntity(p) instanceof ChestBlockEntity c) {
                    chests++;
                    for (int i = 0; i < c.getContainerSize(); i++) {
                        if (c.getItem(i).is(Items.DIAMOND)) d += c.getItem(i).getCount();
                        if (c.getItem(i).is(Items.EMERALD)) e += c.getItem(i).getCount();
                    }
                }
            }
            return new int[] {chests, d, e};
        });
        log("placed chests " + found[0] + ", diamonds " + found[1] + ", emeralds " + found[2]);
        check(found[0] == 2 && found[1] == 7 && found[2] == 5, "double chest set down whole, contents intact");

        // a named cow
        int cowId = srv().computeOnServer(s -> {
            Cow c = net.minecraft.world.entity.EntityType.COW.create(s.overworld(), EntitySpawnReason.COMMAND);
            c.moveTo(x + 2.5, Y, z + 0.5 + 4, 0, 0);
            c.setNoAi(true);
            c.setCustomName(Component.literal("Bessie"));
            s.overworld().addFreshEntity(c);
            return c.getId();
        });
        ctx.waitTicks(3);
        lookAt(new Vec3(x + 2.5, Y + 0.7, z + 4.5));
        press(GLFW.GLFW_KEY_G);
        ctx.waitTicks(3);
        check(ant(id).isCarrying() && srv().computeOnServer(s -> s.overworld().getEntity(cowId) == null), "G: the ant picks up a cow");
        ctx.runOnClient(mc -> { mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT); mc.options.hideGui = true; mc.player.setXRot(20); });
        ctx.waitTicks(5);
        ctx.takeScreenshot("ants_06_carrying_cow");
        ctx.runOnClient(mc -> mc.options.hideGui = false);
        ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        lookAt(new Vec3(x + 3.5, Y - 0.01, z + 0.5));
        press(GLFW.GLFW_KEY_G);
        ctx.waitTicks(3);
        check(srv().computeOnServer(s -> !s.overworld().getEntitiesOfClass(Cow.class, new net.minecraft.world.phys.AABB(new BlockPos(x, Y, z)).inflate(8),
                c -> c.hasCustomName() && c.getCustomName().getString().equals("Bessie")).isEmpty()), "the cow comes back alive, name kept");
        boolean refusedPlayer = srv().computeOnServer(s -> !dev.powerkeys.ants.test.Access.canGrab(antOn(s, id), player(s)));
        check(refusedPlayer, "players can never be grabbed");
    }

    private void goingHome() {
        int x = 22, z = 0;
        int id = mountedAnt(x, z);
        press(GLFW.GLFW_KEY_H);
        check(!ant(id).isHoming(), "H with no den: nothing happens (just a hint)");
        srv().runOnServer(s -> { // get off, hand it sugar (that marks the den), get back on
            ServerPlayer p = player(s);
            GiantAnt a = antOn(s, id);
            p.stopRiding();
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.SUGAR, 3));
            p.interactOn(a, net.minecraft.world.InteractionHand.MAIN_HAND);
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            p.startRiding(a, true);
        });
        ctx.waitTicks(5);
        face(-90, 0);
        ctx.waitTicks(3);
        Vec3 home = pos(id);
        ctx.getInput().holdKeyFor(o -> o.keyUp, 30);
        face(0, 0); // turn south and keep going: an L-shaped trail
        ctx.getInput().holdKeyFor(o -> o.keyUp, 25);
        Vec3 away = pos(id);
        log("home " + home + " away " + away);
        check(away.distanceTo(home) > 6, "rode away from the den");
        press(GLFW.GLFW_KEY_H);
        boolean arrived = false;
        for (int i = 0; i < 20 && !arrived; i++) {
            ctx.waitTicks(10);
            arrived = !ant(id).isHoming() && pos(id).distanceTo(home) < 2.5;
        }
        log("after going home: " + pos(id));
        check(arrived, "H: the ant walks back to the den by itself, rider aboard");
    }

    private void livingBridge() {
        int x = 0, z = -16;
        cmd(String.format("fill %d %d %d %d %d %d minecraft:air", x + 1, Y - 1, z - 1, x + 5, Y - 1, z + 1)); // 5-wide chasm
        int id = mountedAnt(x - 2, z); // two blocks short of the edge: B still finds the gap
        press(GLFW.GLFW_KEY_B);
        java.util.function.Supplier<Integer> barriersNow = () -> srv().computeOnServer(s -> {
            int n = 0;
            for (int i = 1; i <= 5; i++) if (s.overworld().getBlockState(new BlockPos(x + i, Y - 1, z)).is(Blocks.BARRIER)) n++;
            return n;
        });
        ctx.runOnClient(mc -> { mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); mc.player.setXRot(35); });
        ctx.waitTicks(12);
        ctx.takeScreenshot("ants_07a_bridge_ants_emerging");
        long bridgeAnts = srv().computeOnServer(s -> s.overworld().getEntitiesOfClass(GiantAnt.class,
                new net.minecraft.world.phys.AABB(new BlockPos(x, Y, z)).inflate(8), GiantAnt::isBridge).size());
        check(bridgeAnts == 5 && barriersNow.get() < 5, "B: five ants come up out of the ground first (bridge not ready yet)");
        int barriers = 0;
        for (int i = 0; i < 30 && barriers < 5; i++) { ctx.waitTicks(10); barriers = barriersNow.get(); }
        check(barriers == 5, "they walk over and lie across the five-block gap");
        press(GLFW.GLFW_KEY_B);
        ctx.waitTicks(5);
        long again = srv().computeOnServer(s -> s.overworld().getEntitiesOfClass(GiantAnt.class,
                new net.minecraft.world.phys.AABB(new BlockPos(x, Y, z)).inflate(12), GiantAnt::isBridge).size());
        check(again == 5, "B again on the same spot: no second bridge (" + again + " ants)");
        ctx.runOnClient(mc -> mc.player.setXRot(0));
        ctx.waitTicks(5);
        ctx.takeScreenshot("ants_07_living_bridge");
        ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        ctx.getInput().holdKeyFor(o -> o.keyUp, 40);
        check(pos(id).x > x + 6 && pos(id).y > Y - 0.5, "the ant crosses the bridge without falling");
        ctx.waitTicks(380);
        ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        ctx.waitTicks(20);
        ctx.takeScreenshot("ants_07b_bridge_ants_leaving");
        ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        ctx.waitTicks(200);
        int left = srv().computeOnServer(s -> {
            int n = 0;
            for (int i = 1; i <= 5; i++) if (!s.overworld().getBlockState(new BlockPos(x + i, Y - 1, z)).isAir()) n++;
            return n + s.overworld().getEntitiesOfClass(GiantAnt.class, new net.minecraft.world.phys.AABB(new BlockPos(x, Y, z)).inflate(8), GiantAnt::isBridge).size();
        });
        check(left == 0, "after 20 s the bridge melts away (no barriers, no ants left)");
    }

    private void caravan() {
        srv().runOnServer(s -> {
            ServerPlayer p = player(s);
            Entity v = p.getVehicle();
            p.stopRiding();
            if (v != null) v.discard();
            p.teleportTo(30.5, Y, 10.5);
        });
        int[] ids = srv().computeOnServer(s -> {
            int[] r = new int[2];
            for (int i = 0; i < 2; i++) {
                GiantAnt a = AntsMod.GIANT_ANT.create(s.overworld(), EntitySpawnReason.COMMAND);
                a.moveTo(30.5 - 14 - i * 2, Y, 10.5, 0, 0);
                a.tameWithName(player(s));
                s.overworld().addFreshEntity(a);
                r[i] = a.getId();
            }
            return r;
        });
        ctx.waitTicks(120);
        Vec3 me = new Vec3(30.5, Y, 10.5);
        double d0 = pos(ids[0]).distanceTo(me), d1 = pos(ids[1]).distanceTo(me);
        log("caravan distances " + d0 + ", " + d1);
        check(d0 < 8 && d1 < 10, "tamed standing ants follow their owner");
        srv().runOnServer(s -> antOn(s, ids[1]).setSitting(true));
        srv().runOnServer(s -> player(s).teleportTo(30.5, Y, -10.5));
        ctx.waitTicks(200);
        Vec3 far = new Vec3(30.5, Y, -10.5);
        log("after moving away: following " + pos(ids[0]).distanceTo(far) + ", sitting " + pos(ids[1]).distanceTo(far));
        check(pos(ids[0]).distanceTo(far) < 14 && pos(ids[1]).distanceTo(far) > 15, "the standing ant follows, the sitting one stays behind");
    }

    private void ceilingWalk() {
        int x = -16, z = -18;
        cmd(String.format("fill %d %d %d %d %d %d minecraft:stone", x + 2, Y, z - 2, x + 2, Y + 5, z + 2)); // wall
        cmd(String.format("fill %d %d %d %d %d %d minecraft:stone", x - 12, Y + 5, z - 2, x + 2, Y + 5, z + 2)); // roof over the ant
        int id = mountedAnt(x, z);
        ctx.getInput().holdKeyFor(o -> o.keyUp, 40);
        log("after climbing into the roof: ceiling " + ant(id).isOnCeiling() + " y " + pos(id).y);
        check(ant(id).isOnCeiling(), "wall then roof: the ant goes onto the ceiling");
        float yaw = ctx.computeOnClient(mc -> mc.player.getYRot());
        log("rider yaw after going onto the ceiling: " + yaw);
        check(Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - 90)) < 5, "onto the ceiling it turns round: forward leads back the way you came");
        ctx.getInput().holdKeyFor(o -> o.keyUp, 8);
        Vec3 p = pos(id);
        log("on the ceiling: " + p + " rider pose " + srv().computeOnServer(s -> player(s).getPose()));
        check(ant(id).isOnCeiling() && p.y > Y + 3.5 && p.x < x + 0.5, "walks upside down along the ceiling");
        check(ctx.computeOnClient(mc -> dev.powerkeys.ants.client.CeilingCamera.roll()) > 1.5F, "the camera rolls upside down");
        ctx.runOnClient(mc -> { mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); mc.options.hideGui = true; });
        ctx.waitTicks(5);
        ctx.takeScreenshot("ants_10_ceiling_walk");
        ctx.runOnClient(mc -> { mc.options.setCameraType(CameraType.FIRST_PERSON); });
        ctx.waitTicks(30);
        ctx.takeScreenshot("ants_11_ceiling_first_person");
        ctx.runOnClient(mc -> mc.options.hideGui = false);
        ctx.waitTicks(60);
        check(ant(id).isOnCeiling(), "no tiring: it stays on the ceiling");
        ctx.getInput().holdKey(o -> o.keyUp); // on past the roof's edge, round it and up on top
        boolean onTop = false;
        for (int i = 0; i < 160 && !onTop; i++) {
            ctx.waitTicks(1);
            onTop = ctx.computeOnClient(mc -> mc.player.getVehicle() instanceof GiantAnt v && !v.isOnCeiling() && v.onGround() && v.getY() > Y + 5.5);
        }
        ctx.getInput().releaseKey(o -> o.keyUp);
        ctx.waitTicks(40);
        log("after the roof ended: " + pos(id));
        check(!ant(id).isOnCeiling() && pos(id).y > Y + 5.5, "where the roof ends it swings onto the side face and climbs on top (like a mushroom cap)");
        check(ctx.computeOnClient(mc -> dev.powerkeys.ants.client.CeilingCamera.roll()) < 0.5F, "the camera turns back upright");
        srv().runOnServer(s -> player(s).stopRiding());
    }

    private dev.powerkeys.ants.WingedAnt winged(int id) {
        return (dev.powerkeys.ants.WingedAnt) ant(id);
    }

    private void doubleTapJump() {
        ctx.getInput().pressKey(GLFW.GLFW_KEY_SPACE);
        ctx.waitTicks(2);
        ctx.getInput().pressKey(GLFW.GLFW_KEY_SPACE);
        ctx.waitTicks(3);
    }

    private void wingedAnt() {
        int x = 22, z = -14; // on the platform (x -20..40, z -20..20)
        cmd(String.format("fill %d %d %d %d %d %d minecraft:stone", x + 2, Y, z, x + 2, Y + 1, z));
        int id = mountedAnt(x, z, AntsMod.WINGED_ANT);
        press(GLFW.GLFW_KEY_Z);
        ctx.getInput().holdKey(o -> o.keyUp);
        ctx.getInput().holdKey(GLFW.GLFW_KEY_R);
        ctx.waitTicks(40);
        ctx.getInput().releaseKey(GLFW.GLFW_KEY_R);
        ctx.getInput().releaseKey(o -> o.keyUp);
        check(srv().computeOnServer(s -> s.overworld().getBlockState(new BlockPos(x + 2, Y, z)).is(Blocks.STONE)), "the winged ant does not dig");
        press(GLFW.GLFW_KEY_Z);
        ctx.waitTicks(5);
        doubleTapJump();
        check(winged(id).flight() == dev.powerkeys.ants.WingedAnt.FLY, "double tap jump: it takes off (hovering flight)");
        double y0 = pos(id).y;
        ctx.getInput().holdKeyFor(GLFW.GLFW_KEY_SPACE, 30);
        double y1 = pos(id).y;
        log("hover climb: " + y0 + " -> " + y1);
        check(y1 > y0 + 4, "holding jump it rises");
        ctx.waitTicks(30);
        double y2 = pos(id).y;
        check(Math.abs(y2 - y1) < 1.2 && winged(id).flight() == dev.powerkeys.ants.WingedAnt.FLY, "let go of everything: it hovers in place");
        ctx.getInput().holdKeyFor(o -> o.keySprint, 10);
        double y3 = pos(id).y;
        log("sprint sink: " + y2 + " -> " + y3);
        check(y3 < y2 - 1, "holding sprint it sinks (like a happy ghast)");
        ctx.getInput().holdKeyFor(GLFW.GLFW_KEY_SPACE, 12);
        Vec3 a = pos(id);
        ctx.getInput().holdKeyFor(o -> o.keyUp, 20);
        Vec3 b = pos(id);
        log("hover forward: " + a + " -> " + b);
        check(b.subtract(a).horizontalDistance() > 4, "forward flies where you look");
        ctx.runOnClient(mc -> { mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); mc.options.hideGui = true; mc.player.setXRot(10); });
        ctx.waitTicks(10);
        ctx.takeScreenshot("ants_14_winged_hovering");
        ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        ctx.waitTicks(5);
        ctx.takeScreenshot("ants_15_winged_first_person");
        ctx.runOnClient(mc -> mc.options.hideGui = false);
        ctx.getInput().holdKeyFor(GLFW.GLFW_KEY_SPACE, 60); // higher, for a long glide
        doubleTapJump();
        check(winged(id).flight() == dev.powerkeys.ants.WingedAnt.GLIDE, "double tap again: it glides like with elytra");
        face(-90, 15);
        Vec3 g0 = pos(id);
        ctx.waitTicks(40);
        Vec3 g1 = pos(id);
        log("glide: " + g0 + " -> " + g1);
        check(g1.subtract(g0).horizontalDistance() > 5 && g1.y < g0.y, "gliding from a standstill: it sinks and picks up speed");
        ctx.runOnClient(mc -> { mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); mc.options.hideGui = true; });
        ctx.waitTicks(3);
        ctx.takeScreenshot("ants_16_winged_gliding");
        ctx.runOnClient(mc -> { mc.options.setCameraType(CameraType.FIRST_PERSON); mc.options.hideGui = false; });
        double before = ctx.computeOnClient(mc -> mc.player.getVehicle().getDeltaMovement().length());
        srv().runOnServer(s -> player(s).getInventory().add(new ItemStack(Items.SUGAR, 4)));
        press(GLFW.GLFW_KEY_V);
        ctx.waitTicks(10);
        double after = ctx.computeOnClient(mc -> mc.player.getVehicle().getDeltaMovement().length());
        log("glide speed before sugar " + before + ", after " + after);
        check(after > before + 0.3, "sugar while gliding works like a rocket");
        face(-90, 45); // dive to land
        boolean landed = false;
        for (int i = 0; i < 60 && !landed; i++) { ctx.waitTicks(10); landed = winged(id).flight() == dev.powerkeys.ants.WingedAnt.WALK; }
        log("landed at " + pos(id) + " health " + ant(id).getHealth());
        check(landed && ant(id).getHealth() == ant(id).getMaxHealth(), "on landing it walks again, no fall damage");
        face(-90, 0);
    }

    private void wildAnts() {
        srv().runOnServer(s -> { if (player(s).getVehicle() != null) player(s).getVehicle().discard(); player(s).teleportTo(-12.5, Y, 14.5); });
        String[] kinds = {"tiny_ant", "worker_ant", "red_ant", "brown_ant", "soldier_ant", "queen_ant"};
        for (int i = 0; i < kinds.length; i++) cmd(String.format("summon powerkeys_ants:%s %d %d %d {NoAI:1b,Rotation:[90f,0f]}", kinds[i], -19 + i * 3, Y, 16));
        ctx.waitTicks(10);
        long alive = srv().computeOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                new net.minecraft.world.phys.AABB(-21, Y - 1, 14, 0, Y + 4, 18), m -> m instanceof dev.powerkeys.ants.WildAnt || m instanceof dev.powerkeys.ants.QueenAnt).size());
        check(alive == 6, "all six wild kinds spawn (" + alive + ")");
        ctx.runOnClient(mc -> { mc.player.setYRot(0); mc.player.setXRot(15); mc.options.hideGui = true; });
        srv().runOnServer(s -> player(s).teleportTo(-10.5, Y + 1, 9.5));
        ctx.waitTicks(20);
        ctx.takeScreenshot("ants_08_wild_kinds");
        ctx.runOnClient(mc -> mc.options.hideGui = false);
        boolean poisoned = srv().computeOnServer(s -> {
            ServerLevel l = s.overworld();
            var tiny = dev.powerkeys.ants.AntsMod.TINY_ANT.create(l, EntitySpawnReason.COMMAND);
            tiny.moveTo(-18, Y, -4, 0, 0);
            l.addFreshEntity(tiny);
            Cow zb = net.minecraft.world.entity.EntityType.COW.create(l, EntitySpawnReason.COMMAND); // not undead: poison works on it
            zb.moveTo(-17, Y, -4, 0, 0);
            zb.setNoAi(true);
            l.addFreshEntity(zb);
            boolean p = tiny.doHurtTarget(l, zb) && zb.hasEffect(MobEffects.POISON);
            tiny.discard(); zb.discard();
            return p;
        });
        check(poisoned, "tiny ant bite poisons");
        int[] ids = srv().computeOnServer(s -> {
            ServerLevel l = s.overworld();
            var red = dev.powerkeys.ants.AntsMod.RED_ANT.create(l, EntitySpawnReason.COMMAND);
            red.moveTo(-18, Y, -10, 0, 0);
            l.addFreshEntity(red);
            var pil = net.minecraft.world.entity.EntityType.PILLAGER.create(l, EntitySpawnReason.COMMAND);
            pil.moveTo(-14, Y, -10, 0, 0);
            pil.setNoAi(true);
            l.addFreshEntity(pil);
            var brown = dev.powerkeys.ants.AntsMod.BROWN_ANT.create(l, EntitySpawnReason.COMMAND);
            brown.moveTo(-18, Y, -13, 0, 0);
            l.addFreshEntity(brown);
            return new int[] {red.getId(), pil.getId(), brown.getId()};
        });
        ctx.waitTicks(100);
        boolean hunted = srv().computeOnServer(s -> {
            var pil = (LivingEntity) s.overworld().getEntity(ids[1]);
            return pil == null || !pil.isAlive() || pil.getHealth() < pil.getMaxHealth();
        });
        check(hunted, "red ants hunt illagers");
        check(srv().computeOnServer(s -> ((net.minecraft.world.entity.Mob) s.overworld().getEntity(ids[0])).getTarget() != s.overworld().getEntity(ids[2])),
                "red and brown ants leave each other alone");
        cmd("kill @e[type=#minecraft:arthropod,distance=..200]");
        cmd("kill @e[type=minecraft:pillager]");
    }

    private void nestAndQueen() {
        int nx = 70, nz = 0;
        // a desert in miniature: sandstone underneath, two layers of sand on top
        cmd(String.format("fill %d %d %d %d %d %d minecraft:sandstone", nx - 6, Y - 18, nz - 8, nx + 16, Y - 3, nz + 8));
        cmd(String.format("fill %d %d %d %d %d %d minecraft:sand", nx - 6, Y - 2, nz - 8, nx + 16, Y - 1, nz + 8));
        cmd(String.format("place feature powerkeys_ants:ant_nest %d %d %d", nx, Y, nz));
        ctx.waitTicks(10);
        BlockPos nest = new BlockPos(nx + 8, Y - 10, nz);
        int[] counts = srv().computeOnServer(s -> {
            ServerLevel l = s.overworld();
            var box = new net.minecraft.world.phys.AABB(nest).inflate(6);
            int q = l.getEntitiesOfClass(dev.powerkeys.ants.QueenAnt.class, box).size();
            int so = l.getEntitiesOfClass(dev.powerkeys.ants.WildAnt.class, box, a -> a.kind == dev.powerkeys.ants.AntKind.SOLDIER).size();
            int w = l.getEntitiesOfClass(dev.powerkeys.ants.WildAnt.class, box, a -> a.kind == dev.powerkeys.ants.AntKind.WORKER).size();
            int chest = 0;
            for (BlockPos p : BlockPos.betweenClosed(nest.offset(-4, -1, -4), nest.offset(4, 4, 4))) if (l.getBlockState(p).is(Blocks.CHEST)) chest++;
            return new int[] {q, so, w, chest, l.getBlockState(new BlockPos(nx, Y - 5, nz)).isAir() ? 1 : 0};
        });
        log("nest: queen " + counts[0] + ", soldiers " + counts[1] + ", workers " + counts[2] + ", chests " + counts[3] + ", shaft open " + counts[4]);
        check(counts[0] == 1 && counts[1] == 2 && counts[2] == 3 && counts[3] == 1 && counts[4] == 1, "nest generated: shaft, chamber, chest, queen, 2 soldiers, 3 workers");
        // look into the chamber
        cmd(String.format("setblock %d %d %d minecraft:air", nx + 8, Y - 6, nz)); // skylight hole to watch from above
        srv().runOnServer(s -> player(s).teleportTo(nx + 6.5, Y - 10, nz + 2.5));
        ctx.runOnClient(mc -> { mc.player.setYRot(-70); mc.player.setXRot(10); mc.options.hideGui = true; });
        ctx.waitTicks(80); // far from spawn: give the chunks time to load and draw
        ctx.takeScreenshot("ants_09_nest_chamber");
        ctx.runOnClient(mc -> mc.options.hideGui = false);

        int queenId = srv().computeOnServer(s -> s.overworld().getEntitiesOfClass(dev.powerkeys.ants.QueenAnt.class, new net.minecraft.world.phys.AABB(nest).inflate(6)).get(0).getId());
        // armour-piercing bite: a zombie in full diamond still takes the whole 8
        float left = srv().computeOnServer(s -> {
            ServerLevel l = s.overworld();
            Zombie zb = net.minecraft.world.entity.EntityType.ZOMBIE.create(l, EntitySpawnReason.COMMAND);
            zb.moveTo(nx + 6, Y - 10, nz + 2, 0, 0);
            zb.setNoAi(true);
            for (var slot : new net.minecraft.world.entity.EquipmentSlot[] {net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.EquipmentSlot.CHEST,
                    net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET})
                zb.setItemSlot(slot, new ItemStack(switch (slot) { case HEAD -> Items.DIAMOND_HELMET; case CHEST -> Items.DIAMOND_CHESTPLATE; case LEGS -> Items.DIAMOND_LEGGINGS; default -> Items.DIAMOND_BOOTS; }));
            l.addFreshEntity(zb);
            ((dev.powerkeys.ants.QueenAnt) l.getEntity(queenId)).doHurtTarget(l, zb);
            float h = zb.getHealth();
            zb.discard();
            return h;
        });
        log("zombie in diamond armour after one queen bite: " + left + " / 20");
        check(left <= 12.5F, "the queen's bite ignores armour");

        java.util.function.Function<net.minecraft.world.item.Item, Boolean> feed = item -> srv().computeOnServer(s -> {
            ServerPlayer p = player(s);
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(item, 16));
            return p.interactOn(s.overworld().getEntity(queenId), net.minecraft.world.InteractionHand.MAIN_HAND).consumesAction();
        });
        feed.apply(Items.SUGAR);
        check(!srv().computeOnServer(s -> ((dev.powerkeys.ants.QueenAnt) s.overworld().getEntity(queenId)).isTamed()), "soldiers alive: the queen refuses");
        feed.apply(Items.AIR);
        check(srv().computeOnServer(s -> player(s).getVehicle() == null), "a wild queen cannot be ridden");
        cmd("kill @e[type=powerkeys_ants:soldier_ant]");
        ctx.waitTicks(5);
        for (int i = 0; i < 8; i++) feed.apply(Items.SUGAR);
        for (int i = 0; i < 4; i++) feed.apply(Items.HONEY_BOTTLE);
        check(srv().computeOnServer(s -> ((dev.powerkeys.ants.QueenAnt) s.overworld().getEntity(queenId)).isTamed()), "8 sugar + 4 honey: the queen is conquered");

        // trophallaxis
        srv().runOnServer(s -> { player(s).setGameMode(net.minecraft.world.level.GameType.SURVIVAL); player(s).getFoodData().setFoodLevel(6); });
        ctx.waitTicks(100);
        int food = srv().computeOnServer(s -> player(s).getFoodData().getFoodLevel());
        log("food after 5 s by the queen: " + food + "; " + srv().computeOnServer(s -> {
            var q = (dev.powerkeys.ants.QueenAnt) s.overworld().getEntity(queenId);
            return "queen at " + q.position() + " tamed " + q.isTamed() + " player at " + player(s).position() + " dist " + Math.sqrt(q.distanceToSqr(player(s))) + " alive " + q.isAlive();
        }));
        check(food > 6, "standing by your queen feeds you");
        srv().runOnServer(s -> player(s).setGameMode(net.minecraft.world.level.GameType.CREATIVE));

        // eggs: pretend a day passed, take them, hatch one
        String uuid = srv().computeOnServer(s -> s.overworld().getEntity(queenId).getStringUUID());
        cmd("data merge entity " + uuid + " {Eggs:2}");
        srv().runOnServer(s -> player(s).setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY));
        srv().runOnServer(s -> { player(s).setShiftKeyDown(true); player(s).interactOn(s.overworld().getEntity(queenId), net.minecraft.world.InteractionHand.MAIN_HAND); player(s).setShiftKeyDown(false); });
        int eggs = srv().computeOnServer(s -> player(s).getInventory().countItem(dev.powerkeys.ants.AntsMod.GIANT_ANT_EGG));
        check(eggs == 2, "sneak + empty hand on your queen: she gives her eggs (" + eggs + ")");
        // she rides like a giant ant: stand her up, saddle, climb on
        boolean riding = srv().computeOnServer(s -> {
            ServerPlayer p = player(s);
            var q = (dev.powerkeys.ants.QueenAnt) s.overworld().getEntity(queenId);
            q.setSitting(false);
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.SADDLE));
            p.interactOn(q, net.minecraft.world.InteractionHand.MAIN_HAND);
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            p.interactOn(q, net.minecraft.world.InteractionHand.MAIN_HAND);
            return q.isSaddled() && p.getVehicle() == q;
        });
        check(riding, "your queen takes a saddle and you can ride her");
        ctx.waitTicks(5);
        ctx.runOnClient(mc -> { mc.player.setYRot(-90); mc.player.setXRot(20); mc.options.hideGui = true; });
        ctx.waitTicks(10);
        ctx.takeScreenshot("ants_12_riding_queen_first_person");
        ctx.runOnClient(mc -> { mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); });
        ctx.waitTicks(10);
        ctx.takeScreenshot("ants_13_riding_queen");
        ctx.runOnClient(mc -> { mc.options.setCameraType(CameraType.FIRST_PERSON); mc.options.hideGui = false; });
        press(GLFW.GLFW_KEY_Z);
        check(srv().computeOnServer(s -> ((GiantAnt) s.overworld().getEntity(queenId)).isLow()), "her powers too: Z puts her in the low pose");
        press(GLFW.GLFW_KEY_Z);
        srv().runOnServer(s -> { player(s).stopRiding(); ((GiantAnt) s.overworld().getEntity(queenId)).setSitting(true); });
        boolean hatched = srv().computeOnServer(s -> {
            ServerPlayer p = player(s);
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(dev.powerkeys.ants.AntsMod.GIANT_ANT_EGG));
            BlockPos floor = nest.offset(-2, -1, 2);
            new ItemStack(dev.powerkeys.ants.AntsMod.GIANT_ANT_EGG).useOn(new net.minecraft.world.item.context.UseOnContext(p, net.minecraft.world.InteractionHand.MAIN_HAND,
                    new net.minecraft.world.phys.BlockHitResult(floor.getCenter(), net.minecraft.core.Direction.UP, floor, false)));
            return !s.overworld().getEntitiesOfClass(GiantAnt.class, new net.minecraft.world.phys.AABB(nest).inflate(5), a -> a.isBaby() && a.isTamed()
                    && p.getUUID().equals(a.getOwnerUUID())).isEmpty();
        });
        check(hatched, "a giant ant egg hatches a baby already tamed");

        // workers bring a dropped item into the chamber chest (player out of the way, or they would pick it up first)
        srv().runOnServer(s -> player(s).teleportTo(nx + 0.5, Y + 1, nz - 6.5));
        srv().runOnServer(s -> {
            var it = new net.minecraft.world.entity.item.ItemEntity(s.overworld(), nx + 2.5, Y - 9, nz + 0.5, new ItemStack(Items.GOLDEN_APPLE));
            it.setUnlimitedLifetime();
            s.overworld().addFreshEntity(it);
        });
        boolean stored = false;
        for (int i = 0; i < 40 && !stored; i++) {
            ctx.waitTicks(20);
            if (i % 5 == 0) log("workers: " + srv().computeOnServer(s -> s.overworld().getEntitiesOfClass(dev.powerkeys.ants.WildAnt.class,
                    new net.minecraft.world.phys.AABB(nest).inflate(30), a -> a.kind == dev.powerkeys.ants.AntKind.WORKER).stream()
                    .map(a -> String.format("%.1f,%.1f,%.1f hand=%s nest=%s target=%s", a.getX(), a.getY(), a.getZ(), a.getMainHandItem(), a.nest(),
                            a.getTarget())).toList()
                    + " items " + s.overworld().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(nest).inflate(30)).stream().map(e -> e.getItem() + "@" + e.blockPosition()).toList()));
            stored = srv().computeOnServer(s -> {
                for (BlockPos p : BlockPos.betweenClosed(nest.offset(-4, -1, -4), nest.offset(4, 4, 4)))
                    if (s.overworld().getBlockEntity(p) instanceof ChestBlockEntity c)
                        for (int k = 0; k < c.getContainerSize(); k++) if (c.getItem(k).is(Items.GOLDEN_APPLE)) return true;
                return false;
            });
        }
        check(stored, "a worker carries a dropped item into the chamber chest");
        srv().runOnServer(s -> player(s).teleportTo(0.5, Y, 0.5));
    }

    private void persistence() {
        int x = 30, z = -16;
        cmd(String.format("setblock %d %d %d minecraft:barrel", x + 2, Y, z));
        srv().runOnServer(s -> ((Container) s.overworld().getBlockEntity(new BlockPos(x + 2, Y, z))).setItem(0, new ItemStack(Items.GOLD_INGOT, 9)));
        int id = mountedAnt(x, z);
        lookAt(new Vec3(x + 2.5, Y + 0.5, z + 0.5));
        press(GLFW.GLFW_KEY_G);
        ctx.waitTicks(3);
        check(ant(id).isCarrying(), "grabbed a barrel before saving");
        var save = sp.getWorldSave();
        sp.close();
        sp = save.open();
        ctx.waitTicks(100); // reopened world: let it load (waiting for every chunk to draw can time out)
        boolean kept = srv().computeOnServer(s -> !s.overworld().getEntitiesOfClass(GiantAnt.class,
                new net.minecraft.world.phys.AABB(new BlockPos(x, Y, z)).inflate(6), GiantAnt::isCarrying).isEmpty());
        check(kept, "carried barrel survives saving and reloading the world");
    }
}
