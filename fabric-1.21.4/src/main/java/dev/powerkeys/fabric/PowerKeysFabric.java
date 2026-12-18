package dev.powerkeys.fabric;

import dev.powerkeys.ActionPayload;
import dev.powerkeys.CompanionHorn;
import dev.powerkeys.Companions;
import dev.powerkeys.DiscordStaff;
import dev.powerkeys.CompanionRespawns;
import dev.powerkeys.PowerKeys;
import dev.powerkeys.ServerActions;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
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
        // Mowzie's Mobs: its mobs fight with their own moves when ridden (class touched only if the mod is present)
        if (FabricLoader.getInstance().isModLoaded("mowziesmobs")) dev.powerkeys.fabric.compat.MowzieMounts.register();
        // Icy's Better Horses: Universal Saddle = full bond at once, kick as mounted attack; Mutant Monsters: their own moves
        if (FabricLoader.getInstance().isModLoaded("icys-better-horses")) dev.powerkeys.fabric.compat.IcyHorseMounts.register();
        if (FabricLoader.getInstance().isModLoaded("mutantmonsters")) dev.powerkeys.fabric.compat.MutantMounts.register();
        Item totem = item("loyalty_totem", PowerKeys.totemProperties());
        Item trustTotem = item("trust_totem", PowerKeys.totemProperties());
        Item saddle = item("mob_saddle", PowerKeys.saddleProperties());
        PowerKeys.LOYALTY_TOTEM = () -> totem;
        PowerKeys.TRUST_TOTEM = () -> trustTotem;
        PowerKeys.MOB_SADDLE = () -> saddle;
        ResourceKey<Item> hornKey = ResourceKey.create(Registries.ITEM, PowerKeys.id("companion_horn"));
        Item horn = Registry.register(BuiltInRegistries.ITEM, hornKey, new CompanionHorn(new Item.Properties().stacksTo(1).setId(hornKey)));
        PowerKeys.COMPANION_HORN = () -> horn;
        ResourceKey<Item> staffKey = ResourceKey.create(Registries.ITEM, PowerKeys.id("discord_staff"));
        Item staff = Registry.register(BuiltInRegistries.ITEM, staffKey, new DiscordStaff(new Item.Properties().stacksTo(1).setId(staffKey)));
        PowerKeys.DISCORD_STAFF = () -> staff;
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(e -> {
            e.accept(totem);
            e.accept(trustTotem);
            e.accept(saddle);
            e.accept(horn);
            e.accept(staff);
        });

        PayloadTypeRegistry.playC2S().register(ActionPayload.TYPE, ActionPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ActionPayload.TYPE,
                (payload, ctx) -> ctx.server().execute(() -> ServerActions.handle(ctx.player(), payload)));

        ServerTickEvents.END_SERVER_TICK.register(ServerActions::tick);
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> Companions.onEntityLoad(entity));
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> Companions.onUseEntity(player, level, hand, entity));
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> Companions.allowDamage(entity, source));
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> CompanionRespawns.onDeath(entity));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ServerActions.onLogout(handler.getPlayer()));
        // /pktest [filtro|tutto|stop]: automatic test run of the powers (creative mode only, checked in TestRun)
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, env) -> dispatcher.register(Commands.literal("pktest")
                .executes(c -> {
                    ServerActions.handle(c.getSource().getPlayerOrException(), new ActionPayload("test_run", ""));
                    return 1;
                })
                .then(Commands.argument("filtro", StringArgumentType.greedyString()).executes(c -> {
                    ServerActions.handle(c.getSource().getPlayerOrException(), new ActionPayload("test_run", StringArgumentType.getString(c, "filtro")));
                    return 1;
                }))));
    }

    private static Item item(String name, Item.Properties props) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, PowerKeys.id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, new Item(props.setId(key)));
    }
}
