package dev.powerkeys.ants;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

/** config/powerkeys_ants.properties: switches for the experimental ceiling walk (it may clash with camera mods). */
public final class AntsConfig {
    public static boolean ceilingWalking = true, ceilingCameraRoll = true;

    private AntsConfig() {}

    static void load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("powerkeys_ants.properties");
        Properties p = new Properties();
        if (Files.exists(file)) {
            try (Reader r = Files.newBufferedReader(file)) { p.load(r); } catch (IOException ignored) {}
        }
        ceilingWalking = Boolean.parseBoolean(p.getProperty("ceiling_walking", "true"));
        ceilingCameraRoll = Boolean.parseBoolean(p.getProperty("ceiling_camera_roll", "true"));
        p.setProperty("ceiling_walking", Boolean.toString(ceilingWalking));
        p.setProperty("ceiling_camera_roll", Boolean.toString(ceilingCameraRoll));
        try (Writer w = Files.newBufferedWriter(file)) {
            p.store(w, "PowerKeys Ants (experimental ceiling walk: the giant ant climbs onto ceilings; camera_roll turns your view upside down)");
        } catch (IOException ignored) {}
    }
}
