package dev.powerkeys;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Server side of every keybind. Must run on the server thread. */
public final class ServerActions {
    private static final Map<UUID, Map<String, Integer>> LAST_USE = new HashMap<>();

    private ServerActions() {}

    public static void handle(ServerPlayer p, ActionPayload msg) {
        if (p == null || !p.isAlive() || p.isSpectator()) return;
        String a = msg.action(), arg = msg.arg();
        boolean shot = a.equals("fire");
        int cooldown = shot ? Math.max(1, PkConfig.INSTANCE.projectileCooldownTicks) : 5;
        int now = p.server.getTickCount();
        Map<String, Integer> last = LAST_USE.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        Integer prev = last.get(a);
        if (prev != null && now - prev < cooldown) return; // anti-spam, not a mana system
        last.put(a, now);

        switch (a) {
            case "force_field" -> Powers.forceField(p);
            case "area_fangs" -> Powers.areaFangs(p);
            case "chorus_teleport" -> Powers.chorusTeleport(p);
            case "blink" -> Powers.blink(p);
            case "combat_mode" -> Powers.combatMode(p);
            case "debuff_aura" -> Powers.debuffAura(p);
            case "chorus_shot" -> Powers.chorusShot(p);
            case "copy_underwater_adaptation" -> Powers.copyUnderwaterAdaptation(p);
            case "copy_night_vision" -> Powers.copyNightVision(p);
            case "copy_fire_adaptation" -> Powers.copyFireAdaptation(p);
            case "copy_invisibility" -> Powers.copyInvisibility(p);
            case "copy_mushroom_refill" -> Powers.copyMushroomRefill(p);
            case "copy_armadillo_armor" -> Powers.copyArmadilloArmor(p);
            case "copy_guardians_watch" -> Powers.copyGuardiansWatch(p);
            case "copy_poisonous_bite" -> Powers.copyPoisonousBite(p);
            case "copy_withering_touch" -> Powers.copyWitheringTouch(p);
            case "copy_self_destruct" -> Powers.copySelfDestruct(p);
            case "copy_fireball" -> Powers.copyFireball(p);
            case "copy_wither_head" -> Powers.copyWitherHead(p);
            case "copy_wind_charge" -> Powers.copyWindCharge(p);
            case "copy_fangs_of_the_mansion" -> Powers.copyFangsOfTheMansion(p);
            case "copy_shulker_bullet" -> Powers.copyShulkerBullet(p);
            case "copy_sonic_boom" -> Powers.copySonicBoom(p);
            case "copy_dragons_breath" -> Powers.copyDragonsBreath(p);
            case "copy_cobweb_launch" -> Powers.copyCobwebLaunch(p);
            case "fire_flame" -> FireExplosionPowers.flame(p);
            case "fire_arms" -> FireExplosionPowers.fireArms(p);
            case "fire_flaming_barrage" -> FireExplosionPowers.flamingBarrage(p);
            case "fire_extinguish" -> FireExplosionPowers.extinguish(p);
            case "fire_burning_ray" -> FireExplosionPowers.burningRay(p);
            case "fire_blaze" -> FireExplosionPowers.blaze(p);
            case "fire_leap" -> FireExplosionPowers.fireLeap(p);
            case "explosion_explosion" -> FireExplosionPowers.explosion(p);
            case "explosion_bullet" -> FireExplosionPowers.explosiveBullet(p);
            case "explosion_dash" -> FireExplosionPowers.explosiveDash(p);
            case "explosion_smoke_barrier" -> FireExplosionPowers.smokeBarrier(p);
            case "explosion_train" -> FireExplosionPowers.explosiveTrain(p);
            case "heal" -> Powers.heal(p);
            case "test_run" -> TestRun.start(p, arg);
            case "time_stop" -> TimeDimensionPowers.timeStop(p);
            case "time_accelerate" -> TimeDimensionPowers.accelerate(p);
            case "time_skip" -> TimeDimensionPowers.timeSkip(p);
            case "time_stamp" -> TimeDimensionPowers.timestamp(p);
            case "time_rewind" -> TimeDimensionPowers.rewind(p);
            case "dimension_quick_portal" -> TimeDimensionPowers.quickPortal(p);
            case "dimension_gate" -> TimeDimensionPowers.dimensionalGate(p);
            case "dimension_front_gates" -> TimeDimensionPowers.frontGates(p);
            case "dimension_hop" -> TimeDimensionPowers.dimensionHop(p);
            case "void_bullet" -> VoidGravityPowers.voidBullet(p);
            case "void_charging" -> VoidGravityPowers.chargingVoid(p);
            case "void_manipulation" -> VoidGravityPowers.voidManipulation(p);
            case "void_swap" -> VoidGravityPowers.voidSwap(p);
            case "void_black_hole" -> VoidGravityPowers.blackHole(p);
            case "gravity_field" -> VoidGravityPowers.gravitationalField(p);
            case "gravity_strengthen" -> VoidGravityPowers.strengthen(p);
            case "gravity_manipulation" -> VoidGravityPowers.gravityManipulation(p);
            case "gravity_pull" -> VoidGravityPowers.pull(p);
            case "gravity_low" -> VoidGravityPowers.lowGravity(p);
            case "gravity_revert" -> VoidGravityPowers.revert(p);
            case "flora_climate_selection" -> FloraPowers.climateSelection(p);
            case "flora_item_creation" -> FloraPowers.itemCreation(p);
            case "flora_climate_ability" -> FloraPowers.climateAbility(p);
            case "flora_crop_growth" -> FloraPowers.cropGrowth(p);
            case "flora_tree_growth" -> FloraPowers.treeGrowth(p);
            case "flora_break_logs" -> FloraPowers.breakLogs(p);
            case "flora_forestify" -> FloraPowers.forestify(p);
            case "flora_inescapable_garden" -> FloraPowers.inescapableGarden(p);
            case "flora_vine" -> FloraPowers.vine(p);
            case "flora_cacti_grenade" -> FloraPowers.cactiGrenade(p);
            case "flora_spore_cloud" -> FloraPowers.sporeCloud(p);
            case "flora_warped_fungus" -> FloraPowers.warpedFungus(p);
            case "flora_piercing_vines" -> FloraPowers.piercingVines(p);
            case "flora_flower_field" -> FloraPowers.flowerField(p);
            case "flora_kelp_slap" -> FloraPowers.kelpSlap(p);
            case "flora_wooden_branch" -> FloraPowers.woodenBranch(p);
            case "flora_grass_step" -> FloraPowers.grassStep(p);
            case "flora_petals_of_peace" -> FloraPowers.petalsOfPeace(p);
            case "flora_mangrove_tower" -> FloraPowers.mangroveTower(p);
            case "flora_phasing_moss" -> FloraPowers.phasingMoss(p);
            case "flora_leaf_storm" -> FloraPowers.leafStorm(p);
            case "flora_heart_of_the_creaking" -> FloraPowers.heartOfTheCreaking(p);
            case "lightning_lightning" -> LightningHarpiePhasePowers.lightning(p);
            case "lightning_electric_string" -> LightningHarpiePhasePowers.electricString(p);
            case "lightning_charge_up" -> LightningHarpiePhasePowers.chargeUp(p);
            case "lightning_electric_zone" -> LightningHarpiePhasePowers.electricZone(p);
            case "lightning_place" -> LightningHarpiePhasePowers.placeLightning(p);
            case "lightning_summon" -> LightningHarpiePhasePowers.summonLightnings(p);
            case "lightning_blast" -> LightningHarpiePhasePowers.blast(p);
            case "harpie_wings" -> LightningHarpiePhasePowers.wings(p);
            case "harpie_razor_feather" -> LightningHarpiePhasePowers.razorFeather(p);
            case "harpie_ultra_jump" -> LightningHarpiePhasePowers.ultraJump(p);
            case "harpie_feather_lift" -> LightningHarpiePhasePowers.featherLift(p);
            case "harpie_grab" -> LightningHarpiePhasePowers.grab(p);
            case "phase_quick" -> LightningHarpiePhasePowers.quickPhase(p);
            case "phase_phase" -> LightningHarpiePhasePowers.normalPhase(p);
            case "phase_full" -> LightningHarpiePhasePowers.fullPhase(p);
            case "phase_clear_eyes" -> LightningHarpiePhasePowers.clearEyes(p);
            case "ice_iceberg" -> IceWaterSlimePowers.iceberg(p);
            case "ice_shatter" -> IceWaterSlimePowers.shatterIce(p);
            case "ice_creation" -> IceWaterSlimePowers.iceCreation(p);
            case "ice_launch" -> IceWaterSlimePowers.launchIce(p);
            case "ice_slide" -> IceWaterSlimePowers.iceSlide(p);
            case "ice_freeze" -> IceWaterSlimePowers.freeze(p);
            case "ice_icy_tongue" -> IceWaterSlimePowers.icyTongue(p);
            case "water_creation" -> IceWaterSlimePowers.waterCreation(p);
            case "water_collect" -> IceWaterSlimePowers.collect(p);
            case "water_flowing_movement" -> IceWaterSlimePowers.flowingMovement(p);
            case "water_manipulation" -> IceWaterSlimePowers.manipulation(p);
            case "water_droplet" -> IceWaterSlimePowers.waterDroplet(p);
            case "water_rising" -> IceWaterSlimePowers.risingWater(p);
            case "slime_spit" -> IceWaterSlimePowers.slimeSpit(p);
            case "slime_rain" -> IceWaterSlimePowers.slimyRain(p);
            case "slime_shift" -> IceWaterSlimePowers.slimyShift(p);
            case "slime_explosive" -> IceWaterSlimePowers.explosiveSlime(p);
            case "slime_barrier" -> IceWaterSlimePowers.slimeBarrier(p);
            case "slime_slimy_legs" -> IceWaterSlimePowers.slimyLegs(p);
            case "slime_extension" -> IceWaterSlimePowers.slimeExtension(p);
            case "slime_living" -> IceWaterSlimePowers.livingSlime(p);
            case "healing_marking" -> DeathHealingPowers.marking(p);
            case "healing_health_spread" -> DeathHealingPowers.healthSpread(p);
            case "healing_helping_hand" -> DeathHealingPowers.helpingHand(p);
            case "healing_immortality" -> DeathHealingPowers.immortality(p);
            case "death_summon_scythe" -> DeathHealingPowers.summonScythe(p);
            case "death_life_drain" -> DeathHealingPowers.lifeDrain(p);
            case "death_cleaving_cut" -> DeathHealingPowers.cleavingCut(p);
            case "death_memento_mori" -> DeathHealingPowers.mementoMori(p);
            case "death_unsealed_reaper" -> DeathHealingPowers.unsealedReaper(p);
            case "death_compass" -> DeathHealingPowers.deathCompass(p);
            case "regeneration_aura" -> Powers.regenerationAura(p);
            case "summon_guardian" -> Powers.summonGuardian(p, arg);
            case "summon_guardian_preset" -> Powers.summonGuardianPreset(p, arg);
            case "summon_companion" -> Companions.summonCompanion(p, arg);
            case "summon_companion_preset" -> Companions.summonPreset(p, arg);
            case "flora_bloom" -> Powers.floraBloom(p);
            case "flora_roots" -> Powers.floraRoots(p);
            case "flora_thorns" -> Powers.floraThorns(p);
            case "clear_sky" -> Powers.clearSky(p);
            case "ice_bridge" -> Powers.iceBridge(p);
            case "leaf_barrier" -> Powers.leafBarrier(p);
            case "warp_player" -> Powers.warpToPlayer(p);
            case "clear_all" -> Powers.clearAll(p);
            case "fire" -> Projectiles.fire(p, arg);
            case "burst" -> Powers.burst(p, arg);
            case "clear_projectiles" -> Projectiles.clear(p);
            case "comp_follow" -> Companions.toggleFollow(p);
            case "comp_attack" -> Companions.attackLooked(p);
            case "comp_recall" -> Companions.recall(p);
            case "comp_home" -> Companions.setHome(p);
            case "comp_return_home" -> Companions.returnCompanionsHome(p);
            case "guardian_attack" -> Companions.attackGuardians(p);
            case "guardian_home_set" -> Companions.setGuardianHome(p);
            case "guardian_home" -> Companions.returnGuardiansHome(p);
            case "mount_create" -> Companions.createSpecialMount(p, arg);
            case "mount_call" -> Companions.callMount(p, arg);
            case "mount_set_home" -> Companions.setMountHome(p, arg);
            case "mount_home" -> Companions.sendMountHome(p, arg);
            case "mount_attack" -> Mounts.attack(p);
            case "mount_special" -> Mounts.special(p);
            default -> PowerKeys.LOG.debug("Unknown action {} from {}", a, p.getName().getString());
        }
    }

    public static void tick(MinecraftServer server) {
        Powers.tick(server);
        Companions.tick(server);
        CompanionRespawns.tick(server);
        Mounts.tick();
        DiscordStaff.tick(server);
    }

    public static void onLogout(ServerPlayer p) {
        LAST_USE.remove(p.getUUID());
        TestRun.stop(p, "uscita dal mondo");
        LightningHarpiePhasePowers.forget(p);
        Powers.forget(p.getUUID());
    }
}
