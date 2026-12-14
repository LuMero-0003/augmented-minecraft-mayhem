package com.mayhem.augment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * 증강 경험치 획득량과 레벨 곡선(임시 수치). 관리자 설정 값이므로 GameState에 저장한다.
 * 레벨 L → L+1에 필요한 경험치 = levelBase + levelStep × L. chestOpened는 전리품 상자를 처음 열 때(첫 발견).
 * 2026-12-13: 저장 키를 chest_opened → chest_first_found로 바꿔 예전 기본값 15가 저장된 월드도 새 기본값 30을 쓴다.
 * 몹 처치 경험치 = 기본 최대 체력 / 20 × hostileKill(적대) 또는 passiveKill(평화·중립, 자연 스폰만), 최소 1.
 * 광석은 데이터팩 {@code ore_xp}에 적힌 값, 없으면 oreMined(작물 수확 경험치도 이 값). advancementChallenge는
 * 도전(보라색) 발전과제. startTokens는 게임 시작 시 참가자 전원에게 주는 일반 선택권.
 */
public record XpRules(int hostileKill, int oreMined, int advancement, int levelBase, int levelStep, int chestOpened,
		int passiveKill, int advancementChallenge, int startTokens, int multiplierPercent) {
	/** 2026-12-13: 전리품 상자 15 → 30(첫 발견만), 획득 배율 multiplierPercent(0~1000%, 관리자 메뉴) */
	public static final XpRules DEFAULT = new XpRules(10, 3, 25, 50, 25, 30, 2, 100, 1, 100);

	public static final Codec<XpRules> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.intRange(0, 10_000).optionalFieldOf("hostile_kill", DEFAULT.hostileKill).forGetter(XpRules::hostileKill),
			Codec.intRange(0, 10_000).optionalFieldOf("ore_mined", DEFAULT.oreMined).forGetter(XpRules::oreMined),
			Codec.intRange(0, 10_000).optionalFieldOf("advancement", DEFAULT.advancement).forGetter(XpRules::advancement),
			Codec.intRange(1, 100_000).optionalFieldOf("level_base", DEFAULT.levelBase).forGetter(XpRules::levelBase),
			Codec.intRange(0, 100_000).optionalFieldOf("level_step", DEFAULT.levelStep).forGetter(XpRules::levelStep),
			Codec.intRange(0, 10_000).optionalFieldOf("chest_first_found", DEFAULT.chestOpened).forGetter(XpRules::chestOpened),
			Codec.intRange(0, 10_000).optionalFieldOf("passive_kill", DEFAULT.passiveKill).forGetter(XpRules::passiveKill),
			Codec.intRange(0, 10_000).optionalFieldOf("advancement_challenge", DEFAULT.advancementChallenge)
					.forGetter(XpRules::advancementChallenge),
			Codec.intRange(0, 10).optionalFieldOf("start_tokens", DEFAULT.startTokens).forGetter(XpRules::startTokens),
			// 2026-12-14: 획득 배율이 저장되지 않아 서버를 다시 켜면 100%로 돌아가던 문제
			Codec.intRange(0, 1000).optionalFieldOf("multiplier_percent", DEFAULT.multiplierPercent)
					.forGetter(XpRules::multiplierPercent)
	).apply(instance, XpRules::new));

	public XpRules(int hostileKill, int oreMined, int advancement, int levelBase, int levelStep, int chestOpened,
			int passiveKill, int advancementChallenge, int startTokens) {
		this(hostileKill, oreMined, advancement, levelBase, levelStep, chestOpened, passiveKill, advancementChallenge,
				startTokens, DEFAULT.multiplierPercent);
	}

	/** 새 항목은 기본값(이전 호출·테스트 호환). */
	public XpRules(int hostileKill, int oreMined, int advancement, int levelBase, int levelStep, int chestOpened) {
		this(hostileKill, oreMined, advancement, levelBase, levelStep, chestOpened,
				DEFAULT.passiveKill, DEFAULT.advancementChallenge, DEFAULT.startTokens, DEFAULT.multiplierPercent);
	}

	public XpRules(int hostileKill, int oreMined, int advancement, int levelBase, int levelStep) {
		this(hostileKill, oreMined, advancement, levelBase, levelStep, DEFAULT.chestOpened);
	}

	/** 레벨 0에서 해당 레벨에 도달하기까지 필요한 누적 경험치. */
	public long totalXpForLevel(int level) {
		long n = level;
		return n * levelBase + (long) levelStep * n * (n - 1) / 2;
	}
}
