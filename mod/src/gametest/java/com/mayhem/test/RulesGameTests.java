package com.mayhem.test;

import com.mayhem.augment.AugmentOffer;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.AugmentService.Result;
import com.mayhem.augment.AugmentTier;
import com.mayhem.augment.NetheriteRewards;
import com.mayhem.augment.PlayerAugmentData;
import com.mayhem.game.GameState;
import com.mayhem.game.Presets;
import com.mayhem.monster.MonsterAugments;
import com.mayhem.monster.MonsterRules;
import com.mojang.serialization.JsonOps;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 규칙 확정분: A4 네더라이트 획득, A7 중복 등장 금지, M1 위협도 증강 보정, G5 서버 기본값. */
public class RulesGameTests {
	@GameTest
	public void offeredAugmentsNeverReturn(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		AugmentService.grantTokens(player, 3);
		Set<Identifier> shown = new HashSet<>();
		int offers = 0;
		// 선택권 상한(3) 때문에 열 때마다 1개씩 채운다. 리롤도 섞어서 제시된 모든 카드를 기록한다.
		while (AugmentService.open(player) == Result.OK
				&& !AugmentService.data(player).offer().orElseThrow().slots().getFirst().augment().equals(AugmentService.NO_AUGMENT)) {
			AugmentOffer offer = AugmentService.data(player).offer().orElseThrow();
			for (AugmentOffer.Slot slot : offer.slots()) {
				check(helper, shown.add(slot.augment()), "augment offered twice: " + slot.augment());
			}
			if (AugmentService.reroll(player, 0) == Result.OK) {
				Identifier replaced = AugmentService.data(player).offer().orElseThrow().slots().getFirst().augment();
				check(helper, shown.add(replaced), "reroll returned a seen augment: " + replaced);
			}
			AugmentService.forfeit(player);
			AugmentService.grantTokens(player, 1);
			check(helper, ++offers < 200, "offers never ran out");
		}
		// 후보가 다 떨어지면 "증강이 없습니다!!!" 1장: 골라도 지급되지 않고 다음에도 다시 나온다
		AugmentOffer empty = AugmentService.data(player).offer().orElseThrow();
		check(helper, empty.slots().size() == 1 && !empty.canReroll(), "single no-augment card: " + empty);
		check(helper, AugmentService.pick(player, 0) == Result.OK, "pick no-augment");
		check(helper, AugmentService.data(player).stacks(AugmentService.NO_AUGMENT) == 0, "no-augment not granted");
		AugmentService.grantTokens(player, 1);
		check(helper, AugmentService.open(player) == Result.OK && AugmentService.data(player).offer().orElseThrow()
				.slots().getFirst().augment().equals(AugmentService.NO_AUGMENT), "no-augment again");
		check(helper, offers >= 5, "several offers before running out: " + offers);
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void netheriteTokenOpensFirst(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		// 진행 중 접속한 mock 플레이어가 받은 시작 선택권은 빼고 시작
		AugmentService.update(player, data -> data.withTokens(0));
		AugmentService.grantTokens(player, 1);
		AugmentService.grantNetheriteTokens(player, 1);
		check(helper, AugmentService.open(player) == Result.OK, "open");
		PlayerAugmentData data = AugmentService.data(player);
		check(helper, data.offer().orElseThrow().tier() == AugmentTier.NETHERITE, "netherite offer first");
		check(helper, data.netheriteTokens() == 0 && data.tokens() == 1, "netherite token spent, normal kept");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void ingotCostDoubles(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		player.getInventory().clearContent();
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NETHERITE_INGOT, 5));
		player.getInventory().add(new ItemStack(Items.NETHERITE_INGOT, 2));
		// 비용 1, 2, 4 → 7개 모두 소모, 다음 8개는 부족
		for (int expectedCost : new int[] {1, 2, 4}) {
			check(helper, NetheriteRewards.ingotCost(AugmentService.data(player)) == expectedCost, "cost " + expectedCost);
			check(helper, NetheriteRewards.useIngot(player).consumesAction(), "trade at cost " + expectedCost);
		}
		check(helper, AugmentService.data(player).netheriteTokens() == 3, "three netherite tokens");
		check(helper, player.getInventory().clearOrCountMatchingItems(s -> s.is(Items.NETHERITE_INGOT), true,
				Integer.MAX_VALUE, new net.minecraft.world.SimpleContainer(0)) == 0, "all 7 ingots used");
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NETHERITE_INGOT, 7));
		check(helper, !NetheriteRewards.useIngot(player).consumesAction(), "7 is not enough for the 8 cost");
		check(helper, player.getMainHandItem().getCount() == 7 && AugmentService.data(player).netheriteTokens() == 3,
				"nothing taken on failure");
		GameState.get(server).reset();
		check(helper, NetheriteRewards.useIngot(player) == net.minecraft.world.InteractionResult.PASS, "lobby ignores");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void bossRewardOncePerType(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		Identifier dragon = Identifier.withDefaultNamespace("ender_dragon");
		check(helper, NetheriteRewards.rewardBoss(player, dragon, Component.literal("dragon")), "first dragon");
		check(helper, !NetheriteRewards.rewardBoss(player, dragon, Component.literal("dragon")), "second dragon ignored");
		// 실제 처치 경로: 근처의 워든이 죽으면 보상
		Warden warden = helper.spawn(net.minecraft.world.entity.EntityTypes.WARDEN, new BlockPos(1, 2, 1));
		player.setPos(warden.getX() + 2, warden.getY(), warden.getZ());
		warden.kill(helper.getLevel());
		check(helper, AugmentService.data(player).bossRewards()
				.contains(Identifier.withDefaultNamespace("warden")), "warden death rewarded");
		check(helper, AugmentService.data(player).netheriteTokens() == 2, "two netherite tokens");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void monsterRulesThresholds(GameTestHelper helper) {
		PlayerAugmentData four = new PlayerAugmentData(Map.of(Identifier.withDefaultNamespace("a"), 3,
				Identifier.withDefaultNamespace("b"), 1), Set.of(), 0, Optional.empty()).withXp(0, 0);
		PlayerAugmentData none = PlayerAugmentData.fresh(0);
		PlayerAugmentData otherGame = PlayerAugmentData.fresh(7).withAddedStack(Identifier.withDefaultNamespace("c"));
		// 평균 (4 + 0) / 2 = 2. 다른 게임 데이터는 빠진다.
		check(helper, MonsterAugments.averageOwned(List.of(four, none, otherGame), 0) == 2, "average owned");
		check(helper, MonsterAugments.averageOwned(List.of(), 0) == 0, "nobody online");
		MonsterRules rules = MonsterRules.DEFAULT;
		int threshold = rules.firstThreshold();
		List<Integer> seq = new java.util.ArrayList<>();
		for (int round = 0; round < 5; round++) {
			seq.add(threshold);
			threshold = rules.thresholdAfter(threshold, round);
		}
		check(helper, seq.equals(List.of(3, 5, 8, 12, 17)), "threshold sequence, got " + seq);
		check(helper, MonsterRules.CODEC.parse(JsonOps.INSTANCE, new com.google.gson.JsonObject()).getOrThrow()
				.equals(MonsterRules.DEFAULT), "empty json reads defaults");
		var old = new com.google.gson.JsonObject();
		old.addProperty("ticks_per_threat", 1200);
		old.addProperty("max_augments", 3);
		check(helper, MonsterRules.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow().equals(MonsterRules.DEFAULT),
				"old threat keys are ignored");
		helper.succeed();
	}

	@GameTest
	public void serverDefaultAppliesToNewWorldOnly(GameTestHelper helper) throws Exception {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = GameState.get(server);
		state.reset();
		check(helper, GameState.CODEC.parse(JsonOps.INSTANCE, new com.google.gson.JsonObject()).getOrThrow()
				.defaultsApplied(), "existing worlds count as configured");
		check(helper, !new GameState().defaultsApplied(), "new worlds are not");
		Path dir = Files.createTempDirectory("mayhem-presets");
		Presets.setDirectory(dir);
		try {
			MonsterRules original = state.monsterRules();
			state.setMonsterRules(new MonsterRules(true, 7, 1, 12000, 36000, 1, 0.1F, 0.05F, 24000, 0.05F, 2, 12000, 2F, 3));
			check(helper, Presets.save(server, Presets.SERVER_DEFAULT) == Presets.Result.OK, "save default");
			state.setMonsterRules(original);

			state.setDefaultsApplied(true);
			Presets.applyServerDefault(server);
			check(helper, state.monsterRules().equals(original), "configured world is untouched");

			state.setDefaultsApplied(false);
			Presets.applyServerDefault(server);
			check(helper, state.monsterRules().firstThreshold() == 7 && state.defaultsApplied(), "applied once");
			state.setMonsterRules(original);
			Presets.applyServerDefault(server);
			check(helper, state.monsterRules().equals(original), "not applied again");
		} finally {
			state.setMonsterRules(MonsterRules.DEFAULT);
			Presets.setDirectory(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()
					.resolve("mayhem").resolve("presets"));
		}
		helper.succeed();
	}

	private static void running(MinecraftServer server) {
		GameState state = GameState.get(server);
		state.reset();
		if (state.battleRoyale()) {
			state.setBattleRoyale(false);
		}
		state.start();
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
