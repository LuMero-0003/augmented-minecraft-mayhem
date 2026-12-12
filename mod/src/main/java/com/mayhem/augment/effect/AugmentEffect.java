package com.mayhem.augment.effect;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.Map;

/**
 * 증강 효과 타입. JSON의 "type" 값으로 구분한다.
 * 새 효과 타입은 여기 TYPES에 등록하고, 적용 로직은 AugmentService에서 처리한다.
 */
public sealed interface AugmentEffect permits AttributeEffect, RerollTicketsEffect, TriggerEffect, ActiveEffect,
		ScaledAttributeEffect, GrantItemEffect, RandomAugmentEffect, AlchemyEffect, PolymorphEffect, FreeRerollsEffect, GraveyardEffect,
		MobEffectEffect, SynergyBonusEffect, OneShotEffect {
	Map<String, MapCodec<? extends AugmentEffect>> TYPES = Map.ofEntries(
			Map.entry(AttributeEffect.TYPE, AttributeEffect.MAP_CODEC),
			Map.entry(RerollTicketsEffect.TYPE, RerollTicketsEffect.MAP_CODEC),
			Map.entry(TriggerEffect.TYPE, TriggerEffect.MAP_CODEC),
			Map.entry(ActiveEffect.TYPE, ActiveEffect.MAP_CODEC),
			Map.entry(ScaledAttributeEffect.TYPE, ScaledAttributeEffect.MAP_CODEC),
			Map.entry(GrantItemEffect.TYPE, GrantItemEffect.MAP_CODEC),
			Map.entry(RandomAugmentEffect.TYPE, RandomAugmentEffect.MAP_CODEC),
			Map.entry(AlchemyEffect.TYPE, AlchemyEffect.MAP_CODEC),
			Map.entry(PolymorphEffect.TYPE, PolymorphEffect.MAP_CODEC),
			Map.entry(GraveyardEffect.TYPE, GraveyardEffect.MAP_CODEC),
			Map.entry(FreeRerollsEffect.TYPE, FreeRerollsEffect.MAP_CODEC),
			Map.entry(MobEffectEffect.TYPE, MobEffectEffect.MAP_CODEC),
			Map.entry(SynergyBonusEffect.TYPE, SynergyBonusEffect.MAP_CODEC),
			Map.entry(OneShotEffect.TYPE, OneShotEffect.MAP_CODEC));

	Codec<AugmentEffect> CODEC = Codec.STRING.dispatch("type", AugmentEffect::type, type -> {
		MapCodec<? extends AugmentEffect> codec = TYPES.get(type);
		if (codec == null) {
			throw new IllegalArgumentException("Unknown augment effect type: " + type);
		}
		return codec;
	});

	String type();
}
