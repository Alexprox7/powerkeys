package dev.powerkeys.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/** Four local guardian templates, each with a key registered before the world opens. */
public final class GuardianPresets {
    public static final int LIMIT = 4;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Minecraft.getInstance().gameDirectory.toPath().resolve("config/powerkeys-guardians.json");
    private static final List<CompanionPresets.Preset> PRESETS = load();

    private GuardianPresets() {}

    private static List<CompanionPresets.Preset> load() {
        try {
            if (Files.exists(FILE)) {
                CompanionPresets.Preset[] values = GSON.fromJson(Files.readString(FILE), CompanionPresets.Preset[].class);
                if (values != null) return new ArrayList<>(List.of(values).subList(0, Math.min(values.length, LIMIT)));
            }
        } catch (Exception ignored) { }
        return new ArrayList<>();
    }

    public static List<CompanionPresets.Preset> all() { return List.copyOf(PRESETS); }
    public static CompanionPresets.Preset get(int index) { return index >= 0 && index < PRESETS.size() ? PRESETS.get(index) : null; }

    public static void save(CompanionPresets.Preset preset) {
        List<CompanionPresets.Preset> updated = new ArrayList<>(PRESETS);
        updated.removeIf(p -> p.name().equalsIgnoreCase(preset.name()));
        if (updated.size() == LIMIT) updated.remove(LIMIT - 1);
        updated.add(0, preset);
        Path temp = FILE.resolveSibling(FILE.getFileName() + ".tmp");
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(temp, GSON.toJson(updated));
            Files.move(temp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            PRESETS.clear();
            PRESETS.addAll(updated);
        } catch (Exception e) {
            try { Files.deleteIfExists(temp); } catch (Exception ignored) { }
            throw new IllegalStateException("Could not save guardian preset", e);
        }
    }
}
