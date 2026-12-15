package com.mayhem.test;

import com.mayhem.augment.AugmentDefinition;
import com.mayhem.augment.AugmentRegistry;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.XpRules;
import com.mayhem.game.BattleRoyale;
import com.mayhem.game.BattleRoyaleRun;
import com.mayhem.game.BattleRoyaleSettings;
import com.mayhem.game.BattleRoyaleTestAccess;
import com.mayhem.game.GamePhase;
import com.mayhem.game.GameState;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.border.WorldBorder;

/**
 * 배틀로얄: 목숨·탈락·승자, 평화 시간, 자기장 축소·복원, 포탈 금지, 전용 증강.
 * 자기장은 다른 테스트에 영향이 없도록 아주 크게(10000 → 9000) 잡고, 끝나면 대기실 복귀로 원래 월드보더를 복원한다.
 * 분산 이동은 먼 청크를 동기 로드하므로 테스트에서는 생략하고, 위치 선택만 구조물 안에서 검증한다.
 */
public class BattleRoyaleGameTests {
	@GameTest
	public void rosterVisibilityInBattleRoyale(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = GameState.get(server);
		state.reset();
		ServerPlayer viewer = helper.makeMockServerPlayerInLevel();
		ServerPlayer other = helper.makeMockServerPlayerInLevel();
		check(helper, com.mayhem.network.AugmentNetworking.visibility(server, viewer, other) == com.mayhem.game.RosterVisibility.FULL,
				"lobby is fully visible");

		state.setBattleRoyale(true);
		state.setBattleRoyaleSettings(settings(30, 0).withRosterVisibility(com.mayhem.game.RosterVisibility.NAMES));
		state.start();
		BattleRoyaleTestAccess.start(server, List.of(viewer, other));
		check(helper, com.mayhem.network.AugmentNetworking.visibility(server, viewer, viewer) == com.mayhem.game.RosterVisibility.FULL,
				"self always full");
		check(helper, com.mayhem.network.AugmentNetworking.visibility(server, viewer, other) == com.mayhem.game.RosterVisibility.NAMES,
				"others: names only");
		other.setAttached(com.mayhem.augment.ModAttachments.PLAYER_AUGMENTS, com.mayhem.augment.AugmentService.data(other)
				.withAddedStack(com.mayhem.Mayhem.id("blood_rage")).withAddedStack(com.mayhem.Mayhem.id("long_reach"))
				.withAddedStack(com.mayhem.Mayhem.id("long_reach")));
		var names = com.mayhem.network.AugmentNetworking.rosterEntry(server, other, com.mayhem.game.RosterVisibility.NAMES);
		check(helper, names.owned().size() == 2 && names.owned().stream().allMatch(o -> o.stacks() == 1)
				&& names.synergies().isEmpty() && names.xp().level() == 0, "names view strips details, got " + names);
		var hidden = com.mayhem.network.AugmentNetworking.rosterEntry(server, other, com.mayhem.game.RosterVisibility.HIDDEN);
		check(helper, hidden.owned().isEmpty() && hidden.synergies().isEmpty(), "hidden view is empty");

		// 저장 데이터 호환: 필드가 없던 이전 설정은 기본값(이름만)으로 읽는다
		var json = com.google.gson.JsonParser.parseString("{\"lives\": 3}");
		var parsed = com.mayhem.game.BattleRoyaleSettings.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json)
				.getOrThrow();
		check(helper, parsed.lives() == 3 && parsed.rosterVisibility() == com.mayhem.game.RosterVisibility.NAMES,
				"old settings default to names");

		finish(server);
		helper.succeed();
	}

	private static BattleRoyaleSettings settings(int peaceSeconds, int waitSeconds) {
		return new BattleRoyaleSettings(2, 10_000, 9_000, 2, waitSeconds, 60, peaceSeconds, 0.5F, 40, 10, 5, true);
	}

	@GameTest
	public void livesEliminationAndWinner(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer a = helper.makeMockServerPlayerInLevel();
		ServerPlayer b = helper.makeMockServerPlayerInLevel();
		GameState state = begin(server, settings(0, 600), List.of(a, b));
		state.setXpRules(XpRules.DEFAULT);
		check(helper, state.battleRoyaleRun().livesOf(b.getStringUUID()) == 2, "participants get lives");

		// 1번째 사망 → 목숨 1, 처치 경험치. mock 플레이어는 크리에이티브(무적)라 사망 이벤트를 직접 호출한다.
		ServerLivingEntityEvents.AFTER_DEATH.invoker().afterDeath(b, a.damageSources().playerAttack(a));
		check(helper, state.battleRoyaleRun().livesOf(b.getStringUUID()) == 1, "death costs a life, lives "
				+ state.battleRoyaleRun().livesOf(b.getStringUUID()));
		check(helper, AugmentService.data(a).xp() == 40 + XpRules.DEFAULT.advancement(), "killer gets kill xp + first blood advancement, xp " + AugmentService.data(a).xp());
		check(helper, state.phase() == GamePhase.RUNNING, "game continues while two are alive");

		// 2번째 사망 → 탈락, 최후 1인 승리
		ServerLivingEntityEvents.AFTER_DEATH.invoker().afterDeath(b, a.damageSources().playerAttack(a));
		check(helper, state.battleRoyaleRun().aliveCount() == 1, "eliminated at zero lives");
		check(helper, state.phase() == GamePhase.ENDED, "last one standing ends the game");
		check(helper, !state.isPlaying(), "battle royale stops playing after the win");
		check(helper, state.winners().equals(List.of(a.getPlainTextName())), "winner recorded " + state.winners());
		finish(server);
		helper.succeed();
	}

	@GameTest
	public void peaceTimeBlocksPvp(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer a = helper.makeMockServerPlayerInLevel();
		ServerPlayer b = helper.makeMockServerPlayerInLevel();
		GameState state = begin(server, settings(60, 600), List.of(a, b));
		var attack = a.damageSources().playerAttack(a);
		check(helper, !ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(b, attack, 5F), "pvp blocked in peace");
		state.setElapsedTicks(60 * 20);
		check(helper, ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(b, attack, 5F), "pvp after peace");
		finish(server);
		helper.succeed();
	}

	@GameTest
	public void borderShrinksAndRestores(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		WorldBorder border = server.overworld().getWorldBorder();
		double originalSize = border.getSize();
		ServerPlayer a = helper.makeMockServerPlayerInLevel();
		GameState state = begin(server, settings(0, 10), List.of(a));
		check(helper, border.getSize() == 10_000, "border set to start size " + border.getSize());

		BattleRoyaleTestAccess.tickBorder(server);
		check(helper, state.battleRoyaleRun().shrinksStarted() == 0, "no shrink during wait");
		state.setElapsedTicks(10 * 20);
		BattleRoyaleTestAccess.tickBorder(server);
		check(helper, state.battleRoyaleRun().shrinksStarted() == 1, "first shrink started");
		check(helper, border.getLerpTarget() == 9_500, "shrinks to stage size " + border.getLerpTarget());
		// 2026-12-14: 바닐라 경계 피해는 끄고 BrBorder가 (밖 거리 / 5) × 피해 × 단계로 준다
		check(helper, border.getDamagePerBlock() == 0, "vanilla border damage off");
		state.setElapsedTicks(70 * 20 + 10 * 20);
		BattleRoyaleTestAccess.tickBorder(server);
		check(helper, border.getLerpTarget() == 9_000, "second stage");
		BattleRoyaleTestAccess.tickBorder(server);
		check(helper, state.battleRoyaleRun().shrinksStarted() == 2, "no stage beyond phases");

		finish(server);
		check(helper, border.getSize() == originalSize, "border restored on reset " + border.getSize());
		check(helper, state.battleRoyaleRun().equals(BattleRoyaleRun.EMPTY), "run cleared");
		helper.succeed();
	}

	@GameTest
	public void debugSkipShrinkAndPeace(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer a = helper.makeMockServerPlayerInLevel();
		GameState state = begin(server, settings(60, 600), List.of(a));
		check(helper, BattleRoyale.endPeace(server) == BattleRoyale.SkipResult.OK
				&& state.elapsedTicks() >= 60 * 20, "peace ended");
		check(helper, BattleRoyale.skipToNextShrink(server) == BattleRoyale.SkipResult.OK
				&& state.battleRoyaleRun().shrinksStarted() == 1, "first shrink started immediately");
		check(helper, BattleRoyale.skipToNextShrink(server) == BattleRoyale.SkipResult.OK
				&& state.battleRoyaleRun().shrinksStarted() == 2, "second shrink started");
		check(helper, BattleRoyale.skipToNextShrink(server) == BattleRoyale.SkipResult.NO_MORE, "no stage beyond phases");
		finish(server);
		helper.succeed();
	}

	@GameTest
	public void portalsBlockedAndSpectatorAfterElimination(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer a = helper.makeMockServerPlayerInLevel();
		ServerPlayer b = helper.makeMockServerPlayerInLevel();
		ServerPlayer c = helper.makeMockServerPlayerInLevel();
		GameState state = begin(server, settings(0, 600), List.of(a, b, c));
		check(helper, BattleRoyale.blocksDimensionTravel(server) && !a.canUsePortal(false), "portal blocked");

		state.setBattleRoyaleRun(state.battleRoyaleRun().withLives(c.getStringUUID(), 0));
		net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.invoker().afterRespawn(c, c, false);
		check(helper, c.gameMode.getGameModeForPlayer() == GameType.SPECTATOR, "eliminated player respawns as spectator");
		check(helper, state.phase() == GamePhase.RUNNING, "two still alive");
		finish(server);
		helper.succeed();
	}

	@GameTest
	public void scatterPicksDrySpacedSurface(GameTestHelper helper) {
		// 테스트 구조물(이미 로드된 청크) 안에서만 고른다. 바닥 y=1 위 공기 → 지표 y=2
		BlockPos center = helper.absolutePos(new BlockPos(2, 1, 2));
		BlockPos first = BattleRoyaleTestAccess.randomSurface(helper.getLevel(), center.getX() + 0.5, center.getZ() + 0.5,
				1.5, List.of(), 0);
		check(helper, Math.abs(first.getX() - center.getX()) <= 2 && Math.abs(first.getZ() - center.getZ()) <= 2,
				"position stays in radius " + first + " vs " + center);
		check(helper, helper.getLevel().getBlockState(first).isAir() && !helper.getLevel().getBlockState(first.below()).isAir(),
				"position is on the surface " + first);
		helper.succeed();
	}

	@GameTest
	public void exclusiveAugmentMode(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		AugmentDefinition bloodlust = AugmentRegistry.lookup(server)
				.get(net.minecraft.resources.ResourceKey.create(AugmentRegistry.KEY, com.mayhem.Mayhem.id("blood_rage")))
				.orElseThrow().value();
		check(helper, bloodlust.mode() == AugmentDefinition.Mode.BATTLE_ROYALE, "bloodlust is battle royale only");
		check(helper, bloodlust.mode().allows(true) && !bloodlust.mode().allows(false), "mode filter");
		check(helper, AugmentDefinition.Mode.ANY.allows(false) && AugmentDefinition.Mode.ANY.allows(true), "any mode");
		helper.succeed();
	}

	private static GameState begin(MinecraftServer server, BattleRoyaleSettings settings, List<ServerPlayer> players) {
		GameState state = GameState.get(server);
		state.reset();
		state.setBattleRoyale(true);
		state.setBattleRoyaleSettings(settings);
		state.start();
		BattleRoyaleTestAccess.start(server, players);
		return state;
	}

	/** 대기실 복귀(월드보더 복원) + 기본 설정으로 되돌린다. */
	private static void finish(MinecraftServer server) {
		GameState state = GameState.get(server);
		state.reset();
		BattleRoyale.onReset(server);
		state.setBattleRoyale(false);
		state.setBattleRoyaleSettings(BattleRoyaleSettings.DEFAULT);
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
