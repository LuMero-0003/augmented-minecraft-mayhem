package com.mayhem.monster;

import com.mayhem.augment.AugmentTier;
import com.mayhem.augment.effect.AugmentEffect;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.resources.Identifier;

/**
 * 몬스터 증강 정의. 경로: data/&lt;ns&gt;/mayhem/monster_augment/&lt;id&gt;.json
 *
 * @param tier    철·금·다이아(진영 뽑기 라운드 등급과 맞춘다)
 * @param group   이 증강을 뽑는 몬스터 그룹({@link MonsterGroup}, 기본 공용 all)
 * @param weight  추첨 가중치
 * @param effects 증강과 같은 효과 타입(attribute·trigger·active). 몹에는 transient 모디파이어로 붙는다.
 */
public record MonsterAugmentDefinition(AugmentTier tier, Identifier group, int weight, List<AugmentEffect> effects) {
	public static final Codec<MonsterAugmentDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			AugmentTier.CODEC.optionalFieldOf("tier", AugmentTier.IRON).forGetter(MonsterAugmentDefinition::tier),
			Identifier.CODEC.optionalFieldOf("group", MonsterGroup.ALL).forGetter(MonsterAugmentDefinition::group),
			Codec.intRange(1, 10_000).optionalFieldOf("weight", 10).forGetter(MonsterAugmentDefinition::weight),
			AugmentEffect.CODEC.listOf().optionalFieldOf("effects", List.of()).forGetter(MonsterAugmentDefinition::effects)
	).apply(instance, MonsterAugmentDefinition::new));
}
