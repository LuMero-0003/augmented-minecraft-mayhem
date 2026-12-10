package com.mayhem.augment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * 증강 경험치 획득량과 레벨 곡선(임시 수치). 관리자 설정 값이므로 GameState에 저장한다.
 * 레벨 L → L+1에 필요한 경험치 = levelBase + levelStep × L. chestOpened는 전리품 상자를 처음 열 때.
 */
public record XpRules(int hostileKill, int oreMined, int advancement, int levelBase, int levelStep, int chestOpened) {
	public static final XpRules DEFAULT = new XpRules(10, 3, 25, 50, 25, 15);

	public static final Codec<XpRules> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.intRange(0, 10_000).optionalFieldOf("hostile_kill", DEFAULT.hostileKill).forGetter(XpRules::hostileKill),
			Codec.intRange(0, 10_000).optionalFieldOf("ore_mined", DEFAULT.oreMined).forGetter(XpRules::oreMined),
			Codec.intRange(0, 10_000).optionalFieldOf("advancement", DEFAULT.advancement).forGetter(XpRules::advancement),
			Codec.intRange(1, 100_000).optionalFieldOf("level_base", DEFAULT.levelBase).forGetter(XpRules::levelBase),
			Codec.intRange(0, 100_000).optionalFieldOf("level_step", DEFAULT.levelStep).forGetter(XpRules::levelStep),
			Codec.intRange(0, 10_000).optionalFieldOf("chest_opened", DEFAULT.chestOpened).forGetter(XpRules::chestOpened)
	).apply(instance, XpRules::new));

	/** 상자 경험치는 기본값(이전 저장 데이터·테스트 호환). */
	public XpRules(int hostileKill, int oreMined, int advancement, int levelBase, int levelStep) {
		this(hostileKill, oreMined, advancement, levelBase, levelStep, 15);
	}

	/** 레벨 0에서 해당 레벨에 도달하기까지 필요한 누적 경험치. */
	public long totalXpForLevel(int level) {
		long n = level;
		return n * levelBase + (long) levelStep * n * (n - 1) / 2;
	}
}
