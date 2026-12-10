package com.mayhem.augment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.RandomSource;

/** 일반 추첨 등급 가중치. 합이 100일 필요는 없다(비율로 계산). */
public record TierWeights(int iron, int gold, int diamond) {
	public static final TierWeights DEFAULT = new TierWeights(60, 30, 10);

	public static final Codec<TierWeights> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.intRange(0, 10_000).fieldOf("iron").forGetter(TierWeights::iron),
			Codec.intRange(0, 10_000).fieldOf("gold").forGetter(TierWeights::gold),
			Codec.intRange(0, 10_000).fieldOf("diamond").forGetter(TierWeights::diamond)
	).apply(instance, TierWeights::new));

	public AugmentTier roll(RandomSource random) {
		int total = iron + gold + diamond;
		if (total <= 0) {
			return AugmentTier.IRON;
		}
		int value = random.nextInt(total);
		if (value < iron) {
			return AugmentTier.IRON;
		}
		return value < iron + gold ? AugmentTier.GOLD : AugmentTier.DIAMOND;
	}
}
