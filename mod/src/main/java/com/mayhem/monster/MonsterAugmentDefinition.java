package com.mayhem.monster;

import com.mayhem.augment.effect.AugmentEffect;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.world.entity.EntityType;

/**
 * 몬스터 강화 정의. 경로: data/&lt;ns&gt;/mayhem/monster_augment/&lt;id&gt;.json
 *
 * @param targets   비어 있으면 모든 적대 몹(공용), 태그면 그룹 강화, id면 고유 강화. 하나라도 맞으면 대상.
 * @param minThreat 이 위협도 이상에서만 등장
 * @param weight    추첨 가중치
 * @param effects   증강과 같은 효과 타입(attribute 등). 몬스터에는 영구 모디파이어로 붙는다.
 */
public record MonsterAugmentDefinition(List<MonsterTarget> targets, int minThreat, int weight,
		List<AugmentEffect> effects) {
	public static final Codec<MonsterAugmentDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			MonsterTarget.CODEC.listOf().optionalFieldOf("targets", List.of()).forGetter(MonsterAugmentDefinition::targets),
			Codec.intRange(0, 1000).optionalFieldOf("min_threat", 1).forGetter(MonsterAugmentDefinition::minThreat),
			Codec.intRange(1, 10_000).optionalFieldOf("weight", 10).forGetter(MonsterAugmentDefinition::weight),
			AugmentEffect.CODEC.listOf().optionalFieldOf("effects", List.of()).forGetter(MonsterAugmentDefinition::effects)
	).apply(instance, MonsterAugmentDefinition::new));

	public boolean appliesTo(EntityType<?> type, int threat) {
		return threat >= minThreat && (targets.isEmpty() || targets.stream().anyMatch(t -> t.matches(type)));
	}
}
