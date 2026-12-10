package com.mayhem.augment.effect;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** 증강을 선택(중첩 포함)할 때마다 리롤권을 amount개 지급한다. 지속 효과가 아니라 1회 지급이다. */
public record RerollTicketsEffect(int amount) implements AugmentEffect {
	public static final String TYPE = "reroll_tickets";

	public static final MapCodec<RerollTicketsEffect> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Codec.intRange(1, 100).fieldOf("amount").forGetter(RerollTicketsEffect::amount)
	).apply(instance, RerollTicketsEffect::new));

	@Override
	public String type() {
		return TYPE;
	}
}
