package dev.powerkeys.fabric;

import dev.powerkeys.ActionPayload;
import dev.powerkeys.client.ClientKeys;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public class PowerKeysFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientKeys.create(KeyBindingHelper::registerKeyBinding);
        ClientKeys.sender = payload -> {
            if (ClientPlayNetworking.canSend(ActionPayload.TYPE)) {
                ClientPlayNetworking.send(payload);
            } else if (Minecraft.getInstance().player != null) {
                Minecraft.getInstance().player.displayClientMessage(Component.translatable("msg.powerkeys.no_server_mod"), true);
            }
        };
        ClientTickEvents.END_CLIENT_TICK.register(ClientKeys::tick);
    }
}
