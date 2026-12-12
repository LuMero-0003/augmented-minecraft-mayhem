package com.mayhem.augment.effect;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * 획득 시 1회(게임마다 효과 1개당 1회) 동작(2026-12-13). action:
 * <ul>
 * <li>{@code charges}: 게임 표식(AugmentMarks) key에 amount를 더한다(보험·되감기 사망 횟수 등)</li>
 * <li>{@code tokens}: 선택권 amount개. 게임 시작 뒤 early_ticks 안이면 early_amount개(초심자의 행운)</li>
 * <li>{@code mirror}: 보유한 중첩 가능 증강 중 무작위 1개를 1중첩 더(거울상)</li>
 * <li>{@code late_bloomer}: 지금 증강 레벨을 기준점으로 기록(대기만성, augment/MiscPassives)</li>
 * </ul>
 */
public record OneShotEffect(String action, String key, int amount, int earlyAmount, int earlyTicks) implements AugmentEffect {
	public static final String TYPE = "one_shot";

	public static final MapCodec<OneShotEffect> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Codec.STRING.fieldOf("action").forGetter(OneShotEffect::action),
			Codec.STRING.optionalFieldOf("key", "").forGetter(OneShotEffect::key),
			Codec.INT.optionalFieldOf("amount", 1).forGetter(OneShotEffect::amount),
			Codec.INT.optionalFieldOf("early_amount", 0).forGetter(OneShotEffect::earlyAmount),
			Codec.INT.optionalFieldOf("early_ticks", 0).forGetter(OneShotEffect::earlyTicks)
	).apply(instance, OneShotEffect::new));

	@Override
	public String type() {
		return TYPE;
	}
}