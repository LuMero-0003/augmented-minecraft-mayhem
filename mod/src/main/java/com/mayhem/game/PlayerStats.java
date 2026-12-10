package com.mayhem.game;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** 한 판 동안의 플레이어 통계(결과 화면용). GameState `stats`에 플레이어 UUID별로 저장, 시작 시 초기화. */
public record PlayerStats(String name, int mobKills, int playerKills, int deaths) {
	public static final Codec<PlayerStats> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.fieldOf("name").forGetter(PlayerStats::name),
			Codec.INT.optionalFieldOf("mob_kills", 0).forGetter(PlayerStats::mobKills),
			Codec.INT.optionalFieldOf("player_kills", 0).forGetter(PlayerStats::playerKills),
			Codec.INT.optionalFieldOf("deaths", 0).forGetter(PlayerStats::deaths)
	).apply(instance, PlayerStats::new));

	public static PlayerStats empty(String name) {
		return new PlayerStats(name, 0, 0, 0);
	}

	public PlayerStats addMobKill() {
		return new PlayerStats(name, mobKills + 1, playerKills, deaths);
	}

	public PlayerStats addPlayerKill() {
		return new PlayerStats(name, mobKills, playerKills + 1, deaths);
	}

	public PlayerStats addDeath() {
		return new PlayerStats(name, mobKills, playerKills, deaths + 1);
	}
}
