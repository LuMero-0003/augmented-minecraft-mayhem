package com.mayhem.test;

import com.mayhem.augment.AugmentOffer;
import com.mayhem.augment.AugmentRegistry;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.AugmentTier;
import com.mayhem.augment.MiscPassives;
import com.mayhem.augment.ModAttachments;
import com.mayhem.augment.ModAttributes;
import com.mayhem.combat.Cleric;
import com.mayhem.combat.Crusher;
import com.mayhem.combat.Phoenix;
import com.mayhem.combat.PhoenixEgg;
import com.mayhem.game.GameState;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** 2026-12-15 편집기 반영: 불사조 관전 고정, 성수, 추첨 조건, 퇴마사, 경험 증폭, 양봉업자, 거인 착지 폭발. */
public class BalanceGameTests {
	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("mayhem", path);
	}

	/** 불사조 알 동안 관전 모드로 알 자리에 묶였다가 원래 모드·체력 50%로 돌아온다. */
	@GameTest(maxTicks = 130)
	public void phoenixHoldsPlayerAtEgg(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		var mode = player.gameMode.getGameModeForPlayer();
		player.getAttribute(ModAttributes.PHOENIX).setBaseValue(1);
		check(helper, !ServerLivingEntityEvents.ALLOW_DEATH.invoker().allowDeath(player, helper.getLevel().damageSources().generic(), 100),
				"phoenix prevents the death");
		PhoenixEgg egg = egg(helper, player);
		check(helper, player.gameMode.getGameModeForPlayer() == net.minecraft.world.level.GameType.SPECTATOR,
				"spectator while in the egg");
		player.snapTo(player.getX() + 6, player.getY() + 4, player.getZ());
		helper.runAfterDelay(5, () -> {
			check(helper, player.position().distanceTo(egg.position()) < 0.1, "pinned to the egg");
			check(helper, player.gameMode.getGameModeForPlayer() == net.minecraft.world.level.GameType.SPECTATOR,
				"still a spectator");
		});
		helper.runAfterDelay(Phoenix.HATCH_TICKS + 5, () -> {
			check(helper, !egg.isAlive(), "egg hatched");
			check(helper, player.gameMode.getGameModeForPlayer() == mode, "original game mode restored");
			check(helper, player.getHealth() == player.getMaxHealth() * Phoenix.REVIVE_HEALTH, "half health " + player.getHealth());
			finish(helper, player);
		});
	}

	/** 알이 부서지면 관전이 풀린다. */
	@GameTest(maxTicks = 40)
	public void brokenPhoenixEggReleasesPlayer(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		var mode = player.gameMode.getGameModeForPlayer();
		player.getAttribute(ModAttributes.PHOENIX).setBaseValue(1);
		ServerLivingEntityEvents.ALLOW_DEATH.invoker().allowDeath(player, helper.getLevel().damageSources().generic(), 100);
		PhoenixEgg egg = egg(helper, player);
		egg.hurtServer(helper.getLevel(), helper.getLevel().damageSources().genericKill(), 10000);
		check(helper, !egg.isAlive() && player.gameMode.getGameModeForPlayer() == mode, "released when the egg breaks");
		finish(helper, player);
	}

	/** 성수: 아군은 3 회복하고 해로운 효과를 받지 않는다(즉시 피해·지속 효과). 아군이 아니면 그대로. */
	@GameTest(maxTicks = 60)
	public void holyWaterHealsAllies(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		player.snapTo(helper.absoluteVec(new Vec3(1, 12, 1)));
		AugmentService.giveAugment(player, id("holy_water"), 1);
		Wolf mine = wolf(helper, new BlockPos(2, 1, 2), player);
		Wolf wild = wolf(helper, new BlockPos(3, 1, 2), null);
		splash(helper, player, mine, Potions.HARMING);
		check(helper, Math.abs(mine.getHealth() - 20 - Cleric.HOLY_WATER_HEAL) < 0.01, "ally healed by 3: " + mine.getHealth());
		check(helper, wild.getHealth() < 20, "others take the damage: " + wild.getHealth());
		float before = mine.getHealth();
		splash(helper, player, mine, Potions.POISON);
		check(helper, !mine.hasEffect(MobEffects.POISON), "no poison on the ally");
		check(helper, Math.abs(mine.getHealth() - before - Cleric.HOLY_WATER_HEAL) < 0.01, "each potion heals once: " + mine.getHealth());
		check(helper, wild.hasEffect(MobEffects.POISON), "others are poisoned");
		mine.discard();
		wild.discard();
		finish(helper, player);
	}

	/** 초심자의 행운은 10분 안에만, 대기만성은 증강 레벨 3 이하에서만 나온다. */
	@GameTest
	public void earlyOnlyAugments(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		GameState state = GameState.get(helper.getLevel().getServer());
		long elapsed = state.elapsedTicks();
		Set<Identifier> both = Set.of(id("beginners_luck"), id("late_bloomer"));
		Set<Identifier> seen = AugmentRegistry.lookup(helper.getLevel().getServer()).listElements().map(h -> h.key().identifier())
				.filter(a -> !both.contains(a)).collect(Collectors.toCollection(HashSet::new));
		var base = AugmentService.data(player).withSeen(seen);
		state.setElapsedTicks(11999);
		check(helper, offer(player, base.withXp(0, 3)).equals(both), "both early: " + offered(player));
		check(helper, offer(player, base.withXp(0, 4)).equals(Set.of(id("beginners_luck"))), "no late bloomer at level 4");
		state.setElapsedTicks(12000);
		check(helper, offer(player, base.withXp(0, 3)).equals(Set.of(id("late_bloomer"))), "no beginner's luck after 10 minutes");
		state.setElapsedTicks(elapsed);
		player.setAttached(ModAttachments.PLAYER_AUGMENTS, base);
		int tokens = AugmentService.data(player).tokens();
		AugmentService.giveAugment(player, id("beginners_luck"), 1);
		check(helper, AugmentService.data(player).tokens() == tokens + 2, "two tokens");
		finish(helper, player);
	}

	/** 퇴마사: 배틀로얄에서 언데드 종족 증강을 가진 플레이어에게 +15%. 야생에서는 없다. */
	@GameTest
	public void exorcistHurtsUndeadRaces(GameTestHelper helper) {
		ServerPlayer player = start(helper, true);
		ServerPlayer vampire = helper.makeMockServerPlayerInLevel();
		AugmentService.giveAugment(player, id("exorcist"), 1);
		GameState state = GameState.get(helper.getLevel().getServer());
		var source = helper.getLevel().damageSources().playerAttack(player);
		check(helper, Cleric.modify(vampire, source, 10) == 10, "normal player");
		AugmentService.giveAugment(vampire, id("vampire"), 1);
		check(helper, Math.abs(Cleric.modify(vampire, source, 10) - 11.5F) < 0.001, "vampire takes 15% more");
		state.reset();
		state.setBattleRoyale(false);
		AugmentService.applyEffects(player);
		check(helper, Cleric.modify(vampire, source, 10) == 10, "battle royale only");
		AugmentService.clear(vampire);
		finish(helper, player);
	}

	/** 경험 증폭: 증강 경험치 +25%. 양봉업자: 꿀단지 + 꿀벌 군주로 꿀병. 특제 스튜: 스튜 2개. */
	@GameTest
	public void xpHoneyAndStew(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		int before = AugmentService.data(player).xp();
		AugmentService.earnXp(player, 100);
		int plain = AugmentService.data(player).xp() - before;
		AugmentService.giveAugment(player, id("xp_amplifier"), 1);
		before = AugmentService.data(player).xp();
		AugmentService.earnXp(player, 100);
		int boosted = AugmentService.data(player).xp() - before;
		check(helper, plain > 0 && Math.abs(boosted - plain * 1.25) <= 1, "augment xp +25%: " + plain + " -> " + boosted);

		AugmentService.giveAugment(player, id("honey_jar"), 1);
		MiscPassives.honeySupply(player);
		check(helper, count(player, Items.HONEY_BOTTLE) == 0, "one beekeeper augment is not enough");
		AugmentService.giveAugment(player, id("bee_lord"), 1);
		MiscPassives.honeySupply(player);
		check(helper, count(player, Items.HONEY_BOTTLE) == 1, "a honey bottle");

		AugmentService.giveAugment(player, id("special_stew"), 1);
		check(helper, count(player, Items.SUSPICIOUS_STEW) == 2, "two stews: " + count(player, Items.SUSPICIOUS_STEW));
		finish(helper, player);
	}

	/** 초대형거인: 높이 떨어진 착지만 블록을 부순다. 주변 테스트와 겹치지 않게 높은 곳에서 확인한다. */
	@GameTest
	public void titanLandingBreaksBlocks(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		ServerLevel level = helper.getLevel();
		BlockPos center = helper.absolutePos(new BlockPos(2, 60, 2));
		BlockPos.betweenClosed(center.offset(-2, 0, -2), center.offset(2, 0, 2))
				.forEach(p -> level.setBlockAndUpdate(p, Blocks.DIRT.defaultBlockState()));
		player.snapTo(Vec3.atBottomCenterOf(center.above()));
		float health = player.getHealth();
		Crusher.titanLanding(player, 1, false);
		check(helper, level.getBlockState(center).is(Blocks.DIRT), "short fall keeps the ground");
		Crusher.titanLanding(player, 1, true);
		check(helper, level.getBlockState(center).isAir(), "high fall breaks the ground");
		check(helper, player.getHealth() == health, "the titan is not hurt");
		BlockPos.betweenClosed(center.offset(-2, 0, -2), center.offset(2, 0, 2))
				.forEach(p -> level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState()));
		finish(helper, player);
	}

	private static int count(ServerPlayer player, net.minecraft.world.item.Item item) {
		return player.getInventory().getNonEquipmentItems().stream().filter(s -> s.is(item)).mapToInt(s -> s.getCount()).sum();
	}

	private static Set<Identifier> offer(ServerPlayer player, com.mayhem.augment.PlayerAugmentData data) {
		player.setAttached(ModAttachments.PLAYER_AUGMENTS, data);
		AugmentService.forceOffer(player, AugmentTier.GOLD);
		return offered(player);
	}

	private static Set<Identifier> offered(ServerPlayer player) {
		return AugmentService.data(player).offer().orElseThrow().slots().stream().map(AugmentOffer.Slot::augment)
				.collect(Collectors.toSet());
	}

	private static Wolf wolf(GameTestHelper helper, BlockPos pos, ServerPlayer owner) {
		Wolf wolf = helper.spawn(EntityTypes.WOLF, pos);
		wolf.setNoAi(true);
		if (owner != null) {
			wolf.tame(owner);
		}
		wolf.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(40);
		wolf.setHealth(20);
		return wolf;
	}

	/** 대상 위치에서 바로 터지는 투척 물약(onHit 경로 전체를 지난다) */
	private static void splash(GameTestHelper helper, ServerPlayer player, Wolf at,
			net.minecraft.core.Holder<net.minecraft.world.item.alchemy.Potion> potion) {
		ThrownSplashPotion thrown = new ThrownSplashPotion(helper.getLevel(), player,
				PotionContents.createItemStack(Items.SPLASH_POTION, potion));
		thrown.snapTo(at.getX() + 0.5, at.getY() + 1.5, at.getZ());
		thrown.setDeltaMovement(0, -2.5, 0);
		helper.getLevel().addFreshEntity(thrown);
		for (int i = 0; i < 10 && thrown.isAlive(); i++) {
			thrown.tick();
		}
		check(helper, !thrown.isAlive(), "potion burst");
	}

	private static PhoenixEgg egg(GameTestHelper helper, ServerPlayer player) {
		return helper.getLevel().getEntitiesOfClass(PhoenixEgg.class, player.getBoundingBox().inflate(1)).getFirst();
	}

	private static ServerPlayer start(GameTestHelper helper) {
		return start(helper, false);
	}

	private static ServerPlayer start(GameTestHelper helper, boolean battleRoyale) {
		GameState state = GameState.get(helper.getLevel().getServer());
		state.reset();
		if (state.battleRoyale() != battleRoyale) {
			state.setBattleRoyale(battleRoyale);
		}
		state.start();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.snapTo(helper.absoluteVec(new Vec3(1, 1, 1)));
		AugmentService.resetIfNewGame(player);
		return player;
	}

	private static void finish(GameTestHelper helper, ServerPlayer player) {
		player.getAttribute(ModAttributes.PHOENIX).setBaseValue(0);
		AugmentService.clear(player);
		helper.succeed();
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
