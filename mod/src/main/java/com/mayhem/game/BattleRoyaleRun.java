package com.mayhem.game;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 진행 중인 배틀로얄 1판의 상태(GameState "br_run"). 시작 시 새로 만든다.
 *
 * @param lives          참가자 UUID → 남은 목숨(0이면 탈락)
 * @param shrinksStarted 시작된 자기장 축소 수
 * @param backup         시작 전 월드보더(대기실 복귀 시 복원)
 * @param firstBlood     이번 판의 첫 플레이어 처치가 나왔는지(발전과제 퍼스트 블러드)
 * @param forfeited      접속 끊김으로 탈락해 인벤토리를 상자로 옮긴 참가자(다시 들어오면 인벤토리를 비운다)
 */
public record BattleRoyaleRun(Map<String, Integer> lives, Map<String, String> names, int shrinksStarted, double centerX,
		double centerZ, Optional<BorderBackup> backup, Map<String, Integer> teams, boolean firstBlood,
		Set<String> forfeited) {
	public static final BattleRoyaleRun EMPTY = new BattleRoyaleRun(Map.of(), Map.of(), 0, 0, 0, Optional.empty(), Map.of());

	public static final Codec<BattleRoyaleRun> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("lives", Map.of()).forGetter(BattleRoyaleRun::lives),
			Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("names", Map.of()).forGetter(BattleRoyaleRun::names),
			Codec.INT.optionalFieldOf("shrinks_started", 0).forGetter(BattleRoyaleRun::shrinksStarted),
			Codec.DOUBLE.optionalFieldOf("center_x", 0D).forGetter(BattleRoyaleRun::centerX),
			Codec.DOUBLE.optionalFieldOf("center_z", 0D).forGetter(BattleRoyaleRun::centerZ),
			BorderBackup.CODEC.optionalFieldOf("backup").forGetter(BattleRoyaleRun::backup),
			// 2026-12-14: 팀 배틀로얄(참가자 UUID → 팀 번호, 없으면 개인전)
			Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("teams", Map.of()).forGetter(BattleRoyaleRun::teams),
			Codec.BOOL.optionalFieldOf("first_blood", false).forGetter(BattleRoyaleRun::firstBlood),
			Codec.STRING.listOf().<Set<String>>xmap(Set::copyOf, List::copyOf).optionalFieldOf("forfeited", Set.of())
					.forGetter(BattleRoyaleRun::forfeited)
	).apply(instance, BattleRoyaleRun::new));

	public BattleRoyaleRun {
		lives = Map.copyOf(lives);
		names = Map.copyOf(names);
		teams = Map.copyOf(teams);
		forfeited = Set.copyOf(forfeited);
	}

	public BattleRoyaleRun(Map<String, Integer> lives, Map<String, String> names, int shrinksStarted, double centerX,
			double centerZ, Optional<BorderBackup> backup, Map<String, Integer> teams) {
		this(lives, names, shrinksStarted, centerX, centerZ, backup, teams, false, Set.of());
	}

	/** 팀 번호(개인전이면 참가자마다 다른 음수). */
	public int teamOf(String uuid) {
		Integer team = teams.get(uuid);
		return team != null ? team : -1 - Math.abs(uuid.hashCode() % 1_000_000);
	}

	public boolean teamGame() {
		return !teams.isEmpty();
	}

	public boolean sameTeam(String a, String b) {
		return teamGame() && teams.containsKey(a) && teams.containsKey(b) && teams.get(a).equals(teams.get(b));
	}

	/** 생존자가 남은 팀 수(개인전이면 생존자 수). */
	public long aliveTeams() {
		if (!teamGame()) {
			return aliveCount();
		}
		return lives.entrySet().stream().filter(e -> e.getValue() > 0).map(e -> teams.getOrDefault(e.getKey(), -1))
				.distinct().count();
	}

	public int livesOf(String uuid) {
		return lives.getOrDefault(uuid, 0);
	}

	public boolean participant(String uuid) {
		return lives.containsKey(uuid);
	}

	public long aliveCount() {
		return lives.values().stream().filter(v -> v > 0).count();
	}

	public BattleRoyaleRun withLives(String uuid, int value) {
		Map<String, Integer> copy = new HashMap<>(lives);
		copy.put(uuid, value);
		return new BattleRoyaleRun(copy, names, shrinksStarted, centerX, centerZ, backup, teams, firstBlood, forfeited);
	}

	public BattleRoyaleRun withShrinksStarted(int value) {
		return new BattleRoyaleRun(lives, names, value, centerX, centerZ, backup, teams, firstBlood, forfeited);
	}

	public BattleRoyaleRun withFirstBlood() {
		return new BattleRoyaleRun(lives, names, shrinksStarted, centerX, centerZ, backup, teams, true, forfeited);
	}

	public BattleRoyaleRun withForfeited(String uuid, boolean value) {
		Set<String> copy = new HashSet<>(forfeited);
		if (value) {
			copy.add(uuid);
		} else {
			copy.remove(uuid);
		}
		return new BattleRoyaleRun(lives, names, shrinksStarted, centerX, centerZ, backup, teams, firstBlood, copy);
	}

	public record BorderBackup(double size, double centerX, double centerZ, double damagePerBlock) {
		public static final Codec<BorderBackup> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.DOUBLE.fieldOf("size").forGetter(BorderBackup::size),
				Codec.DOUBLE.fieldOf("center_x").forGetter(BorderBackup::centerX),
				Codec.DOUBLE.fieldOf("center_z").forGetter(BorderBackup::centerZ),
				Codec.DOUBLE.fieldOf("damage_per_block").forGetter(BorderBackup::damagePerBlock)
		).apply(instance, BorderBackup::new));
	}
}
