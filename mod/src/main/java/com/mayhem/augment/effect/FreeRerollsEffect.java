package com.mayhem.augment.effect;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** 지속: 후보가 열릴 때마다(선택권 1회당) 어느 카드에나 쓸 수 있는 무료 리롤 amount회를 더 준다. 다음 후보로 넘어가지 않는다. */
public record FreeRerollsEffect(int amount) implements AugmentEffect {
	public static final String TYPE = "free_rerolls";

	public static final MapCodec<FreeRerollsEffect> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Codec.intRange(1, 10).fieldOf("amount").forGetter(FreeRerollsEffect::amount)
	).apply(instance, FreeRerollsEffect::new));

	@Override
	public String type() {
		return TYPE;
	}
}
