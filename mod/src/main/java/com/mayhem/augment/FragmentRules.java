package com.mayhem.augment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * 증강 후보 포기 시 받는 조각 수(제시된 등급 기준). 네더라이트는 다이아의 2배.
 * 임시 기본값 1 / 2 / 4. GameState "fragment_rules", 관리자 메뉴 증강 탭에서 진행 중에도 변경 가능.
 */
public record FragmentRules(int iron, int gold, int diamond) {
	public static final FragmentRules DEFAULT = new FragmentRules(1, 2, 4);

	public static final Codec<FragmentRules> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.intRange(0, 1000).optionalFieldOf("iron", DEFAULT.iron).forGetter(FragmentRules::iron),
			Codec.intRange(0, 1000).optionalFieldOf("gold", DEFAULT.gold).forGetter(FragmentRules::gold),
			Codec.intRange(0, 1000).optionalFieldOf("diamond", DEFAULT.diamond).forGetter(FragmentRules::diamond)
	).apply(instance, FragmentRules::new));

	public int forTier(AugmentTier tier) {
		return switch (tier) {
			case IRON -> iron;
			case GOLD -> gold;
			case DIAMOND -> diamond;
			case NETHERITE, EMERALD -> diamond * 2;
		};
	}
}
