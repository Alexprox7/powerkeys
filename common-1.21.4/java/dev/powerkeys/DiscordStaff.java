package dev.powerkeys;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

/**
 * Staff of Discord: use pointing at a mob to pick the first fighter (it glows), then at a second one: the two turn on
 * each other and keep fighting until one dies, they drift apart or two minutes pass. Sneak + use at nothing clears.
 */
public class DiscordStaff extends Item {
    private static final String KEY = "pk_staff_first";
    private static final int FEUD_TICKS = 20 * 120;
    private static final double MAX_APART = 64;
    private static final List<Feud> FEUDS = new ArrayList<>();

    private record Feud(Mob a, Mob b, long until) {}

    public DiscordStaff(Properties props) {
        super(props);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        return act(player, hand, CompanionHorn.pointed(player));
    }

    /** Also called from Companions.onUseEntity, so a mob clicked up close is handled before its own interaction. */
    static InteractionResult act(Player player, InteractionHand hand, Entity target) {
        if (player.level().isClientSide) return InteractionResult.SUCCESS;
        ServerPlayer p = (ServerPlayer) player;
        ItemStack staff = p.getItemInHand(hand);
        Mob first = selected(p, staff);
        if (!(target instanceof Mob mob)) {
            if (first != null && p.isShiftKeyDown()) {
                select(staff, null);
                Companions.msg(p, Component.translatable("msg.powerkeys.staff_cleared"));
                return InteractionResult.SUCCESS;
            }
            Companions.msg(p, Component.translatable("msg.powerkeys.staff_point"));
            return InteractionResult.FAIL;
        }
        if (first == mob) {
            select(staff, null);
            Companions.msg(p, Component.translatable("msg.powerkeys.staff_cleared"));
            return InteractionResult.SUCCESS;
        }
        if (first == null) {
            select(staff, mob);
            mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, 200, 0, false, false));
            p.serverLevel().playSound(null, mob.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1F, 1.2F);
            Companions.msg(p, Component.translatable("msg.powerkeys.staff_first", mob.getDisplayName()));
            return InteractionResult.SUCCESS;
        }
        select(staff, null);
        start(first, mob);
        p.serverLevel().playSound(null, mob.blockPosition(), SoundEvents.EVOKER_PREPARE_WOLOLO, SoundSource.PLAYERS, 1F, 0.8F);
        Companions.msg(p, Component.translatable("msg.powerkeys.staff_fight", first.getDisplayName(), mob.getDisplayName()));
        p.getCooldowns().addCooldown(staff, 20);
        return InteractionResult.SUCCESS;
    }

    public static void start(Mob a, Mob b) {
        FEUDS.removeIf(f -> f.a == a || f.b == a || f.a == b || f.b == b);
        FEUDS.add(new Feud(a, b, a.level().getGameTime() + FEUD_TICKS));
        for (Mob m : List.of(a, b)) m.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60, 0, false, false));
        provoke(a, b);
        provoke(b, a);
    }

    /** Target goal, brain memory and anger all point at the foe, so plain, brain-driven and neutral mobs all fight. */
    private static void provoke(Mob m, Mob foe) {
        Companions.setTarget(m, foe);
        m.setLastHurtByMob(foe);
        if (m instanceof NeutralMob n) {
            n.setPersistentAngerTarget(foe.getUUID());
            n.startPersistentAngerTimer();
        }
    }

    public static boolean isFeuding(Mob m) {
        for (Feud f : FEUDS) if (f.a == m || f.b == m) return true;
        return false;
    }

    static void tick(MinecraftServer server) {
        if (FEUDS.isEmpty() || server.getTickCount() % 10 != 0) return;
        FEUDS.removeIf(f -> !f.a.isAlive() || !f.b.isAlive() || f.a.level() != f.b.level()
                || f.a.level().getGameTime() > f.until || f.a.distanceToSqr(f.b) > MAX_APART * MAX_APART);
        for (Feud f : FEUDS) { // other goals (a nearby player, an owner's threat) would steal the target: put it back
            if (Companions.getTarget(f.a) != f.b) provoke(f.a, f.b);
            if (Companions.getTarget(f.b) != f.a) provoke(f.b, f.a);
        }
    }

    private static Mob selected(ServerPlayer p, ItemStack staff) {
        CustomData data = staff.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(KEY)) return null;
        try {
            return p.serverLevel().getEntity(UUID.fromString(data.copyTag().getString(KEY))) instanceof Mob m && m.isAlive() ? m : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void select(ItemStack staff, Mob mob) {
        CustomData.update(DataComponents.CUSTOM_DATA, staff, tag -> {
            if (mob == null) tag.remove(KEY);
            else tag.putString(KEY, mob.getUUID().toString());
        });
        staff.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, mob != null);
    }
}
