package dev.powerkeys.fabric;

import dev.powerkeys.ActionPayload;
import dev.powerkeys.Companions;
import dev.powerkeys.PowerKeys;
import dev.powerkeys.ServerActions;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;

public class PowerKeysFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        PowerKeys.init(FabricLoader.getInstance().getConfigDir());
        Item totem = item("loyalty_totem", PowerKeys.totemProperties());
        Item saddle = item("mob_saddle", PowerKeys.saddleProperties());
        PowerKeys.LOYALTY_TOTEM = () -> totem;
        PowerKeys.MOB_SADDLE = () -> saddle;
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(e -> {
            e.accept(totem);
            e.accept(saddle);
        });

        PayloadTypeRegistry.serverboundPlay().register(ActionPayload.TYPE, ActionPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ActionPayload.TYPE,
                (payload, ctx) -> ctx.server().execute(() -> ServerActions.handle(ctx.player(), payload)));

        ServerTickEvents.END_SERVER_TICK.register(ServerActions::tick);
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> Companions.onEntityLoad(entity));
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> Companions.onUseEntity(player, level, hand, entity));
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> Companions.allowDamage(entity, source));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ServerActions.onLogout(handler.getPlayer()));
    }

    private static Item item(String name, Item.Properties props) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, PowerKeys.id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, new Item(props.setId(key)));
    }
}
