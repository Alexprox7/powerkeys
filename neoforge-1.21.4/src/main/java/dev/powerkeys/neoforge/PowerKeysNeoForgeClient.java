package dev.powerkeys.neoforge;

import dev.powerkeys.ActionPayload;
import dev.powerkeys.client.ClientKeys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

final class PowerKeysNeoForgeClient {
    private PowerKeysNeoForgeClient() {}

    static void init(IEventBus modBus) {
        modBus.addListener(RegisterKeyMappingsEvent.class, e -> ClientKeys.create(k -> {
            e.register(k);
            return k;
        }));
        ClientKeys.sender = payload -> {
            Minecraft mc = Minecraft.getInstance();
            ClientPacketListener conn = mc.getConnection();
            if (conn != null && conn.hasChannel(ActionPayload.TYPE)) {
                PacketDistributor.sendToServer(payload);
            } else if (mc.player != null) {
                mc.player.displayClientMessage(Component.translatable("msg.powerkeys.no_server_mod"), true);
            }
        };
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> ClientKeys.tick(Minecraft.getInstance()));
    }
}
