package com.mayhem.test;

import com.mayhem.augment.AugmentOffer;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.AugmentService.Result;
import com.mayhem.augment.AugmentTier;
import com.mayhem.augment.EmeraldUnlocks;
import com.mayhem.game.ClearSettings;
import com.mayhem.game.GameState;
import java.util.Optional;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 에메랄드(히든) 증강: 조건 달성 → 카드 1장, 협동은 각자 1번, 개인전은 선착순, 무작위 획득·리롤·폴리모프 제외. */
public class EmeraldGameTests {
	private static final Identifier COLLECT = Identifier.fromNamespaceAndPath("mayhem_test", "emerald_collect");
	private static final Identifier CRAFT = Identifier.fromNamespaceAndPath("mayhem_test", "emerald_craft");

	@GameTest
	public void coopEveryoneCanUnlock(GameTestHelper helper) {
		ClearSettings previous = start(helper, ClearSettings.Mode.COOP);
		ServerPlayer first = player(helper);
		ServerPlayer second = player(helper);
		EmeraldUnlocks.tick(first);
		check(helper, AugmentService.data(first).offer().isEmpty(), "nothing before the condition");
		for (ServerPlayer player : new ServerPlayer[] {first, second}) {
			player.getInventory().add(new ItemStack(Items.EMERALD_BLOCK, 2));
			EmeraldUnlocks.tick(player);
			AugmentOffer offer = AugmentService.data(player).offer().orElse(null);
			check(helper, offer != null && offer.tier() == AugmentTier.EMERALD && offer.slots().size() == 1
					&& offer.slots().getFirst().augment().equals(COLLECT) && !offer.slots().getFirst().hidden(),
					"one emerald card: " + offer);
			check(helper, AugmentService.reroll(player, 0) == Result.CANNOT_REROLL, "no reroll");
			check(helper, AugmentService.pick(player, 0) == Result.OK, "pick");
			check(helper, AugmentService.data(player).stacks(COLLECT) == 1, "owned");
		}
		// 같은 게임에서 다시 나오지 않는다
		EmeraldUnlocks.tick(first);
		check(helper, AugmentService.data(first).offer().isEmpty(), "only once per game");
		finish(helper, previous, first, second);
	}

	@GameTest
	public void soloFirstComeOnly(GameTestHelper helper) {
		ClearSettings previous = start(helper, ClearSettings.Mode.SOLO);
		ServerPlayer first = player(helper);
		ServerPlayer second = player(helper);
		first.getInventory().add(new ItemStack(Items.EMERALD_BLOCK, 2));
		second.getInventory().add(new ItemStack(Items.EMERALD_BLOCK, 2));
		EmeraldUnlocks.tick(first);
		EmeraldUnlocks.tick(second);
		check(helper, AugmentService.data(first).offer().isPresent(), "first gets the card");
		check(helper, AugmentService.data(second).offer().isEmpty(), "second does not");
		int fragments = AugmentService.data(first).fragments();
		check(helper, AugmentService.forfeit(first) == Result.OK, "forfeit");
		check(helper, AugmentService.data(first).fragments() > fragments, "forfeit gives fragments");
		EmeraldUnlocks.tick(second);
		check(helper, AugmentService.data(second).offer().isEmpty(), "forfeited card does not pass on");
		finish(helper, previous, first, second);
	}

	@GameTest
	public void craftCountsOnlyThisGame(GameTestHelper helper) {
		ClearSettings previous = start(helper, ClearSettings.Mode.COOP);
		ServerPlayer player = player(helper);
		player.awardStat(Stats.ITEM_CRAFTED.get(Items.LODESTONE), 5);
		EmeraldUnlocks.tick(player);
		check(helper, AugmentService.data(player).offer().isEmpty(), "crafts before the first check do not count");
		player.awardStat(Stats.ITEM_CRAFTED.get(Items.LODESTONE), 1);
		EmeraldUnlocks.tick(player);
		check(helper, AugmentService.data(player).offer().map(o -> o.slots().getFirst().augment().equals(CRAFT))
				.orElse(false), "craft unlocks");
		finish(helper, previous, player);
	}

	@GameTest
	public void emeraldOutsideRandomAndPolymorph(GameTestHelper helper) {
		ClearSettings previous = start(helper, ClearSettings.Mode.COOP);
		ServerPlayer player = player(helper);
		check(helper, AugmentService.grantRandom(player, Optional.of(AugmentTier.EMERALD), 1).isEmpty(),
				"random never gives emerald");
		AugmentService.giveAugment(player, COLLECT, 1);
		AugmentService.giveAugment(player, Identifier.fromNamespaceAndPath("mayhem", "sturdy_heart"), 1);
		AugmentService.polymorph(player, AugmentTier.DIAMOND);
		check(helper, AugmentService.data(player).stacks(COLLECT) == 1, "polymorph keeps emerald");
		finish(helper, previous, player);
	}

	private static ClearSettings start(GameTestHelper helper, ClearSettings.Mode mode) {
		GameState state = GameState.get(helper.getLevel().getServer());
		state.reset();
		if (state.battleRoyale()) {
			state.setBattleRoyale(false);
		}
		ClearSettings previous = state.clearSettings();
		state.setClearSettings(new ClearSettings(mode, previous.endOnFirstWinner(), previous.pvp(), previous.conditions()));
		state.start();
		return previous;
	}

	private static ServerPlayer player(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		return player;
	}

	/** 다른 테스트가 같은 GameState를 쓰므로 클리어 설정을 되돌린다. */
	private static void finish(GameTestHelper helper, ClearSettings previous, ServerPlayer... players) {
		for (ServerPlayer player : players) {
			AugmentService.clear(player);
		}
		GameState state = GameState.get(helper.getLevel().getServer());
		state.reset();
		state.setClearSettings(previous);
		state.start();
		helper.succeed();
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
