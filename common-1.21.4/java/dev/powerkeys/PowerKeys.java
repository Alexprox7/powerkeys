package dev.powerkeys;

import java.nio.file.Path;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Loader-independent entry point. Each platform sets the item suppliers and calls {@link #init}. */
public final class PowerKeys {
    public static final String MODID = "powerkeys";
    public static final Logger LOG = LoggerFactory.getLogger(MODID);

    public static Supplier<Item> LOYALTY_TOTEM = () -> null;
    public static Supplier<Item> TRUST_TOTEM = () -> null;
    public static Supplier<Item> MOB_SADDLE = () -> null;
    public static Supplier<Item> COMPANION_HORN = () -> null;
    public static Supplier<Item> DISCORD_STAFF = () -> null;

    public static final TagKey<EntityType<?>> FLYING_MOUNTS = tag("flying_mounts");
    public static final TagKey<EntityType<?>> SWIMMING_MOUNTS = tag("swimming_mounts");
    public static final TagKey<EntityType<?>> NATIVE_MOUNTS = tag("native_mounts");
    public static final TagKey<EntityType<?>> UNTAMEABLE = tag("untameable");

    private PowerKeys() {}

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    private static TagKey<EntityType<?>> tag(String path) {
        return TagKey.create(Registries.ENTITY_TYPE, id(path));
    }

    public static Item.Properties totemProperties() {
        return new Item.Properties().durability(64);
    }

    public static Item.Properties saddleProperties() {
        return new Item.Properties().stacksTo(1);
    }

    public static void init(Path configDir) {
        PkConfig.load(configDir);
    }
}
