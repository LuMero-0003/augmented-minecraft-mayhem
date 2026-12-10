package com.mayhem.augment.effect;

import com.mayhem.augment.AugmentTier;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * 획득 시 1회: 이 증강을 뺀 보유 증강을 모두 제거하고, 제거한 수(중첩 포함)만큼 tier 등급 무작위 증강으로 바꾼다.
 * 제거된 증강도 다시 나올 수 있다. 액티브 상한을 지킨다.
 */
public record PolymorphEffect(AugmentTier tier) implements AugmentEffect {
	public static final String TYPE = "polymorph";

	public static final MapCodec<PolymorphEffect> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			AugmentTier.CODEC.optionalFieldOf("tier", AugmentTier.DIAMOND).forGetter(PolymorphEffect::tier)
	).apply(instance, PolymorphEffect::new));

	@Override
	public String type() {
		return TYPE;
	}
}
