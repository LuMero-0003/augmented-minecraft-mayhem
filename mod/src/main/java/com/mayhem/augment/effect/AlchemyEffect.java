package com.mayhem.augment.effect;

import com.mayhem.augment.AugmentTier;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** 획득 시 1회: 다음 일반 선택권의 후보를 slots장으로 줄이는 대신 tier 등급으로 제시한다(네더라이트 선택권과는 별개). */
public record AlchemyEffect(AugmentTier tier, int slots) implements AugmentEffect {
	public static final String TYPE = "alchemy";

	public static final MapCodec<AlchemyEffect> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			AugmentTier.CODEC.fieldOf("tier").forGetter(AlchemyEffect::tier),
			Codec.intRange(1, 3).optionalFieldOf("slots", 2).forGetter(AlchemyEffect::slots)
	).apply(instance, AlchemyEffect::new));

	@Override
	public String type() {
		return TYPE;
	}
}
