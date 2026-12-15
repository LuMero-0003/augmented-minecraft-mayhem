package com.mayhem.test;

import com.mayhem.game.BattleRoyale;
import com.mayhem.game.BattleRoyaleSettings;
import com.mayhem.game.BattleRoyaleTestAccess;
import com.mayhem.game.BrBorder;
import com.mayhem.game.BrOptions;
import com.mayhem.game.BrTeams;
import com.mayhem.game.GameState;
import com.mayhem.game.MatchSettings;
import com.mayhem.game.OpenBorder;
import com.mayhem.game.Presets;
import com.mayhem.game.StartEffects;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.border.WorldBorder;

/** 배틀로얄 개편(2026-12-14): 자기장 피해 식·열린 경계, 팀, 평화 시간 사망, 시작 효과 개수, 내장 프리셋, 사용한 구역. */
public class BrOverhaulGameTests {
	@GameTest
	public void borderDamageScalesWithDistance(GameTestHelper helper) {
		// 0.2 피해/블록 × 50칸 밖 / 5 = 초당 2
		check(helper, Math.abs(BrBorder.damageAt(50, 0.2F, 1) - 2F) < 1e-4, "50 blocks at 0.2 = 2");
		check(helper, Math.abs(BrBorder.damageAt(50, 0.2F, 3) - 6F) < 1e-4, "stage multiplier applies");
		check(helper, BrBorder.damageAt(0, 0.2F, 1) == 0F, "no damage on the line");
		helper.succeed();
	}

	@GameTest
	public void openBorderAllowsOutside(GameTestHelper helper) {
		WorldBorder border = new WorldBorder();
		border.setSize(10);
		check(helper, !border.isWithinBounds(100.0, 100.0), "closed border blocks far positions");
		OpenBorder.setOpen(border, true);
		check(helper, border.isWithinBounds(100.0, 100.0), "open border allows far positions");
		OpenBorder.setOpen(border, false);
		check(helper, !border.isWithinBounds(100.0, 100.0), "closing restores the limit");
		helper.succeed();
	}

	@GameTest
	public void teamsSplitEvenly(GameTestHelper helper) {
		List<ServerPlayer> players = List.of(helper.makeMockServerPlayerInLevel(), helper.makeMockServerPlayerInLevel(),
				helper.makeMockServerPlayerInLevel(), helper.makeMockServerPlayerInLevel());
		Map<String, Integer> teams = BrTeams.assign(players, 2, RandomSource.create(7));
		check(helper, teams.size() == 4, "everyone has a team " + teams);
		check(helper, new HashSet<>(teams.values()).size() == 2, "two teams of two " + teams);
		for (int team : new HashSet<>(teams.values())) {
			check(helper, teams.values().stream().filter(t -> t == team).count() == 2, "team sizes equal " + teams);
		}
		check(helper, BrTeams.assign(players, 1, RandomSource.create(7)).isEmpty(), "solo means no teams");
		helper.succeed();
	}

	@GameTest
	public void teammatesCannotHurtEachOther(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		List<ServerPlayer> players = List.of(helper.makeMockServerPlayerInLevel(), helper.makeMockServerPlayerInLevel(),
				helper.makeMockServerPlayerInLevel(), helper.makeMockServerPlayerInLevel());
		BattleRoyaleSettings base = settings(0);
		GameState state = begin(server, base.withOptions(new BrOptions(10, false, false, false, 0, 0, 2, 60, true)),
				players);
		ServerPlayer a = players.get(0);
		ServerPlayer b = players.stream().skip(1)
				.filter(p -> state.battleRoyaleRun().sameTeam(a.getStringUUID(), p.getStringUUID())).findFirst().orElse(null);
		check(helper, b != null, "four players, team size 2: a has a teammate");
		ServerPlayer enemy = players.stream().filter(p -> p != a && p != b).findFirst().orElseThrow();
		check(helper, BattleRoyale.pvpAllowed(state) && ServerLivingEntityEvents.ALLOW_DAMAGE.invoker()
				.allowDamage(enemy, a.damageSources().playerAttack(a), 5F), "enemies can be hurt");
		check(helper, !ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(b, a.damageSources().playerAttack(a), 5F),
				"no friendly fire");
		finish(server);
		helper.succeed();
	}

	@GameTest
	public void peaceDeathKeepsLife(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer a = helper.makeMockServerPlayerInLevel();
		ServerPlayer b = helper.makeMockServerPlayerInLevel();
		GameState state = begin(server, settings(60), List.of(a, b));
		ServerLivingEntityEvents.AFTER_DEATH.invoker().afterDeath(b, b.damageSources().fall());
		check(helper, state.battleRoyaleRun().livesOf(b.getStringUUID()) == 2, "peace death keeps the life");
		state.setElapsedTicks(60 * 20);
		ServerLivingEntityEvents.AFTER_DEATH.invoker().afterDeath(b, b.damageSources().fall());
		check(helper, state.battleRoyaleRun().livesOf(b.getStringUUID()) == 1, "after peace a death costs a life");
		finish(server);
		helper.succeed();
	}

	@GameTest
	public void startEffectCountPicksDistinct(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		StartEffects.Mode before = StartEffects.data(server).mode();
		StartEffects.setMode(server, StartEffects.Mode.RANDOM);
		StartEffects.setCount(server, 3);
		var chosen = BattleRoyaleTestAccess.chooseStartEffects(server);
		check(helper, chosen.size() == 3 && new HashSet<>(chosen).size() == 3, "three distinct effects " + chosen);
		StartEffects.setCount(server, 1);
		check(helper, BattleRoyaleTestAccess.chooseStartEffects(server).size() == 1, "back to one");
		StartEffects.setMode(server, before);
		helper.succeed();
	}

	/** 다이아 축제와 금 축제는 같은 게임에 같이 걸리지 않는다 */
	@GameTest
	public void startEffectFestivalsNeverTogether(GameTestHelper helper) {
		var diamond = StartEffects.Effect.DIAMOND_FESTIVAL;
		var gold = StartEffects.Effect.GOLD_FESTIVAL;
		var random = net.minecraft.util.RandomSource.create(1);
		boolean sawDiamond = false;
		boolean sawGold = false;
		for (int i = 0; i < 2000; i++) {
			var picked = StartEffects.pick(java.util.List.of(StartEffects.Effect.values()), 3, random);
			check(helper, picked.size() == 3 && new HashSet<>(picked).size() == 3, "three distinct effects " + picked);
			check(helper, !(picked.contains(diamond) && picked.contains(gold)), "both festivals " + picked);
			sawDiamond |= picked.contains(diamond);
			sawGold |= picked.contains(gold);
		}
		check(helper, sawDiamond && sawGold, "each festival still appears");
		check(helper, StartEffects.pick(java.util.List.of(diamond, gold), 3, random).size() == 1, "only one when just the two are on");
		helper.succeed();
	}

	@GameTest
	public void builtInPresetsParse(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		check(helper, Presets.list().subList(0, Presets.BUILT_IN.size()).stream().allMatch(Presets::builtIn),
				"built-ins listed first");
		for (String name : Presets.BUILT_IN) {
			check(helper, Presets.read(server, "@" + name).isPresent(), "preset @" + name + " parses");
		}
		var arena = Presets.read(server, "@arena").orElseThrow();
		check(helper, arena.xpRules().startTokens() == 5, "arena: 5 start augments");
		check(helper, arena.kit().size() == 8 && arena.kit().get(0).is(Items.IRON_HELMET)
				&& arena.kit().stream().anyMatch(s -> s.is(Items.COBBLESTONE) && s.getCount() == 64), "arena kit " + arena.kit());
		var br = arena.battleRoyaleSettings();
		check(helper, br.borderStart() == 100 && br.borderEnd() == 5 && br.phases() == 2 && br.peaceSeconds() == 180,
				"arena border " + br);
		check(helper, Presets.read(server, "@chaos").orElseThrow().startEffectCount().orElse(0) == 3, "chaos: 3 effects");
		check(helper, Presets.read(server, "@nope").isEmpty(), "unknown built-in");
		helper.succeed();
	}

	@GameTest
	public void usedAreasOverlap(GameTestHelper helper) {
		var area = new MatchSettings.Area(0, 0, 100);
		check(helper, area.overlaps(80, 0, 100), "touching squares overlap");
		check(helper, !area.overlaps(120, 0, 100), "far squares do not");
		helper.succeed();
	}

	@GameTest
	public void brKillBonusesApply(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer a = helper.makeMockServerPlayerInLevel();
		ServerPlayer b = helper.makeMockServerPlayerInLevel();
		GameState state = begin(server, settings(0), List.of(a, b));
		// 암시장 상인 +15%p(기본 30% → 45%), 사냥꾼 4단계(배틀로얄) +2
		a.getAttribute(com.mayhem.augment.ModAttributes.BR_STEAL_BONUS).setBaseValue(0.15);
		a.getAttribute(com.mayhem.augment.ModAttributes.BR_KILL_FRAGMENTS).setBaseValue(2);
		com.mayhem.augment.AugmentService.addFragments(b, 100);
		int before = com.mayhem.augment.AugmentService.data(a).fragments();
		ServerLivingEntityEvents.AFTER_DEATH.invoker().afterDeath(b, a.damageSources().playerAttack(a));
		int gained = com.mayhem.augment.AugmentService.data(a).fragments() - before;
		int kill = state.battleRoyaleSettings().fragments().kill();
		check(helper, gained == kill + 45 + 2, "kill + 45 stolen + 2, got " + gained);
		check(helper, com.mayhem.augment.AugmentService.data(b).fragments() == 55, "victim keeps 55");
		a.getAttribute(com.mayhem.augment.ModAttributes.BR_STEAL_BONUS).setBaseValue(0);
		a.getAttribute(com.mayhem.augment.ModAttributes.BR_KILL_FRAGMENTS).setBaseValue(0);
		finish(server);
		helper.succeed();
	}

	@GameTest
	public void brAdvancementsAwarded(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer a = helper.makeMockServerPlayerInLevel();
		ServerPlayer b = helper.makeMockServerPlayerInLevel();
		GameState state = begin(server, settings(0), List.of(a, b));
		ServerLivingEntityEvents.AFTER_DEATH.invoker().afterDeath(b, b.damageSources().fall());
		check(helper, !state.battleRoyaleRun().firstBlood(), "a fall is not first blood");
		finish(server);

		begin(server, settings(0), List.of(a, b));
		ServerLivingEntityEvents.AFTER_DEATH.invoker().afterDeath(b, a.damageSources().playerAttack(a));
		check(helper, done(server, a, com.mayhem.augment.ModAdvancements.FIRST_BLOOD), "first blood");
		ServerLivingEntityEvents.AFTER_DEATH.invoker().afterDeath(a, b.damageSources().playerAttack(b));
		check(helper, !done(server, b, com.mayhem.augment.ModAdvancements.FIRST_BLOOD), "only the first kill counts");
		check(helper, !done(server, a, com.mayhem.augment.ModAdvancements.LAST_STANDING), "not won yet");
		ServerLivingEntityEvents.AFTER_DEATH.invoker().afterDeath(b, a.damageSources().playerAttack(a));
		check(helper, done(server, a, com.mayhem.augment.ModAdvancements.LAST_STANDING), "winner advancement");
		check(helper, !done(server, b, com.mayhem.augment.ModAdvancements.LAST_STANDING), "loser gets nothing");
		finish(server);

		begin(server, settings(0), List.of(a, b));
		var barrel = BattleRoyaleTestAccess.placeSupply(helper.getLevel(), helper.absolutePos(new net.minecraft.core.BlockPos(1, 1, 1)));
		com.mayhem.game.BrRewards.onLootOpened(b, barrel);
		check(helper, done(server, b, com.mayhem.augment.ModAdvancements.FIRST_SUPPLY), "first supply opener");
		com.mayhem.game.BrRewards.onLootOpened(a, barrel);
		check(helper, !done(server, a, com.mayhem.augment.ModAdvancements.FIRST_SUPPLY), "second opener gets nothing");
		finish(server);
		helper.succeed();
	}

	private static boolean done(MinecraftServer server, ServerPlayer player, net.minecraft.resources.Identifier id) {
		return player.getAdvancements().getOrStartProgress(server.getAdvancements().get(id)).isDone();
	}

	@GameTest
	public void teammatesAreClericAllies(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		List<ServerPlayer> players = List.of(helper.makeMockServerPlayerInLevel(), helper.makeMockServerPlayerInLevel(),
				helper.makeMockServerPlayerInLevel(), helper.makeMockServerPlayerInLevel());
		GameState state = begin(server, settings(0).withOptions(new BrOptions(10, false, false, false, 0, 0, 2, 60, true)),
				players);
		ServerPlayer a = players.get(0);
		for (ServerPlayer other : players.subList(1, 4)) {
			boolean team = state.battleRoyaleRun().sameTeam(a.getStringUUID(), other.getStringUUID());
			check(helper, com.mayhem.combat.Cleric.ally(a, other) == team, "ally iff teammate");
		}
		finish(server);
		helper.succeed();
	}

	private static BattleRoyaleSettings settings(int peaceSeconds) {
		return new BattleRoyaleSettings(2, 10_000, 9_000, 2, 600, 60, peaceSeconds, 0.5F, 40, 10, 5, true);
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