package com.mayhem;

import com.mayhem.augment.AugmentRegistry;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.AugmentXpSources;
import com.mayhem.augment.ModAttachments;
import com.mayhem.command.MayhemCommand;
import com.mayhem.game.BattleRoyale;
import com.mayhem.game.GamePhase;
import com.mayhem.game.GameState;
import com.mayhem.network.ShopNetworking;
import com.mayhem.shop.ShopService;
import com.mayhem.game.ClearService;
import com.mayhem.monster.MonsterAugments;
import com.mayhem.network.AdminNetworking;
import com.mayhem.network.AugmentNetworking;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 공용(서버 권위) 엔트리포인트. 클라이언트 전용 클래스를 참조하지 않는다. */
public class Mayhem implements ModInitializer {
	public static final String MOD_ID = "mayhem";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	/**
	 * 부활 이벤트에서 Fabric이 플레이어 첨부(보유 증강·귀속 보관함 등)를 새 플레이어로 옮긴 뒤에 실행되는 단계.
	 * Fabric도 같은 이벤트의 기본 단계에서 옮기고 모드 순서는 정해져 있지 않으므로, 이 모드의 부활 처리는 모두 여기에 등록한다.
	 */
	public static final Identifier AFTER_COPY = id("after_copy");

	@Override
	public void onInitialize() {
		ServerPlayerEvents.AFTER_RESPAWN.addPhaseOrdering(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, AFTER_COPY);
		ServerMemory.register();
		LOGGER.info("[{}] common init", MOD_ID);
		com.mayhem.loot.ChestLootBonus.register();
		com.mayhem.mining.MiningBonus.register();
		com.mayhem.item.ModItems.register();
		com.mayhem.mining.GrowingPickaxe.register();
		com.mayhem.augment.ItemGrants.register();
		com.mayhem.item.BoundItems.register();
		com.mayhem.mobility.AirJump.register();
		com.mayhem.stealth.SilentSneak.register();
		com.mayhem.loot.LootSense.register();
		com.mayhem.mining.OreSense.register();
		com.mayhem.mining.VeinMine.register();
		com.mayhem.skill.KillAura.register();
		com.mayhem.stealth.Esp.register();
		com.mayhem.enchant.Enchanting.register();
		com.mayhem.pet.Companions.register();
		com.mayhem.pet.TamerBonus.register();
		com.mayhem.pet.PiedPiper.register();
		com.mayhem.cheat.BanWave.register();
		com.mayhem.augment.EmeraldUnlocks.register();
		com.mayhem.gear.LowTierBoost.register();
		com.mayhem.farm.CropGrowth.register();
		com.mayhem.farm.FarmerSkills.register();
		com.mayhem.farm.Appetite.init();
		com.mayhem.combat.Archery.register();
		com.mayhem.stealth.Assassin.register();
		com.mayhem.alchemy.Alchemy.register();
		com.mayhem.alchemy.ImbuedGear.register();
		com.mayhem.gear.Blacksmith.register();
		com.mayhem.gear.BattleForging.register();
		com.mayhem.stealth.Scout.register();
		com.mayhem.augment.ModAttributes.init();
		com.mayhem.combat.Bleed.init();
		com.mayhem.combat.WaterPrison.init();
		com.mayhem.pet.PetCombat.register();
		com.mayhem.game.StartEffects.register();
		// 플레이어 첨부는 저장 데이터를 읽기 전에 등록돼 있어야 한다(지연 등록이면 재접속 때 값이 버려진다: 상점 가격 초기화 버그)
		com.mayhem.augment.AugmentMarks.init();
		java.util.Objects.requireNonNull(com.mayhem.skill.ActiveLoadout.ATTACHMENT);
		com.mayhem.mining.AreaMine.register();
		com.mayhem.mining.TreeFell.register();
		com.mayhem.combat.Swordsman.register();
		com.mayhem.combat.DamageHooks.register();
		com.mayhem.combat.DualBlades.register();
		com.mayhem.combat.StatusAttack.register();
		com.mayhem.combat.Crits.register();
		com.mayhem.combat.SpectatorHold.register();
		com.mayhem.combat.Phoenix.register();
		com.mayhem.music.Musician.register();
		com.mayhem.item.GoldenCrownItem.register();
		com.mayhem.combat.Pyromancer.register();
		com.mayhem.cheat.PositionReveal.register();
		com.mayhem.combat.Primitive.register();
		com.mayhem.combat.AxeThrow.register();
		com.mayhem.race.Races.register();
		com.mayhem.alchemy.PotionDice.register();
		com.mayhem.explore.Discoveries.register();
		AugmentRegistry.register();
		ModAttachments.init();
		com.mayhem.network.VersionCheck.register();
		AugmentNetworking.register();
		com.mayhem.augment.Graveyard.register();
		com.mayhem.combat.DamageCredit.register();
		com.mayhem.fx.SkillFx.register();
		AdminNetworking.register();
		AugmentXpSources.register();
		com.mayhem.augment.OreXp.register();
		com.mayhem.augment.MobXp.register();
		MonsterAugments.register();
		// 통계는 종료 판정(클리어 처치 조건·배틀로얄 마지막 사망)보다 먼저 기록해야 결과에 포함된다
		com.mayhem.game.GameResults.register();
		com.mayhem.game.Presets.register();
		ClearService.register();
		BattleRoyale.register();
		com.mayhem.game.Minimap.register();
		ShopService.register();
		ShopNetworking.register();
		com.mayhem.skill.SkillService.register();
		com.mayhem.combat.TimedModifiers.register();
		com.mayhem.combat.Frost.register();
		com.mayhem.combat.Cleric.register();
		com.mayhem.combat.Hunter.register();
		com.mayhem.engineer.Engineer.register();
		com.mayhem.engineer.Turret.init();
		com.mayhem.skill.MoreSkills.register();
		com.mayhem.augment.MiscPassives.register();
		com.mayhem.augment.SimplePassives.register();
		com.mayhem.skill.ExtraSkills.register();
		com.mayhem.combat.DamageMods.register();
		com.mayhem.combat.TimeWarp.register();
		com.mayhem.augment.CombatTracker.register();
		com.mayhem.augment.NetheriteRewards.register();
		com.mayhem.augment.ScaledEffects.register();
		com.mayhem.augment.PersistentEffects.register();
		com.mayhem.monster.MonsterSkills.register();
		// 2026-12-14 편집기 반영(시간술사·공허·피·선원·분쇄자·건축가·미식가·생존자 시너지 등)
		com.mayhem.build.Builder.init();
		com.mayhem.mining.LabDiamond.init();
		com.mayhem.augment.UnlockStats.register();
		com.mayhem.skill.Voidwalker.register();
		com.mayhem.skill.NatureSkills.register();
		com.mayhem.combat.BloodArts.register();
		com.mayhem.combat.Survivor.register();
		com.mayhem.combat.Guards.register();
		com.mayhem.skill.DefenseSkills.register();
		com.mayhem.combat.Storm.register();
		com.mayhem.combat.Crusher.register();
		com.mayhem.wild.Sailor.register();
		com.mayhem.wild.Vagabond.register();
		com.mayhem.farm.Gourmet.register();
		com.mayhem.pet.Minions.register();
		com.mayhem.engineer.Drone.register();
		com.mayhem.game.BrPerks.register();
		// 증강 효과는 transient 모디파이어라 접속·리스폰 때마다 다시 계산한다.
		ServerPlayerEvents.JOIN.register(player -> {
			// 진행 중인 게임과 다른 게임의 데이터면 초기화(대기실에서는 지난 게임 결과를 그대로 둔다)
			if (GameState.get(player.level().getServer()).phase() != GamePhase.LOBBY
					&& AugmentService.resetIfNewGame(player)) {
				com.mayhem.game.PlayerReset.reset(player);
				// 늦게 들어온 플레이어도 시작 선택권을 받는다
				AugmentService.grantStartTokens(player);
				// 진행 중 새로 들어온 플레이어는 평균 경험치까지 따라잡기(A13)
				AugmentService.catchUp(player);
			}
			// 시작 효과의 시작 지급(게임당 1번, 늦게 들어온 플레이어 포함)
			com.mayhem.game.StartEffects.applyTo(player);
			AugmentService.applyEffects(player);
			AugmentNetworking.sync(player);
			com.mayhem.skill.SkillService.sync(player);
		});
		ServerPlayerEvents.AFTER_RESPAWN.register(AFTER_COPY, (oldPlayer, newPlayer, alive) -> {
			AugmentService.applyEffects(newPlayer);
			if (!alive && !com.mayhem.game.BrRespawn.waiting(newPlayer)) {
				com.mayhem.augment.SimplePassives.respawnBonus(newPlayer);
			}
		});
		CommandRegistrationCallback.EVENT.register(
				(dispatcher, registryAccess, environment) -> MayhemCommand.register(dispatcher));
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
