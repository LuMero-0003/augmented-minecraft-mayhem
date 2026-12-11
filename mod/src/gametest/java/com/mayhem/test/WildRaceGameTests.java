package com.mayhem.test;

import com.mayhem.alchemy.PotionDice;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.ModAttributes;
import com.mayhem.augment.ScaledEffects;
import com.mayhem.combat.DamageHooks;
import com.mayhem.explore.Discoveries;
import com.mayhem.game.GameState;
import com.mayhem.mining.AreaMine;
import com.mayhem.mining.MiningBonus;
import com.mayhem.mining.TreeFell;
import com.mayhem.race.Races;
import com.mayhem.wild.Wild;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.skeleton.Stray;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.phys.Vec3;

/** 2026-12-12 편집기 반영분: 야생·종족·검사·광부 10·나무꾼·수집가·포션 주사위 등. */
public class WildRaceGameTests {
	private static final List<String> NEW_AUGMENTS = List.of("pickaxe_mastery", "steady_pick_3", "midas_touch", "owl",
			"nocturnal", "caveman", "potion_dice", "porter", "swimmer", "snowman", "blaze_human", "spider_legs",
			"creeper_heart", "golem_body", "iron_wall", "healing_factor", "retaliation", "sword_specialist", "spin_slash",
			"thunder_blade", "chop_tree", "axe_throw", "master_angler", "collector");

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("mayhem", path);
	}

	@GameTest
	public void newAugmentsLoad(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		for (String augment : NEW_AUGMENTS) {
			check(helper, AugmentService.giveAugment(player, id(augment), 1) == 1, "missing augment " + augment);
		}
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void swordSpecialistDependsOnHeldWeapon(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		double base = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		AugmentService.giveAugment(player, id("sword_specialist"), 1);
		player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_SWORD));
		ScaledEffects.update(player);
		double sword = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_AXE));
		ScaledEffects.update(player);
		double axe = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		ScaledEffects.update(player);
		double empty = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		AugmentService.clear(player);
		// 무기 자체 공격력이 아닌 플레이어 기본값만 비교(무기 모디파이어는 장비 갱신 tick에 붙는다)
		check(helper, Math.abs(empty - base) < 1e-6, "empty hand " + empty + " vs " + base);
		check(helper, sword - empty > 1.5, "sword +2: " + sword + " vs " + empty);
		// 기본 공격력 1에서 -2는 속성 하한 0에서 멈춘다
		check(helper, axe < empty, "axe -2: " + axe + " vs " + empty);
		helper.succeed();
	}

	@GameTest
	public void areaMineBreaksThreeByThree(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		setBase(player, ModAttributes.AREA_MINE, 1);
		player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_PICKAXE));
		player.setYRot(0);
		player.setXRot(0);
		BlockPos center = helper.absolutePos(new BlockPos(2, 3, 3));
		for (int x = -1; x <= 1; x++) {
			for (int y = -1; y <= 1; y++) {
				helper.getLevel().setBlockAndUpdate(center.offset(x, y, 0), Blocks.STONE.defaultBlockState());
			}
		}
		int mined = AreaMine.mine(helper.getLevel(), player, center, Blocks.STONE.defaultBlockState());
		player.setShiftKeyDown(true);
		int sneaking = AreaMine.mine(helper.getLevel(), player, center, Blocks.STONE.defaultBlockState());
		check(helper, mined == 8, "3x3 mined " + mined);
		check(helper, sneaking == 0, "sneak mines one");
		helper.succeed();
	}

	@GameTest
	public void treeFellNeedsLeaves(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		setBase(player, ModAttributes.TREE_FELL, 256);
		player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
		BlockPos base = helper.absolutePos(new BlockPos(2, 2, 2));
		for (int y = 1; y <= 4; y++) {
			helper.getLevel().setBlockAndUpdate(base.above(y), Blocks.OAK_LOG.defaultBlockState());
		}
		int bare = TreeFell.fell(helper.getLevel(), player, base, Blocks.OAK_LOG.defaultBlockState());
		check(helper, bare == 0, "no leaves = house, not felled: " + bare);
		helper.getLevel().setBlockAndUpdate(base.above(5), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false));
		int felled = TreeFell.fell(helper.getLevel(), player, base, Blocks.OAK_LOG.defaultBlockState());
		check(helper, felled == 4, "felled " + felled);
		helper.succeed();
	}

	@GameTest
	public void midasTurnsStoneToGold(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		setBase(player, ModAttributes.MIDAS, 1);
		BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
		ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
		List<ItemStack> drops = MiningBonus.drops(Blocks.STONE.defaultBlockState(), helper.getLevel(), pos, player, pick,
				tool -> List.of(new ItemStack(Items.COBBLESTONE)));
		check(helper, drops.size() == 1 && drops.get(0).is(Items.RAW_GOLD), "midas drops " + drops);
		List<ItemStack> ore = MiningBonus.drops(Blocks.IRON_ORE.defaultBlockState(), helper.getLevel(), pos, player, pick,
				tool -> List.of(new ItemStack(Items.RAW_IRON)));
		check(helper, ore.get(0).is(Items.RAW_IRON), "ores untouched");
		helper.succeed();
	}

	@GameTest
	public void wildImmunities(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		check(helper, Wild.allow(player, new MobEffectInstance(MobEffects.POISON, 100)), "poison allowed without augment");
		setBase(player, ModAttributes.NATURE_IMMUNE, 1);
		setBase(player, ModAttributes.BLIND_IMMUNE, 1);
		setBase(player, ModAttributes.FOOD_SAFE, 1);
		check(helper, !Wild.allow(player, new MobEffectInstance(MobEffects.POISON, 100)), "poison immune");
		check(helper, !Wild.allow(player, new MobEffectInstance(MobEffects.BLINDNESS, 100)), "blind immune");
		check(helper, !Wild.allow(player, new MobEffectInstance(MobEffects.DARKNESS, 100)), "darkness immune");
		check(helper, Wild.allow(player, new MobEffectInstance(MobEffects.HUNGER, 100)), "hunger allowed outside food");
		Wild.beginFoodEffects(true);
		boolean hunger = Wild.allow(player, new MobEffectInstance(MobEffects.HUNGER, 100));
		boolean speed = Wild.allow(player, new MobEffectInstance(MobEffects.SPEED, 100));
		Wild.endFoodEffects();
		check(helper, !hunger, "rotten flesh hunger blocked");
		check(helper, speed, "beneficial food effects kept");
		helper.succeed();
	}

	@GameTest
	public void racePeaceAndDrawbacks(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("snowman"), 1);
		Stray stray = helper.spawn(EntityTypes.STRAY, new BlockPos(3, 2, 3));
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(4, 2, 3));
		check(helper, !Races.peaceful(stray, player), "no peace without race synergy");
		setBase(player, ModAttributes.RACE_PEACE, 1);
		stray.setTarget(player);
		check(helper, stray.getTarget() == null, "stray ignores snowman");
		check(helper, Races.peaceful(stray, player) && !Races.peaceful(zombie, player), "only race kin are peaceful");
		float fire = DamageHooks.modify(player, player.damageSources().inFire(), 4F);
		setBase(player, ModAttributes.RACE_NO_DRAWBACK, 1);
		float noDrawback = DamageHooks.modify(player, player.damageSources().inFire(), 4F);
		AugmentService.clear(player);
		check(helper, Math.abs(fire - 8F) < 1e-4, "fire x2: " + fire);
		check(helper, Math.abs(noDrawback - 4F) < 1e-4, "race 4 removes drawback: " + noDrawback);
		helper.succeed();
	}

	@GameTest
	public void healingFactorGivesRegenTwo(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		AugmentService.giveAugment(player, id("healing_factor"), 1);
		MobEffectInstance regen = player.getEffect(MobEffects.REGENERATION);
		check(helper, regen != null && regen.getAmplifier() == 1 && regen.isInfiniteDuration(), "regen II: " + regen);
		AugmentService.clear(player);
		check(helper, player.getEffect(MobEffects.REGENERATION) == null, "removed with augment");
		helper.succeed();
	}

	@GameTest
	public void potionDiceSkipsExcluded(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		for (int i = 0; i < 60; i++) {
			Holder<MobEffect> effect = PotionDice.roll(player);
			check(helper, !effect.is(MobEffects.WITHER) && !effect.is(MobEffects.LEVITATION)
					&& !effect.is(MobEffects.BAD_OMEN) && !effect.is(MobEffects.INSTANT_DAMAGE), "excluded " + effect);
		}
		helper.succeed();
	}

	@GameTest
	public void collectorRewardsNewItemsOnly(GameTestHelper helper) {
		ServerPlayer player = start(helper);
		int gameId = GameState.get(helper.getLevel().getServer()).gameId();
		player.getInventory().add(new ItemStack(Items.STONE));
		setBase(player, ModAttributes.COLLECTOR, 1);
		int xp0 = AugmentService.data(player).xp();
		Discoveries.update(player, gameId);
		check(helper, AugmentService.data(player).xp() == xp0, "items held at start give nothing");
		player.getInventory().add(new ItemStack(Items.STONE, 3));
		Discoveries.update(player, gameId);
		check(helper, AugmentService.data(player).xp() == xp0, "seen kind gives nothing");
		player.getInventory().add(new ItemStack(Items.DRAGON_EGG));
		Discoveries.update(player, gameId);
		int gained = AugmentService.data(player).xp() - xp0;
		check(helper, gained == Discoveries.EPIC_XP, "epic item xp " + gained);
		helper.succeed();
	}

	private static void setBase(ServerPlayer player, Holder<Attribute> attribute, double value) {
		player.getAttribute(attribute).setBaseValue(value);
	}

	private static ServerPlayer start(GameTestHelper helper) {
		GameState state = GameState.get(helper.getLevel().getServer());
		state.reset();
		if (state.battleRoyale()) {
			state.setBattleRoyale(false);
		}
		state.start();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.snapTo(helper.absoluteVec(new Vec3(1, 2, 1)));
		AugmentService.resetIfNewGame(player);
		return player;
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
