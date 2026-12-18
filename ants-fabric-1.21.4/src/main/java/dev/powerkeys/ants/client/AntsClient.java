package dev.powerkeys.ants.client;

import dev.powerkeys.ants.AntKind;
import dev.powerkeys.ants.AntsMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.CubeDeformation;

public final class AntsClient implements ClientModInitializer {
    static final ModelLayerLocation GIANT_ANT_LAYER = new ModelLayerLocation(AntsMod.id("giant_ant"), "main");
    static final ModelLayerLocation GIANT_ANT_ARMOR_LAYER = new ModelLayerLocation(AntsMod.id("giant_ant"), "armor");

    private static final java.util.Map<String, ModelLayerLocation> KIND_LAYERS = new java.util.HashMap<>();

    /** One model layer per wild shape, registered once (red and brown share "medium"). */
    private static ModelLayerLocation layer(String model) {
        return KIND_LAYERS.computeIfAbsent(model, m -> {
            ModelLayerLocation l = new ModelLayerLocation(AntsMod.id(m + "_ant"), "main");
            EntityModelLayerRegistry.registerModelLayer(l, () -> shape(m, CubeDeformation.NONE));
            return l;
        });
    }

    private static net.minecraft.client.model.geom.builders.LayerDefinition shape(String m, CubeDeformation d) {
        return switch (m) {
            case "tiny" -> AntKindsModelLayers.tiny(d);
            case "worker" -> AntKindsModelLayers.worker(d);
            case "medium" -> AntKindsModelLayers.medium(d);
            case "soldier" -> AntKindsModelLayers.soldier(d);
            default -> AntKindsModelLayers.queen(d);
        };
    }

    @Override
    public void onInitializeClient() {
        EntityModelLayerRegistry.registerModelLayer(GIANT_ANT_LAYER, () -> GiantAntModelLayer.create(CubeDeformation.NONE));
        EntityModelLayerRegistry.registerModelLayer(GIANT_ANT_ARMOR_LAYER, () -> GiantAntModelLayer.create(new CubeDeformation(0.4F)));
        EntityRendererRegistry.register(AntsMod.GIANT_ANT, GiantAntRenderer::new);
        for (var e : java.util.Map.of(AntsMod.TINY_ANT, "tiny", AntsMod.WORKER_ANT, "worker", AntsMod.RED_ANT, "medium",
                AntsMod.BROWN_ANT, "medium", AntsMod.SOLDIER_ANT, "soldier").entrySet()) {
            ModelLayerLocation layer = layer(e.getValue());
            EntityRendererRegistry.register(e.getKey(), ctx -> new WildAntRenderer(ctx, layer, 0.4F));
        }
        ModelLayerLocation queen = layer("queen");
        ModelLayerLocation queenArmor = new ModelLayerLocation(AntsMod.id("queen_ant"), "armor");
        EntityModelLayerRegistry.registerModelLayer(queenArmor, () -> shape("queen", new CubeDeformation(0.4F)));
        EntityRendererRegistry.register(AntsMod.QUEEN_ANT, ctx -> new GiantAntRenderer(ctx, queen, queenArmor, "queen_ant", "queen_ant_armor", AntKind.QUEEN.renderScale, 1.2F));
        EntityRendererRegistry.register(AntsMod.WINGED_ANT, ctx -> new GiantAntRenderer(ctx, GIANT_ANT_LAYER, GIANT_ANT_ARMOR_LAYER, "winged_ant", "giant_ant_armor", 1, 0.9F));
        AntsKeys.register();
    }
}
