package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.ModAttachments;
import com.mayhem.augment.effect.TriggerEffect;
import com.mayhem.game.GameState;
import com.mayhem.skill.SkillService;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;

/** 효과 엔진: 액티브 슬롯·쿨다운, 조건형 패시브(피해·저체력·처치), 범위 스킬. */
public class SkillGameTests {
	@GameTest
	public void activeSlotAndCooldown(GameTestHelper helper) {
		running(helper.getLevel().getServer());
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		check(helper, SkillService.useActive(player, 0) == SkillService.Result.NO_SLOT, "no slot without active augment");
		give(player, "vampiric_strike");
		give(player, "dash");
		check(helper, SkillService.activeSlots(player).size() == 1
				&& SkillService.activeSlots(player).getFirst().getKey().equals(Mayhem.id("dash")), "only active augments get slots");
		check(helper, SkillService.useActive(player, 0) == SkillService.Result.OK, "dash used");
		check(helper, SkillService.useActive(player, 0) == SkillService.Result.COOLDOWN, "dash on cooldown");
		check(helper, SkillService.view(player).slots().getFirst().remaining() > 0, "cooldown sent to client");
		SkillService.resetCooldowns(player);
		check(helper, SkillService.useActive(player, 0) == SkillService.Result.OK, "usable after reset");
		helper.succeed();
	}

	@GameTest
	public void lifestealHealsOnHit(GameTestHelper helper) {
		running(helper.getLevel().getServer());
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		give(player, "vampiric_strike");
		player.setHealth(10F);
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1), EntitySpawnReason.COMMAND);
		zombie.hurtServer(helper.getLevel(), player.damageSources().playerAttack(player), 8F);
		check(helper, player.getHealth() > 10.5F, "healed by lifesteal, health " + player.getHealth());
		helper.succeed();
	}

	@GameTest
	public void lowHealthTriggerRespectsThresholdAndCooldown(GameTestHelper helper) {
		running(helper.getLevel().getServer());
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		give(player, "second_wind");
		player.setHealth(18F);
		SkillService.fire(player, TriggerEffect.Event.LOW_HEALTH, null, 1F);
		check(helper, !player.hasEffect(MobEffects.ABSORPTION), "not triggered above threshold");
		player.setHealth(4F);
		SkillService.fire(player, TriggerEffect.Event.LOW_HEALTH, null, 1F);
		check(helper, player.hasEffect(MobEffects.ABSORPTION) && player.hasEffect(MobEffects.REGENERATION), "second wind");
		player.removeAllEffects();
		SkillService.fire(player, TriggerEffect.Event.LOW_HEALTH, null, 1F);
		check(helper, !player.hasEffect(MobEffects.ABSORPTION), "cooldown blocks retrigger");
		helper.succeed();
	}

	@GameTest
	public void killTriggerAndShockwave(GameTestHelper helper) {
		running(helper.getLevel().getServer());
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		player.setAttached(ModAttachments.PLAYER_AUGMENTS, AugmentService.data(player)
				.withAddedStack(net.minecraft.resources.Identifier.fromNamespaceAndPath("mayhem_test", "t_frenzy")));
		SkillService.fire(player, TriggerEffect.Event.KILL, null, 0F);
		check(helper, player.hasEffect(MobEffects.SPEED) && player.hasEffect(MobEffects.HASTE), "frenzy on kill");

		give(player, "shockwave");
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(2, 2, 1), EntitySpawnReason.COMMAND);
		player.teleportTo(zombie.getX() - 1.5, zombie.getY(), zombie.getZ());
		float before = zombie.getHealth();
		check(helper, SkillService.useActive(player, 0) == SkillService.Result.OK, "shockwave used");
		check(helper, zombie.getHealth() < before, "shockwave damaged zombie");
		helper.succeed();
	}

	@GameTest
	public void noActiveOffersWhenSlotsFull(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		give(player, "dash");
		give(player, "shockwave");
		give(player, "berserk");
		check(helper, AugmentService.ownedActiveCount(server, AugmentService.data(player)) == 3, "three actives owned");
		// 제시된 단일 증강은 다시 안 나오므로, 후보가 바닥날 때까지 반복해 모든 등급을 훑는다
		for (int round = 0; round < 12; round++) {
			player.setAttached(ModAttachments.PLAYER_AUGMENTS, AugmentService.data(player).withTokens(1));
			AugmentService.Result result = AugmentService.open(player);
			if (result == AugmentService.Result.NO_CANDIDATES) {
				break;
			}
			check(helper, result == AugmentService.Result.OK, "offer opened: " + result);
			for (var slot : AugmentService.data(player).offer().orElseThrow().slots()) {
				boolean active = com.mayhem.augment.AugmentRegistry.get(server, slot.augment())
						.map(com.mayhem.augment.AugmentDefinition::isActive).orElse(false);
				check(helper, !active, "active augment offered with full slots: " + slot.augment());
			}
			AugmentService.forfeit(player);
		}
		helper.succeed();
	}

	private static void give(ServerPlayer player, String path) {
		player.setAttached(ModAttachments.PLAYER_AUGMENTS, AugmentService.data(player).withAddedStack(Mayhem.id(path)));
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
