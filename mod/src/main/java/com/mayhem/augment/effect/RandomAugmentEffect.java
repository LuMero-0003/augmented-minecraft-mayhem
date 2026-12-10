package com.mayhem.augment.effect;

import com.mayhem.augment.AugmentTier;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;

/**
 * 획득 시 1회(게임마다 효과 1개당 1회): 무작위 증강 count개를 바로 얻는다.
 * tier가 없으면 등급에 관계없이 같은 확률. 보유한 증강은 나오지 않고, 이미 제시됐던 증강(seen)은 나올 수 있다.
 * 현재 모드에서 나올 수 있는 증강만, 액티브 상한(3)을 지킨다.
 */
public record RandomAugmentEffect(Optional<AugmentTier> tier, int count) implements AugmentEffect {
	public static final String TYPE = "random_augment";

	public static final MapCodec<RandomAugmentEffect> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			AugmentTier.CODEC.optionalFieldOf("tier").forGetter(RandomAugmentEffect::tier),
			Codec.intRange(1, 10).optionalFieldOf("count", 1).forGetter(RandomAugmentEffect::count)
	).apply(instance, RandomAugmentEffect::new));

	@Override
	public String type() {
		return TYPE;
	}
}
