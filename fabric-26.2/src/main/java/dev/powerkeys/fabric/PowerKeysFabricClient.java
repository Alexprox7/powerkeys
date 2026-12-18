package dev.powerkeys.fabric;

import dev.powerkeys.ActionPayload;
import dev.powerkeys.client.ClientKeys;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public class PowerKeysFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientKeys.create(KeyMappingHelper::registerKeyMapping);
        ClientKeys.sender = payload -> {
            if (ClientPlayNetworking.canSend(ActionPayload.TYPE)) {
                ClientPlayNetworking.send(payload);
            } else if (Minecraft.getInstance().player != null) {
                Minecraft.getInstance().player.sendOverlayMessage(Component.translatable("msg.powerkeys.no_server_mod"));
            }
        };
        ClientTickEvents.END_CLIENT_TICK.register(ClientKeys::tick);
    }
}
