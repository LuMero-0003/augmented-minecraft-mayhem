package com.mayhem.network;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentTier;
import com.mayhem.game.GameState;
import com.mayhem.monster.MonsterAugments;
import com.mayhem.monster.MonsterDraft;
import com.mayhem.monster.MonsterFaction;
import com.mayhem.monster.MonsterGroup;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;

/**
 * S2C: 몬스터 진영 현황(H 메뉴 몬스터 탭). 현황 요청(ROSTER)마다 같이 보낸다.
 * visible = 진영 뽑기가 의미 있는 상황(야생·몬스터 강화 켜짐·평화로움 아님). ticksToFloor = 다음 라운드까지 남은 진행 tick(기준을 넘었으면 최소 간격, 아니면 바닥값).
 */
public record MonsterFactionPayload(boolean visible, int rounds, double average, int nextThreshold, long ticksToFloor,
		List<Group> groups) implements CustomPacketPayload {
	public static final Type<MonsterFactionPayload> TYPE = new Type<>(Mayhem.id("monster_faction"));
	public static final MonsterFactionPayload EMPTY = new MonsterFactionPayload(false, 0, 0, 0, 0, List.of());

	private static final StreamCodec<ByteBuf, AugmentTier> TIER = ByteBufCodecs.idMapper(i -> AugmentTier.values()[i],
			AugmentTier::ordinal);

	/** 그룹 한 줄: 획득 증강(순서대로)과 등급, 단련 중첩, 봉인 증강. */
	public record Group(Identifier id, List<Identifier> owned, List<AugmentTier> tiers, int forge, List<Identifier> sealed) {
		public static final StreamCodec<ByteBuf, Group> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, Group::id,
				Identifier.STREAM_CODEC.apply(ByteBufCodecs.list(256)), Group::owned,
				TIER.apply(ByteBufCodecs.list(256)), Group::tiers,
				ByteBufCodecs.VAR_INT, Group::forge,
				Identifier.STREAM_CODEC.apply(ByteBufCodecs.list(256)), Group::sealed,
				Group::new);
	}

	public static final StreamCodec<ByteBuf, MonsterFactionPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, MonsterFactionPayload::visible,
			ByteBufCodecs.VAR_INT, MonsterFactionPayload::rounds,
			ByteBufCodecs.DOUBLE, MonsterFactionPayload::average,
			ByteBufCodecs.VAR_INT, MonsterFactionPayload::nextThreshold,
			ByteBufCodecs.VAR_LONG, MonsterFactionPayload::ticksToFloor,
			Group.CODEC.apply(ByteBufCodecs.list(64)), MonsterFactionPayload::groups,
			MonsterFactionPayload::new);

	/** 서버의 현재 진영 상태로 만든다. 진영이 꺼진 상황이면 EMPTY. */
	public static MonsterFactionPayload of(MinecraftServer server) {
		if (!MonsterDraft.visible(server)) {
			return EMPTY;
		}
		GameState state = GameState.get(server);
		MonsterFaction faction = MonsterFaction.get(server);
		var lookup = MonsterAugments.lookup(server);
		List<Group> groups = new ArrayList<>();
		for (Identifier id : MonsterGroup.ordered(server)) {
			List<Identifier> owned = faction.owned(id);
			List<AugmentTier> tiers = owned.stream().map(a -> lookup.get(ResourceKey.create(MonsterAugments.KEY, a))
					.map(h -> h.value().tier()).orElse(AugmentTier.IRON)).toList();
			groups.add(new Group(id, owned, tiers, faction.forge(id), faction.sealed(id).stream().sorted().toList()));
		}
		double average = MonsterAugments.averageOwned(server);
		long toNext = MonsterDraft.ticksToNext(state.monsterRules(), average, faction.nextThreshold(), state.elapsedTicks(),
				faction.lastRoundTick());
		return new MonsterFactionPayload(true, faction.rounds(), average, faction.nextThreshold(), toNext, groups);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
