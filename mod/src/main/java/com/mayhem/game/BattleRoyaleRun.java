package com.mayhem.game;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 진행 중인 배틀로얄 1판의 상태(GameState "br_run"). 시작 시 새로 만든다.
 *
 * @param lives          참가자 UUID → 남은 목숨(0이면 탈락)
 * @param shrinksStarted 시작된 자기장 축소 수
 * @param backup         시작 전 월드보더(대기실 복귀 시 복원)
 */
public record BattleRoyaleRun(Map<String, Integer> lives, Map<String, String> names, int shrinksStarted, double centerX,
		double centerZ, Optional<BorderBackup> backup) {
	public static final BattleRoyaleRun EMPTY = new BattleRoyaleRun(Map.of(), Map.of(), 0, 0, 0, Optional.empty());

	public static final Codec<BattleRoyaleRun> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("lives", Map.of()).forGetter(BattleRoyaleRun::lives),
			Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("names", Map.of()).forGetter(BattleRoyaleRun::names),
			Codec.INT.optionalFieldOf("shrinks_started", 0).forGetter(BattleRoyaleRun::shrinksStarted),
			Codec.DOUBLE.optionalFieldOf("center_x", 0D).forGetter(BattleRoyaleRun::centerX),
			Codec.DOUBLE.optionalFieldOf("center_z", 0D).forGetter(BattleRoyaleRun::centerZ),
			BorderBackup.CODEC.optionalFieldOf("backup").forGetter(BattleRoyaleRun::backup)
	).apply(instance, BattleRoyaleRun::new));

	public BattleRoyaleRun {
		lives = Map.copyOf(lives);
		names = Map.copyOf(names);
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
		return new BattleRoyaleRun(copy, names, shrinksStarted, centerX, centerZ, backup);
	}

	public BattleRoyaleRun withShrinksStarted(int value) {
		return new BattleRoyaleRun(lives, names, value, centerX, centerZ, backup);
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
