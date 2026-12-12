package com.mayhem.test;

import com.mayhem.augment.AugmentService;
import com.mayhem.augment.XpRules;
import com.mayhem.game.ClearCondition;
import com.mayhem.game.ClearService;
import com.mayhem.game.ClearSettings;
import com.mayhem.game.GamePhase;
import com.mayhem.game.GameState;
import java.util.List;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 클리어 조건: 협동 공동 진행도, 개인전 승자 판정, 보유 조건 유지, PVP 차단, 설정 검증. GameState는 끝나면 기본값으로 되돌린다. */
public class ClearGameTests {
	private static final ClearCondition KILL_ZOMBIE_2 =
			new ClearCondition(ClearCondition.Type.KILL_ENTITY, Identifier.withDefaultNamespace("zombie"), 2);
	private static final ClearCondition DIAMOND_3 =
			new ClearCondition(ClearCondition.Type.COLLECT_ITEM, Identifier.withDefaultNamespace("diamond"), 3);
	private static final ClearCondition LEVEL_1 =
			new ClearCondition(ClearCondition.Type.AUGMENT_LEVEL, Identifier.withDefaultNamespace("air"), 1);

	@GameTest(maxTicks = 40)
	public void coopSharedProgressClears(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = begin(server, new ClearSettings(ClearSettings.Mode.COOP, true, false,
				List.of(KILL_ZOMBIE_2, DIAMOND_3)));
		ServerPlayer a = helper.makeMockServerPlayerInLevel();
		ServerPlayer b = helper.makeMockServerPlayerInLevel();

		killZombie(helper, a, 1);
		killZombie(helper, b, 2);
		check(helper, state.clearProgress(ClearService.COOP_KEY).equals(List.of(2, 0)), "kills from both players add up");
		check(helper, state.phase() == GamePhase.RUNNING, "not cleared yet");

		// 보유 조건: 접속자 합계 2 + 1 = 3
		a.getInventory().add(new ItemStack(Items.DIAMOND, 2));
		b.getInventory().add(new ItemStack(Items.DIAMOND, 1));
		ClearService.checkStateConditions(server, List.of(a, b));
		check(helper, state.phase() == GamePhase.ENDED, "co-op clear ends the game, progress "
				+ state.clearProgress(ClearService.COOP_KEY));
		// 야생 뒤풀이: 대기실로 돌아가기 전까지 증강 경험치·선택이 계속 동작한다
		check(helper, state.isPlaying(), "wild mode keeps playing after the clear");
		int xpBefore = com.mayhem.augment.AugmentService.data(a).xp();
		com.mayhem.augment.AugmentService.addXp(a, 5);
		check(helper, com.mayhem.augment.AugmentService.data(a).xp() == xpBefore + 5, "augment xp after the clear");
		com.mayhem.augment.AugmentService.grantTokens(a, 1);
		check(helper, com.mayhem.augment.AugmentService.open(a) == com.mayhem.augment.AugmentService.Result.OK,
				"augment offer opens after the clear");
		long elapsed = state.elapsedTicks();
		state.tickRunning();
		check(helper, state.elapsedTicks() == elapsed + 1, "monster time keeps running after the clear");
		finish(state);
		helper.succeed();
	}

	@GameTest
	public void collectProgressNeverDecreases(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = begin(server, new ClearSettings(ClearSettings.Mode.COOP, true, false, List.of(DIAMOND_3)));
		ServerPlayer a = helper.makeMockServerPlayerInLevel();
		a.getInventory().add(new ItemStack(Items.DIAMOND, 2));
		ClearService.checkStateConditions(server, List.of(a));
		a.getInventory().clearContent();
		ClearService.checkStateConditions(server, List.of(a));
		check(helper, state.clearProgress(ClearService.COOP_KEY).equals(List.of(2)), "collected count is kept");
		finish(state);
		helper.succeed();
	}

	@GameTest
	public void soloRaceRecordsWinners(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = begin(server, new ClearSettings(ClearSettings.Mode.SOLO, false, false, List.of(LEVEL_1)));
		state.setXpRules(XpRules.DEFAULT);
		ServerPlayer a = helper.makeMockServerPlayerInLevel();
		ServerPlayer b = helper.makeMockServerPlayerInLevel();

		AugmentService.addXp(a, 50);
		ClearService.checkStateConditions(server, List.of(a, b));
		check(helper, state.winners().equals(List.of(a.getPlainTextName())), "first finisher recorded");
		check(helper, state.phase() == GamePhase.RUNNING, "game continues when end-on-first is off");
		check(helper, state.clearProgress(b.getStringUUID()).equals(List.of(0)), "solo progress is per player");

		// 1등 시 종료(기본값)
		state.reset();
		state.setClearSettings(new ClearSettings(ClearSettings.Mode.SOLO, true, false, List.of(LEVEL_1)));
		state.start();
		AugmentService.addXp(b, 1000);
		ClearService.checkStateConditions(server, List.of(a, b));
		check(helper, state.phase() == GamePhase.ENDED && state.winners().size() == 1, "first winner ends the game");
		finish(state);
		helper.succeed();
	}

	@GameTest
	public void resultStatsAndPayload(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = begin(server, new ClearSettings(ClearSettings.Mode.SOLO, true, false, List.of(LEVEL_1)));
		ServerPlayer a = helper.makeMockServerPlayerInLevel();
		net.minecraft.world.entity.monster.zombie.Zombie zombie = helper.spawn(
				net.minecraft.world.entity.EntityTypes.ZOMBIE, new net.minecraft.core.BlockPos(1, 2, 1));
		zombie.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(a), 1000F);
		check(helper, !zombie.isAlive(), "zombie killed");
		com.mayhem.game.GameResults.record(a, com.mayhem.game.PlayerStats::addDeath);
		var stats = state.stats().get(a.getStringUUID());
		check(helper, stats != null && stats.mobKills() == 1 && stats.deaths() == 1, "kill and death recorded: " + stats);

		state.addWinner(a.getPlainTextName());
		var payload = com.mayhem.game.GameResults.build(server, net.minecraft.network.chat.Component.literal("done"));
		// 결과에는 통계가 있는 플레이어가 포함되고(목 플레이어는 접속 목록에 없음) 승자 표시가 붙는다
		check(helper, payload.players().stream().anyMatch(e -> e.name().equals(a.getPlainTextName()) && e.winner()
				&& e.mobKills() == 1 && e.deaths() == 1), "result entry for winner");

		// 종료 후에는 쌓이지 않고, 새 게임 시작 시 초기화
		state.end();
		com.mayhem.game.GameResults.record(a, com.mayhem.game.PlayerStats::addDeath);
		check(helper, state.stats().get(a.getStringUUID()).deaths() == 1, "no stats after end");
		state.reset();
		state.start();
		check(helper, state.stats().isEmpty(), "stats cleared on start");
		finish(state);
		helper.succeed();
	}

	@GameTest
	public void pvpBlockedUnlessEnabled(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		GameState state = begin(server, ClearSettings.DEFAULT);
		ServerPlayer a = helper.makeMockServerPlayerInLevel();
		ServerPlayer b = helper.makeMockServerPlayerInLevel();
		var attack = a.damageSources().playerAttack(a);
		check(helper, !ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(b, attack, 5F), "pvp blocked by default");

		state.reset();
		state.setClearSettings(new ClearSettings(ClearSettings.Mode.COOP, true, true, List.of()));
		state.start();
		check(helper, ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(b, attack, 5F), "pvp allowed when on");
		finish(state);
		helper.succeed();
	}

	@GameTest
	public void settingsValidation(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		check(helper, new ClearSettings(ClearSettings.Mode.COOP, true, false, List.of(KILL_ZOMBIE_2, DIAMOND_3, LEVEL_1,
				new ClearCondition(ClearCondition.Type.ADVANCEMENT, Identifier.withDefaultNamespace("story/enter_the_nether"),
						1))).isValid(server), "valid conditions accepted");
		check(helper, !one(ClearCondition.Type.KILL_ENTITY, "not_a_mob").isValid(server), "unknown entity rejected");
		check(helper, !one(ClearCondition.Type.COLLECT_ITEM, "air").isValid(server), "air rejected");
		check(helper, !one(ClearCondition.Type.ADVANCEMENT, "story/nope").isValid(server), "unknown advancement rejected");
		helper.succeed();
	}

	private static ClearSettings one(ClearCondition.Type type, String path) {
		return new ClearSettings(ClearSettings.Mode.COOP, true, false,
				List.of(new ClearCondition(type, Identifier.withDefaultNamespace(path), 1)));
	}

	private static GameState begin(MinecraftServer server, ClearSettings settings) {
		GameState state = GameState.get(server);
		state.reset();
		if (state.battleRoyale()) {
			state.setBattleRoyale(false);
		}
		state.setClearSettings(settings);
		state.start();
		return state;
	}

	/** 다른 테스트에 영향이 없도록 대기실 + 기본 클리어 설정으로 되돌린다. */
	private static void finish(GameState state) {
		state.reset();
		state.setClearSettings(ClearSettings.DEFAULT);
	}

	private static void killZombie(GameTestHelper helper, ServerPlayer killer, int x) {
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(x, 2, 2));
		zombie.hurtServer(helper.getLevel(), killer.damageSources().playerAttack(killer), 1000F);
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		if (!condition) {
			helper.fail(message);
		}
	}
}
