package dev.powerkeys.ants;

import dev.powerkeys.ants.mixin.SpawnPlacementsInvoker;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** PowerKeys Ants: ants from the Bedrock "ANTS!" add-on, rebuilt for Java. Requires PowerKeys. */
public final class AntsMod implements ModInitializer {
    public static final String MOD_ID = "powerkeys_ants";

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    private static final ResourceKey<EntityType<?>> GIANT_ANT_KEY = ResourceKey.create(Registries.ENTITY_TYPE, id("giant_ant"));
    // hitbox under one block wide, so it fits 1-wide gaps; the model is bigger (like the original add-on)
    public static final EntityType<GiantAnt> GIANT_ANT = Registry.register(BuiltInRegistries.ENTITY_TYPE, GIANT_ANT_KEY,
            EntityType.Builder.of(GiantAnt::new, MobCategory.CREATURE).sized(0.95F, 1.0F).eyeHeight(0.8F)
                    .passengerAttachments(0.8F).clientTrackingRange(10).build(GIANT_ANT_KEY));

    private static final ResourceKey<EntityType<?>> WINGED_ANT_KEY = ResourceKey.create(Registries.ENTITY_TYPE, id("winged_ant"));
    public static final EntityType<WingedAnt> WINGED_ANT = Registry.register(BuiltInRegistries.ENTITY_TYPE, WINGED_ANT_KEY,
            EntityType.Builder.of(WingedAnt::new, MobCategory.CREATURE).sized(0.95F, 1.0F).eyeHeight(0.8F)
                    .passengerAttachments(0.8F).clientTrackingRange(10).build(WINGED_ANT_KEY));

    private static <T extends WildAnt> EntityType<T> ant(AntKind k, EntityType.EntityFactory<T> factory, MobCategory category) {
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id(k.id));
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.of(factory, category).sized(k.width, k.height)
                .clientTrackingRange(8).build(key));
    }

    public static final EntityType<WildAnt> TINY_ANT = ant(AntKind.TINY, (t, l) -> new WildAnt(t, l, AntKind.TINY), MobCategory.MONSTER);
    public static final EntityType<WildAnt> WORKER_ANT = ant(AntKind.WORKER, (t, l) -> new WildAnt(t, l, AntKind.WORKER), MobCategory.MONSTER);
    public static final EntityType<WildAnt> RED_ANT = ant(AntKind.RED, (t, l) -> new WildAnt(t, l, AntKind.RED), MobCategory.CREATURE);
    public static final EntityType<WildAnt> BROWN_ANT = ant(AntKind.BROWN, (t, l) -> new WildAnt(t, l, AntKind.BROWN), MobCategory.CREATURE);
    public static final EntityType<WildAnt> SOLDIER_ANT = ant(AntKind.SOLDIER, (t, l) -> new WildAnt(t, l, AntKind.SOLDIER), MobCategory.MISC);
    private static final ResourceKey<EntityType<?>> QUEEN_KEY = ResourceKey.create(Registries.ENTITY_TYPE, id(AntKind.QUEEN.id));
    public static final EntityType<QueenAnt> QUEEN_ANT = Registry.register(BuiltInRegistries.ENTITY_TYPE, QUEEN_KEY,
            EntityType.Builder.of(QueenAnt::new, MobCategory.MISC).sized(AntKind.QUEEN.width, AntKind.QUEEN.height).eyeHeight(1.1F)
                    .passengerAttachments(1.25F).clientTrackingRange(10).build(QUEEN_KEY));

    private static final ResourceKey<Item> EGG_KEY = ResourceKey.create(Registries.ITEM, id("giant_ant_egg"));
    public static final Item GIANT_ANT_EGG = Registry.register(BuiltInRegistries.ITEM, EGG_KEY, new GiantAntEggItem(new Item.Properties().setId(EGG_KEY).stacksTo(16)));
    public static final Feature<NoneFeatureConfiguration> ANT_NEST = Registry.register(BuiltInRegistries.FEATURE, id("ant_nest"), new AntNestFeature());

    private static final ResourceKey<Item> STEEL_MANDIBLES_KEY = ResourceKey.create(Registries.ITEM, id("steel_mandibles"));
    /** Equipped on a giant ant: faster digging, 3x3 tunnels standing; enchantable (Fortune, Efficiency, weapon ones). */
    public static final Item STEEL_MANDIBLES = Registry.register(BuiltInRegistries.ITEM, STEEL_MANDIBLES_KEY,
            new Item(new Item.Properties().setId(STEEL_MANDIBLES_KEY).durability(2031).enchantable(15).repairable(Items.NETHERITE_INGOT)));

    @Override
    public void onInitialize() {
        AntsConfig.load();
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(entries -> entries.accept(STEEL_MANDIBLES));
        PayloadTypeRegistry.playC2S().register(AntAction.TYPE, AntAction.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(AntAction.TYPE, (payload, ctx) -> ctx.server().execute(() -> {
            if (ctx.player().getVehicle() instanceof GiantAnt ant) ant.onRiderAction(ctx.player(), payload.action());
        }));
        FabricDefaultAttributeRegistry.register(GIANT_ANT, GiantAnt.createAttributes());
        FabricDefaultAttributeRegistry.register(WINGED_ANT, GiantAnt.createAttributes());
        for (EntityType<? extends GiantAnt> type : java.util.List.of(GIANT_ANT, WINGED_ANT)) {
            ResourceKey<Item> eggKey = ResourceKey.create(Registries.ITEM, id(BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath() + "_spawn_egg"));
            Item egg = Registry.register(BuiltInRegistries.ITEM, eggKey, new SpawnEggItem(type, new Item.Properties().setId(eggKey)));
            ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.SPAWN_EGGS).register(entries -> entries.accept(egg));
        }
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.INGREDIENTS).register(entries -> entries.accept(GIANT_ANT_EGG));
        FabricDefaultAttributeRegistry.register(QUEEN_ANT, QueenAnt.createQueenAttributes());
        for (EntityType<? extends net.minecraft.world.entity.Mob> type : java.util.List.of(TINY_ANT, WORKER_ANT, RED_ANT, BROWN_ANT, SOLDIER_ANT, QUEEN_ANT)) {
            AntKind k = AntKind.valueOf(BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath().replace("_ant", "").toUpperCase(java.util.Locale.ROOT));
            if (k != AntKind.QUEEN) FabricDefaultAttributeRegistry.register((EntityType<? extends WildAnt>) type, WildAnt.attributes(k));
            ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(k.id + "_spawn_egg"));
            Item e = Registry.register(BuiltInRegistries.ITEM, key, new SpawnEggItem(type, new Item.Properties().setId(key)));
            ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.SPAWN_EGGS).register(entries -> entries.accept(e));
        }
        for (EntityType<WildAnt> type : java.util.List.of(TINY_ANT, WORKER_ANT, RED_ANT, BROWN_ANT))
            SpawnPlacementsInvoker.invokeRegister(type, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, WildAnt::checkSpawnRules);
        BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.DESERT, Biomes.BADLANDS, Biomes.ERODED_BADLANDS), MobCategory.MONSTER, TINY_ANT, 30, 3, 6);
        BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.DESERT, Biomes.SAVANNA, Biomes.BADLANDS), MobCategory.MONSTER, WORKER_ANT, 20, 2, 4);
        BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.PLAINS, Biomes.SAVANNA, Biomes.FOREST, Biomes.SUNFLOWER_PLAINS), MobCategory.CREATURE, RED_ANT, 4, 2, 4);
        BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.FOREST, Biomes.TAIGA, Biomes.PLAINS, Biomes.MEADOW, Biomes.BIRCH_FOREST), MobCategory.CREATURE, BROWN_ANT, 4, 2, 4);
        BiomeModifications.addFeature(BiomeSelectors.includeByKey(Biomes.DESERT, Biomes.SAVANNA, Biomes.PLAINS, Biomes.BADLANDS),
                GenerationStep.Decoration.SURFACE_STRUCTURES, ResourceKey.create(Registries.PLACED_FEATURE, id("ant_nest")));

        SpawnPlacementsInvoker.invokeRegister(GIANT_ANT, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, GiantAnt::checkSpawnRules);
        BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.DESERT), MobCategory.CREATURE, GIANT_ANT, 8, 1, 2);
        BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.PLAINS, Biomes.SAVANNA, Biomes.SAVANNA_PLATEAU),
                MobCategory.CREATURE, GIANT_ANT, 2, 1, 1);
        SpawnPlacementsInvoker.invokeRegister(WINGED_ANT, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, GiantAnt::checkSpawnRules);
        BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.SAVANNA_PLATEAU, Biomes.WINDSWEPT_SAVANNA, Biomes.BADLANDS, Biomes.DESERT),
                MobCategory.CREATURE, WINGED_ANT, 2, 1, 1);
    }
}
