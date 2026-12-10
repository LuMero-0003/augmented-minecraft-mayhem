package com.mayhem.monster;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * 몬스터 강화 규칙(임시 수치, 관리자 설정 값 → GameState 저장).
 * 위협도 = 진행 시간(tick) / ticksPerThreat + 접속자 평균 보유 증강 수 × threatPerAugment(M1: 잘 크는 팀은 더 강한 몹). 스폰 시 min(위협도, maxAugments)번 시도하며 각 시도 성공 확률은 chancePerRoll.
 * 강화 몹 처치 시 조각 1개 확률 = 1 - (1 - fragmentChancePerAugment)^강화 수 (강할수록 높음).
 */
public record MonsterRules(boolean enabled, int ticksPerThreat, int maxAugments, float chancePerRoll,
		int xpPerAugment, float fragmentChancePerAugment, float threatPerAugment) {
	public static final MonsterRules DEFAULT = new MonsterRules(true, 6000, 3, 0.5F, 5, 0.2F, 0.25F);

	public MonsterRules(boolean enabled, int ticksPerThreat, int maxAugments, float chancePerRoll, int xpPerAugment) {
		this(enabled, ticksPerThreat, maxAugments, chancePerRoll, xpPerAugment, DEFAULT.fragmentChancePerAugment);
	}

	public MonsterRules(boolean enabled, int ticksPerThreat, int maxAugments, float chancePerRoll, int xpPerAugment,
			float fragmentChancePerAugment) {
		this(enabled, ticksPerThreat, maxAugments, chancePerRoll, xpPerAugment, fragmentChancePerAugment,
				DEFAULT.threatPerAugment);
	}

	/** 강화 수에 따른 조각 드롭 확률. */
	public double fragmentChance(int augments) {
		return augments <= 0 ? 0 : 1 - Math.pow(1 - fragmentChancePerAugment, augments);
	}

	public static final Codec<MonsterRules> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.BOOL.optionalFieldOf("enabled", DEFAULT.enabled).forGetter(MonsterRules::enabled),
			Codec.intRange(20, Integer.MAX_VALUE).optionalFieldOf("ticks_per_threat", DEFAULT.ticksPerThreat)
					.forGetter(MonsterRules::ticksPerThreat),
			Codec.intRange(0, 16).optionalFieldOf("max_augments", DEFAULT.maxAugments).forGetter(MonsterRules::maxAugments),
			Codec.floatRange(0F, 1F).optionalFieldOf("chance_per_roll", DEFAULT.chancePerRoll)
					.forGetter(MonsterRules::chancePerRoll),
			Codec.intRange(0, 10_000).optionalFieldOf("xp_per_augment", DEFAULT.xpPerAugment)
					.forGetter(MonsterRules::xpPerAugment),
			Codec.floatRange(0F, 1F).optionalFieldOf("fragment_chance_per_augment", DEFAULT.fragmentChancePerAugment)
					.forGetter(MonsterRules::fragmentChancePerAugment),
			Codec.floatRange(0F, 10F).optionalFieldOf("threat_per_augment", DEFAULT.threatPerAugment)
					.forGetter(MonsterRules::threatPerAugment)
	).apply(instance, MonsterRules::new));
}
