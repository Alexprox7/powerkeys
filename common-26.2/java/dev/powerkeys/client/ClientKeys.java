package dev.powerkeys.client;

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
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import org.lwjgl.glfw.GLFW;

/** All keybinds. They show up under "PowerKeys" in Options > Controls and can be rebound there. */
public final class ClientKeys {
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(dev.powerkeys.PowerKeys.id("main"));
    /** Actions shown as buttons in the PowerKeys menu. */
    public static final String[] MENU_ACTIONS = {
            "force_field", "area_fangs", "combat_mode", "debuff_aura",
            "chorus_teleport", "blink", "chorus_shot", "warp_player",
            "flora_bloom", "flora_roots", "flora_thorns", "clear_sky",
            "comp_follow", "comp_attack", "comp_recall", "comp_home",
            "mount_call", "mount_home", "clear_projectiles", "clear_all"};

    private static final Set<EntityType<?>> MISC_GUARDIANS = Set.of(net.minecraft.world.entity.EntityTypes.IRON_GOLEM, net.minecraft.world.entity.EntityTypes.SNOW_GOLEM, net.minecraft.world.entity.EntityTypes.VILLAGER);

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

    private ClientKeys() {}

    public static void create(Function<KeyMapping, KeyMapping> register) {
        add(register, "menu", GLFW.GLFW_KEY_KP_MULTIPLY, false, () -> Minecraft.getInstance().gui.setScreen(new PowerMenuScreen()));
        add(register, "fire", GLFW.GLFW_KEY_CAPS_LOCK, true, () -> run("fire"));
        add(register, "burst", -1, false, () -> run("burst"));
        add(register, "next_projectile", GLFW.GLFW_KEY_KP_6, false, () -> cycleProjectile(1));
        add(register, "prev_projectile", GLFW.GLFW_KEY_KP_4, false, () -> cycleProjectile(-1));
        add(register, "clear_projectiles", GLFW.GLFW_KEY_RIGHT_ALT, false, () -> run("clear_projectiles"));
        add(register, "summon_guardian", GLFW.GLFW_KEY_KP_9, false, () -> run("summon_guardian"));
        add(register, "next_guardian", GLFW.GLFW_KEY_KP_8, false, () -> cycleGuardian(1));
        add(register, "prev_guardian", GLFW.GLFW_KEY_KP_7, false, () -> cycleGuardian(-1));
        add(register, "clear_sky", GLFW.GLFW_KEY_PAUSE, false, () -> run("clear_sky"));
        add(register, "comp_follow", GLFW.GLFW_KEY_KP_3, false, () -> run("comp_follow"));
        add(register, "comp_attack", GLFW.GLFW_KEY_KP_DECIMAL, false, () -> run("comp_attack"));
        add(register, "mount_call", GLFW.GLFW_KEY_INSERT, false, () -> run("mount_call"));
        add(register, "mount_home", GLFW.GLFW_KEY_DELETE, false, () -> run("mount_home"));
        BINDS.add(new Bind(register.apply(new KeyMapping("key.powerkeys.chorus_teleport", InputConstants.Type.MOUSE,
                GLFW.GLFW_MOUSE_BUTTON_4, CATEGORY)), () -> run("chorus_teleport"), false));
        for (String a : MENU_ACTIONS) {
            if (a.equals("chorus_teleport") || BINDS.stream().anyMatch(b -> b.key.getName().equals("key.powerkeys." + a))) continue;
            add(register, a, -1, false, () -> run(a));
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
    }

    /** Runs a menu action (the same thing its key does). */
    public static void run(String action) {
        switch (action) {
            case "fire", "burst" -> send(action, selectedProjectile());
            case "summon_guardian" -> send(action, selectedGuardian());
            default -> send(action, "");
        }
    }

    static void send(String action, String arg) {
        if (Minecraft.getInstance().getConnection() == null) return;
        sender.accept(new ActionPayload(action, arg));
    }

    private static void toast(Component c) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.sendOverlayMessage(c);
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
                if (type == net.minecraft.world.entity.EntityTypes.PLAYER || type == net.minecraft.world.entity.EntityTypes.ENDER_DRAGON || !type.canSummon()) continue;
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
        Identifier rl = Identifier.tryParse(id);
        return rl == null ? Component.literal(id)
                : BuiltInRegistries.ENTITY_TYPE.getOptional(rl).map(EntityType::getDescription).orElse(Component.literal(id));
    }
}
