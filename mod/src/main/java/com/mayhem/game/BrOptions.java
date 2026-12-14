package com.mayhem.game;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * 배틀로얄 진행 옵션(2026-12-14). {@link BattleRoyaleSettings#options()}로 저장된다(없으면 기본값).
 *
 * @param respawnDelaySeconds 부활 대기(관전) 시간
 * @param randomSpawn         참가자를 자기장 안에 흩어 놓을지(끄면 전원 중앙)
 * @param useCenter           지정한 첫 자기장 중앙을 쓸지(지정이 없으면 무작위)
 * @param centerSet           중앙이 지정되었는지
 * @param teamSize            팀 인원(1 = 개인전)
 * @param disconnectSeconds   진행 중 나간 생존자를 탈락시키기까지의 시간(0 = 탈락시키지 않음)
 * @param finalGlow           마지막 축소부터 생존자 발광
 */
public record BrOptions(int respawnDelaySeconds, boolean randomSpawn, boolean useCenter, boolean centerSet, int centerX,
		int centerZ, int teamSize, int disconnectSeconds, boolean finalGlow) {
	public static final BrOptions DEFAULT = new BrOptions(10, true, false, false, 0, 0, 1, 60, true);

	public static final Codec<BrOptions> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.intRange(0, 60).optionalFieldOf("respawn_delay_seconds", DEFAULT.respawnDelaySeconds)
					.forGetter(BrOptions::respawnDelaySeconds),
			Codec.BOOL.optionalFieldOf("random_spawn", DEFAULT.randomSpawn).forGetter(BrOptions::randomSpawn),
			Codec.BOOL.optionalFieldOf("use_center", DEFAULT.useCenter).forGetter(BrOptions::useCenter),
			Codec.BOOL.optionalFieldOf("center_set", DEFAULT.centerSet).forGetter(BrOptions::centerSet),
			Codec.intRange(-29_999_000, 29_999_000).optionalFieldOf("center_x", 0).forGetter(BrOptions::centerX),
			Codec.intRange(-29_999_000, 29_999_000).optionalFieldOf("center_z", 0).forGetter(BrOptions::centerZ),
			Codec.intRange(1, 4).optionalFieldOf("team_size", DEFAULT.teamSize).forGetter(BrOptions::teamSize),
			Codec.intRange(0, 600).optionalFieldOf("disconnect_seconds", DEFAULT.disconnectSeconds)
					.forGetter(BrOptions::disconnectSeconds),
			Codec.BOOL.optionalFieldOf("final_glow", DEFAULT.finalGlow).forGetter(BrOptions::finalGlow)
	).apply(instance, BrOptions::new));

	public BrOptions withCenter(int x, int z) {
		return new BrOptions(respawnDelaySeconds, randomSpawn, useCenter, true, x, z, teamSize, disconnectSeconds, finalGlow);
	}
}
