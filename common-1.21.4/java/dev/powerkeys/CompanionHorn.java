package dev.powerkeys;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Companion Horn: a goat horn coloured with dye. Sneak + use pointing at one of your creatures binds it (the horn glints
 * and shows its name). Afterwards: use pointing at it sends it home, use anywhere else calls it to you, wherever it is.
 */
public class CompanionHorn extends Item {
    static final String KEY = "pk_horn_companion";
    private static final double REACH = 48;

    public CompanionHorn(Properties props) {
        super(props);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        return act(player, hand, pointed(player));
    }

    /** Clicked right on a mob: handled here before the mob's own interaction (called from Companions.onUseEntity). */
    static InteractionResult act(Player player, InteractionHand hand, Entity target) {
        if (player.level().isClientSide) return InteractionResult.SUCCESS;
        ServerPlayer p = (ServerPlayer) player;
        ItemStack horn = p.getItemInHand(hand);
        UUID bound = boundTo(horn);
        Mob mob = target instanceof Mob m && p.getUUID().equals(Companions.ownerOf(m)) ? m : null;

        if (p.isShiftKeyDown()) {
            if (mob == null) {
                Companions.msg(p, Component.translatable(target instanceof Mob ? "msg.powerkeys.not_yours" : "msg.powerkeys.horn_point"));
                return InteractionResult.FAIL;
            }
            bind(horn, mob);
            toot(p, 4);
            Companions.msg(p, Component.translatable("msg.powerkeys.horn_bound", mob.getDisplayName()));
            return InteractionResult.SUCCESS;
        }
        if (bound == null) {
            Companions.msg(p, Component.translatable("msg.powerkeys.horn_unbound"));
            return InteractionResult.FAIL;
        }
        if (mob != null && mob.getUUID().equals(bound)) { // pointing at it: back home
            if (!Companions.teleportToStoredHome(mob, p.server)) {
                Companions.msg(p, Component.translatable("msg.powerkeys.no_home"));
                return InteractionResult.FAIL;
            }
            mob.addTag(Companions.STAY); // stays there instead of running straight back to you
            toot(p, 7);
            Companions.msg(p, Component.translatable("msg.powerkeys.horn_home", mob.getDisplayName()));
        } else { // anywhere else: to me
            Mob c = find(p, bound);
            if (c == null) {
                Companions.msg(p, Component.translatable("msg.powerkeys.horn_lost"));
                return InteractionResult.FAIL;
            }
            if (c.hasPassenger(p)) return InteractionResult.PASS;
            c.removeTag(Companions.STAY);
            c.stopRiding();
            Companions.teleport(c, p.serverLevel(), p.getX(), p.getY(), p.getZ());
            toot(p, 2);
            Companions.msg(p, Component.translatable("msg.powerkeys.horn_called", c.getDisplayName()));
        }
        p.getCooldowns().addCooldown(horn, 40);
        return InteractionResult.SUCCESS;
    }

    static UUID boundTo(ItemStack horn) {
        CustomData data = horn.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(KEY)) return null;
        try {
            return UUID.fromString(data.copyTag().getString(KEY));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void bind(ItemStack horn, Mob mob) {
        CustomData.update(DataComponents.CUSTOM_DATA, horn, tag -> tag.putString(KEY, mob.getUUID().toString()));
        horn.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        horn.set(DataComponents.ITEM_NAME, Component.translatable("item.powerkeys.companion_horn.bound", mob.getDisplayName()));
        horn.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.powerkeys.companion_horn.lore", mob.getDisplayName()))));
    }

    /** The creature you are pointing at, up to {@link #REACH} blocks away and not behind a wall. */
    static Entity pointed(Player p) {
        Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(REACH));
        end = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, eye, end, p.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1),
                e -> e instanceof Mob && e.isAlive() && !p.hasPassenger(e) && !e.hasPassenger(p), eye.distanceToSqr(end));
        return hit == null ? null : hit.getEntity();
    }

    /** Loaded anywhere on the server, in any dimension (a companion in unloaded chunks cannot be reached). */
    private static Mob find(ServerPlayer p, UUID id) {
        for (ServerLevel level : p.server.getAllLevels())
            if (level.getEntity(id) instanceof Mob m && m.isAlive()) return m;
        return null;
    }

    private static void toot(ServerPlayer p, int variant) {
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(variant).value(), SoundSource.PLAYERS, 1.5F, 1F);
    }
}
