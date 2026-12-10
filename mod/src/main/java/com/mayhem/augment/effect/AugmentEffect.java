package com.mayhem.augment.effect;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.Map;

/**
 * 증강 효과 타입. JSON의 "type" 값으로 구분한다.
 * 새 효과 타입은 여기 TYPES에 등록하고, 적용 로직은 AugmentService에서 처리한다.
 */
public sealed interface AugmentEffect permits AttributeEffect, RerollTicketsEffect, TriggerEffect, ActiveEffect,
		ScaledAttributeEffect, GrantItemEffect {
	Map<String, MapCodec<? extends AugmentEffect>> TYPES = Map.of(
			AttributeEffect.TYPE, AttributeEffect.MAP_CODEC,
			RerollTicketsEffect.TYPE, RerollTicketsEffect.MAP_CODEC,
			TriggerEffect.TYPE, TriggerEffect.MAP_CODEC,
			ActiveEffect.TYPE, ActiveEffect.MAP_CODEC,
			ScaledAttributeEffect.TYPE, ScaledAttributeEffect.MAP_CODEC,
			GrantItemEffect.TYPE, GrantItemEffect.MAP_CODEC);

	Codec<AugmentEffect> CODEC = Codec.STRING.dispatch("type", AugmentEffect::type, type -> {
		MapCodec<? extends AugmentEffect> codec = TYPES.get(type);
		if (codec == null) {
			throw new IllegalArgumentException("Unknown augment effect type: " + type);
		}
		return codec;
	});

	String type();
}
