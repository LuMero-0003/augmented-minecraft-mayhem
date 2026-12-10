package com.mayhem.augment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.Identifier;

/**
 * 플레이어별 증강 상태(불변). 서버에서만 수정하며 플레이어 데이터에 영구 저장되고 사망 시에도 유지된다.
 * 새 게임이 시작되면(game_id가 바뀌면) 전부 초기화된다.
 *
 * @param owned     보유 증강과 중첩 수
 * @param seen      이번 게임에서 한 번이라도 제시된 증강(중복 등장 방지)
 * @param tokens    아직 열지 않은 증강 선택권 수
 * @param offer     현재 열려 있는 후보(없으면 empty)
 * @param xp        누적 증강 경험치(줄어들지 않음)
 * @param level     증강 레벨(레벨업마다 선택권 1개 지급)
 * @param fragments 증강 조각(상점 화폐)
 * @param rerolls   추가 리롤권(카드별 무료 리롤 1회를 쓴 뒤 사용)
 * @param gameId    이 데이터가 속한 게임 번호(GameState game_id)
 * @param ironStreak 연속으로 제시된 철 등급 후보 수(불운 보정 A5)
 * @param netheriteTokens 네더라이트 등급 선택권 수(A4: 보스 최초 처치·네더라이트 주괴 사용, 일반 선택권보다 먼저 열림)
 * @param ingotUses   이번 게임에서 네더라이트 주괴로 선택권을 받은 횟수(다음 비용 = 2^횟수)
 * @param bossRewards 이번 게임에서 처치 보상을 받은 보스 종류(종류마다 1회)
 * @param nextOffer   연금술: 다음 일반 선택권의 등급·장 수(쓰면 비움)
 */
public record PlayerAugmentData(Map<Identifier, Integer> owned, Set<Identifier> seen, int tokens,
		Optional<AugmentOffer> offer, int xp, int level, int fragments, int rerolls, int gameId, int ironStreak,
		int netheriteTokens, int ingotUses, Set<Identifier> bossRewards, Optional<NextOffer> nextOffer) {
	/** 연금술 효과가 정한 다음 후보 형식. */
	public record NextOffer(AugmentTier tier, int slots) {
		public static final Codec<NextOffer> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				AugmentTier.CODEC.fieldOf("tier").forGetter(NextOffer::tier),
				Codec.intRange(1, 3).fieldOf("slots").forGetter(NextOffer::slots)
		).apply(instance, NextOffer::new));
	}

	public static final PlayerAugmentData EMPTY = new PlayerAugmentData(Map.of(), Set.of(), 0, Optional.empty());

	public static final Codec<PlayerAugmentData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.unboundedMap(Identifier.CODEC, Codec.intRange(1, 99)).optionalFieldOf("owned", Map.of())
					.forGetter(PlayerAugmentData::owned),
			Identifier.CODEC.listOf().<Set<Identifier>>xmap(LinkedHashSet::new, List::copyOf)
					.optionalFieldOf("seen", Set.of()).forGetter(PlayerAugmentData::seen),
			Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("tokens", 0).forGetter(PlayerAugmentData::tokens),
			AugmentOffer.CODEC.optionalFieldOf("offer").forGetter(PlayerAugmentData::offer),
			// 이후 단계에서 추가된 필드: 이전 저장 데이터에는 없으므로 0으로 읽는다.
			Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("xp", 0).forGetter(PlayerAugmentData::xp),
			Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("level", 0).forGetter(PlayerAugmentData::level),
			Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("fragments", 0).forGetter(PlayerAugmentData::fragments),
			Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("rerolls", 0).forGetter(PlayerAugmentData::rerolls),
			Codec.INT.optionalFieldOf("game_id", 0).forGetter(PlayerAugmentData::gameId),
			Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("iron_streak", 0).forGetter(PlayerAugmentData::ironStreak),
			Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("netherite_tokens", 0)
					.forGetter(PlayerAugmentData::netheriteTokens),
			Codec.intRange(0, 62).optionalFieldOf("ingot_uses", 0).forGetter(PlayerAugmentData::ingotUses),
			Identifier.CODEC.listOf().<Set<Identifier>>xmap(LinkedHashSet::new, List::copyOf)
					.optionalFieldOf("boss_rewards", Set.of()).forGetter(PlayerAugmentData::bossRewards),
			NextOffer.CODEC.optionalFieldOf("next_offer").forGetter(PlayerAugmentData::nextOffer)
	).apply(instance, PlayerAugmentData::new));

	public PlayerAugmentData {
		owned = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(owned));
		seen = java.util.Collections.unmodifiableSet(new LinkedHashSet<>(seen));
		bossRewards = java.util.Collections.unmodifiableSet(new LinkedHashSet<>(bossRewards));
	}

	public PlayerAugmentData(Map<Identifier, Integer> owned, Set<Identifier> seen, int tokens,
			Optional<AugmentOffer> offer) {
		this(owned, seen, tokens, offer, 0, 0, 0, 0, 0, 0, 0, 0, Set.of(), Optional.empty());
	}

	/** 새 게임용 빈 데이터. */
	public static PlayerAugmentData fresh(int gameId) {
		return new PlayerAugmentData(Map.of(), Set.of(), 0, Optional.empty(), 0, 0, 0, 0, gameId, 0, 0, 0, Set.of(), Optional.empty());
	}

	public int stacks(Identifier augment) {
		return owned.getOrDefault(augment, 0);
	}

	public PlayerAugmentData withTokens(int tokens) {
		return new PlayerAugmentData(owned, seen, tokens, offer, xp, level, fragments, rerolls, gameId, ironStreak,
				netheriteTokens, ingotUses, bossRewards, nextOffer);
	}

	public PlayerAugmentData withOffer(Optional<AugmentOffer> offer) {
		return new PlayerAugmentData(owned, seen, tokens, offer, xp, level, fragments, rerolls, gameId, ironStreak,
				netheriteTokens, ingotUses, bossRewards, nextOffer);
	}

	public PlayerAugmentData withSeen(Set<Identifier> added) {
		Set<Identifier> copy = new LinkedHashSet<>(seen);
		copy.addAll(added);
		return new PlayerAugmentData(owned, copy, tokens, offer, xp, level, fragments, rerolls, gameId, ironStreak,
				netheriteTokens, ingotUses, bossRewards, nextOffer);
	}

	public PlayerAugmentData withAddedStack(Identifier augment) {
		Map<Identifier, Integer> copy = new LinkedHashMap<>(owned);
		copy.merge(augment, 1, Integer::sum);
		return new PlayerAugmentData(copy, seen, tokens, offer, xp, level, fragments, rerolls, gameId, ironStreak,
				netheriteTokens, ingotUses, bossRewards, nextOffer);
	}

	/** 보유 중첩을 count만큼 줄인다(0이 되면 목록에서 뺀다). */
	public PlayerAugmentData withRemovedStacks(Identifier augment, int count) {
		Map<Identifier, Integer> copy = new LinkedHashMap<>(owned);
		int left = copy.getOrDefault(augment, 0) - count;
		if (left > 0) {
			copy.put(augment, left);
		} else {
			copy.remove(augment);
		}
		return new PlayerAugmentData(copy, seen, tokens, offer, xp, level, fragments, rerolls, gameId, ironStreak,
				netheriteTokens, ingotUses, bossRewards, nextOffer);
	}

	public PlayerAugmentData withFragments(int fragments) {
		return new PlayerAugmentData(owned, seen, tokens, offer, xp, level, fragments, rerolls, gameId, ironStreak,
				netheriteTokens, ingotUses, bossRewards, nextOffer);
	}

	public PlayerAugmentData withRerolls(int rerolls) {
		return new PlayerAugmentData(owned, seen, tokens, offer, xp, level, fragments, rerolls, gameId, ironStreak,
				netheriteTokens, ingotUses, bossRewards, nextOffer);
	}

	public PlayerAugmentData withXp(int xp, int level) {
		return new PlayerAugmentData(owned, seen, tokens, offer, xp, level, fragments, rerolls, gameId, ironStreak,
				netheriteTokens, ingotUses, bossRewards, nextOffer);
	}

	public PlayerAugmentData withIronStreak(int ironStreak) {
		return new PlayerAugmentData(owned, seen, tokens, offer, xp, level, fragments, rerolls, gameId, ironStreak,
				netheriteTokens, ingotUses, bossRewards, nextOffer);
	}

	public PlayerAugmentData withNetheriteTokens(int netheriteTokens) {
		return new PlayerAugmentData(owned, seen, tokens, offer, xp, level, fragments, rerolls, gameId, ironStreak,
				netheriteTokens, ingotUses, bossRewards, nextOffer);
	}

	public PlayerAugmentData withIngotUses(int ingotUses) {
		return new PlayerAugmentData(owned, seen, tokens, offer, xp, level, fragments, rerolls, gameId, ironStreak,
				netheriteTokens, ingotUses, bossRewards, nextOffer);
	}

	public PlayerAugmentData withBossReward(Identifier boss) {
		Set<Identifier> copy = new LinkedHashSet<>(bossRewards);
		copy.add(boss);
		return new PlayerAugmentData(owned, seen, tokens, offer, xp, level, fragments, rerolls, gameId, ironStreak,
				netheriteTokens, ingotUses, copy, nextOffer);
	}

	public PlayerAugmentData withNextOffer(Optional<NextOffer> nextOffer) {
		return new PlayerAugmentData(owned, seen, tokens, offer, xp, level, fragments, rerolls, gameId, ironStreak,
				netheriteTokens, ingotUses, bossRewards, nextOffer);
	}

	/** 보유 증강 전체를 바꾼다(폴리모프). */
	public PlayerAugmentData withOwned(Map<Identifier, Integer> owned) {
		return new PlayerAugmentData(owned, seen, tokens, offer, xp, level, fragments, rerolls, gameId, ironStreak,
				netheriteTokens, ingotUses, bossRewards, nextOffer);
	}
}
