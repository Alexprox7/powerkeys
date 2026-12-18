package dev.powerkeys.neoforge;

import dev.powerkeys.ActionPayload;
import dev.powerkeys.Companions;
import dev.powerkeys.PowerKeys;
import dev.powerkeys.ServerActions;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(PowerKeys.MODID)
public final class PowerKeysNeoForge {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(PowerKeys.MODID);
    private static final DeferredItem<Item> TOTEM = ITEMS.registerItem("loyalty_totem", Item::new, PowerKeys.totemProperties());
    private static final DeferredItem<Item> SADDLE = ITEMS.registerItem("mob_saddle", Item::new, PowerKeys.saddleProperties());

    public PowerKeysNeoForge(IEventBus modBus, Dist dist) {
        PowerKeys.init(FMLPaths.CONFIGDIR.get());
        PowerKeys.LOYALTY_TOTEM = TOTEM;
        PowerKeys.MOB_SADDLE = SADDLE;
        ITEMS.register(modBus);
        modBus.addListener(BuildCreativeModeTabContentsEvent.class, e -> {
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
                e.accept(TOTEM);
                e.accept(SADDLE);
            }
        });
        modBus.addListener(RegisterPayloadHandlersEvent.class, e -> e.registrar("1").optional()
                .playToServer(ActionPayload.TYPE, ActionPayload.CODEC, (payload, ctx) -> ServerActions.handle((ServerPlayer) ctx.player(), payload)));

        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener(ServerTickEvent.Post.class, e -> ServerActions.tick(e.getServer()));
        bus.addListener(EntityJoinLevelEvent.class, e -> {
            if (!e.getLevel().isClientSide()) Companions.onEntityLoad(e.getEntity());
        });
        bus.addListener(PlayerInteractEvent.EntityInteract.class, e -> {
            InteractionResult r = Companions.onUseEntity(e.getEntity(), e.getLevel(), e.getHand(), e.getTarget());
            if (r != InteractionResult.PASS) {
                e.setCancellationResult(r);
                e.setCanceled(true);
            }
        });
        bus.addListener(LivingIncomingDamageEvent.class, e -> {
            if (!Companions.allowDamage(e.getEntity(), e.getSource())) e.setCanceled(true);
        });
        bus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp) ServerActions.onLogout(sp);
        });
        if (dist.isClient()) PowerKeysNeoForgeClient.init(modBus);
    }
}
