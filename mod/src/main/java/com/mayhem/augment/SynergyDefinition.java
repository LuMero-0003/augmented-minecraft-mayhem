package com.mayhem.augment;

import com.mayhem.augment.effect.AugmentEffect;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Comparator;
import java.util.List;

/**
 * 시너지 정의. 경로: data/&lt;ns&gt;/mayhem/synergy/&lt;tag&gt;.json
 * 파일 이름(id의 path)이 증강 tags 값과 일치하는 증강 수(서로 다른 증강 기준)를 센다.
 * <b>달성한 단계를 모두 누적 적용한다</b>(2026-12-11 결정). 단계 {@code mode}가 battle_royale이면 배틀로얄에서만,
 * survival이면 야생에서만 켜진다(증강 mode와 같은 값, 기본 any).
 */
public record SynergyDefinition(List<Level> levels) {
	public static final Codec<SynergyDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Level.CODEC.listOf(1, 16).fieldOf("levels").forGetter(SynergyDefinition::levels)
	).apply(instance, SynergyDefinition::new));

	public SynergyDefinition {
		levels = levels.stream().sorted(Comparator.comparingInt(Level::count)).toList();
	}

	/** @return 단계 index가 지금 적용되는지(개수 달성 + 모드 일치) */
	public boolean isActive(int index, int tagCount, boolean battleRoyale) {
		Level level = levels.get(index);
		return tagCount >= level.count() && level.mode().allows(battleRoyale);
	}

	public record Level(int count, List<AugmentEffect> effects, AugmentDefinition.Mode mode) {
		public static final Codec<Level> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.intRange(1, 99).fieldOf("count").forGetter(Level::count),
				AugmentEffect.CODEC.listOf().optionalFieldOf("effects", List.of()).forGetter(Level::effects),
				AugmentDefinition.Mode.CODEC.optionalFieldOf("mode", AugmentDefinition.Mode.ANY).forGetter(Level::mode)
		).apply(instance, Level::new));

		public Level(int count, List<AugmentEffect> effects) {
			this(count, effects, AugmentDefinition.Mode.ANY);
		}
	}
}
