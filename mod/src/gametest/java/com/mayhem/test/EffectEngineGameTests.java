package com.mayhem.test;

import com.mayhem.augment.AugmentService;
import com.mayhem.augment.CombatTracker;
import com.mayhem.augment.ScaledEffects;
import com.mayhem.augment.effect.TriggerEffect;
import com.mayhem.game.GameState;
import com.mayhem.mining.MiningBonus;
import com.mayhem.skill.Skill;
import com.mayhem.skill.SkillService;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 효과 엔진 2차(1묶음): 채굴 행운·자동 제련, 채굴 트리거·조건, 상태 비례 속성, 모드별 효과, 순간이동·가시. */
public class EffectEngineGameTests {
	private static final Identifier MINER = Identifier.fromNamespaceAndPath("mayhem_test", "t_miner");
	private static final Identifier SCALED = Identifier.fromNamespaceAndPath("mayhem_test", "t_scaled");
	private static final Identifier HEDGEHOG = Identifier.fromNamespaceAndPath("mayhem_test", "t_hedgehog");
	private static final Identifier TELEPORT = Identifier.fromNamespaceAndPath("mayhem_test", "t_teleport");

	@GameTest
	public void miningFortuneAndAutoSmelt(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
		ServerPlayer plain = helper.makeMockServerPlayerInLevel();
		ServerPlayer miner = helper.makeMockServerPlayerInLevel();
		AugmentService.clear(plain);
		AugmentService.clear(miner);
		check(helper, AugmentService.giveAugment(miner, MINER, 1) == 1, "test augment given");
		check(helper, MiningBonus.fortuneOf(miner) == 1 && MiningBonus.autoSmelt(miner), "mining attributes applied");
		ItemStack pickaxe = new ItemStack(Items.IRON_PICKAXE);

		List<ItemStack> iron = drops(Blocks.IRON_ORE.defaultBlockState(), level, pos, miner, pickaxe);
		check(helper, iron.stream().allMatch(s -> s.is(Items.IRON_INGOT)) && !iron.isEmpty(), "iron ore smelted: " + iron);
		check(helper, drops(Blocks.IRON_ORE.defaultBlockState(), level, pos, plain, pickaxe).stream()
				.allMatch(s -> s.is(Items.RAW_IRON)), "no smelting without augment");
		check(helper, drops(Blocks.DIAMOND_ORE.defaultBlockState(), level, pos, miner, pickaxe).stream()
				.allMatch(s -> s.is(Items.DIAMOND)), "diamond (no recipe) unchanged");
		check(helper, drops(Blocks.STONE.defaultBlockState(), level, pos, miner, pickaxe).stream()
				.allMatch(s -> s.is(Items.COBBLESTONE)), "non-ore blocks are not smelted");
		ItemStack silk = pickaxe.copy();
		var silkTouch = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH);
		EnchantmentHelper.updateEnchantments(silk, m -> m.set(silkTouch, 1));
		check(helper, drops(Blocks.IRON_ORE.defaultBlockState(), level, pos, miner, silk).stream()
				.allMatch(s -> s.is(Items.IRON_ORE)), "silk touch keeps the ore block");

		// 행운 +1: 구리 광석 평균 3.5 → 약 4.67개
		double plainAvg = average(Blocks.COPPER_ORE.defaultBlockState(), level, pos, plain, pickaxe);
		double minerAvg = average(Blocks.COPPER_ORE.defaultBlockState(), level, pos, miner, pickaxe);
		check(helper, plainAvg > 3.2 && plainAvg < 3.8 && minerAvg > 4.3 && minerAvg < 5.1,
				"fortune +1 raises copper drops: " + plainAvg + " -> " + minerAvg);
		check(helper, !level.getEntitiesOfClass(ExperienceOrb.class, new AABB(pos).inflate(2)).isEmpty(),
				"smelting dropped furnace experience");
		AugmentService.clear(miner);
		check(helper, MiningBonus.fortuneOf(miner) == 0 && !MiningBonus.autoSmelt(miner), "attributes removed on clear");
		helper.succeed();
	}

	@GameTest
	public void mineAndHeldTriggersWithMode(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		AugmentService.giveAugment(player, MINER, 1);
		BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));

		mine(player, Blocks.DIRT.defaultBlockState(), pos);
		check(helper, !player.hasEffect(MobEffects.HASTE) && items(helper, pos).isEmpty(), "dirt matches no filter");
		mine(player, Blocks.STONE.defaultBlockState(), pos);
		check(helper, player.hasEffect(MobEffects.HASTE), "fever on stone (id filter)");
		mine(player, Blocks.DEEPSLATE_IRON_ORE.defaultBlockState(), pos);
		int diamonds = items(helper, pos).stream().filter(e -> e.getItem().is(Items.DIAMOND))
				.mapToInt(e -> e.getItem().getCount()).sum();
		check(helper, diamonds >= 1 && diamonds <= 3, "1~3 bonus diamonds on ore (tag filter): " + diamonds);

		// 곡괭이 타격 점화는 배틀로얄 전용 + 곡괭이를 들었을 때만
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1), EntitySpawnReason.COMMAND);
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
		SkillService.fire(player, TriggerEffect.Event.HIT, zombie, 1F);
		check(helper, zombie.getRemainingFireTicks() <= 0, "no ignite outside battle royale");
		withBattleRoyale(server, () -> {
			player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			SkillService.fire(player, TriggerEffect.Event.HIT, zombie, 1F);
			check(helper, zombie.getRemainingFireTicks() <= 0, "no ignite without pickaxe");
			player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
			SkillService.fire(player, TriggerEffect.Event.HIT, zombie, 1F);
			check(helper, zombie.getRemainingFireTicks() > 0, "pickaxe hit ignites in battle royale");
		});
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void scaledAttributesFollowState(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		AugmentService.giveAugment(player, SCALED, 1);
		player.setHealth(player.getMaxHealth());
		ScaledEffects.update(player);
		check(helper, player.getAttributeValue(Attributes.ARMOR_TOUGHNESS) == 0, "full health: no toughness");
		check(helper, player.getAttributeValue(Attributes.ARMOR) == 0, "battle-royale-only armor off in survival");
		double baseSpeed = player.getAttributeBaseValue(Attributes.ATTACK_SPEED);
		check(helper, player.getAttributeValue(Attributes.ATTACK_SPEED) == baseSpeed, "full health: no attack speed bonus");

		player.setHealth(5F);
		ScaledEffects.update(player);
		check(helper, player.getAttributeValue(Attributes.ARMOR_TOUGHNESS) == 4, "below 50%: toughness +4");
		double expected = baseSpeed * (1 + 0.5 * 0.75);
		check(helper, Math.abs(player.getAttributeValue(Attributes.ATTACK_SPEED) - expected) < 1.0E-6,
				"missing 75% health: attack speed x1.375, got " + player.getAttributeValue(Attributes.ATTACK_SPEED));

		player.getAttribute(Attributes.SCALE).setBaseValue(1.5);
		ScaledEffects.update(player);
		check(helper, player.getMaxHealth() == 30, "scale 1.5: max health +10, got " + player.getMaxHealth());
		player.getAttribute(Attributes.SCALE).setBaseValue(1.0);

		double walk = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
		CombatTracker.mark(player);
		ScaledEffects.update(player);
		check(helper, player.getAttributeValue(Attributes.MOVEMENT_SPEED) > walk * 1.29, "combat: move speed +30%");
		CombatTracker.clear(player);

		double jump = player.getAttributeValue(Attributes.JUMP_STRENGTH);
		player.setSprinting(true);
		ScaledEffects.update(player);
		double partial = player.getAttributeValue(Attributes.JUMP_STRENGTH);
		for (int i = 0; i < 4; i++) {
			ScaledEffects.update(player);
		}
		double full = player.getAttributeValue(Attributes.JUMP_STRENGTH);
		check(helper, partial > jump && partial < full && Math.abs(full - jump * 2) < 1.0E-6,
				"sprint ramps up: " + jump + " -> " + partial + " -> " + full);
		player.setSprinting(false);
		ScaledEffects.update(player);
		check(helper, player.getAttributeValue(Attributes.JUMP_STRENGTH) < full, "ramps down when not sprinting");

		withBattleRoyale(server, () -> {
			AugmentService.applyEffects(player);
			check(helper, player.getAttributeValue(Attributes.ARMOR) == 3, "battle-royale-only armor on in battle royale");
		});
		AugmentService.applyEffects(player);
		check(helper, player.getAttributeValue(Attributes.ARMOR) == 0, "armor off again after battle royale");
		AugmentService.clear(player);
		ScaledEffects.update(player);
		check(helper, player.getAttributeValue(Attributes.ARMOR_TOUGHNESS) == 0
				&& player.getAttributeValue(Attributes.ATTACK_SPEED) == baseSpeed, "scaled modifiers removed after clear");
		helper.succeed();
	}

	@GameTest
	public void thornsOnlyOnMelee(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		AugmentService.giveAugment(player, HEDGEHOG, 1);
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(2, 2, 1), EntitySpawnReason.COMMAND);
		player.teleportTo(zombie.getX() - 1.5, zombie.getY(), zombie.getZ());
		float before = zombie.getHealth();
		hurt(player, zombie, player.damageSources().explosion(zombie, zombie));
		check(helper, zombie.getHealth() == before, "no thorns on explosion");
		hurt(player, zombie, player.damageSources().mobAttack(zombie));
		check(helper, zombie.getHealth() <= before - 3.9F, "thorns hit nearby on melee: " + zombie.getHealth());
		float after = zombie.getHealth();
		hurt(player, zombie, player.damageSources().mobAttack(zombie));
		check(helper, zombie.getHealth() == after, "thorns cooldown");
		AugmentService.clear(player);
		helper.succeed();
	}

	@GameTest
	public void teleportStopsBeforeWalls(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		AugmentService.giveAugment(player, TELEPORT, 1);
		for (int y = 1; y <= 5; y++) {
			for (int z = 0; z <= 3; z++) {
				helper.setBlock(new BlockPos(6, y, z), Blocks.STONE);
			}
		}
		Vec3 start = helper.absoluteVec(new Vec3(1.5, 2, 1.5));
		player.teleportTo(start.x, start.y, start.z);
		player.setYRot(-90F);
		player.setXRot(0F);
		check(helper, SkillService.useActive(player, 0) == SkillService.Result.OK, "teleport used");
		double wallX = helper.absolutePos(new BlockPos(6, 2, 1)).getX();
		check(helper, player.getX() > start.x + 2 && player.getX() + player.getBbWidth() / 2 <= wallX + 1.0E-6,
				"teleported up to the wall: " + start.x + " -> " + player.getX() + " (wall " + wallX + ")");
		check(helper, player.level().noCollision(player, player.getBoundingBox()), "not inside blocks");

		// 바로 앞이 벽이면 발동하지 않는다(쿨다운도 없음)
		SkillService.resetCooldowns(player);
		Vec3 close = helper.absoluteVec(new Vec3(5.4, 2, 1.5));
		player.teleportTo(close.x, close.y, close.z);
		check(helper, SkillService.useActive(player, 0) == SkillService.Result.NO_EFFECT, "no room: no teleport");
		check(helper, SkillService.useActive(player, 0) == SkillService.Result.NO_EFFECT, "no cooldown after failure");
		AugmentService.clear(player);
		helper.succeed();
	}

	private static void hurt(ServerPlayer player, Zombie attacker, net.minecraft.world.damagesource.DamageSource source) {
		SkillService.fire(player, TriggerEffect.Event.HURT, null,
				new Skill.Context(player, 1, attacker, 2F, source, null, null));
	}

	private static void mine(ServerPlayer player, BlockState state, BlockPos pos) {
		SkillService.fire(player, TriggerEffect.Event.MINE, state, new Skill.Context(player, 1, null, 0, null, pos, null));
	}

	private static List<ItemEntity> items(GameTestHelper helper, BlockPos pos) {
		return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2));
	}

	private static List<ItemStack> drops(BlockState state, ServerLevel level, BlockPos pos, ServerPlayer player,
			ItemStack tool) {
		return Block.getDrops(state, level, pos, null, player, tool);
	}

	private static double average(BlockState state, ServerLevel level, BlockPos pos, ServerPlayer player, ItemStack tool) {
		int total = 0;
		int samples = 600;
		for (int i = 0; i < samples; i++) {
			total += drops(state, level, pos, player, tool).stream().mapToInt(ItemStack::getCount).sum();
		}
		return total / (double) samples;
	}

	/** 배틀로얄 모드로 진행 중인 상태에서 body를 실행하고 야생 진행 상태로 되돌린다(모드는 대기실에서만 바뀜). */
	private static void withBattleRoyale(MinecraftServer server, Runnable body) {
		GameState state = GameState.get(server);
		state.reset();
		state.setBattleRoyale(true);
		state.start();
		try {
			body.run();
		} finally {
			state.reset();
			state.setBattleRoyale(false);
			state.start();
		}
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
