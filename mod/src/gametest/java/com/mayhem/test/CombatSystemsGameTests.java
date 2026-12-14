package com.mayhem.test;

import com.mayhem.augment.AugmentOffer;
import com.mayhem.augment.AugmentRegistry;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.AugmentService.Result;
import com.mayhem.augment.AugmentTier;
import com.mayhem.augment.ModAttributes;
import com.mayhem.augment.TierWeights;
import com.mayhem.augment.effect.GraveyardEffect;
import com.mayhem.combat.AugmentDamage;
import com.mayhem.game.GameState;
import com.mayhem.item.ModItems;
import com.mayhem.music.Musician;
import com.mayhem.race.Races;
import com.mayhem.shop.ShopService;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.item.ItemStack;

/** 2026-12-13 전투·증강 시스템: 증강 피해, 치명타, 신비 3단계, 묘지 부활, 종족 강화, 음악가, 상인 특별 품목. */
public class CombatSystemsGameTests {
	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("mayhem", path);
	}

	@GameTest
	public void augmentDamageIgnoresInvulnerability(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(2, 1, 2));
		cow.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 2);
		float after = cow.getHealth();
		check(helper, cow.damageCooldownTime > 10, "cow is invulnerable after a hit");
		cow.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 1);
		check(helper, cow.getHealth() == after, "vanilla damage blocked by i-frames");
		AugmentDamage.deal(player, cow, helper.getLevel().damageSources().generic(), 1, false);
		check(helper, cow.getHealth() < after, "augment damage ignores i-frames");
		check(helper, cow.damageCooldownTime > 10, "i-frames restored");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void critMultipliesPlayerAttacks(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		Cow normal = helper.spawn(EntityTypes.COW, new BlockPos(2, 1, 2));
		Cow crit = helper.spawn(EntityTypes.COW, new BlockPos(3, 1, 2));
		player.getAttribute(ModAttributes.CRIT_CHANCE).setBaseValue(0);
		normal.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 4);
		check(helper, Math.abs(normal.getMaxHealth() - normal.getHealth() - 4) < 0.01, "no crit: 4");
		player.getAttribute(ModAttributes.CRIT_CHANCE).setBaseValue(1);
		crit.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 4);
		check(helper, Math.abs(crit.getMaxHealth() - crit.getHealth() - 6) < 0.01,
				"crit x1.5: " + (crit.getMaxHealth() - crit.getHealth()));
		player.getAttribute(ModAttributes.CRIT_CHANCE).setBaseValue(com.mayhem.combat.Crits.BASE_CHANCE);
		AugmentService.clear(player);
		helper.succeed();
	}

	private static final java.util.List<com.mayhem.combat.DamageCredit.Hit> CREDITED =
			java.util.Collections.synchronizedList(new java.util.ArrayList<>());

	static {
		com.mayhem.combat.DamageCredit.DEALT.register(CREDITED::add);
	}

	private static java.util.List<com.mayhem.combat.DamageCredit.Hit> credited(net.minecraft.world.entity.LivingEntity target) {
		synchronized (CREDITED) {
			return CREDITED.stream().filter(hit -> hit.target() == target).toList();
		}
	}

	@GameTest
	public void damageIsCreditedToTheAttacker(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(2, 1, 2));
		player.getAttribute(ModAttributes.CRIT_CHANCE).setBaseValue(1);
		cow.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 4);
		var hits = credited(cow);
		check(helper, hits.size() == 1 && hits.getFirst().attacker() == player, "melee credited: " + hits);
		check(helper, Math.abs(hits.getFirst().amount() - 6) < 0.01 && Math.abs(hits.getFirst().critMultiplier() - 1.5F) < 0.01,
				"crit amount and multiplier: " + hits.getFirst());
		player.getAttribute(ModAttributes.CRIT_CHANCE).setBaseValue(com.mayhem.combat.Crits.BASE_CHANCE);
		// 불: 공격자 없는 화염 피해는 마지막으로 때린 플레이어 몫
		cow.damageCooldownTime = 0;
		cow.hurtServer(helper.getLevel(), helper.getLevel().damageSources().onFire(), 1);
		hits = credited(cow);
		check(helper, hits.size() == 2 && hits.get(1).kind() == com.mayhem.combat.DamageCredit.Kind.FIRE
				&& hits.get(1).attacker() == player, "fire credited to the last attacker: " + hits);
		// 증강 피해
		AugmentDamage.deal(player, cow, helper.getLevel().damageSources().magic(), 1, false);
		hits = credited(cow);
		check(helper, hits.size() == 3 && hits.get(2).kind() == com.mayhem.combat.DamageCredit.Kind.AUGMENT,
				"augment damage credited: " + hits);
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void piedPiperTamesNearbyAnimals(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		player.snapTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1, 1.5)));
		var wolf = helper.spawn(EntityTypes.WOLF, new BlockPos(3, 1, 1));
		var horse = helper.spawn(EntityTypes.HORSE, new BlockPos(1, 1, 3));
		com.mayhem.pet.PiedPiper.blow(player);
		check(helper, wolf.isTame() && wolf.isOwnedBy(player), "wolf tamed by the piper");
		check(helper, horse.isTamed(), "horse tamed by the piper");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void mysticUpgradesOneIronCard(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		GameState state = GameState.get(helper.getLevel().getServer());
		TierWeights old = state.tierWeights();
		state.setTierWeights(new TierWeights(1, 0, 0));
		player.getAttribute(ModAttributes.MYSTIC_UPGRADE).setBaseValue(1);
		AugmentService.grantTokens(player, 1);
		check(helper, AugmentService.open(player) == Result.OK, "open");
		AugmentOffer offer = AugmentService.data(player).offer().orElseThrow();
		check(helper, offer.tier() == AugmentTier.IRON, "offer tier stays iron");
		long upgraded = offer.slots().stream().filter(s -> s.tierOr(offer.tier()) == AugmentTier.GOLD).count();
		check(helper, upgraded == 1, "one gold card: " + offer);
		int index = offer.slots().indexOf(offer.slots().stream()
				.filter(s -> s.tierOr(offer.tier()) == AugmentTier.GOLD).findFirst().orElseThrow());
		check(helper, AugmentRegistry.get(helper.getLevel().getServer(), offer.slots().get(index).augment()).orElseThrow()
				.tier() == AugmentTier.GOLD, "upgraded card is a gold augment");
		check(helper, AugmentService.reroll(player, index) == Result.OK, "reroll upgraded");
		AugmentOffer rerolled = AugmentService.data(player).offer().orElseThrow();
		check(helper, AugmentRegistry.get(helper.getLevel().getServer(), rerolled.slots().get(index).augment()).orElseThrow()
				.tier() == AugmentTier.GOLD, "reroll keeps the upgraded tier");
		int fragments = AugmentService.data(player).fragments();
		check(helper, AugmentService.forfeit(player) == Result.OK, "forfeit");
		check(helper, AugmentService.data(player).fragments() - fragments == state.fragmentRules().forTier(AugmentTier.IRON),
				"forfeit uses the offer tier");
		player.getAttribute(ModAttributes.MYSTIC_UPGRADE).setBaseValue(0);
		state.setTierWeights(old);
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void graveyardRevivesUnpickedAugments(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.update(player, data -> data.withSeen(Set.of(id("sturdy_heart"))));
		check(helper, AugmentService.graveyard(player, new GraveyardEffect(false, 3)), "random revive");
		check(helper, AugmentService.data(player).stacks(id("sturdy_heart")) == 1, "got the seen augment");
		check(helper, !AugmentService.graveyard(player, new GraveyardEffect(false, 3)), "graveyard now empty");
		AugmentService.update(player, data -> data.withSeen(Set.of(id("swimmer"), id("all_rounder"))));
		check(helper, AugmentService.graveyard(player, new GraveyardEffect(true, 3)), "choose grants a graveyard pick");
		check(helper, com.mayhem.augment.Graveyard.picks(player) == 1, "one pick");
		check(helper, AugmentService.graveyardPool(player).size() == 2, "whole graveyard listed");
		check(helper, com.mayhem.augment.Graveyard.pick(player, id("sturdy_heart")) == Result.INVALID_SLOT,
				"owned augment is not in the graveyard");
		check(helper, com.mayhem.augment.Graveyard.pick(player, id("swimmer")) == Result.OK, "pick from graveyard");
		check(helper, AugmentService.data(player).stacks(id("swimmer")) == 1, "revived");
		check(helper, com.mayhem.augment.Graveyard.pick(player, id("all_rounder")) == Result.NO_OFFER, "picks used up");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void raceFourBoostsRaceAugments(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		var swimmer = AugmentRegistry.get(helper.getLevel().getServer(), id("swimmer")).orElseThrow();
		var allRounder = AugmentRegistry.get(helper.getLevel().getServer(), id("all_rounder")).orElseThrow();
		check(helper, Races.boost(player, swimmer) == 1, "no boost without race 4");
		player.getAttribute(ModAttributes.RACE_NO_DRAWBACK).setBaseValue(1);
		check(helper, Races.boost(player, swimmer) == Races.RACE_BOOST, "race augment boosted");
		check(helper, Races.boost(player, allRounder) == 1, "non-race augment not boosted");
		player.getAttribute(ModAttributes.RACE_NO_DRAWBACK).setBaseValue(0);
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void musicianSpeedsUpWhilePlaying(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		player.getAttribute(ModAttributes.MUSICIAN_SPEED).setBaseValue(0.15);
		double base = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
		ItemStack boombox = new ItemStack(ModItems.BOOMBOX);
		Musician.toggle(player, boombox);
		check(helper, Musician.isPlaying(player), "playing");
		// 25 tick 동안 게임 진행 상태가 필요하다: 같이 도는 다른 테스트가 공용 GameState를 초기화해도 다시 시작한다
		GameState state = GameState.get(helper.getLevel().getServer());
		boolean[] done = {false};
		helper.onEachTick(() -> {
			if (!done[0] && !state.isPlaying()) {
				state.setBattleRoyale(false);
				state.start();
			}
		});
		helper.runAfterDelay(25, () -> {
			check(helper, player.getAttributeValue(Attributes.MOVEMENT_SPEED) > base, "speed up while playing");
			done[0] = true;
			Musician.stop(player, false);
			player.getAttribute(ModAttributes.MUSICIAN_SPEED).setBaseValue(0);
			helper.runAfterDelay(25, () -> {
				check(helper, Math.abs(player.getAttributeValue(Attributes.MOVEMENT_SPEED) - base) < 1e-6, "speed restored");
				AugmentService.clear(player);
				helper.succeed();
			});
		});
	}

	@GameTest
	public void merchantSpecialsNeedMerchantFour(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		var server = helper.getLevel().getServer();
		var special = ShopService.entries(server).stream().filter(e -> e.value().requires().isPresent()).toList();
		check(helper, special.size() == 2, "two special items");
		check(helper, special.stream().noneMatch(e -> ShopService.canSee(player, e.value())), "hidden without merchant 4");
		player.getAttribute(ModAttributes.MERCHANT_SPECIAL).setBaseValue(1);
		check(helper, special.stream().allMatch(e -> ShopService.canSee(player, e.value())), "visible with merchant 4");
		player.getAttribute(ModAttributes.MERCHANT_SPECIAL).setBaseValue(0);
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
		player.snapTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1, 1, 1)));
		AugmentService.resetIfNewGame(player);
		return player;
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
