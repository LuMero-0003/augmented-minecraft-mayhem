package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.ModAttachments;
import com.mayhem.augment.effect.TriggerEffect;
import com.mayhem.game.GameState;
import com.mayhem.skill.ActiveLoadout;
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

	@GameTest(maxTicks = 100)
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
		// 2026-12-12: 도약 → 내리찍기 → 착지 시 피해(GroundSlam). mock 플레이어는 이동 계산이 없으므로 착지를 직접 켠다
		// (최대 대기 60 tick을 기다리면 다른 테스트가 게임 상태를 바꿔 가끔 실패했다)
		check(helper, zombie.getHealth() == before, "no damage before landing");
		helper.runAfterDelay(6, () -> player.setOnGround(true));
		helper.runAfterDelay(9, () -> {
			check(helper, zombie.getHealth() < before, "shockwave damaged zombie on landing");
			helper.succeed();
		});
	}

	@GameTest
	public void activeOffersContinuePastSlots(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		give(player, "dash");
		give(player, "shockwave");
		give(player, "berserk");
		check(helper, AugmentService.ownedActiveCount(server, AugmentService.data(player)) == 3, "three actives owned");
		// 액티브 수 제한이 없으므로 슬롯이 다 차도 액티브 증강이 후보에 나올 수 있다
		boolean offered = false;
		// 제시된 증강은 다시 안 나오므로 후보가 바닥날 때까지 돌리면 모든 증강이 한 번씩 나온다
		for (int round = 0; round < 200 && !offered; round++) {
			player.setAttached(ModAttachments.PLAYER_AUGMENTS, AugmentService.data(player).withTokens(1));
			AugmentService.Result result = AugmentService.open(player);
			if (result == AugmentService.Result.NO_CANDIDATES) {
				break;
			}
			for (var slot : AugmentService.data(player).offer().orElseThrow().slots()) {
				offered |= com.mayhem.augment.AugmentRegistry.get(server, slot.augment())
						.map(com.mayhem.augment.AugmentDefinition::isActive).orElse(false);
			}
			AugmentService.forfeit(player);
		}
		check(helper, offered, "active augments still offered with full slots");
		helper.succeed();
	}

	@GameTest
	public void activeLoadoutStashAndSwap(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		running(server);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		AugmentService.resetIfNewGame(player);
		SkillService.resetCooldowns(player);
		for (String id : new String[] {"dash", "shockwave", "berserk", "teleport"}) {
			give(player, id);
		}
		var dash = Mayhem.id("dash");
		var berserk = Mayhem.id("berserk");
		var teleport = Mayhem.id("teleport");
		var slots = ActiveLoadout.slots(player);
		check(helper, slots[0].equals(dash) && slots[2].equals(berserk), "first three in acquisition order");
		check(helper, ActiveLoadout.storage(player).equals(java.util.List.of(teleport)), "fourth goes to stash");
		// 보관함 → 슬롯 2: 광폭화는 보관함으로
		check(helper, ActiveLoadout.move(player, teleport, 2) == ActiveLoadout.Result.OK, "equip from stash");
		check(helper, ActiveLoadout.slots(player)[2].equals(teleport) && ActiveLoadout.storage(player).contains(berserk), "swapped out");
		// 슬롯 ↔ 슬롯 교환
		check(helper, ActiveLoadout.move(player, teleport, 0) == ActiveLoadout.Result.OK, "slot swap");
		slots = ActiveLoadout.slots(player);
		check(helper, slots[0].equals(teleport) && slots[2].equals(dash), "slots exchanged");
		// 해제 → 빈 칸은 사용 불가, 새 액티브는 빈 칸으로
		check(helper, ActiveLoadout.move(player, dash, -1) == ActiveLoadout.Result.OK, "unequip");
		check(helper, ActiveLoadout.slots(player)[2] == null, "slot emptied");
		check(helper, SkillService.useActive(player, 2) == SkillService.Result.NO_SLOT, "empty slot unusable");
		give(player, "shadow_step");
		check(helper, Mayhem.id("shadow_step").equals(ActiveLoadout.slots(player)[2]), "new active fills empty slot");
		// 쿨다운 중인 스킬은(밀려나는 것 포함) 교체 불가
		var shockwave = Mayhem.id("shockwave");
		check(helper, SkillService.useActive(player, 1) == SkillService.Result.OK, "shockwave used");
		check(helper, SkillService.onCooldown(player, shockwave), "shockwave cooling");
		check(helper, ActiveLoadout.move(player, dash, 1) == ActiveLoadout.Result.COOLDOWN, "displacing cooling skill refused");
		check(helper, ActiveLoadout.move(player, shockwave, -1) == ActiveLoadout.Result.COOLDOWN, "cooling skill stays");
		check(helper, ActiveLoadout.move(player, dash, 0) == ActiveLoadout.Result.OK, "other slots still swap");
		SkillService.resetCooldowns(player);
		// 전투 중 교체 불가(mock 플레이어는 무적이라 피해 대신 전투 기록을 직접 남긴다)
		com.mayhem.augment.CombatTracker.mark(player);
		check(helper, ActiveLoadout.move(player, berserk, 0) == ActiveLoadout.Result.IN_COMBAT, "combat lock");
		com.mayhem.augment.CombatTracker.clear(player);
		check(helper, ActiveLoadout.move(player, berserk, 0) == ActiveLoadout.Result.OK, "swap after combat");
		check(helper, ActiveLoadout.move(player, Mayhem.id("not_owned"), 0) == ActiveLoadout.Result.NOT_OWNED, "not owned");
		AugmentService.clear(player);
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
