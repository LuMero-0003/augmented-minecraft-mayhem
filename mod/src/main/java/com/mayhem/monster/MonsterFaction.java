package com.mayhem.monster;

import com.mayhem.Mayhem;
import com.mayhem.game.GameState;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * 몬스터 진영 상태(서버 전역 SavedData {@code mayhem:monster_faction}). 그룹별 획득 증강·단련 중첩·봉인 목록과
 * 뽑은 라운드 수. 게임 id가 바뀌면 {@link #get}이 비운다.
 */
public final class MonsterFaction extends SavedData {
	public static final Codec<MonsterFaction> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.INT.optionalFieldOf("game_id", -1).forGetter(f -> f.gameId),
			Codec.INT.optionalFieldOf("rounds", 0).forGetter(f -> f.rounds),
			Codec.LONG.optionalFieldOf("last_round_tick", 0L).forGetter(f -> f.lastRoundTick),
			Codec.INT.optionalFieldOf("next_threshold", 3).forGetter(f -> f.nextThreshold),
			Codec.INT.optionalFieldOf("version", 0).forGetter(f -> f.version),
			Codec.unboundedMap(Identifier.CODEC, Identifier.CODEC.listOf()).optionalFieldOf("owned", Map.of())
					.forGetter(f -> f.owned),
			Codec.unboundedMap(Identifier.CODEC, Codec.INT).optionalFieldOf("forge", Map.of()).forGetter(f -> f.forge),
			Codec.unboundedMap(Identifier.CODEC, Identifier.CODEC.listOf()).optionalFieldOf("sealed", Map.of())
					.forGetter(f -> f.sealedForCodec())
	).apply(instance, MonsterFaction::new));

	public static final SavedDataType<MonsterFaction> TYPE = new SavedDataType<>(Mayhem.id("monster_faction"),
			MonsterFaction::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	private int gameId;
	private int rounds;
	private long lastRoundTick;
	private int nextThreshold;
	private int version;
	private final Map<Identifier, List<Identifier>> owned = new HashMap<>();
	private final Map<Identifier, Integer> forge = new HashMap<>();
	private final Map<Identifier, Set<Identifier>> sealed = new HashMap<>();

	private MonsterFaction() {
		this(-1, 0, 0L, 3, 0, Map.of(), Map.of(), Map.of());
	}

	private MonsterFaction(int gameId, int rounds, long lastRoundTick, int nextThreshold, int version,
			Map<Identifier, List<Identifier>> owned, Map<Identifier, Integer> forge, Map<Identifier, List<Identifier>> sealed) {
		this.gameId = gameId;
		this.rounds = rounds;
		this.lastRoundTick = lastRoundTick;
		this.nextThreshold = nextThreshold;
		this.version = version;
		owned.forEach((g, list) -> this.owned.put(g, new ArrayList<>(list)));
		this.forge.putAll(forge);
		sealed.forEach((g, list) -> this.sealed.put(g, new LinkedHashSet<>(list)));
	}

	/** 지금 게임의 진영 상태. 다른 게임의 기록이면 비우고 돌려준다. */
	public static MonsterFaction get(MinecraftServer server) {
		MonsterFaction faction = server.getDataStorage().computeIfAbsent(TYPE);
		GameState state = GameState.get(server);
		if (faction.gameId != state.gameId()) {
			faction.resetFor(state.gameId(), state.monsterRules().firstThreshold());
		}
		return faction;
	}

	public void resetFor(int gameId, int firstThreshold) {
		this.gameId = gameId;
		rounds = 0;
		lastRoundTick = 0;
		nextThreshold = firstThreshold;
		owned.clear();
		forge.clear();
		sealed.clear();
		changed();
	}

	public int gameId() {
		return gameId;
	}

	public int rounds() {
		return rounds;
	}

	public long lastRoundTick() {
		return lastRoundTick;
	}

	public int nextThreshold() {
		return nextThreshold;
	}

	/** 바뀔 때마다 1씩 오른다. 몹 표식과 비교해 다시 맞출지 정한다. */
	public int version() {
		return version;
	}

	public List<Identifier> owned(Identifier group) {
		return List.copyOf(owned.getOrDefault(group, List.of()));
	}

	public boolean owns(Identifier group, Identifier augment) {
		return owned.getOrDefault(group, List.of()).contains(augment);
	}

	public int forge(Identifier group) {
		return forge.getOrDefault(group, 0);
	}

	public Set<Identifier> sealed(Identifier group) {
		return Set.copyOf(sealed.getOrDefault(group, Set.of()));
	}

	public void addOwned(Identifier group, Identifier augment) {
		owned.computeIfAbsent(group, g -> new ArrayList<>()).add(augment);
		changed();
	}

	public void addForge(Identifier group) {
		forge.merge(group, 1, Integer::sum);
		changed();
	}

	public void seal(Identifier group, Identifier augment) {
		sealed.computeIfAbsent(group, g -> new LinkedHashSet<>()).add(augment);
		changed();
	}

	public void recordRound(long elapsedTicks, int nextThreshold) {
		rounds++;
		lastRoundTick = elapsedTicks;
		this.nextThreshold = nextThreshold;
		changed();
	}

	private Map<Identifier, List<Identifier>> sealedForCodec() {
		Map<Identifier, List<Identifier>> out = new HashMap<>();
		sealed.forEach((g, set) -> out.put(g, List.copyOf(set)));
		return out;
	}

	private void changed() {
		version++;
		setDirty();
	}
}
