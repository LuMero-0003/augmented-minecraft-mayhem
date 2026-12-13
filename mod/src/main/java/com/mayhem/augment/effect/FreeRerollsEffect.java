package com.mayhem.augment.effect;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** 지속: 후보가 열릴 때마다(선택권 1회당) 어느 카드에나 쓸 수 있는 무료 리롤 amount회를 더 준다. 다음 후보로 넘어가지 않는다. */
public record FreeRerollsEffect(int amount, boolean perCard) implements AugmentEffect {
	public static final String TYPE = "free_rerolls";

	public static final MapCodec<FreeRerollsEffect> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Codec.intRange(1, 10).fieldOf("amount").forGetter(FreeRerollsEffect::amount),
			// per_card: 공용이 아니라 카드마다 따로 amount회(점술가: 선택지마다 개별 무료 리롤 +1, 2026-12-13 수정)
			Codec.BOOL.optionalFieldOf("per_card", false).forGetter(FreeRerollsEffect::perCard)
	).apply(instance, FreeRerollsEffect::new));

	/** 후보 1회에 더하는 공용 무료 리롤 수(per_card면 0) */
	public int total(int slotCount) {
		return perCard ? 0 : amount;
	}

	/** 카드마다 더하는 무료 리롤 수(per_card가 아니면 0) */
	public int perCardAmount() {
		return perCard ? amount : 0;
	}

	@Override
	public String type() {
		return TYPE;
	}
}
