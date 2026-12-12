package com.mayhem.test;

import com.mayhem.augment.AugmentOffer;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.AugmentService.Result;
import com.mayhem.cheat.BanWave;
import com.mayhem.enchant.Enchanting;
import com.mayhem.game.GameState;
import com.mayhem.mining.VeinMine;
import com.mayhem.monster.MonsterAugments;
import com.mayhem.pet.Companions;
import com.mayhem.pet.TamerBonus;
import com.mayhem.shop.ShopService;
import com.mayhem.skill.KillAura;
import com.mayhem.stealth.Esp;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.Blocks;

/** 치트·조련사·마법부여사·상인 시너지와 새 증강(ESP·킬 오라·광맥 뉴커·소환수·마법 해킹). */
public class CheatTamerGameTests {
	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("mayhem", path);
	}

	@GameTest
	public void cheatTwoHidesOneCard(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("diamond_detector"), 1);
		AugmentService.giveAugment(player, id("esp"), 1);
		AugmentService.grantTokens(player, 1);
		check(helper, AugmentService.open(player) == Result.OK, "open");
		AugmentOffer offer = AugmentService.data(player).offer().orElseThrow();
		check(helper, offer.slots().stream().filter(AugmentOffer.Slot::hidden).count() == 1, "one hidden: " + offer);
		int hidden = offer.slots().indexOf(offer.slots().stream().filter(AugmentOffer.Slot::hidden).findFirst().orElseThrow());
		check(helper, AugmentService.reroll(player, hidden) == Result.OK, "reroll hidden");
		check(helper, AugmentService.data(player).offer().orElseThrow().slots().get(hidden).hidden(), "stays hidden");
		Identifier real = AugmentService.data(player).offer().orElseThrow().slots().get(hidden).augment();
		check(helper, AugmentService.pick(player, hidden) == Result.OK, "pick hidden");
		check(helper, AugmentService.data(player).owned().containsKey(real), "hidden card is a real augment");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void cheatThreeRaisesNearbyThreat(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(2, 1, 2));
		// 테스트가 같은 월드에서 병렬로 돌아 다른 테스트의 치트 플레이어가 근처에 있을 수 있다
		check(helper, player.getAttributeValue(MonsterAugments.THREAT_BONUS) == 0, "no bonus");
		AugmentService.giveAugment(player, id("diamond_detector"), 1);
		AugmentService.giveAugment(player, id("esp"), 1);
		AugmentService.giveAugment(player, id("enchant_hack"), 1);
		check(helper, player.getAttributeValue(MonsterAugments.THREAT_BONUS) == 2, "threat attribute +2");
		check(helper, MonsterAugments.nearbyThreatBonus(zombie) >= 2, "nearby spawn threat +2");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void banWaveAdminChasesAndRewards(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		for (String augment : new String[] {"diamond_detector", "esp", "enchant_hack", "vein_nuker"}) {
			AugmentService.giveAugment(player, id(augment), 1);
		}
		check(helper, player.getAttributeValue(BanWave.ATTRIBUTE) > 0, "ban wave active");
		Mob admin = BanWave.spawn(player);
		check(helper, BanWave.admin(player) == admin, "tracked admin: " + BanWave.admin(player) + " / " + admin.isAlive());
		// mock 플레이어는 크리에이티브라 Mob.asValidTarget이 목표를 거부한다(실제 서바이벌 플레이어는 목표가 된다)
		check(helper, admin.getTarget() == player || player.isCreative(), "chases the cheater: " + admin.getTarget());
		int before = AugmentService.data(player).fragments();
		admin.hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 1000);
		check(helper, !admin.isAlive(), "admin dead");
		check(helper, AugmentService.data(player).fragments() == before + BanWave.REWARD, "fragment reward");
		check(helper, BanWave.admin(player) == null, "admin cleared");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void veinNukerMinesConnectedOres(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("vein_nuker"), 1);
		check(helper, VeinMine.limit(player) == 32, "limit 32");
		for (int x = 1; x <= 4; x++) {
			helper.setBlock(new BlockPos(x, 1, 1), Blocks.IRON_ORE);
		}
		helper.setBlock(new BlockPos(4, 2, 2), Blocks.IRON_ORE);
		helper.setBlock(new BlockPos(1, 1, 3), Blocks.IRON_ORE);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
		player.gameMode.destroyBlock(helper.absolutePos(new BlockPos(1, 1, 1)));
		for (int x = 1; x <= 4; x++) {
			helper.assertBlockPresent(Blocks.AIR, new BlockPos(x, 1, 1));
		}
		helper.assertBlockPresent(Blocks.AIR, new BlockPos(4, 2, 2));
		helper.assertBlockPresent(Blocks.IRON_ORE, new BlockPos(1, 1, 3));
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void killAuraHitsNearbyEnemy(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(2, 1, 1));
		Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(1, 1, 2));
		AugmentService.giveAugment(player, id("kill_aura"), 1);
		check(helper, KillAura.target(player).orElse(null) == zombie, "targets the zombie, not the cow");
		float before = zombie.getHealth();
		// 킬 오라는 전투 중에만 동작한다
		KillAura.tick(player);
		check(helper, zombie.getHealth() == before, "no strike out of combat");
		com.mayhem.augment.CombatTracker.mark(player);
		KillAura.tick(player);
		check(helper, zombie.getHealth() < before, "zombie hurt");
		check(helper, cow.getHealth() == cow.getMaxHealth(), "cow untouched");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void espShowsCreaturesNotPlayers(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		ServerPlayer other = helper.makeMockServerPlayerInLevel();
		Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(2, 1, 2));
		AugmentService.giveAugment(player, id("esp"), 1);
		var found = Esp.scan(player, player.getAttributeValue(Esp.ATTRIBUTE));
		check(helper, found.contains(cow.getId()), "cow shown");
		check(helper, !found.contains(other.getId()) && !found.contains(player.getId()), "players hidden");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void wolfRiderSummonsAndRespawnsLater(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("wolf_rider"), 1);
		AugmentService.giveAugment(player, id("fierce_polar_bear"), 1);
		Companions.tick(player);
		Entity wolf = Companions.companion(player, Companions.Kind.WOLF);
		Entity bear = Companions.companion(player, Companions.Kind.POLAR_BEAR);
		check(helper, wolf instanceof Wolf w && w.isOwnedBy(player) && Companions.rideable(w), "tamed rideable wolf");
		check(helper, bear != null && bear.isAlive(), "polar bear");
		check(helper, ((Wolf) wolf).getAttributeValue(Attributes.SCALE) > 1.5, "big wolf");
		// 조련사 2: 길들인 동물 체력 +50%
		TamerBonus.apply(helper.getLevel().getServer(), (Wolf) wolf);
		check(helper, Math.abs(((Wolf) wolf).getMaxHealth() - 90) < 0.01, "tamer health " + ((Wolf) wolf).getMaxHealth());
		wolf.hurtServer(helper.getLevel(), helper.getLevel().damageSources().genericKill(), Float.MAX_VALUE);
		check(helper, !wolf.isAlive(), "wolf died");
		Companions.tick(player);
		check(helper, Companions.companion(player, Companions.Kind.WOLF) == null, "waits before respawn");
		AugmentService.clear(player);
		Companions.tick(player);
		check(helper, !bear.isAlive(), "bear dismissed when augment lost");
		helper.succeed();
	}

	@GameTest
	public void enchanterAndMerchantEffects(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		check(helper, Enchanting.discountedCost(player, 3) == 3 && ShopService.price(player, 4) == 4, "no discount");
		player.getAttribute(Enchanting.DISCOUNT).setBaseValue(1);
		player.getAttribute(Enchanting.ANVIL_DISCOUNT).setBaseValue(0.5);
		player.getAttribute(ShopService.DISCOUNT).setBaseValue(0.25);
		check(helper, Enchanting.discountedCost(player, 3) == 2 && Enchanting.discountedCost(player, 1) == 0, "enchant -1");
		check(helper, Enchanting.anvilCost(player, 10) == 5 && Enchanting.anvilCost(player, 1) == 1, "anvil half");
		check(helper, ShopService.price(player, 4) == 3, "shop 25% off");
		// 최적 부여: 상황 한정 인챈트(강타·살충 등)가 나오지 않는다
		player.getAttribute(Enchanting.OPTIMAL).setBaseValue(1);
		player.experienceLevel = 100;
		for (int i = 0; i < 6; i++) {
			EnchantmentMenu menu = new EnchantmentMenu(0, player.getInventory(),
					ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(BlockPos.ZERO)));
			menu.getSlot(1).set(new ItemStack(Items.LAPIS_LAZULI, 64));
			menu.getSlot(0).set(new ItemStack(Items.DIAMOND_SWORD));
			int button = menu.costs[2] > 0 ? 2 : menu.costs[1] > 0 ? 1 : 0;
			check(helper, menu.costs[button] > 0, "costs computed");
			check(helper, menu.clickMenuButton(player, button), "enchant");
			ItemStack sword = menu.getSlot(0).getItem();
			check(helper, EnchantmentHelper.hasAnyEnchantments(sword), "enchanted");
			check(helper, sword.getEnchantments().keySet().stream().noneMatch(e -> e.is(Enchanting.SITUATIONAL)),
					"no situational: " + sword.getEnchantments());
			menu.removed(player);
		}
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
