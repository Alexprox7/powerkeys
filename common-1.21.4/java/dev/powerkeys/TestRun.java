package dev.powerkeys;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.phys.Vec3;

/**
 * Automatic in-game test run: fires every power one after another at a training Husk, live, in the player's world,
 * and writes what happened to powerkeys-collaudo.txt. It only proves a power runs without errors and has a visible
 * effect; whether it feels right still needs a human eye. Creative mode only.
 */
final class TestRun {
    private static final int STEP = 70, FIRE_AT = 10; // ticks per power, tick at which it fires
    /** Change the world for good or start fires: run only with "/pktest tutto", in a test world. */
    static final Set<String> PERMANENT = Set.of("ice_creation", "water_creation", "flora_crop_growth", "flora_tree_growth",
            "flora_break_logs", "flora_forestify", "flora_flower_field", "flora_spore_cloud", "flora_petals_of_peace",
            "gravity_strengthen", "dimension_gate", "lightning_lightning", "lightning_summon", "fire_flame");

    /** Not powers (companion orders, world time, chat warps...): never part of a test run. */
    private static final Set<String> NEVER = Set.of("test_run", "warp_player", "clear_sky", "comp_follow", "comp_attack",
            "comp_recall", "comp_home", "comp_return_home", "guardian_attack", "guardian_home_set", "guardian_home",
            "summon_companion", "clear_projectiles", "clear_all");

    private static final class Run {
        final List<String> queue; final Vec3 origin; final float yRot; final ServerLevel level;
        final List<String> lines = new ArrayList<>();
        int index = -1, stepStart, ok, errors, quiet;
        Husk target;
        float targetHp; Vec3 targetPos, playerPos;
        String error;
        Run(ServerPlayer p, List<String> queue) {
            this.queue = queue; origin = p.position(); yRot = p.getYRot(); level = p.serverLevel();
        }
    }

    private static final Map<UUID, Run> RUNS = new HashMap<>();

    private TestRun() {}

    private static void chat(ServerPlayer p, String text, ChatFormatting color) {
        p.sendSystemMessage(Component.literal(text).withStyle(color));
    }

    /** filter: "" = every safe power; "tutto" = also the permanent ones; anything else = action prefix (e.g. "fire_"). */
    static void start(ServerPlayer p, String filter) {
        if (RUNS.containsKey(p.getUUID())) {
            stop(p, "fermato da te");
            return;
        }
        if (!p.isCreative()) {
            chat(p, "Collaudo: serve la modalità creativa (meglio in un mondo superflat di prova).", ChatFormatting.RED);
            return;
        }
        boolean all = filter.equalsIgnoreCase("tutto");
        String prefix = all ? "" : filter.trim();
        List<String> queue = new ArrayList<>();
        int skipped = 0;
        for (String a : PowerList.ACTIONS) {
            if (NEVER.contains(a) || !a.startsWith(prefix)) continue;
            if (!all && PERMANENT.contains(a)) { skipped++; continue; }
            queue.add(a);
        }
        if (queue.isEmpty()) {
            chat(p, "Collaudo: nessun potere corrisponde a \"" + filter + "\".", ChatFormatting.RED);
            return;
        }
        Run r = new Run(p, queue);
        r.lines.add("Collaudo PowerKeys " + LocalDateTime.now() + " - filtro: " + (filter.isEmpty() ? "(tutti i sicuri)" : filter));
        RUNS.put(p.getUUID(), r);
        chat(p, "Collaudo avviato: " + queue.size() + " poteri, circa " + (queue.size() * STEP / 20 / 60 + 1) + " min."
                + (skipped > 0 ? " Saltati " + skipped + " che modificano il mondo (usa /pktest tutto)." : "")
                + " Resta fermo; ripremi o /pktest stop per fermare.", ChatFormatting.AQUA);
    }

    static void stop(ServerPlayer p, String why) {
        Run r = RUNS.remove(p.getUUID());
        if (r == null) return;
        if (r.target != null) r.target.discard();
        Powers.resetQuiet(p);
        int done = r.ok + r.quiet + r.errors;
        r.lines.add("");
        r.lines.add("Fine (" + why + "): " + r.ok + " ok, " + r.quiet + " senza effetto visibile, " + r.errors + " errori, su " + done + " provati.");
        Path file = write(p.server, r);
        chat(p, "Collaudo finito (" + why + "): " + r.ok + " ok, " + r.quiet + " da guardare, " + r.errors + " errori.", r.errors > 0 ? ChatFormatting.RED : ChatFormatting.GREEN);
        if (file != null) chat(p, "Rapporto: " + file.toAbsolutePath(), ChatFormatting.GRAY);
    }

    /** Rewritten before every power, so after a crash the file names the power that was running. */
    private static Path write(MinecraftServer server, Run r, String... extra) {
        Path file = server.getServerDirectory().resolve("powerkeys-collaudo.txt");
        List<String> out = new ArrayList<>(r.lines);
        out.addAll(List.of(extra));
        try {
            Files.write(file, out, StandardCharsets.UTF_8);
            return file;
        } catch (IOException e) {
            PowerKeys.LOG.warn("Could not write the test report", e);
            return null;
        }
    }

    private static void placeTarget(ServerPlayer p, Run r) {
        Vec3 fwd = Vec3.directionFromRotation(0, r.yRot);
        Vec3 at = r.origin.add(fwd.scale(6));
        if (r.target == null || !r.target.isAlive() || r.target.level() != r.level) {
            if (r.target != null) r.target.discard();
            r.target = EntityType.HUSK.create(r.level, EntitySpawnReason.COMMAND);
            if (r.target == null) return;
            r.target.setCustomName(Component.literal("Bersaglio"));
            r.target.setPersistenceRequired();
            var hp = r.target.getAttribute(Attributes.MAX_HEALTH);
            if (hp != null) hp.setBaseValue(200);
            // it must not wander off: "moved" and "hit" then come from the power, not from the Husk's own walking
            var speed = r.target.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null) speed.setBaseValue(0);
            r.level.addFreshEntity(r.target);
        }
        r.target.removeAllEffects();
        r.target.clearFire();
        r.target.setHealth(r.target.getMaxHealth());
        r.target.invulnerableTime = 0; // the previous power's hit must not shield it from this one
        r.target.setDeltaMovement(Vec3.ZERO);
        r.target.teleportTo(at.x, r.level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at)).getY(), at.z);
        r.target.setYRot(r.yRot + 180);
    }

    private static void aimAt(ServerPlayer p, Run r) {
        Vec3 eye = r.origin.add(0, p.getEyeHeight(), 0);
        Vec3 d = r.target == null ? Vec3.directionFromRotation(0, r.yRot) : r.target.getBoundingBox().getCenter().subtract(eye);
        float yaw = (float) (Math.toDegrees(Math.atan2(-d.x, d.z)));
        float pitch = (float) (-Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z))));
        if (p.isPassenger()) p.stopRiding();
        p.teleportTo(r.level, r.origin.x, r.origin.y, r.origin.z, Set.of(), yaw, pitch, true);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }

    /** A power's tick threw while a run is active: blame the power being tested and keep going. */
    static boolean onTickError(RuntimeException e) {
        if (RUNS.isEmpty()) return false;
        PowerKeys.LOG.error("PowerKeys test: error in a power tick", e);
        for (Run r : RUNS.values()) if (r.error == null) r.error = "(nel tick) " + e;
        return true;
    }

    static void tick(MinecraftServer server) {
        if (RUNS.isEmpty()) return;
        int t = server.getTickCount();
        for (UUID id : List.copyOf(RUNS.keySet())) {
            Run r = RUNS.get(id);
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null) { RUNS.remove(id); if (r.target != null) r.target.discard(); continue; }
            // spectator is allowed: a Phase power may be running
            if (!p.isAlive() || !p.isCreative() && !p.isSpectator()) { stop(p, p.isAlive() ? "uscito dalla creativa" : "sei morto"); continue; }
            if (r.index < 0 || t - r.stepStart >= STEP) {
                if (r.index >= 0) judge(p, r);
                r.index++;
                if (r.index >= r.queue.size()) { stop(p, "completato"); continue; }
                r.stepStart = t;
                Powers.resetQuiet(p);
                TimeDimensionPowers.leavePocketNow(p); // Dimension Hop takes you (and the target) into the pocket
                WorldBuildPowers.restoreNear(r.level, r.origin, 16); // walls, icebergs, towers of the previous power
                p.setHealth(p.getMaxHealth());
                p.getFoodData().setFoodLevel(20);
                placeTarget(p, r);
                aimAt(p, r);
                if (p.serverLevel() != r.level) { stop(p, "cambio di dimensione non rientrato"); continue; }
            }
            String a = r.queue.get(r.index);
            p.displayClientMessage(Component.literal("Collaudo " + (r.index + 1) + "/" + r.queue.size() + ": ")
                    .append(Component.translatable("menu.powerkeys." + a)).withStyle(ChatFormatting.AQUA), true);
            if (t - r.stepStart == FIRE_AT) {
                aimAt(p, r); // the target may have walked
                r.targetHp = r.target == null ? 0 : r.target.getHealth();
                r.targetPos = r.target == null ? Vec3.ZERO : r.target.position();
                r.playerPos = p.position();
                r.error = null;
                write(server, r, "IN CORSO: " + a + " (se il gioco si blocca o crasha, è questo)");
                try {
                    ServerActions.handle(p, new ActionPayload(a, ""));
                } catch (Throwable e) {
                    r.error = e.toString();
                    PowerKeys.LOG.error("PowerKeys test: {} failed", a, e);
                }
            }
        }
    }

    private static void judge(ServerPlayer p, Run r) {
        String a = r.queue.get(r.index);
        String name = Component.translatable("menu.powerkeys." + a).getString();
        if (r.error != null) {
            r.errors++;
            r.lines.add("ERRORE  " + a + " (" + name + "): " + r.error);
            chat(p, "✘ " + name + ": " + r.error, ChatFormatting.RED);
            return;
        }
        List<String> seen = new ArrayList<>();
        if (r.target != null) {
            float dmg = r.targetHp - (r.target.isAlive() ? r.target.getHealth() : 0);
            if (dmg > 0.01f) seen.add(String.format("bersaglio -%.1f", dmg));
            if (!r.target.isAlive()) seen.add("bersaglio ucciso");
            double moved = r.target.position().distanceTo(r.targetPos);
            if (moved > 1) seen.add(String.format("bersaglio spostato %.1f", moved));
            if (!r.target.getActiveEffects().isEmpty()) seen.add("effetti sul bersaglio " + r.target.getActiveEffects().size());
            if (r.target.isOnFire()) seen.add("bersaglio in fiamme");
        }
        double self = p.position().distanceTo(r.playerPos);
        if (self > 1) seen.add(String.format("tu spostato %.1f", self));
        if (!p.getActiveEffects().isEmpty()) seen.add("effetti su di te " + p.getActiveEffects().size());
        if (p.serverLevel() != r.level) seen.add("cambio dimensione");
        if (seen.isEmpty()) {
            r.quiet++;
            r.lines.add("GUARDA  " + a + " (" + name + "): nessun effetto misurabile (può essere normale: on/off, oggetti, particelle)"
                    + (r.target != null && !p.hasLineOfSight(r.target) ? " - bersaglio non in vista" : ""));
            chat(p, "• " + name + ": nessun effetto misurabile", ChatFormatting.YELLOW);
        } else {
            r.ok++;
            r.lines.add("OK      " + a + " (" + name + "): " + String.join(", ", seen));
            chat(p, "✔ " + name + ": " + String.join(", ", seen), ChatFormatting.GREEN);
        }
    }
}
