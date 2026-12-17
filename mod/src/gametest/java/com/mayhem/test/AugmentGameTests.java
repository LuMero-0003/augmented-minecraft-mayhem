package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentDefinition;
import com.mayhem.augment.AugmentOffer;
import com.mayhem.augment.AugmentRegistry;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.AugmentService.Result;
import com.mayhem.augment.AugmentTier;
import com.mayhem.augment.ModAttachments;
import com.mayhem.augment.PlayerAugmentData;
import com.mayhem.game.GameState;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mayhem.augment.XpRules;
import com.mayhem.network.AugmentNetworking;
import com.mayhem.network.AugmentRosterPayload;
import com.mojang.serialization.JsonOps;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.block.Blocks;

/**
 * 증강 서버 로직 검증. GameState는 서버 전역이므로 단계에 의존하는 흐름은 한 테스트 안에서 순서대로 검사한다.
 */
public class AugmentGameTests {
	private static final net.minecraft.resources.Identifier SHARD =
			net.minecraft.resources.Identifier.fromNamespaceAndPath("mayhem_test", "t_shard");

	@GameTest
	public void definitionsLoadFromDatapack(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		// mayhem_test 네임스페이스는 GameTest 전용 증강(src/gametest/resources)
		long count = AugmentRegistry.lookup(server).listElements()
				.filter(h -> h.key().identifier().getNamespace().equals(Mayhem.MOD_ID)).count();
		check(helper, count == 325, "expected 325 augments, got " + count);
		AugmentDefinition heart = AugmentRegistry.get(server, Mayhem.id("sturdy_heart")).orElse(null);
		check(helper, heart != null && heart.tier() == AugmentTier.IRON && heart.icon().isPresent(),
				"sturdy_heart should be iron with an icon");
		check(helper, AugmentRegistry.lookup(server).listElements()
				.filter(h -> h.key().identifier().getNamespace().equals(Mayhem.MOD_ID))
				.allMatch(h -> h.value().icon().isPresent()), "every augment has an icon");
		AugmentDefinition core = AugmentRegistry.get(server, Mayhem.id("ancient_core")).orElse(null);
		check(helper, core != null && core.tier() == AugmentTier.NETHERITE, "ancient_core should be netherite");
		helper.succeed();
	}

	/** 대기실·배틀로얄 종료 뒤에도 열기·리롤·선택이 되고 획득 시 1회 효과도 난다. 발전과제는 주지 않는다. */
	@GameTest
	public void pickOutsideRunningGame(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = GameState.get(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		state.reset();
		AugmentService.clear(player);
		AugmentService.grantTokens(player, 2);
		check(helper, AugmentService.open(player) == Result.OK, "open in lobby");
		Identifier lobby = AugmentService.data(player).offer().orElseThrow().slots().getFirst().augment();
		check(helper, AugmentService.pick(player, 0) == Result.OK, "pick in lobby");
		check(helper, AugmentService.data(player).stacks(lobby) == 1, "lobby pick owned");

		state.setBattleRoyale(true);
		state.start();
		AugmentService.resetIfNewGame(player);
		check(helper, AugmentService.data(player).stacks(lobby) == 0, "a new game clears the lobby pick");
		state.end();
		check(helper, !state.isPlaying(), "battle royale ended");
		AugmentService.grantTokens(player, 1);
		check(helper, AugmentService.open(player) == Result.OK, "open after the battle royale ended");
		check(helper, AugmentService.pick(player, 0) == Result.OK, "pick after the battle royale ended");

		AugmentService.clear(player);
		AugmentService.giveAugment(player, Mayhem.id("sturdy_heart"), 1);
		Identifier polymorph = AugmentRegistry.lookup(server).listElements()
				.filter(h -> h.value().effects().stream().anyMatch(e -> e instanceof com.mayhem.augment.effect.PolymorphEffect))
				.findFirst().orElseThrow().key().identifier();
		AugmentService.giveAugment(player, polymorph, 1);
		// 새로 얻은 증강이 또 증강을 줄 수 있어(저주받은 보물 등) 2개 이상이다
		check(helper, AugmentService.data(player).owned().size() >= 2 && AugmentService.data(player).stacks(polymorph) == 1,
				"one-time effect works outside a running game " + AugmentService.data(player).owned());
		var holder = server.getAdvancements().get(com.mayhem.augment.ModAdvancements.POLYMORPH);
		check(helper, !player.getAdvancements().getOrStartProgress(holder).isDone(), "no advancement outside a running game");

		AugmentService.clear(player);
		state.reset();
		state.setBattleRoyale(false);
		helper.succeed();
	}

	@GameTest(maxTicks = 40)
	public void offerRerollPickFlow(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = GameState.get(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		// 진행 중 접속한 mock 플레이어가 받은 시작 선택권은 빼고 시작
		AugmentService.update(player, data -> data.withTokens(0));

		state.reset();
		AugmentService.grantTokens(player, 1);

		state.start();
		check(helper, AugmentService.open(player) == Result.OK, "open should succeed while running");
		PlayerAugmentData data = AugmentService.data(player);
		AugmentOffer offer = data.offer().orElseThrow();
		check(helper, data.tokens() == 0, "opening consumes one token");
		check(helper, offer.slots().size() == 3, "offer must have 3 cards");
		check(helper, offer.tier().rollable(), "special tier must not be rolled");
		Set<Identifier> ids = new HashSet<>();
		offer.slots().forEach(slot -> ids.add(slot.augment()));
		check(helper, ids.size() == 3, "cards must be distinct");
		for (Identifier id : ids) {
			check(helper, AugmentRegistry.get(server, id).orElseThrow().tier() == offer.tier(),
					"all cards must share the offer tier");
		}
		check(helper, data.seen().containsAll(ids), "offered cards are marked as seen");

		// 다시 열어도 같은 후보 유지, 선택권 추가 소모 없음
		check(helper, AugmentService.open(player) == Result.OK, "reopen keeps offer");
		check(helper, AugmentService.data(player).offer().orElseThrow().equals(offer), "reopen must not change offer");

		Result reroll = AugmentService.reroll(player, 0);
		if (reroll == Result.OK) {
			AugmentOffer rerolled = AugmentService.data(player).offer().orElseThrow();
			Identifier replaced = rerolled.slots().get(0).augment();
			check(helper, rerolled.slots().get(0).rerolled(), "rerolled flag set");
			check(helper, !ids.contains(replaced), "reroll gives a new augment");
			check(helper, AugmentService.reroll(player, 0) == Result.NO_REROLL_TICKETS, "second reroll needs a ticket");
		} else {
			// 샘플 데이터에서 해당 등급 후보가 3개뿐이면 리롤할 대상이 없다.
			check(helper, reroll == Result.NO_CANDIDATES, "unexpected reroll result " + reroll);
		}
		check(helper, AugmentService.reroll(player, 5) == Result.INVALID_SLOT, "invalid slot rejected");

		Identifier chosen = AugmentService.data(player).offer().orElseThrow().slots().get(1).augment();
		check(helper, AugmentService.pick(player, 1) == Result.OK, "pick succeeds");
		PlayerAugmentData after = AugmentService.data(player);
		check(helper, after.stacks(chosen) == 1, "picked augment owned");
		check(helper, after.offer().isEmpty(), "offer closed after pick");
		check(helper, AugmentService.pick(player, 0) == Result.NO_OFFER, "cannot pick without offer");
		check(helper, AugmentService.open(player) == Result.NO_TOKENS, "no tokens left");

		// 모든 후보를 소진할 때까지 반복: 단일 증강 중복 없음, 중첩형은 최대치까지만, 특수 등급 미등장
		AugmentService.clear(player);
		AugmentService.grantTokens(player, 160);
		int picks = 0;
		while (AugmentService.open(player) == Result.OK) {
			boolean empty = AugmentService.data(player).offer().orElseThrow().slots().getFirst().augment()
					.equals(AugmentService.NO_AUGMENT);
			AugmentService.pick(player, 0);
			if (empty) {
				// 후보가 다 떨어지면 "증강이 없습니다!!!" 카드 1장(선택권 1개 소모, 아무것도 얻지 않음)
				check(helper, AugmentService.data(player).stacks(AugmentService.NO_AUGMENT) == 0, "no_augment grants nothing");
				break;
			}
			picks++;
		}
		PlayerAugmentData drained = AugmentService.data(player);
		check(helper, drained.tokens() > 0, "tokens left after the pool ran out");
		for (Map.Entry<Identifier, Integer> entry : drained.owned().entrySet()) {
			AugmentDefinition def = AugmentRegistry.get(server, entry.getKey()).orElseThrow();
			check(helper, entry.getValue() <= def.maxStacks(), entry.getKey() + " exceeded max stacks");
			check(helper, def.tier() != AugmentTier.NETHERITE, "special tier must not be offered");
		}
		check(helper, picks > 0, "at least one pick");
		state.reset();
		helper.succeed();
	}

	@GameTest
	public void attributeEffectsFollowOwnedStacks(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		double base = player.getAttributeValue(Attributes.MAX_HEALTH);

		player.setAttached(ModAttachments.PLAYER_AUGMENTS, new PlayerAugmentData(
				Map.of(Mayhem.id("sturdy_heart"), 1, SHARD, 3), Set.of(), 0, Optional.empty()));
		AugmentService.applyEffects(player);
		double boosted = player.getAttributeValue(Attributes.MAX_HEALTH);
		check(helper, boosted == base + 4 + 2 * 3, "max health should be base+10, got " + boosted);

		AugmentService.clear(player);
		check(helper, player.getAttributeValue(Attributes.MAX_HEALTH) == base, "clear removes modifiers");
		helper.succeed();
	}

	@GameTest
	public void synergyLevelsAccumulate(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		check(helper, AugmentRegistry.synergies(server).listElements().count() == 39, "expected 39 synergies");
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		double baseAttack = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		double baseArmor = player.getAttributeValue(Attributes.ARMOR);

		// 전사 1개: 시너지 없음 (날 선 칼날 +1, 검 공격력 +1은 검을 들 때만)
		setOwned(player, Map.of(Mayhem.id("sharp_edge"), 1));
		check(helper, player.getAttributeValue(Attributes.ATTACK_DAMAGE) == baseAttack + 1, "warrior x1 has no synergy");

		// 전사 2개: +1 (광폭화는 공격력 없음)
		setOwned(player, Map.of(Mayhem.id("sharp_edge"), 1, Mayhem.id("berserk"), 1));
		check(helper, player.getAttributeValue(Attributes.ATTACK_DAMAGE) == baseAttack + 1 + 1, "warrior x2 gives +1");

		// 전사 3개: 다음 단계(4) 미달성, 2단계 유지
		double baseSpeed = player.getAttributeBaseValue(Attributes.ATTACK_SPEED);
		setOwned(player, Map.of(Mayhem.id("sharp_edge"), 1, Mayhem.id("berserk"), 1, Mayhem.id("colossus"), 1));
		double attack = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		check(helper, attack == baseAttack + 1 + 2 + 1, "warrior x3 keeps level 2 (거신 +2), got " + attack);
		check(helper, player.getAttributeValue(Attributes.ATTACK_SPEED) == baseSpeed, "warrior x3 no attack speed yet");

		// 전사 4개: 달성한 단계 누적(2단계 유지 + 4단계 공격 속도 +25%)
		setOwned(player, Map.of(Mayhem.id("sharp_edge"), 1, Mayhem.id("berserk"), 1, Mayhem.id("colossus"), 1,
				Mayhem.id("retaliation"), 1));
		check(helper, player.getAttributeValue(Attributes.ATTACK_DAMAGE) == baseAttack + 1 + 2 + 1, "warrior x4 keeps level 2");
		check(helper, Math.abs(player.getAttributeValue(Attributes.ATTACK_SPEED) - baseSpeed * 1.25) < 1e-6,
				"warrior x4 adds attack speed");

		// 단계별 모드: 배틀로얄 전용 단계는 배틀로얄에서만, 야생 전용은 야생에서만
		var definition = new com.mayhem.augment.SynergyDefinition(List.of(
				new com.mayhem.augment.SynergyDefinition.Level(2, List.of()),
				new com.mayhem.augment.SynergyDefinition.Level(3, List.of(), com.mayhem.augment.AugmentDefinition.Mode.BATTLE_ROYALE),
				new com.mayhem.augment.SynergyDefinition.Level(3, List.of(), com.mayhem.augment.AugmentDefinition.Mode.SURVIVAL)));
		check(helper, definition.isActive(0, 3, false) && !definition.isActive(1, 3, false) && definition.isActive(2, 3, false),
				"survival: br-only level off");
		check(helper, definition.isActive(0, 3, true) && definition.isActive(1, 3, true) && !definition.isActive(2, 3, true),
				"battle royale: br-only level on, survival-only off");
		check(helper, !definition.isActive(1, 2, true), "count still required");

		// 중첩 수는 태그 수에 포함되지 않음: 테스트 파편 x3 + 튼튼한 심장 = 수호자 2개
		setOwned(player, Map.of(SHARD, 3, Mayhem.id("sturdy_heart"), 1));
		check(helper, player.getAttributeValue(Attributes.ARMOR) == baseArmor + 2, "guardian counts distinct augments");

		AugmentService.clear(player);
		check(helper, player.getAttributeValue(Attributes.ATTACK_DAMAGE) == baseAttack
				&& player.getAttributeValue(Attributes.ARMOR) == baseArmor, "clear removes synergy modifiers");
		helper.succeed();
	}

	@GameTest
	public void xpLevelsGrantTokens(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = GameState.get(server);
		// 다른 테스트가 진행 중 상태를 남겼으면 접속 시 발전과제 경험치가 들어오므로 먼저 대기실로
		state.reset();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		XpRules rules = XpRules.DEFAULT;
		state.setXpRules(rules);

		check(helper, AugmentService.addXp(player, 1000) == 0 && AugmentService.data(player).xp() == 0,
				"no xp in lobby");

		state.start();
		int first = (int) rules.totalXpForLevel(1);
		AugmentService.addXp(player, first - 1);
		check(helper, AugmentService.data(player).level() == 0, "below threshold stays level 0");
		check(helper, AugmentService.addXp(player, 1) == 1, "reaching threshold gives one level");
		check(helper, AugmentService.data(player).tokens() == 1, "level up grants a token");

		// 한 번에 여러 레벨: 레벨 4 누적치까지
		int toLevel4 = (int) (rules.totalXpForLevel(4) - rules.totalXpForLevel(1));
		check(helper, AugmentService.addXp(player, toLevel4) == 3, "multi level up");
		PlayerAugmentData data = AugmentService.data(player);
		// 선택권 상한 3(A6): 4번째 선택권은 철 포기 보상(조각 1)으로 바뀐다
		check(helper, data.level() == 4 && data.tokens() == 4 && data.fragments() == 0
				&& data.xp() == rules.totalXpForLevel(4), "level 4 with capped tokens, got " + data);
		helper.succeed();
	}

	@GameTest(maxTicks = 40)
	public void xpSourcesKillOreAdvancement(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = GameState.get(server);
		// 몹 처치 시 바닐라 발전과제도 함께 달성되므로, 처치·채굴 검사 동안에는 발전과제 경험치를 0으로 둔다.
		XpRules noAdvancement = new XpRules(10, 3, 0, 50, 25);
		state.setXpRules(noAdvancement);
		if (!state.isConfigurable()) {
			state.reset();
		}
		state.start();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		// 적대 몹 처치 +10, 동물 처치 0
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		zombie.hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 1000F);
		Pig pig = helper.spawn(EntityTypes.PIG, new BlockPos(2, 2, 2));
		pig.hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 1000F);
		check(helper, AugmentService.data(player).xp() == XpRules.DEFAULT.hostileKill(),
				"hostile kill only, got " + AugmentService.data(player).xp());

		// 광석 채굴(철 2), 일반 돌 0
		BlockPos ore = new BlockPos(0, 1, 0);
		BlockPos stone = new BlockPos(0, 1, 1);
		helper.setBlock(ore, Blocks.IRON_ORE);
		helper.setBlock(stone, Blocks.STONE);
		player.gameMode.destroyBlock(helper.absolutePos(ore));
		player.gameMode.destroyBlock(helper.absolutePos(stone));
		// 철광석은 데이터팩 ore_xp 값 2
		int afterOre = XpRules.DEFAULT.hostileKill() + 2;
		check(helper, AugmentService.data(player).xp() == afterOre,
				"ore gives xp, stone does not, got " + AugmentService.data(player).xp());

		// 표시되는 발전과제 완료 +25, 레시피 발전과제 0
		state.setXpRules(XpRules.DEFAULT);
		awardAll(server, player, Identifier.withDefaultNamespace("story/mine_stone"));
		awardAll(server, player, Identifier.withDefaultNamespace("recipes/misc/charcoal"));
		check(helper, AugmentService.data(player).xp() == afterOre + XpRules.DEFAULT.advancement(),
				"advancement gives xp once, got " + AugmentService.data(player).xp());
		awardAll(server, player, Identifier.withDefaultNamespace("story/mine_stone"));
		check(helper, AugmentService.data(player).xp() == afterOre + XpRules.DEFAULT.advancement(),
				"repeated award gives nothing");
		helper.succeed();
	}

	@GameTest
	public void rosterAndLegacyData(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		setOwned(player, Map.of(Mayhem.id("sharp_edge"), 1, Mayhem.id("berserk"), 1));
		AugmentRosterPayload.Entry entry = AugmentNetworking.rosterEntry(server, player);
		check(helper, entry.owned().size() == 2, "roster lists owned augments");
		AugmentRosterPayload.Synergy warrior = entry.synergies().stream()
				.filter(s -> s.synergy().equals(Mayhem.id("warrior"))).findFirst().orElse(null);
		check(helper, warrior != null && warrior.count() == 2 && warrior.steps().size() == 4
				&& warrior.steps().get(0).count() == 2 && warrior.steps().get(0).active()
				&& warrior.steps().get(1).count() == 4 && !warrior.steps().get(1).active(),
				"roster shows warrior 2 active / 4 inactive");

		// 2단계 이전 저장 형식(xp·level 없음)도 읽힌다
		JsonObject legacy = JsonParser.parseString("{\"owned\":{\"mayhem:sharp_edge\":1},\"tokens\":2}")
				.getAsJsonObject();
		PlayerAugmentData decoded = PlayerAugmentData.CODEC.parse(JsonOps.INSTANCE, legacy).getOrThrow();
		check(helper, decoded.tokens() == 2 && decoded.xp() == 0 && decoded.level() == 0, "legacy data loads");
		helper.succeed();
	}

	private static void awardAll(MinecraftServer server, ServerPlayer player, Identifier id) {
		AdvancementHolder holder = server.getAdvancements().get(id);
		if (holder == null) {
			throw new IllegalStateException("missing advancement " + id);
		}
		for (String criterion : holder.value().criteria().keySet()) {
			player.getAdvancements().award(holder, criterion);
		}
	}

	private static void setOwned(ServerPlayer player, Map<Identifier, Integer> owned) {
		player.setAttached(ModAttachments.PLAYER_AUGMENTS, new PlayerAugmentData(owned, Set.of(), 0, Optional.empty()));
		AugmentService.applyEffects(player);
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
