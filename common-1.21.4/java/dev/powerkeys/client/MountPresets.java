package dev.powerkeys.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/** Client-side names for four pre-registered, individually bindable mount slots. */
public final class MountPresets {
    public static final int LIMIT = 4;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Minecraft.getInstance().gameDirectory.toPath().resolve("config/powerkeys-mounts.json");
    private static final List<Preset> PRESETS = load();
    private static int selected;

    private MountPresets() {}

    public record Preset(String name) {}

    private static List<Preset> load() {
        try {
            if (Files.exists(FILE)) {
                Preset[] values = GSON.fromJson(Files.readString(FILE), Preset[].class);
                if (values != null) return new ArrayList<>(List.of(values).subList(0, Math.min(values.length, LIMIT)));
            }
        } catch (Exception ignored) { }
        return new ArrayList<>();
    }

    public static List<Preset> all() { return List.copyOf(PRESETS); }
    public static Preset get(int index) { return index >= 0 && index < PRESETS.size() ? PRESETS.get(index) : null; }
    public static Preset selected() { return get(selected); }

    public static void cycle(int direction) {
        if (!PRESETS.isEmpty()) selected = Math.floorMod(selected + direction, PRESETS.size());
    }

    public static void save(String name) {
        List<Preset> updated = new ArrayList<>(PRESETS);
        updated.removeIf(p -> p.name().equalsIgnoreCase(name));
        if (updated.size() == LIMIT) updated.remove(LIMIT - 1);
        updated.add(0, new Preset(name));
        Path temp = FILE.resolveSibling(FILE.getFileName() + ".tmp");
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(temp, GSON.toJson(updated));
            Files.move(temp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            PRESETS.clear();
            PRESETS.addAll(updated);
            selected = 0;
        } catch (Exception e) {
            try { Files.deleteIfExists(temp); } catch (Exception ignored) { }
            throw new IllegalStateException("Could not save mount profile", e);
        }
    }
}
