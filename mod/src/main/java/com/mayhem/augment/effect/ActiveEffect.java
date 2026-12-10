package com.mayhem.augment.effect;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** 액티브: 전용 단축바 슬롯에 놓이고 키로 스킬(skill)을 쓴다. 쿨다운 단위는 tick. */
public record ActiveEffect(String skill, int cooldown, float power) implements AugmentEffect {
	public static final String TYPE = "active";

	public static final MapCodec<ActiveEffect> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Codec.STRING.fieldOf("skill").forGetter(ActiveEffect::skill),
			Codec.intRange(1, 72_000).fieldOf("cooldown").forGetter(ActiveEffect::cooldown),
			Codec.floatRange(0F, 100F).optionalFieldOf("power", 1F).forGetter(ActiveEffect::power)
	).apply(instance, ActiveEffect::new));

	@Override
	public String type() {
		return TYPE;
	}
}
