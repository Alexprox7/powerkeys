package dev.powerkeys.ants.test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.phys.Vec3;

/**
 * PowerKeys with other mods (dev only): Icy's Better Horses and Mutant Monsters, loaded read-only from the modpack.
 * Runs only with {@code gradle runClientGameTest -Pcompat}. Lines start with [COMPAT-TEST].
 */
public class CompatClientGameTest implements FabricClientGameTest {
    private static final int Y = 120;
    private static final List<String> failures = new ArrayList<>();

    private static void log(String s) { System.out.println("[COMPAT-TEST] " + s); }

    private static void check(boolean ok, String what) {
        log((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failures.add(what);
    }

    private TestSingleplayerContext sp;
    private ClientGameTestContext ctx;

    private TestServerContext srv() { return sp.getServer(); }

    private void cmd(String c) { srv().runCommand(c); }

    private static ServerPlayer player(MinecraftServer s) { return s.getPlayerList().getPlayers().get(0); }

    private void lookAt(Vec3 target) {
        ctx.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, target));
        ctx.waitTicks(2);
    }

    private void rightClick() {
        ctx.getInput().holdKeyFor(o -> o.keyUse, 2);
        ctx.waitTicks(3);
    }

    /** Summons {@code type} and returns its entity id. */
    private int summon(String type, double x, double z, String nbt) {
        cmd(String.format(java.util.Locale.ROOT, "summon %s %.1f %d %.1f %s", type, x, Y, z, nbt));
        ctx.waitTicks(3);
        return srv().computeOnServer(s -> {
            Entity best = null;
            for (Entity e : s.overworld().getAllEntities())
                if (BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).equals(ResourceLocation.parse(type))
                        && e.distanceToSqr(x, Y, z) < 4 && (best == null || e.getId() > best.getId())) best = e;
            return best == null ? -1 : best.getId();
        });
    }

    private Entity entity(MinecraftServer s, int id) { return s.overworld().getEntity(id); }

    private float health(int id) { return srv().computeOnServer(s -> entity(s, id) instanceof LivingEntity l ? l.getHealth() : -1F); }

    private String runningGoals(int id) {
        return srv().computeOnServer(s -> {
            try {
                Field f = Mob.class.getDeclaredField("goalSelector");
                f.setAccessible(true);
                StringBuilder b = new StringBuilder();
                for (var g : ((GoalSelector) f.get(entity(s, id))).getAvailableGoals())
                    if (g.isRunning()) b.append(g.getGoal().getClass().getSimpleName()).append(' ');
                return b.toString();
            } catch (ReflectiveOperationException e) {
                return e.toString();
            }
        });
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!Boolean.getBoolean("pk.compat")) return;
        ctx = context;
        sp = ctx.worldBuilder().create();
        try {
            sp.getClientWorld().waitForChunksRender();
            for (String c : new String[] {"gamemode creative @a", "time set day", "weather clear", "gamerule doDaylightCycle false",
                    "gamerule doMobSpawning false", "gamerule doWeatherCycle false"}) cmd(c);
            cmd(String.format("fill -30 %d -30 70 %d 60 minecraft:stone", Y - 1, Y - 1)); // room for the horse to gallop east and then south
            cmd(String.format("tp @a 0 %d 0", Y));
            ctx.waitTicks(20);
            sp.getClientWorld().waitForChunksRender();
            icyHorse();
            mutants();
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

    private void icyHorse() {
        int x = 0, z = 0;
        cmd(String.format("tp @a %d %d %d -90 0", x, Y, z));
        cmd("clear @a");
        cmd("item replace entity @a weapon.mainhand with powerkeys:mob_saddle");
        ctx.runOnClient(mc -> mc.player.getInventory().selected = 0);
        int horse = summon("icys-better-horses:arabian_horse", x + 3.5, z + 0.5, "{NoAI:0b}");
        check(horse >= 0, "an Icy's Better Horses breed (arabian) is summoned");
        if (horse < 0) return;
        lookAt(new Vec3(x + 3.5, Y + 1.0, z + 0.5));
        rightClick();
        ctx.waitTicks(5);
        boolean riding = srv().computeOnServer(s -> player(s).getVehicle() != null && player(s).getVehicle().getId() == horse);
        check(riding, "Universal Saddle on an Icy horse: you are in the saddle at once");
        CompoundTag tag = srv().computeOnServer(s -> entity(s, horse).saveWithoutId(new CompoundTag()));
        log("horse: tamed " + tag.getBoolean("Tame") + " bond " + tag.getInt("BH_Bond") + " owner " + tag.contains("BH_Owner"));
        check(tag.getBoolean("Tame") && tag.getInt("BH_Bond") == 100, "it is tamed and its bond is full (all hearts: breed abilities unlocked)");
        check(srv().computeOnServer(s -> entity(s, horse) instanceof AbstractHorse h && h.getControllingPassenger() == player(s)),
                "the rider holds the reins (Icy's keys need this: gears, rear, charge, free look)");
        cmd("clear @a");
        ctx.waitTicks(2);
        Vec3 before = srv().computeOnServer(s -> entity(s, horse).position());
        ctx.runOnClient(mc -> { mc.player.setYRot(-90); mc.player.setXRot(0); });
        ctx.getInput().holdKeyFor(o -> o.keyUp, 40);
        Vec3 after = srv().computeOnServer(s -> entity(s, horse).position());
        log("horse walked east: " + before + " -> " + after);
        check(after.x - before.x > 4 && Math.abs(after.z - before.z) < 2, "W: the horse goes where you look");
        ctx.runOnClient(mc -> mc.player.setYRot(0)); // south
        ctx.waitTicks(3);
        Vec3 before2 = srv().computeOnServer(s -> entity(s, horse).position());
        ctx.getInput().holdKeyFor(o -> o.keyUp, 30);
        Vec3 after2 = srv().computeOnServer(s -> entity(s, horse).position());
        log("horse after turning south: " + before2 + " -> " + after2);
        check(after2.z - before2.z > 3, "turning the view steers the horse");

        ctx.waitTicks(30); // let the horse come to a stop first
        Vec3 at = srv().computeOnServer(s -> entity(s, horse).position());
        int zombie = summon("minecraft:zombie", at.x, at.z + 2.6, "{NoAI:1b,PersistenceRequired:1b}");
        float hp = health(zombie);
        lookAt(new Vec3(at.x, Y + 1.0, at.z + 2.6));
        rightClick();
        ctx.waitTicks(5);
        log("zombie health after the kick: " + hp + " -> " + health(zombie) + ", horse-zombie distance "
                + srv().computeOnServer(s -> entity(s, horse).distanceTo(entity(s, zombie))));
        check(health(zombie) < hp, "empty-hand right-click: the horse kicks the looked-at mob");
        srv().runOnServer(s -> { player(s).stopRiding(); entity(s, zombie).discard(); entity(s, horse).discard(); });
        ctx.waitTicks(5);
    }

    private void mutants() {
        cmd("gamemode survival @a");
        cmd("effect give @a minecraft:saturation 600 5 true");
        mutant("mutantmonsters:mutant_zombie", 30, -20, true);
        mutant("mutantmonsters:mutant_skeleton", 30, -5, false);
        mutant("mutantmonsters:mutant_enderman", 30, 10, true);
        mutant("mutantmonsters:mutant_creeper", 0, 20, false);
        mutant("mutantmonsters:mutant_snow_golem", 0, -20, false);
        cmd("gamemode creative @a");
    }

    /** Ride the mutant with the Universal Saddle, then right-click a target close by ({@code near}) or far away. */
    private void mutant(String type, int x, int z, boolean near) {
        String name = type.substring(type.indexOf(':') + 1);
        cmd(String.format("tp @a %d %d %d -90 0", x, Y, z));
        cmd("clear @a");
        cmd("item replace entity @a weapon.mainhand with powerkeys:mob_saddle");
        ctx.runOnClient(mc -> mc.player.getInventory().selected = 0);
        ctx.waitTicks(5);
        int m = summon(type, x + 3.5, z + 0.5, "{PersistenceRequired:1b}");
        if (m < 0) {
            check(false, name + " summoned");
            return;
        }
        double h = srv().computeOnServer(s -> (double) entity(s, m).getBbHeight());
        lookAt(new Vec3(x + 3.5, Y + h * 0.5, z + 0.5));
        rightClick();
        ctx.waitTicks(5);
        boolean riding = srv().computeOnServer(s -> player(s).getVehicle() != null && player(s).getVehicle().getId() == m);
        check(riding, name + ": the Universal Saddle mounts it");
        if (!riding) {
            srv().runOnServer(s -> entity(s, m).discard());
            return;
        }
        cmd("clear @a");
        boolean faded = ctx.computeOnClient(mc -> mc.player.getVehicle() != null && mc.player.getVehicle().isInvisible());
        log(name + " size " + srv().computeOnServer(s -> entity(s, m).getBbWidth() + "x" + entity(s, m).getBbHeight()) + ", see-through in first person: " + faded);
        if (h >= 2.5) check(faded, name + ": big, so see-through for its rider in first person");

        // a sturdy target: in reach for close moves, 14 blocks away for ranged ones
        Vec3 mp = srv().computeOnServer(s -> entity(s, m).position());
        double dx = near ? mp.x + 4.5 : mp.x + 14.5;
        int target = summon("minecraft:ravager", dx, mp.z, "{NoAI:1b,PersistenceRequired:1b}"); // 100 hp, and not a golem: the mutant snow golem spares golems
        float before = health(target), riderBefore = srv().computeOnServer(s -> player(s).getHealth());
        ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        boolean hurt = false;
        for (int tries = 0; tries < 4 && !hurt; tries++) {
            Vec3 tp = srv().computeOnServer(s -> entity(s, target).position());
            lookAt(tp.add(0, 1.3, 0));
            rightClick();
            log(name + " after right-click " + (tries + 1) + ": running " + runningGoals(m));
            ctx.waitTicks(60);
            hurt = health(target) < before;
        }
        log(name + ": target health " + before + " -> " + health(target) + ", rider " + riderBefore + " -> " + srv().computeOnServer(s -> player(s).getHealth()));
        check(hurt, name + ": right-click on a " + (near ? "close" : "distant") + " target uses its own attack");
        check(srv().computeOnServer(s -> player(s).getHealth()) >= riderBefore, name + ": its attacks do not hurt its rider");
        check(srv().computeOnServer(s -> player(s).getVehicle() != null && player(s).getVehicle().getId() == m), name + ": the rider is still on board");
        ctx.takeScreenshot("compat_" + name);
        srv().runOnServer(s -> {
            player(s).stopRiding();
            if (entity(s, target) != null) entity(s, target).discard();
            if (entity(s, m) != null) entity(s, m).discard();
            player(s).setHealth(20);
        });
        cmd("kill @e[type=!minecraft:player]");
        ctx.waitTicks(5);
    }
}
