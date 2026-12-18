package dev.powerkeys;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;

/** config/powerkeys.json — read on both client (projectile list) and server (everything). */
public final class PkConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static PkConfig INSTANCE = new PkConfig();

    /** Multiplier on a ridden mob's own walking speed. */
    public double rideSpeedMultiplier = 1.0;
    /** Top speed (blocks/tick) of flying and swimming mounts. */
    public double flySpeed = 0.9;
    /** Vertical velocity of a ground mount's jump (0.6 is about 3 blocks). */
    public double jumpStrength = 0.6;
    /** Extra step height while ridden, so mounts walk up blocks like horses. */
    public double stepHeight = 1.1;
    /** Lifetime of summoned guardians in seconds; 0 = permanent. */
    public int guardianSeconds = 120;
    /** Delay before a dead companion is restored; 0 = next server tick. */
    public int companionRespawnSeconds = 60;
    public int maxGuardians = 6;
    public int projectileCooldownTicks = 2;
    public int burstCount = 5;
    /** If true, "clear sky" (day + clear weather) needs operator permission. */
    public boolean worldPowersOpOnly = false;
    /** Launchable entities and their speed in blocks/tick. Any entity id works; living mobs are refused. */
    public LinkedHashMap<String, Double> projectiles = defaultProjectiles();

    private static LinkedHashMap<String, Double> defaultProjectiles() {
        LinkedHashMap<String, Double> m = new LinkedHashMap<>();
        m.put("minecraft:arrow", 3.0);
        m.put("minecraft:spectral_arrow", 3.0);
        m.put("minecraft:trident", 2.5);
        m.put("minecraft:snowball", 2.0);
        m.put("minecraft:egg", 2.0);
        m.put("minecraft:ender_pearl", 1.8);
        m.put("minecraft:experience_bottle", 1.0);
        m.put("minecraft:fireball", 1.5);
        m.put("minecraft:small_fireball", 2.0);
        m.put("minecraft:wither_skull", 1.5);
        m.put("minecraft:dragon_fireball", 1.5);
        m.put("minecraft:wind_charge", 2.0);
        m.put("minecraft:shulker_bullet", 1.5);
        m.put("minecraft:llama_spit", 2.0);
        m.put("minecraft:tnt", 1.2);
        return m;
    }

    public static void load(Path configDir) {
        Path file = configDir.resolve("powerkeys.json");
        try {
            if (Files.exists(file)) {
                try (Reader r = Files.newBufferedReader(file)) {
                    PkConfig c = GSON.fromJson(r, PkConfig.class);
                    if (c != null) INSTANCE = c;
                }
                if (INSTANCE.projectiles == null || INSTANCE.projectiles.isEmpty()) INSTANCE.projectiles = defaultProjectiles();
            }
            Files.createDirectories(configDir);
            try (Writer w = Files.newBufferedWriter(file)) {
                GSON.toJson(INSTANCE, w);
            }
        } catch (Exception e) {
            // keep defaults rather than crash the game on a typo in the json
            PowerKeys.LOG.error("Could not read {}, using defaults", file, e);
        }
    }
}
