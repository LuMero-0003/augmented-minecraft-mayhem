package com.mayhem.game;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * 배틀로얄 증강 조각 획득 규칙(2026-12-14, 수치 임시).
 *
 * @param kill            처치 시 조각
 * @param stealPercent    처치 시 상대 조각 중 빼앗는 비율
 * @param killToken       처치 시 선택권 1
 * @param assist          어시스트(처치 전 10초 안에 피해를 준 다른 플레이어) 조각
 * @param intervalSeconds 생존자에게 조각을 주는 주기(0 = 끔)
 * @param intervalAmount  주기마다 조각
 * @param supply          공용 보급을 처음 연 사람 조각
 * @param phase           자기장 축소가 시작될 때 생존자 조각
 * @param chestPercent    전리품 상자를 처음 열 때 조각 1개 확률
 * @param mobPercent      적대 몹 처치 시 조각 1개 확률
 */
public record BrFragments(int kill, int stealPercent, boolean killToken, int assist, int intervalSeconds,
		int intervalAmount, int supply, int phase, int chestPercent, int mobPercent) {
	public static final BrFragments DEFAULT = new BrFragments(2, 30, true, 1, 300, 1, 3, 1, 20, 5);

	public static final Codec<BrFragments> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.intRange(0, 100).optionalFieldOf("kill", DEFAULT.kill).forGetter(BrFragments::kill),
			Codec.intRange(0, 100).optionalFieldOf("steal_percent", DEFAULT.stealPercent).forGetter(BrFragments::stealPercent),
			Codec.BOOL.optionalFieldOf("kill_token", DEFAULT.killToken).forGetter(BrFragments::killToken),
			Codec.intRange(0, 100).optionalFieldOf("assist", DEFAULT.assist).forGetter(BrFragments::assist),
			Codec.intRange(0, 3600).optionalFieldOf("interval_seconds", DEFAULT.intervalSeconds)
					.forGetter(BrFragments::intervalSeconds),
			Codec.intRange(0, 100).optionalFieldOf("interval_amount", DEFAULT.intervalAmount).forGetter(BrFragments::intervalAmount),
			Codec.intRange(0, 100).optionalFieldOf("supply", DEFAULT.supply).forGetter(BrFragments::supply),
			Codec.intRange(0, 100).optionalFieldOf("phase", DEFAULT.phase).forGetter(BrFragments::phase),
			Codec.intRange(0, 100).optionalFieldOf("chest_percent", DEFAULT.chestPercent).forGetter(BrFragments::chestPercent),
			Codec.intRange(0, 100).optionalFieldOf("mob_percent", DEFAULT.mobPercent).forGetter(BrFragments::mobPercent)
	).apply(instance, BrFragments::new));
}
