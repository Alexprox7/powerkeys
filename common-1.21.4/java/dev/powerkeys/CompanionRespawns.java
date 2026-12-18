package dev.powerkeys;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

/** World-persistent death queue for owned companions; guardians are intentionally excluded. */
public final class CompanionRespawns extends SavedData {
    private static final String DATA_ID = "powerkeys_companion_respawns";
    private static final SavedData.Factory<CompanionRespawns> FACTORY = new SavedData.Factory<>(
            CompanionRespawns::new, CompanionRespawns::load, DataFixTypes.LEVEL);
    private final Map<UUID, Pending> pending = new HashMap<>();

    private record Pending(UUID owner, long readyAt, CompoundTag entity) {}

    private static CompanionRespawns get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    public static void onDeath(LivingEntity entity) {
        if (!(entity instanceof Mob mob) || !mob.getTags().contains("pk_companion")
                || mob.getTags().contains("powers.guardian")) return;
        UUID owner = Companions.ownerOf(mob);
        MinecraftServer server = mob.level().getServer();
        if (owner == null || server == null) return;

        CompoundTag snapshot = mob.saveWithoutId(new CompoundTag());
        snapshot.putString("id", BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString());
        long delay = Math.max(0, PkConfig.INSTANCE.companionRespawnSeconds) * 20L;
        CompanionRespawns data = get(server);
        data.pending.put(mob.getUUID(), new Pending(owner, server.overworld().getGameTime() + delay, snapshot.copy()));
        data.setDirty();
    }

    public static void tick(MinecraftServer server) {
        CompanionRespawns data = get(server);
        long now = server.overworld().getGameTime();
        boolean changed = false;
        for (Map.Entry<UUID, Pending> entry : Map.copyOf(data.pending).entrySet()) {
            Pending record = entry.getValue();
            ServerPlayer owner = server.getPlayerList().getPlayer(record.owner());
            if (record.readyAt() > now || owner == null) continue;

            ServerLevel level = owner.serverLevel();
            Entity restored;
            try {
                restored = EntityType.loadEntityRecursive(record.entity().copy(), level, EntitySpawnReason.MOB_SUMMONED, e -> e);
            } catch (RuntimeException e) {
                PowerKeys.LOG.warn("Could not restore companion {}; retrying", entry.getKey(), e);
                data.pending.put(entry.getKey(), new Pending(record.owner(), now + 200, record.entity()));
                changed = true;
                continue;
            }
            if (!(restored instanceof Mob mob)) {
                data.pending.put(entry.getKey(), new Pending(record.owner(), now + 200, record.entity()));
                changed = true;
                continue;
            }
            mob.setPos(owner.getX() + 1, owner.getY(), owner.getZ() + 1);
            if (!level.noCollision(mob)) mob.setPos(owner.getX(), owner.getY(), owner.getZ());
            mob.setDeltaMovement(Vec3.ZERO);
            mob.clearFire();
            mob.resetFallDistance();
            mob.setHealth(mob.getMaxHealth());
            if (level.addFreshEntity(mob)) {
                Companions.onEntityLoad(mob);
                Companions.msg(owner, net.minecraft.network.chat.Component.translatable("msg.powerkeys.companion_revived", mob.getDisplayName()));
                data.pending.remove(entry.getKey());
            } else {
                mob.discard();
                data.pending.put(entry.getKey(), new Pending(record.owner(), now + 200, record.entity()));
            }
            changed = true;
        }
        if (changed) data.setDirty();
    }

    private static CompanionRespawns load(CompoundTag tag, HolderLookup.Provider registries) {
        CompanionRespawns data = new CompanionRespawns();
        ListTag entries = tag.getList("pending", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag item = entries.getCompound(i);
            try {
                UUID id = item.getUUID("id");
                data.pending.put(id, new Pending(item.getUUID("owner"), item.getLong("ready"), item.getCompound("entity").copy()));
            } catch (IllegalArgumentException ignored) { }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag entries = new ListTag();
        pending.forEach((id, record) -> {
            CompoundTag item = new CompoundTag();
            item.putUUID("id", id);
            item.putUUID("owner", record.owner());
            item.putLong("ready", record.readyAt());
            item.put("entity", record.entity().copy());
            entries.add(item);
        });
        tag.put("pending", entries);
        return tag;
    }
}
