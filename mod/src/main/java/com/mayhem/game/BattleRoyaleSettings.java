package com.mayhem.game;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * 배틀로얄 규칙(대기실에서만 변경). 자기장은 phases번 "대기 → 축소"를 반복해 border_start에서 border_end까지 줄어든다.
 *
 * @param lives               목숨 수. 0이 되면 관전자
 * @param damagePerBlock      자기장 밖 1블록당 초당 피해(1단계 기준, 단계마다 배수로 증가)
 * @param killXp              플레이어 처치 시 증강 경험치
 * @param phaseXp             자기장 축소가 시작될 때마다 생존자 전원에게 주는 증강 경험치
 * @param blockDimensions     차원 이동(포탈) 금지
 * @param rosterVisibility    진행 중 다른 플레이어 증강 공개 범위(A12)
 */
public record BattleRoyaleSettings(int lives, int borderStart, int borderEnd, int phases, int waitSeconds,
		int shrinkSeconds, int peaceSeconds, float damagePerBlock, int killXp, int phaseXp, int respawnInvulnSeconds,
		boolean blockDimensions, RosterVisibility rosterVisibility, BrOptions options, BrFragments fragments) {
	public static final BattleRoyaleSettings DEFAULT = new BattleRoyaleSettings(2, 1000, 50, 4, 180, 120, 600, 0.2F, 50,
			25, 5, true, RosterVisibility.NAMES, BrOptions.DEFAULT, BrFragments.DEFAULT);

	public static final Codec<BattleRoyaleSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.intRange(1, 10).optionalFieldOf("lives", DEFAULT.lives).forGetter(BattleRoyaleSettings::lives),
			Codec.intRange(16, 20_000).optionalFieldOf("border_start", DEFAULT.borderStart)
					.forGetter(BattleRoyaleSettings::borderStart),
			Codec.intRange(4, 20_000).optionalFieldOf("border_end", DEFAULT.borderEnd).forGetter(BattleRoyaleSettings::borderEnd),
			Codec.intRange(1, 10).optionalFieldOf("phases", DEFAULT.phases).forGetter(BattleRoyaleSettings::phases),
			Codec.intRange(0, 3600).optionalFieldOf("wait_seconds", DEFAULT.waitSeconds)
					.forGetter(BattleRoyaleSettings::waitSeconds),
			Codec.intRange(1, 3600).optionalFieldOf("shrink_seconds", DEFAULT.shrinkSeconds)
					.forGetter(BattleRoyaleSettings::shrinkSeconds),
			Codec.intRange(0, 3600).optionalFieldOf("peace_seconds", DEFAULT.peaceSeconds)
					.forGetter(BattleRoyaleSettings::peaceSeconds),
			Codec.floatRange(0F, 20F).optionalFieldOf("damage_per_block", DEFAULT.damagePerBlock)
					.forGetter(BattleRoyaleSettings::damagePerBlock),
			Codec.intRange(0, 10_000).optionalFieldOf("kill_xp", DEFAULT.killXp).forGetter(BattleRoyaleSettings::killXp),
			Codec.intRange(0, 10_000).optionalFieldOf("phase_xp", DEFAULT.phaseXp).forGetter(BattleRoyaleSettings::phaseXp),
			Codec.intRange(0, 60).optionalFieldOf("respawn_invuln_seconds", DEFAULT.respawnInvulnSeconds)
					.forGetter(BattleRoyaleSettings::respawnInvulnSeconds),
			Codec.BOOL.optionalFieldOf("block_dimensions", DEFAULT.blockDimensions)
					.forGetter(BattleRoyaleSettings::blockDimensions),
			// 이후 추가된 필드: 이전 저장 데이터에는 없으므로 기본값으로 읽는다
			RosterVisibility.CODEC.optionalFieldOf("roster_visibility", DEFAULT.rosterVisibility)
					.forGetter(BattleRoyaleSettings::rosterVisibility),
			BrOptions.CODEC.optionalFieldOf("options", BrOptions.DEFAULT).forGetter(BattleRoyaleSettings::options),
			BrFragments.CODEC.optionalFieldOf("fragments", BrFragments.DEFAULT).forGetter(BattleRoyaleSettings::fragments)
	).apply(instance, BattleRoyaleSettings::new));

	/** 공개 범위를 기본값으로 둔 생성자. */
	public BattleRoyaleSettings(int lives, int borderStart, int borderEnd, int phases, int waitSeconds,
			int shrinkSeconds, int peaceSeconds, float damagePerBlock, int killXp, int phaseXp,
			int respawnInvulnSeconds, boolean blockDimensions) {
		this(lives, borderStart, borderEnd, phases, waitSeconds, shrinkSeconds, peaceSeconds, damagePerBlock, killXp,
				phaseXp, respawnInvulnSeconds, blockDimensions, RosterVisibility.NAMES, BrOptions.DEFAULT, BrFragments.DEFAULT);
	}

	public BattleRoyaleSettings(int lives, int borderStart, int borderEnd, int phases, int waitSeconds,
			int shrinkSeconds, int peaceSeconds, float damagePerBlock, int killXp, int phaseXp,
			int respawnInvulnSeconds, boolean blockDimensions, RosterVisibility rosterVisibility) {
		this(lives, borderStart, borderEnd, phases, waitSeconds, shrinkSeconds, peaceSeconds, damagePerBlock, killXp,
				phaseXp, respawnInvulnSeconds, blockDimensions, rosterVisibility, BrOptions.DEFAULT, BrFragments.DEFAULT);
	}

	public BattleRoyaleSettings withOptions(BrOptions newOptions) {
		return new BattleRoyaleSettings(lives, borderStart, borderEnd, phases, waitSeconds, shrinkSeconds, peaceSeconds,
				damagePerBlock, killXp, phaseXp, respawnInvulnSeconds, blockDimensions, rosterVisibility, newOptions, fragments);
	}

	/** 범위 + 최종 크기가 시작 크기보다 작아야 한다. */
	public boolean isValid() {
		return borderEnd < borderStart && Float.isFinite(damagePerBlock)
				&& CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, this)
				.flatMap(json -> CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json)).isSuccess();
	}

	/**
	 * n번째(0부터) 자기장 축소가 시작되는 진행 tick. 평화 시간 동안은 줄지 않는다(2026-12-14):
	 * 첫 축소 = max(평화 시간, 대기 시간), 그 뒤로는 대기+축소 주기마다.
	 */
	public long shrinkStartTicks(int n) {
		return Math.max(peaceSeconds, waitSeconds) * 20L + n * cycleTicks();
	}

	public long cycleTicks() {
		return (waitSeconds + shrinkSeconds) * 20L;
	}

	/** k번째 축소(0부터)가 끝났을 때의 크기. */
	public double sizeAfter(int shrinkIndex) {
		return borderStart - (double) (borderStart - borderEnd) * (shrinkIndex + 1) / phases;
	}

	public BattleRoyaleSettings withRosterVisibility(RosterVisibility visibility) {
		return new BattleRoyaleSettings(lives, borderStart, borderEnd, phases, waitSeconds, shrinkSeconds, peaceSeconds,
				damagePerBlock, killXp, phaseXp, respawnInvulnSeconds, blockDimensions, visibility, options, fragments);
	}
}
