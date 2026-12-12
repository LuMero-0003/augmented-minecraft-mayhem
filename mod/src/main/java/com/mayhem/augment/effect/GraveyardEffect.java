package com.mayhem.augment.effect;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * 획득 시 1회(게임마다 효과 1개당 1회) 묘지 부활: 이번 게임에 제시됐지만 고르지 않은 증강(seen − 보유) 중에서 얻는다.
 * choose=false면 무작위 1개, true면 묘지에서 무작위 cards장을 리롤할 수 없는 후보로 열어 고른다
 * (다른 후보가 열려 있으면 무작위 1개). 에메랄드·묘지 부활 증강·현재 모드에서 안 나오는 증강은 뺀다.
 */
public record GraveyardEffect(boolean choose, int cards) implements AugmentEffect {
	public static final String TYPE = "graveyard";

	public static final MapCodec<GraveyardEffect> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Codec.BOOL.optionalFieldOf("choose", false).forGetter(GraveyardEffect::choose),
			Codec.intRange(1, 8).optionalFieldOf("cards", 3).forGetter(GraveyardEffect::cards)
	).apply(instance, GraveyardEffect::new));

	@Override
	public String type() {
		return TYPE;
	}
}