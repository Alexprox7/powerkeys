package dev.powerkeys.client;

import dev.powerkeys.PowerList;

import com.mojang.blaze3d.platform.InputConstants;
import dev.powerkeys.ActionPayload;
import dev.powerkeys.PkConfig;
import dev.powerkeys.RideClientState;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.Util;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import org.lwjgl.glfw.GLFW;

/** All keybinds. They show up under "PowerKeys" in Options > Controls and can be rebound there. */
public final class ClientKeys {
    public static final String CATEGORY = "key.categories.powerkeys";
    /** Actions shown as buttons in the PowerKeys menu. */
    public static final String[] MENU_ACTIONS = PowerList.ACTIONS;

    private static final Set<EntityType<?>> MISC_GUARDIANS = Set.of(EntityType.IRON_GOLEM, EntityType.SNOW_GOLEM, EntityType.VILLAGER);

    /** Set by the platform: sends the payload to the server. */
    public static Consumer<ActionPayload> sender = p -> {};

    private static final class Bind {
        final KeyMapping key;
        final Runnable action;
        final boolean repeat;
        int cooldown;

        Bind(KeyMapping key, Runnable action, boolean repeat) {
            this.key = key;
            this.action = action;
            this.repeat = repeat;
        }
    }

    private static final List<Bind> BINDS = new ArrayList<>();
    private static int projectileIndex;
    private static int guardianIndex = -1;
    private static List<String> guardians;
    private static int fireTaps;
    private static long lastFireTap;
    private static boolean useWasDown;

    private ClientKeys() {}

    public static void create(Function<KeyMapping, KeyMapping> register) {
        add(register, "menu", GLFW.GLFW_KEY_KP_MULTIPLY, false, () -> Minecraft.getInstance().setScreen(new PowerMenuScreen()));
        add(register, "fire", GLFW.GLFW_KEY_CAPS_LOCK, true, () -> run("fire"));
        add(register, "fire_combo", GLFW.GLFW_KEY_LEFT_SHIFT, false, ClientKeys::tapFire);
        add(register, "burst", -1, false, () -> run("burst"));
        add(register, "next_projectile", GLFW.GLFW_KEY_KP_6, false, () -> cycleProjectile(1));
        add(register, "prev_projectile", GLFW.GLFW_KEY_KP_4, false, () -> cycleProjectile(-1));
        add(register, "clear_projectiles", GLFW.GLFW_KEY_RIGHT_ALT, false, () -> run("clear_projectiles"));
        add(register, "summon_guardian", GLFW.GLFW_KEY_KP_9, false, () -> run("summon_guardian"));
        add(register, "summon_companion", GLFW.GLFW_KEY_KP_5, false, () -> run("summon_companion"));
        add(register, "next_guardian", GLFW.GLFW_KEY_KP_8, false, () -> cycleGuardian(1));
        add(register, "prev_guardian", GLFW.GLFW_KEY_KP_7, false, () -> cycleGuardian(-1));
        add(register, "clear_sky", GLFW.GLFW_KEY_PAUSE, false, () -> run("clear_sky"));
        add(register, "comp_follow", GLFW.GLFW_KEY_KP_3, false, () -> run("comp_follow"));
        add(register, "comp_attack", GLFW.GLFW_KEY_KP_DECIMAL, false, () -> run("comp_attack"));
        add(register, "mount_call", GLFW.GLFW_KEY_INSERT, false, () -> run("mount_call"));
        add(register, "mount_home", GLFW.GLFW_KEY_DELETE, false, () -> run("mount_home"));
        add(register, "mount_special", -1, false, () -> run("mount_special"));
        add(register, "mount_set_home", -1, false, () -> run("mount_set_home"));
        BINDS.add(new Bind(register.apply(new KeyMapping("key.powerkeys.chorus_teleport", InputConstants.Type.MOUSE,
                GLFW.GLFW_MOUSE_BUTTON_4, CATEGORY)), () -> run("chorus_teleport"), false));
        for (String a : MENU_ACTIONS) {
            if (a.equals("chorus_teleport") || BINDS.stream().anyMatch(b -> b.key.getName().equals("key.powerkeys." + a))) continue;
            add(register, a, -1, false, () -> run(a));
        }
        for (int i = 0; i < CompanionPresets.LIMIT; i++) {
            final int slot = i;
            add(register, "companion_preset_" + (i + 1), -1, false, () -> summonPreset(slot));
        }
        for (int i = 0; i < GuardianPresets.LIMIT; i++) {
            final int slot = i;
            add(register, "guardian_preset_" + (i + 1), -1, false, () -> summonGuardianPreset(slot));
        }
        for (int i = 0; i < MountPresets.LIMIT; i++) {
            final int slot = i;
            add(register, "mount_call_" + (i + 1), -1, false, () -> invokeMount(slot, "mount_call"));
            add(register, "mount_set_home_" + (i + 1), -1, false, () -> invokeMount(slot, "mount_set_home"));
            add(register, "mount_home_" + (i + 1), -1, false, () -> invokeMount(slot, "mount_home"));
        }
        // one optional key per projectile type, like the old one-key-per-projectile macros
        for (String id : PkConfig.INSTANCE.projectiles.keySet()) {
            add(register, "fire." + id.replace(':', '.'), -1, true, () -> send("fire", id));
        }
    }

    private static void add(Function<KeyMapping, KeyMapping> register, String name, int key, boolean repeat, Runnable action) {
        KeyMapping k = new KeyMapping("key.powerkeys." + name, InputConstants.Type.KEYSYM, key, CATEGORY);
        BINDS.add(new Bind(register.apply(k), action, repeat));
    }

    public static void tick(Minecraft mc) {
        RideClientState.sprint = mc.options.keySprint.isDown();
        if (mc.player == null) return;
        for (Bind b : BINDS) {
            if (b.repeat) {
                // fire on press, then keep firing while held
                if (b.key.isDown()) {
                    if (b.cooldown-- <= 0) {
                        b.action.run();
                        b.cooldown = Math.max(1, PkConfig.INSTANCE.projectileCooldownTicks) - 1;
                    }
                } else {
                    b.cooldown = 0;
                }
                while (b.key.consumeClick()) { /* handled by isDown */ }
            } else {
                while (b.key.consumeClick()) b.action.run();
            }
        }
        boolean useDown = mc.options.keyUse.isDown();
        if (useDown && !useWasDown && mc.screen == null && mc.player.isPassenger()
                && mc.player.getVehicle() instanceof net.minecraft.world.entity.Mob
                && mc.player.getMainHandItem().isEmpty() && mc.player.getOffhandItem().isEmpty()) {
            send("mount_attack", "");
        }
        useWasDown = useDown;
    }

    private static void tapFire() {
        long now = Util.getMillis();
        fireTaps = now - lastFireTap > 650 ? 1 : fireTaps + 1;
        lastFireTap = now;
        if (fireTaps == 3) {
            fireTaps = 0;
            run("fire");
        }
    }

    /** Runs a menu action (the same thing its key does). */
    public static void run(String action) {
        switch (action) {
            case "summon_guardian", "summon_companion" -> openSummonScreen(action);
            case "mount_create" -> Minecraft.getInstance().setScreen(new MountScreen(Minecraft.getInstance().screen));
            case "fire", "burst" -> send(action, selectedProjectile());
            case "mount_call", "mount_set_home", "mount_home" -> send(action, selectedMountName());
            default -> send(action, "");
        }
    }

    private static String selectedMountName() {
        MountPresets.Preset preset = MountPresets.selected();
        return preset == null ? "" : preset.name();
    }

    private static void invokeMount(int slot, String action) {
        MountPresets.Preset preset = MountPresets.get(slot);
        if (preset != null) send(action, preset.name());
    }

    public static void submitMountCreate(String name) { send("mount_create", name); }

    private static void openSummonScreen(String action) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new SummonScreen(action, mc.screen, selectedGuardian()));
    }

    public static void submitSummon(String action, String entityId) {
        send(action, entityId);
    }

    static boolean savePreset(CompanionPresets.Preset preset) {
        try {
            CompanionPresets.save(preset);
            toast(Component.translatable("msg.powerkeys.preset_saved", preset.name()));
            return true;
        } catch (IllegalStateException e) {
            toast(Component.translatable("msg.powerkeys.preset_save_failed"));
            return false;
        }
    }

    static boolean saveGuardianPreset(CompanionPresets.Preset preset) {
        try {
            GuardianPresets.save(preset);
            toast(Component.translatable("msg.powerkeys.guardian_preset_saved", preset.name()));
            return true;
        } catch (IllegalStateException e) {
            toast(Component.translatable("msg.powerkeys.preset_save_failed"));
            return false;
        }
    }

    public static void submitPreset(CompanionPresets.Preset preset) {
        send("summon_companion_preset", new com.google.gson.Gson().toJson(preset));
    }

    public static void submitGuardianPreset(CompanionPresets.Preset preset) {
        send("summon_guardian_preset", new com.google.gson.Gson().toJson(preset));
    }

    static void invokePreset(int index) { summonPreset(index); }

    private static void summonPreset(int index) {
        CompanionPresets.Preset preset = CompanionPresets.get(index);
        if (preset != null) send("summon_companion_preset", new com.google.gson.Gson().toJson(preset));
    }

    static void summonGuardianPreset(int index) {
        CompanionPresets.Preset preset = GuardianPresets.get(index);
        if (preset != null) send("summon_guardian_preset", new com.google.gson.Gson().toJson(preset));
    }

    static void send(String action, String arg) {
        if (Minecraft.getInstance().getConnection() == null) return;
        sender.accept(new ActionPayload(action, arg));
    }

    private static void toast(Component c) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(c, true);
    }

    // ---- projectile selection ------------------------------------------------------------------

    static String selectedProjectile() {
        List<String> ids = new ArrayList<>(PkConfig.INSTANCE.projectiles.keySet());
        projectileIndex = Math.floorMod(projectileIndex, ids.size());
        return ids.get(projectileIndex);
    }

    static void cycleProjectile(int dir) {
        projectileIndex += dir;
        toast(Component.translatable("msg.powerkeys.selected_projectile", entityName(selectedProjectile())));
    }

    // ---- guardian selection --------------------------------------------------------------------

    private static List<String> guardianTypes() {
        if (guardians == null) {
            List<String> mobs = new ArrayList<>();
            for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
                if (type == EntityType.PLAYER || type == EntityType.ENDER_DRAGON || !type.canSummon()) continue;
                if (type.getCategory() == MobCategory.MISC && !MISC_GUARDIANS.contains(type)) continue;
                mobs.add(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString());
            }
            mobs.sort(null);
            guardians = new ArrayList<>(List.of("combo:hoglin_rider", "combo:polar_rider"));
            guardians.addAll(mobs);
        }
        return guardians;
    }

    static String selectedGuardian() {
        List<String> list = guardianTypes();
        if (guardianIndex < 0) guardianIndex = Math.max(0, list.indexOf("minecraft:iron_golem"));
        guardianIndex = Math.floorMod(guardianIndex, list.size());
        return list.get(guardianIndex);
    }

    static void cycleGuardian(int dir) {
        selectedGuardian();
        guardianIndex += dir;
        toast(Component.translatable("msg.powerkeys.selected_guardian", entityName(selectedGuardian())));
    }

    static Component entityName(String id) {
        if (id.startsWith("combo:")) return Component.translatable("guardian.powerkeys." + id.substring(6));
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl == null ? Component.literal(id)
                : BuiltInRegistries.ENTITY_TYPE.getOptional(rl).map(EntityType::getDescription).orElse(Component.literal(id));
    }
}
