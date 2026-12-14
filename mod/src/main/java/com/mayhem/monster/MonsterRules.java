package com.mayhem.monster;

import com.mayhem.augment.AugmentTier;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.RandomSource;

/**
 * 몬스터 진영 뽑기 규칙(임시 수치, GameState {@code monster_rules}). 예전 위협도 키(ticks_per_threat 등)는 읽을 때 무시한다.
 *
 * @param firstThreshold     첫 뽑기 기준(접속자 평균 보유 증강 수)
 * @param thresholdGrowth    기준 간격이 라운드마다 늘어나는 양(3, 5, 8, 12, 17…)
 * @param minIntervalTicks   라운드 사이 최소 간격
 * @param floorTicks         이 시간 동안 뽑지 않았으면 기준과 상관없이 1라운드
 * @param xpPerRound         일반 몹 처치 추가 경험치 = 라운드 수 × 이 값
 * @param forgeHealth        단련 1중첩당 최대 체력 배율
 * @param forgeDamage        단련 1중첩당 공격력 배율
 * @param eliteGraceTicks    게임 시작 뒤 정예가 나오지 않는 시간
 * @param eliteChance        플레이어마다 1분에 한 번 정예 생성 확률
 * @param eliteMax           동시에 살아 있는 정예 최대 수
 * @param eliteLifetimeTicks 정예가 사라지기까지
 * @param eliteHealthMultiplier 정예 최대 체력 배율
 * @param eliteFragments     정예 처치 조각
 */
public record MonsterRules(boolean enabled, int firstThreshold, int thresholdGrowth, int minIntervalTicks, int floorTicks,
		int xpPerRound, float forgeHealth, float forgeDamage, int eliteGraceTicks, float eliteChance, int eliteMax,
		int eliteLifetimeTicks, float eliteHealthMultiplier, int eliteFragments) {
	public static final MonsterRules DEFAULT = new MonsterRules(true, 3, 1, 12000, 36000, 1, 0.10F, 0.05F, 24000, 0.05F, 2,
			12000, 2.0F, 3);

	/** 다음 기준 = 지금 기준 + (2 + 지금까지 뽑은 라운드 수 × 증가량). 기본값으로 3, 5, 8, 12, 17. */
	public int thresholdAfter(int threshold, int rounds) {
		return threshold + 2 + rounds * thresholdGrowth;
	}

	/** 라운드 번호(1부터)별 카드 등급(임시 표). */
	public static AugmentTier roundTier(int round, RandomSource random) {
		int r = random.nextInt(100);
		if (round <= 2) {
			return AugmentTier.IRON;
		}
		if (round <= 5) {
			return r < 60 ? AugmentTier.IRON : AugmentTier.GOLD;
		}
		if (round <= 8) {
			return r < 20 ? AugmentTier.IRON : r < 70 ? AugmentTier.GOLD : AugmentTier.DIAMOND;
		}
		return r < 40 ? AugmentTier.GOLD : AugmentTier.DIAMOND;
	}

	public boolean isFinite() {
		return Float.isFinite(forgeHealth) && Float.isFinite(forgeDamage) && Float.isFinite(eliteChance)
				&& Float.isFinite(eliteHealthMultiplier);
	}

	public static final Codec<MonsterRules> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.BOOL.optionalFieldOf("enabled", DEFAULT.enabled).forGetter(MonsterRules::enabled),
			Codec.intRange(1, 1000).optionalFieldOf("first_threshold", DEFAULT.firstThreshold)
					.forGetter(MonsterRules::firstThreshold),
			Codec.intRange(0, 100).optionalFieldOf("threshold_growth", DEFAULT.thresholdGrowth)
					.forGetter(MonsterRules::thresholdGrowth),
			Codec.intRange(0, 1_728_000).optionalFieldOf("min_interval_ticks", DEFAULT.minIntervalTicks)
					.forGetter(MonsterRules::minIntervalTicks),
			Codec.intRange(1200, 1_728_000).optionalFieldOf("floor_ticks", DEFAULT.floorTicks)
					.forGetter(MonsterRules::floorTicks),
			Codec.intRange(0, 10_000).optionalFieldOf("xp_per_round", DEFAULT.xpPerRound).forGetter(MonsterRules::xpPerRound),
			Codec.floatRange(0F, 10F).optionalFieldOf("forge_health", DEFAULT.forgeHealth).forGetter(MonsterRules::forgeHealth),
			Codec.floatRange(0F, 10F).optionalFieldOf("forge_damage", DEFAULT.forgeDamage).forGetter(MonsterRules::forgeDamage),
			Codec.intRange(0, 1_728_000).optionalFieldOf("elite_grace_ticks", DEFAULT.eliteGraceTicks)
					.forGetter(MonsterRules::eliteGraceTicks),
			Codec.floatRange(0F, 1F).optionalFieldOf("elite_chance", DEFAULT.eliteChance).forGetter(MonsterRules::eliteChance),
			Codec.intRange(0, 16).optionalFieldOf("elite_max", DEFAULT.eliteMax).forGetter(MonsterRules::eliteMax),
			Codec.intRange(200, 1_728_000).optionalFieldOf("elite_lifetime_ticks", DEFAULT.eliteLifetimeTicks)
					.forGetter(MonsterRules::eliteLifetimeTicks),
			Codec.floatRange(1F, 20F).optionalFieldOf("elite_health_multiplier", DEFAULT.eliteHealthMultiplier)
					.forGetter(MonsterRules::eliteHealthMultiplier),
			Codec.intRange(0, 1000).optionalFieldOf("elite_fragments", DEFAULT.eliteFragments)
					.forGetter(MonsterRules::eliteFragments)
	).apply(instance, MonsterRules::new));

	public static final StreamCodec<ByteBuf, MonsterRules> STREAM_CODEC = StreamCodec.of((buf, r) -> {
		buf.writeBoolean(r.enabled);
		buf.writeInt(r.firstThreshold);
		buf.writeInt(r.thresholdGrowth);
		buf.writeInt(r.minIntervalTicks);
		buf.writeInt(r.floorTicks);
		buf.writeInt(r.xpPerRound);
		buf.writeFloat(r.forgeHealth);
		buf.writeFloat(r.forgeDamage);
		buf.writeInt(r.eliteGraceTicks);
		buf.writeFloat(r.eliteChance);
		buf.writeInt(r.eliteMax);
		buf.writeInt(r.eliteLifetimeTicks);
		buf.writeFloat(r.eliteHealthMultiplier);
		buf.writeInt(r.eliteFragments);
	}, buf -> new MonsterRules(buf.readBoolean(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(),
			buf.readFloat(), buf.readFloat(), buf.readInt(), buf.readFloat(), buf.readInt(), buf.readInt(), buf.readFloat(),
			buf.readInt()));
}
