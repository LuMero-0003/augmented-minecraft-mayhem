package com.mayhem.augment.effect;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * 시너지 가산(도박꾼 6단계): 보유 증강이 1개 이상인 모든 시너지의 개수에 amount를 더한다.
 * 가산 여부는 가산 전 개수로 정한다(가산으로 켜진 단계의 가산은 다시 더하지 않는다). {@code AugmentService.tagCounts}.
 */
public record SynergyBonusEffect(int amount) implements AugmentEffect {
	public static final String TYPE = "synergy_bonus";

	public static final MapCodec<SynergyBonusEffect> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Codec.intRange(1, 10).optionalFieldOf("amount", 1).forGetter(SynergyBonusEffect::amount)
	).apply(instance, SynergyBonusEffect::new));

	@Override
	public String type() {
		return TYPE;
	}
}
