package dev.powerkeys;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Server side of every keybind. Must run on the server thread. */
public final class ServerActions {
    private static final Map<UUID, Map<String, Integer>> LAST_USE = new HashMap<>();

    private ServerActions() {}

    public static void handle(ServerPlayer p, ActionPayload msg) {
        if (p == null || !p.isAlive() || p.isSpectator()) return;
        String a = msg.action(), arg = msg.arg();
        boolean shot = a.equals("fire");
        int cooldown = shot ? Math.max(1, PkConfig.INSTANCE.projectileCooldownTicks) : 5;
        int now = p.level().getServer().getTickCount();
        Map<String, Integer> last = LAST_USE.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        Integer prev = last.get(a);
        if (prev != null && now - prev < cooldown) return; // anti-spam, not a mana system
        last.put(a, now);

        switch (a) {
            case "force_field" -> Powers.forceField(p);
            case "area_fangs" -> Powers.areaFangs(p);
            case "chorus_teleport" -> Powers.chorusTeleport(p);
            case "blink" -> Powers.blink(p);
            case "combat_mode" -> Powers.combatMode(p);
            case "debuff_aura" -> Powers.debuffAura(p);
            case "chorus_shot" -> Powers.chorusShot(p);
            case "summon_guardian" -> Powers.summonGuardian(p, arg);
            case "flora_bloom" -> Powers.floraBloom(p);
            case "flora_roots" -> Powers.floraRoots(p);
            case "flora_thorns" -> Powers.floraThorns(p);
            case "clear_sky" -> Powers.clearSky(p);
            case "warp_player" -> Powers.warpToPlayer(p);
            case "clear_all" -> Powers.clearAll(p);
            case "fire" -> Projectiles.fire(p, arg);
            case "burst" -> Powers.burst(p, arg);
            case "clear_projectiles" -> Projectiles.clear(p);
            case "comp_follow" -> Companions.toggleFollow(p);
            case "comp_attack" -> Companions.attackLooked(p);
            case "comp_recall" -> Companions.recall(p);
            case "comp_home" -> Companions.setHome(p);
            case "mount_call" -> Companions.callMount(p);
            case "mount_home" -> Companions.sendMountHome(p);
            default -> PowerKeys.LOG.debug("Unknown action {} from {}", a, p.getName().getString());
        }
    }

    public static void tick(MinecraftServer server) {
        Powers.tick(server);
        Companions.tick(server);
        Mounts.tick();
    }

    public static void onLogout(ServerPlayer p) {
        LAST_USE.remove(p.getUUID());
        Powers.forget(p.getUUID());
    }
}
