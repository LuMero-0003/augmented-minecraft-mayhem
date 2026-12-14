package com.mayhem.test;

import com.mayhem.augment.FragmentRules;
import com.mayhem.augment.TierWeights;
import com.mayhem.game.BattleRoyaleSettings;
import com.mayhem.augment.XpRules;
import com.mayhem.game.GameState;
import com.mayhem.monster.MonsterRules;
import com.mayhem.network.AdminActionPayload;
import com.mayhem.network.AdminNetworkingTestAccess;
import com.mayhem.network.AdminSettings;
import java.util.Optional;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;

/** 관리자 메뉴 서버 검증: 값 범위 검사, 권한 없는 요청 무시. */
public class AdminGameTests {
	@GameTest
	public void settingsValidation(GameTestHelper helper) {
		AdminSettings valid = new AdminSettings(TierWeights.DEFAULT, XpRules.DEFAULT, MonsterRules.DEFAULT, BattleRoyaleSettings.DEFAULT, FragmentRules.DEFAULT);
		check(helper, valid.isValid(), "defaults are valid");
		check(helper, !new AdminSettings(new TierWeights(0, 0, 0), XpRules.DEFAULT, MonsterRules.DEFAULT, BattleRoyaleSettings.DEFAULT, FragmentRules.DEFAULT).isValid(),
				"all-zero tier weights rejected");
		check(helper, !new AdminSettings(TierWeights.DEFAULT, new XpRules(10, 3, 25, 0, 25), MonsterRules.DEFAULT, BattleRoyaleSettings.DEFAULT, FragmentRules.DEFAULT)
				.isValid(), "level base 0 rejected");
		check(helper, !new AdminSettings(TierWeights.DEFAULT, XpRules.DEFAULT,
				new MonsterRules(true, 3, 1, 12000, 36000, 1, 0.1F, 0.05F, 24000, 1.5F, 2, 12000, 2F, 3), BattleRoyaleSettings.DEFAULT, FragmentRules.DEFAULT).isValid(), "chance above 100% rejected");
		check(helper, !new AdminSettings(TierWeights.DEFAULT, XpRules.DEFAULT,
				new MonsterRules(true, 3, 1, 12000, 36000, 1, 0.1F, 0.05F, 24000, Float.NaN, 2, 12000, 2F, 3), BattleRoyaleSettings.DEFAULT, FragmentRules.DEFAULT).isValid(), "NaN chance rejected");
		check(helper, !new AdminSettings(TierWeights.DEFAULT, XpRules.DEFAULT, MonsterRules.DEFAULT,
				new BattleRoyaleSettings(2, 100, 200, 4, 180, 120, 600, 0.2F, 50, 25, 5, true), FragmentRules.DEFAULT).isValid(),
				"final border larger than start rejected");
		helper.succeed();
	}

	@GameTest
	public void nonAdminRequestsAreIgnored(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		GameState state = GameState.get(helper.getLevel().getServer());
		state.setTierWeights(TierWeights.DEFAULT);
		check(helper, !AdminNetworkingTestAccess.isAdmin(player), "mock player is not a game master");
		AdminNetworkingTestAccess.handle(player, new AdminActionPayload(AdminActionPayload.Action.APPLY_SETTINGS, 0, "",
				Optional.of(new AdminSettings(new TierWeights(1, 1, 1), XpRules.DEFAULT, MonsterRules.DEFAULT, BattleRoyaleSettings.DEFAULT, FragmentRules.DEFAULT)), Optional.empty()));
		check(helper, state.tierWeights().equals(TierWeights.DEFAULT), "settings unchanged for non-admin");
		helper.succeed();
	}

	@GameTest
	public void presetsSaveAndLoad(GameTestHelper helper) throws java.io.IOException {
		var server = helper.getLevel().getServer();
		java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("mayhem-presets");
		com.mayhem.game.Presets.setDirectory(dir);
		try {
			GameState state = GameState.get(server);
			state.reset();
			state.setBattleRoyale(true);
			state.setTierWeights(new TierWeights(1, 2, 3));
			state.setXpRules(new XpRules(7, 1, 2, 30, 5));
			check(helper, com.mayhem.game.Presets.save(server, "br_test") == com.mayhem.game.Presets.Result.OK, "saved");
			check(helper, com.mayhem.game.Presets.save(server, "../evil") == com.mayhem.game.Presets.Result.INVALID_NAME,
					"path characters rejected");
			check(helper, com.mayhem.game.Presets.list().stream().filter(n -> !com.mayhem.game.Presets.builtIn(n)).toList().equals(java.util.List.of("br_test")), "listed");

			state.setBattleRoyale(false);
			state.setTierWeights(TierWeights.DEFAULT);
			state.setXpRules(XpRules.DEFAULT);
			check(helper, com.mayhem.game.Presets.load(server, "br_test") == com.mayhem.game.Presets.Result.OK, "loaded");
			check(helper, state.battleRoyale() && state.tierWeights().equals(new TierWeights(1, 2, 3))
					&& state.xpRules().equals(new XpRules(7, 1, 2, 30, 5)), "values restored");
			check(helper, com.mayhem.game.Presets.load(server, "missing") == com.mayhem.game.Presets.Result.NOT_FOUND,
					"missing preset");

			// 범위를 벗어난 값은 아무것도 바꾸지 않는다
			java.nio.file.Files.writeString(dir.resolve("broken.json"), "{\"tier_weights\": {\"iron\": 0, \"gold\": 0, \"diamond\": 0}}");
			check(helper, com.mayhem.game.Presets.load(server, "broken") == com.mayhem.game.Presets.Result.INVALID,
					"invalid preset rejected");
			check(helper, state.tierWeights().equals(new TierWeights(1, 2, 3)), "unchanged after invalid preset");

			// 진행 중에는 불러오기 금지
			state.setBattleRoyale(false);
			state.start();
			check(helper, com.mayhem.game.Presets.load(server, "br_test") == com.mayhem.game.Presets.Result.LOCKED,
					"locked while running");
		} finally {
			GameState state = GameState.get(server);
			state.reset();
			state.setBattleRoyale(false);
			state.setTierWeights(TierWeights.DEFAULT);
			state.setXpRules(XpRules.DEFAULT);
			com.mayhem.game.Presets.setDirectory(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()
					.resolve("mayhem").resolve("presets"));
		}
		helper.succeed();
	}

	@GameTest
	public void debugToolsGiveRemoveOfferAndSkip(GameTestHelper helper) {
		var server = helper.getLevel().getServer();
		GameState state = GameState.get(server);
		state.reset();
		state.setBattleRoyale(false);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		com.mayhem.augment.AugmentService.clear(player);
		var shard = net.minecraft.resources.Identifier.fromNamespaceAndPath("mayhem_test", "t_shard");
		var dice = com.mayhem.Mayhem.id("lucky_dice");

		// 지급: 대기실에서도 되고 최대 중첩(3)까지만, 선택 시 효과(리롤권)도 준다
		check(helper, com.mayhem.augment.AugmentService.giveAugment(player, shard, 5) == 3, "give stops at max stacks");
		check(helper, com.mayhem.augment.AugmentService.data(player).stacks(shard) == 3, "3 stacks owned");
		double health = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
		check(helper, health == 20 + 6, "effects applied on give: " + health);
		int rerolls = com.mayhem.augment.AugmentService.data(player).rerolls();
		com.mayhem.augment.AugmentService.giveAugment(player, dice, 1);
		check(helper, com.mayhem.augment.AugmentService.data(player).rerolls() == rerolls + 2, "on-pick reroll tickets granted");
		check(helper, com.mayhem.augment.AugmentService.giveAugment(player, com.mayhem.Mayhem.id("missing"), 1) == 0,
				"unknown augment ignored");

		// 제거: 중첩 감소 → 0이면 목록에서 빠지고 효과도 사라진다
		check(helper, com.mayhem.augment.AugmentService.removeAugment(player, shard, 2) == 2
				&& com.mayhem.augment.AugmentService.data(player).stacks(shard) == 1, "remove 2 of 3 stacks");
		com.mayhem.augment.AugmentService.removeAugment(player, shard, 99);
		check(helper, !com.mayhem.augment.AugmentService.data(player).owned().containsKey(shard)
				&& player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH) == 20,
				"fully removed with effects");

		// 강제 후보: 선택권 없이, 네더라이트도 가능
		int tokens = com.mayhem.augment.AugmentService.data(player).tokens();
		check(helper, com.mayhem.augment.AugmentService.forceOffer(player, com.mayhem.augment.AugmentTier.NETHERITE)
				== com.mayhem.augment.AugmentService.Result.OK, "netherite offer opened");
		var offer = com.mayhem.augment.AugmentService.data(player).offer().orElseThrow();
		check(helper, offer.tier() == com.mayhem.augment.AugmentTier.NETHERITE
				&& com.mayhem.augment.AugmentService.data(player).tokens() == tokens, "forced offer uses no token");

		// 배틀로얄 건너뛰기: 진행 중이 아니면 거부
		check(helper, com.mayhem.game.BattleRoyale.skipToNextShrink(server) == com.mayhem.game.BattleRoyale.SkipResult.NOT_RUNNING,
				"skip rejected outside battle royale");
		com.mayhem.augment.AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void nonAdminDebugActionsIgnored(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		com.mayhem.augment.AugmentService.clear(player);
		AdminNetworkingTestAccess.handle(player, new AdminActionPayload(AdminActionPayload.Action.GIVE_AUGMENT, 1,
				player.getPlainTextName(), Optional.empty(), Optional.empty(), Optional.of(com.mayhem.Mayhem.id("warlord"))));
		check(helper, com.mayhem.augment.AugmentService.data(player).owned().isEmpty(), "non-admin cannot give augments");
		helper.succeed();
	}

	@GameTest
	public void monsterCommands(GameTestHelper helper) {
		var server = helper.getLevel().getServer();
		GameState state = GameState.get(server);
		state.reset();
		state.setBattleRoyale(false);
		state.start();
		var source = server.createCommandSourceStack();
		server.getCommands().performPrefixedCommand(source, "mayhem monster reset");
		check(helper, com.mayhem.monster.MonsterFaction.get(server).rounds() == 0, "reset to 0 rounds");
		server.getCommands().performPrefixedCommand(source, "mayhem monster draft");
		check(helper, com.mayhem.monster.MonsterFaction.get(server).rounds() == 1, "draft command adds a round");
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AdminNetworkingTestAccess.handle(player, new AdminActionPayload(AdminActionPayload.Action.MONSTER_DRAFT, 0, "",
				Optional.empty(), Optional.empty()));
		check(helper, com.mayhem.monster.MonsterFaction.get(server).rounds() == 1, "non-admin draft ignored");
		server.getCommands().performPrefixedCommand(source, "mayhem monster reset");
		check(helper, com.mayhem.monster.MonsterFaction.get(server).rounds() == 0
				&& com.mayhem.monster.MonsterFaction.get(server).owned(com.mayhem.monster.MonsterGroup.ALL).isEmpty(),
				"reset clears faction");
		state.reset();
		helper.succeed();
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
