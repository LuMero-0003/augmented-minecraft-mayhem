package com.mayhem.test;

import com.mayhem.augment.AugmentOffer;
import com.mayhem.augment.AugmentRegistry;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.AugmentService.Result;
import com.mayhem.augment.AugmentTier;
import com.mayhem.augment.PlayerAugmentData;
import com.mayhem.game.GameState;
import com.mayhem.mining.OreSense;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** 도박꾼·광부 신규 효과: 무작위 획득, 연금술, 폴리모프, 무료 리롤, 야간투시, 광석 감지, 즉시 채굴. */
public class GamblerGameTests {
	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("mayhem", path);
	}

	private static AugmentTier tierOf(MinecraftServer server, Identifier augment) {
		return AugmentRegistry.get(server, augment).orElseThrow().tier();
	}

	@GameTest
	public void diceGivesUnownedAugmentOfTier(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("augment_dice_2"), 1);
		// 얻은 증강이 증강 꾸러미면 연쇄로 더 얻을 수 있다
		Map<Identifier, Integer> owned = AugmentService.data(player).owned();
		check(helper, owned.size() >= 2, "dice + random: " + owned);
		check(helper, owned.keySet().stream().filter(a -> !a.equals(id("augment_dice_2")))
				.anyMatch(a -> tierOf(server, a) == AugmentTier.DIAMOND), "diamond gained: " + owned);
		// 같은 게임에서 다시 계산해도 또 주지 않는다
		int size = owned.size();
		AugmentService.applyEffects(player);
		check(helper, AugmentService.data(player).owned().size() == size, "once per game");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void bundleGivesTwo(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("augment_bundle"), 1);
		check(helper, AugmentService.data(player).owned().size() >= 3, "bundle + two: " + AugmentService.data(player).owned());
		check(helper, AugmentService.data(player).owned().keySet().stream()
				.noneMatch(a -> tierOf(helper.getLevel().getServer(), a) == AugmentTier.NETHERITE), "no netherite from bundle");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void alchemyShapesNextNormalOffer(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("alchemy_2"), 1);
		check(helper, AugmentService.data(player).nextOffer().isPresent(), "next offer stored");
		// 네더라이트 선택권은 연금술과 별개
		AugmentService.grantNetheriteTokens(player, 1);
		AugmentService.grantTokens(player, 2);
		check(helper, AugmentService.open(player) == Result.OK, "open netherite");
		check(helper, AugmentService.data(player).offer().orElseThrow().tier() == AugmentTier.NETHERITE, "netherite untouched");
		check(helper, AugmentService.data(player).nextOffer().isPresent(), "alchemy kept after netherite offer");
		AugmentService.forfeit(player);
		check(helper, AugmentService.open(player) == Result.OK, "open normal");
		AugmentOffer offer = AugmentService.data(player).offer().orElseThrow();
		check(helper, offer.tier() == AugmentTier.DIAMOND && offer.slots().size() == 2, "2 diamond cards: " + offer);
		check(helper, AugmentService.data(player).nextOffer().isEmpty(), "alchemy used");
		AugmentService.forfeit(player);
		check(helper, AugmentService.open(player) == Result.OK, "open again");
		check(helper, AugmentService.data(player).offer().orElseThrow().slots().size() == 3, "back to 3 cards");
		AugmentService.clear(player);
		helper.succeed();
	}

	/** 불운 보정으로 다음이 금 이상 확정이면 연금술 I은 후보·리롤에 나오지 않는다. 확정 전에는 나온다. */
	@GameTest
	public void alchemyOneHiddenWhenPityGuaranteed(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		GameState state = GameState.get(helper.getLevel().getServer());
		state.setTierWeights(new com.mayhem.augment.TierWeights(1, 0, 0));
		java.util.Set<Identifier> others = java.util.Set.of(id("steady_pick"), id("sturdy_heart"), id("quick_step"));
		java.util.Set<Identifier> seen = com.mayhem.augment.AugmentRegistry.lookup(helper.getLevel().getServer()).listElements()
				.filter(h -> h.value().tier() == AugmentTier.IRON).map(h -> h.key().identifier())
				.filter(a -> !a.equals(id("alchemy_1"))).collect(java.util.stream.Collectors.toSet());
		var base = AugmentService.data(player).withTokens(1);

		// 철 1번째(확정 전): 남은 철이 연금술 I뿐이면 그것이 나온다
		player.setAttached(com.mayhem.augment.ModAttachments.PLAYER_AUGMENTS, base.withSeen(seen).withIronStreak(0));
		check(helper, AugmentService.open(player) == Result.OK, "open before pity");
		check(helper, offered(player).equals(java.util.Set.of(id("alchemy_1"))), "shown before pity: " + offered(player));

		// 철 2번째(다음 금 이상 확정): 나머지 3장만 나오고 리롤로도 나오지 않는다
		java.util.Set<Identifier> seenButThree = new java.util.HashSet<>(seen);
		seenButThree.removeAll(others);
		player.setAttached(com.mayhem.augment.ModAttachments.PLAYER_AUGMENTS,
				base.withSeen(seenButThree).withIronStreak(AugmentService.PITY_STREAK - 1));
		check(helper, AugmentService.open(player) == Result.OK, "open at pity");
		check(helper, offered(player).equals(others), "hidden when pity is guaranteed: " + offered(player));
		check(helper, AugmentService.data(player).ironStreak() == AugmentService.PITY_STREAK, "streak counted");
		check(helper, AugmentService.reroll(player, 0) == Result.NO_CANDIDATES, "not from a reroll either");
		state.setTierWeights(com.mayhem.augment.TierWeights.DEFAULT);
		AugmentService.clear(player);
		helper.succeed();
	}

	private static java.util.Set<Identifier> offered(ServerPlayer player) {
		return AugmentService.data(player).offer().orElseThrow().slots().stream().map(AugmentOffer.Slot::augment)
				.collect(java.util.stream.Collectors.toSet());
	}

	@GameTest
	public void polymorphReplacesAllOthers(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer player = start(helper);
		for (String path : new String[] {"steady_pick", "sturdy_heart", "quick_step"}) {
			AugmentService.giveAugment(player, id(path), 1);
		}
		AugmentService.giveAugment(player, id("polymorph"), 1);
		Map<Identifier, Integer> owned = AugmentService.data(player).owned();
		// 증강 꾸러미가 나오면 연쇄로 더 얻을 수 있다
		check(helper, owned.size() >= 4 && owned.containsKey(id("polymorph")), "polymorph + 3: " + owned);
		check(helper, owned.keySet().stream().filter(a -> tierOf(server, a) == AugmentTier.DIAMOND).count() >= 4,
				"3 diamonds + polymorph: " + owned);
		// 증강 꾸러미가 연쇄되면 지운 증강이 다시 나올 수 있다
		check(helper, owned.containsKey(id("augment_bundle")) || !owned.containsKey(id("steady_pick")), "old augments removed");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void gamblerSynergyAddsFreeReroll(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("lucky_dice"), 1);
		AugmentService.giveAugment(player, id("alchemy_1"), 1);
		PlayerAugmentData data = AugmentService.data(player);
		int tickets = data.rerolls();
		AugmentService.grantTokens(player, 1);
		check(helper, AugmentService.open(player) == Result.OK, "open");
		check(helper, AugmentService.data(player).offer().orElseThrow().bonusRerolls() == 1, "one bonus reroll");
		check(helper, AugmentService.reroll(player, 0) == Result.OK, "card free reroll");
		check(helper, AugmentService.reroll(player, 0) == Result.OK, "bonus reroll");
		check(helper, AugmentService.data(player).rerolls() == tickets, "no ticket used yet");
		check(helper, AugmentService.data(player).offer().orElseThrow().bonusRerolls() == 0, "bonus spent");
		check(helper, AugmentService.reroll(player, 1) == Result.OK, "other card free reroll");
		check(helper, AugmentService.reroll(player, 0) == Result.OK, "ticket reroll");
		check(helper, AugmentService.data(player).rerolls() == tickets - 1, "ticket used");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void catEyesKeepsNightVision(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("cat_eyes"), 1);
		check(helper, player.hasEffect(MobEffects.NIGHT_VISION)
				&& player.getEffect(MobEffects.NIGHT_VISION).isInfiniteDuration(), "night vision on");
		player.removeAllEffects();
		helper.runAfterDelay(25, () -> {
			check(helper, player.hasEffect(MobEffects.NIGHT_VISION), "night vision restored after milk");
			AugmentService.removeAugment(player, id("cat_eyes"), 1);
			check(helper, !player.hasEffect(MobEffects.NIGHT_VISION), "night vision removed with augment");
			AugmentService.clear(player);
			helper.succeed();
		});
	}

	@GameTest
	public void oreSenseFindsDiamonds(GameTestHelper helper) {
		helper.setBlock(new BlockPos(1, 1, 1), Blocks.DEEPSLATE_DIAMOND_ORE);
		helper.setBlock(new BlockPos(2, 1, 1), Blocks.STONE);
		BlockPos ore = helper.absolutePos(new BlockPos(1, 1, 1));
		BlockPos center = helper.absolutePos(new BlockPos(1, 2, 1));
		check(helper, OreSense.scan(helper.getLevel(), center, 8).contains(ore), "ore found");
		check(helper, !OreSense.scan(helper.getLevel(), center, 8).contains(helper.absolutePos(new BlockPos(2, 1, 1))),
				"stone ignored");
		helper.succeed();
	}

	@GameTest
	public void oreGodMinesStoneInstantly(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		helper.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
		helper.setBlock(new BlockPos(2, 1, 1), Blocks.IRON_ORE);
		BlockPos stone = helper.absolutePos(new BlockPos(1, 1, 1));
		BlockPos iron = helper.absolutePos(new BlockPos(2, 1, 1));
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WOODEN_PICKAXE));
		float before = helper.getLevel().getBlockState(stone).getDestroyProgress(player, helper.getLevel(), stone);
		check(helper, before < 1.0F, "wooden pickaxe is not instant");
		AugmentService.giveAugment(player, id("ore_god"), 1);
		check(helper, helper.getLevel().getBlockState(stone).getDestroyProgress(player, helper.getLevel(), stone) >= 1.0F,
				"stone instant");
		check(helper, helper.getLevel().getBlockState(iron).getDestroyProgress(player, helper.getLevel(), iron) < 1.0F,
				"ore not instant");
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		check(helper, helper.getLevel().getBlockState(stone).getDestroyProgress(player, helper.getLevel(), stone) < 1.0F,
				"needs a pickaxe");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void volcanoBornIgnoresLava(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		// mock 플레이어는 무적이라 피해 대신 점화로 확인한다
		player.lavaIgnite();
		check(helper, player.isOnFire(), "lava ignites without the augment");
		player.clearFire();
		AugmentService.giveAugment(player, id("volcano_born"), 1);
		check(helper, com.mayhem.mobility.LavaSwim.has(player), "lava swim attribute");
		player.lavaIgnite();
		player.lavaHurt();
		check(helper, !player.isOnFire(), "no ignition from lava");
		AugmentService.clear(player);
		helper.succeed();
	}

	private static ServerPlayer start(GameTestHelper helper) {
		GameState state = GameState.get(helper.getLevel().getServer());
		state.reset();
		if (state.battleRoyale()) {
			state.setBattleRoyale(false);
		}
		state.start();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		return player;
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
