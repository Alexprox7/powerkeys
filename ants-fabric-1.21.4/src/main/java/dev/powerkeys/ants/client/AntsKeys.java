package dev.powerkeys.ants.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.powerkeys.ants.AntAction;
import dev.powerkeys.ants.GiantAnt;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Rebindable keys for the giant ant (Controls → PowerKeys Ants) and the sugar-rush readout. */
final class AntsKeys {
    private static final String CATEGORY = "key.categories.powerkeys_ants";
    private static KeyMapping low, sugar, dig, grab, home, bridge;
    private static boolean digSent, jumpWasDown;
    private static int lastJumpTap = -100;

    private AntsKeys() {}

    static void register() {
        low = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.powerkeys_ants.low", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, CATEGORY));
        sugar = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.powerkeys_ants.sugar", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, CATEGORY));
        grab = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.powerkeys_ants.grab", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, CATEGORY));
        home = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.powerkeys_ants.home", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H, CATEGORY));
        bridge = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.powerkeys_ants.bridge", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, CATEGORY));
        dig = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.powerkeys_ants.dig", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY));
        ClientTickEvents.END_CLIENT_TICK.register(AntsKeys::tick);
        ClientTickEvents.END_CLIENT_TICK.register(CeilingCamera::tick);
        GiantAnt.sendAction = a -> ClientPlayNetworking.send(new AntAction(a));
    }

    private static void tick(Minecraft mc) {
        if (mc.player == null || !(mc.player.getVehicle() instanceof GiantAnt ant)) {
            while (low.consumeClick()) {}
            while (sugar.consumeClick()) {}
            while (grab.consumeClick()) {}
            while (home.consumeClick()) {}
            while (bridge.consumeClick()) {}
            digSent = GiantAnt.localDigHeld = GiantAnt.localJumpHeld = GiantAnt.localSprintHeld = jumpWasDown = false;
            return;
        }
        while (low.consumeClick()) ClientPlayNetworking.send(new AntAction("low"));
        while (sugar.consumeClick()) ClientPlayNetworking.send(new AntAction("sugar"));
        while (grab.consumeClick()) ClientPlayNetworking.send(new AntAction("grab"));
        while (home.consumeClick()) ClientPlayNetworking.send(new AntAction("home"));
        while (bridge.consumeClick()) ClientPlayNetworking.send(new AntAction("bridge"));
        // dig: the R key, or the right mouse button held while aiming at a block (on a mob it stays the PowerKeys bite)
        boolean rightDig = mc.options.keyUse.isDown() && mc.screen == null && mc.player.getMainHandItem().isEmpty()
                && mc.hitResult != null && mc.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK;
        boolean digging = dig.isDown() || rightDig;
        GiantAnt.localDigHeld = digging;
        GiantAnt.localJumpHeld = mc.options.keyJump.isDown();
        GiantAnt.localSprintHeld = mc.options.keySprint.isDown();
        while (mc.options.keyJump.consumeClick()) { // every press counts, even one shorter than a tick
            if (!jumpWasDown || !(ant instanceof dev.powerkeys.ants.WingedAnt w)) continue; // presses from before mounting don't count
            if (mc.player.tickCount - lastJumpTap <= 7) { // double tap jump: fly / glide, like creative flight
                w.toggleFlight();
                lastJumpTap = -100;
            } else lastJumpTap = mc.player.tickCount;
        }
        jumpWasDown = true; // here: "has been riding since last tick"
        if (digging != digSent) {
            digSent = digging;
            ClientPlayNetworking.send(new AntAction(digSent ? "dig_on" : "dig_off"));
        }
        if (mc.player.tickCount % 5 != 0) return;
        if (ant.isSugarRushing())
            mc.gui.setOverlayMessage(Component.translatable("msg.powerkeys_ants.sugar_rush").withStyle(ChatFormatting.GREEN), false);
    }
}
