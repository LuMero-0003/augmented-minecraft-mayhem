package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.FragmentRules;
import com.mayhem.augment.PlayerAugmentData;
import com.mayhem.augment.XpRules;
import com.mayhem.game.GameState;
import com.mayhem.shop.ShopService;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import com.mayhem.augment.AugmentOffer;
import com.mayhem.augment.AugmentTier;
import com.mayhem.augment.ModAttachments;
import com.mayhem.augment.TierWeights;
import com.mayhem.monster.MonsterAugments;
import com.mayhem.monster.MonsterRules;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;

/** 증강 조각: 후보 포기 보상, 상점 구매(선택권·경험치·아이템), 조각 부족·미진행·없는 품목 거부, 구 데이터 호환. */
public class ShopGameTests {
	@GameTest
	public void forfeitGivesFragmentsByTier(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = running(server);
		state.setFragmentRules(new FragmentRules(1, 2, 4));
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		// 진행 중 접속한 mock 플레이어가 받은 시작 선택권은 빼고 시작
		AugmentService.update(player, data -> data.withTokens(0));
		AugmentService.grantTokens(player, 1);
		check(helper, AugmentService.open(player) == AugmentService.Result.OK, "offer opened");
		var tier = AugmentService.data(player).offer().orElseThrow().tier();
		check(helper, AugmentService.forfeit(player) == AugmentService.Result.OK, "forfeit ok");
		PlayerAugmentData data = AugmentService.data(player);
		check(helper, data.fragments() == state.fragmentRules().forTier(tier), "fragments by tier " + data.fragments());
		check(helper, data.offer().isEmpty() && data.tokens() == 0 && data.owned().isEmpty(), "offer gone, nothing owned");
		check(helper, AugmentService.forfeit(player) == AugmentService.Result.NO_OFFER, "nothing to forfeit");
		helper.succeed();
	}

	@GameTest
	public void buyingSpendsFragmentsAndGivesRewards(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = running(server);
		state.setXpRules(XpRules.DEFAULT);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		// 진행 중 접속한 mock 플레이어가 받은 시작 선택권은 빼고 시작
		AugmentService.update(player, data -> data.withTokens(0));
		check(helper, ShopService.entries(server).stream()
				.filter(e -> e.value().sell().isEmpty() && e.value().requires().isEmpty()).count() == 4, "4 temporary shop entries");

		AugmentService.addFragments(player, 11);
		check(helper, ShopService.buy(player, Mayhem.id("augment_token")) == AugmentService.Result.OK, "buy token");
		check(helper, AugmentService.data(player).tokens() == 1 && AugmentService.data(player).fragments() == 5,
				"token for 6 fragments, left " + AugmentService.data(player).fragments());
		check(helper, ShopService.buy(player, Mayhem.id("augment_token")) == AugmentService.Result.NOT_ENOUGH_FRAGMENTS,
				"not enough fragments");
		check(helper, AugmentService.data(player).fragments() == 5, "failed purchase keeps fragments");

		check(helper, ShopService.buy(player, Mayhem.id("xp_bundle")) == AugmentService.Result.OK
				&& AugmentService.data(player).xp() == 50, "xp bundle gives 50 xp");
		check(helper, ShopService.buy(player, Mayhem.id("golden_apple")) == AugmentService.Result.OK
				&& player.getInventory().countItem(Items.GOLDEN_APPLE) == 1, "golden apple delivered");
		check(helper, AugmentService.data(player).fragments() == 0, "all spent");
		check(helper, ShopService.buy(player, Mayhem.id("no_such_item")) == AugmentService.Result.UNKNOWN_ITEM,
				"unknown entry rejected");
		helper.succeed();
	}

	@GameTest
	public void shopClosedOutsideRunningAndLegacyData(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = GameState.get(server);
		state.reset();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.addFragments(player, 10);
		check(helper, ShopService.buy(player, Mayhem.id("xp_bundle")) == AugmentService.Result.NOT_RUNNING,
				"shop closed in lobby");
		check(helper, AugmentService.data(player).fragments() == 10, "fragments untouched");

		var legacy = PlayerAugmentData.CODEC.parse(JsonOps.INSTANCE,
				JsonParser.parseString("{\"tokens\": 2, \"xp\": 5, \"level\": 0}")).getOrThrow();
		check(helper, legacy.fragments() == 0 && legacy.tokens() == 2, "data saved before fragments loads as 0");
		helper.succeed();
	}

	@GameTest
	public void rerollTicketsAfterFreeReroll(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = running(server);
		state.setTierWeights(new TierWeights(1, 0, 0));
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.grantTokens(player, 1);
		AugmentService.open(player);
		check(helper, AugmentService.reroll(player, 0) == AugmentService.Result.OK, "first reroll is free");
		check(helper, AugmentService.reroll(player, 0) == AugmentService.Result.NO_REROLL_TICKETS, "then needs a ticket");
		AugmentService.addFragments(player, 1);
		check(helper, ShopService.buy(player, Mayhem.id("reroll_ticket")) == AugmentService.Result.OK
				&& AugmentService.data(player).rerolls() == 1, "ticket bought for 1 fragment");
		check(helper, AugmentService.reroll(player, 0) == AugmentService.Result.OK
				&& AugmentService.data(player).rerolls() == 0, "ticket reroll consumes the ticket");
		state.setTierWeights(TierWeights.DEFAULT);

		// 리롤권 지급 증강(임시 lucky_dice)은 선택 시 2장
		player.setAttached(ModAttachments.PLAYER_AUGMENTS, AugmentService.data(player).withOffer(Optional.of(
				new AugmentOffer(AugmentTier.IRON, List.of(new AugmentOffer.Slot(Mayhem.id("lucky_dice"), false))))));
		check(helper, AugmentService.pick(player, 0) == AugmentService.Result.OK
				&& AugmentService.data(player).rerolls() == 2, "lucky dice grants 2 tickets");
		helper.succeed();
	}

	@GameTest
	public void eliteKillDropsFragmentsByStrength(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = running(server);
		MonsterRules rules = new MonsterRules(true, 6000, 3, 1F, 5, 0.2F);
		check(helper, rules.fragmentChance(0) == 0 && Math.abs(rules.fragmentChance(1) - 0.2) < 1e-6
				&& Math.abs(rules.fragmentChance(3) - 0.488) < 1e-6, "chance grows with augment count");
		state.setMonsterRules(new MonsterRules(true, 6000, 3, 1F, 5, 1F));
		state.setElapsedTicks(2L * 6000);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		Zombie plain = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1), EntitySpawnReason.COMMAND);
		plain.setAttached(MonsterAugments.APPLIED, List.of()); // 강화 기록을 비워 일반 몹으로 취급
		plain.hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 1000F);
		check(helper, AugmentService.data(player).fragments() == 0, "plain mob drops nothing");
		Zombie elite = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(2, 2, 2), EntitySpawnReason.COMMAND);
		check(helper, !MonsterAugments.applied(elite).isEmpty(), "elite spawned");
		elite.hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 1000F);
		check(helper, AugmentService.data(player).fragments() == 1, "elite drops a fragment at 100%");
		state.setMonsterRules(MonsterRules.DEFAULT);
		helper.succeed();
	}

	@GameTest
	public void newGameResetsEverything(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = running(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		AugmentService.grantTokens(player, 3);
		AugmentService.addFragments(player, 5);
		AugmentService.addRerolls(player, 2);
		AugmentService.addXp(player, 80);
		check(helper, !AugmentService.resetIfNewGame(player), "same game keeps data");
		state.reset();
		state.start();
		check(helper, AugmentService.resetIfNewGame(player), "new game resets");
		PlayerAugmentData data = AugmentService.data(player);
		check(helper, data.tokens() == 0 && data.fragments() == 0 && data.rerolls() == 0 && data.xp() == 0
				&& data.level() == 0 && data.owned().isEmpty() && data.gameId() == state.gameId(), "all cleared " + data);
		helper.succeed();
	}

	@GameTest
	public void pityGivesGoldAfterIronStreak(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = running(server);
		state.setTierWeights(new TierWeights(100, 0, 0));
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		for (int i = 0; i < AugmentService.PITY_STREAK; i++) {
			player.setAttached(ModAttachments.PLAYER_AUGMENTS, AugmentService.data(player).withTokens(1));
			check(helper, AugmentService.open(player) == AugmentService.Result.OK, "open " + i);
			check(helper, AugmentService.data(player).offer().orElseThrow().tier() == AugmentTier.IRON, "iron " + i);
			AugmentService.forfeit(player);
		}
		check(helper, AugmentService.data(player).ironStreak() == AugmentService.PITY_STREAK, "streak counted");
		player.setAttached(ModAttachments.PLAYER_AUGMENTS, AugmentService.data(player).withTokens(1));
		AugmentService.open(player);
		check(helper, AugmentService.data(player).offer().orElseThrow().tier() != AugmentTier.IRON,
				"pity: gold or better after iron streak");
		check(helper, AugmentService.data(player).ironStreak() == 0, "streak reset");
		state.setTierWeights(TierWeights.DEFAULT);
		helper.succeed();
	}

	@GameTest
	public void combatBlocksOpenAndPick(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		player.setAttached(ModAttachments.PLAYER_AUGMENTS, AugmentService.data(player).withTokens(2));
		check(helper, AugmentService.open(player) == AugmentService.Result.OK, "open out of combat");
		com.mayhem.augment.CombatTracker.mark(player);
		check(helper, AugmentService.pick(player, 0) == AugmentService.Result.IN_COMBAT, "no pick in combat");
		AugmentService.forfeit(player);
		check(helper, AugmentService.open(player) == AugmentService.Result.IN_COMBAT, "no open in combat");
		check(helper, AugmentService.data(player).tokens() == 1, "token kept");
		com.mayhem.augment.CombatTracker.clear(player);
		check(helper, AugmentService.open(player) == AugmentService.Result.OK, "open after combat");
		helper.succeed();
	}

	@GameTest
	public void tokenCapInShopAndLateJoinCatchUp(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		player.setAttached(ModAttachments.PLAYER_AUGMENTS, AugmentService.data(player)
				.withTokens(AugmentService.MAX_TOKENS).withFragments(50));
		check(helper, ShopService.buy(player, Mayhem.id("augment_token")) == AugmentService.Result.TOKEN_CAP,
				"shop refuses tokens over cap");
		check(helper, AugmentService.data(player).fragments() == 50, "fragments not spent");

		// 따라잡기: 다른 접속자 평균 경험치까지(mock 플레이어는 접속자 목록에 없어 비교 대상을 직접 넘긴다)
		ServerPlayer veteranA = helper.makeMockServerPlayerInLevel();
		ServerPlayer veteranB = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(veteranA);
		AugmentService.resetIfNewGame(veteranB);
		AugmentService.addXp(veteranA, 100);
		AugmentService.addXp(veteranB, 300);
		ServerPlayer late = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(late);
		// mock 플레이어도 접속 직후 발전과제 경험치를 조금 받을 수 있으므로 그만큼 뺀 값을 기대한다
		int before = AugmentService.data(late).xp();
		int given = AugmentService.catchUp(late, List.of(veteranA, veteranB, late));
		check(helper, given == 200 - before && AugmentService.data(late).xp() == 200, "late joiner gets average xp, given "
				+ given + " A=" + AugmentService.data(veteranA).xp() + " B=" + AugmentService.data(veteranB).xp()
				+ " late=" + AugmentService.data(late));
		check(helper, AugmentService.catchUp(late, List.of(veteranA, veteranB)) == 0, "no double catch-up");
		helper.succeed();
	}

	private static GameState running(MinecraftServer server) {
		GameState state = GameState.get(server);
		state.reset();
		if (state.battleRoyale()) {
			state.setBattleRoyale(false);
		}
		state.start();
		return state;
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
