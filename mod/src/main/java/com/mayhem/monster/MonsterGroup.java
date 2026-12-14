package com.mayhem.monster;

import com.mayhem.Mayhem;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;

/**
 * 몬스터 진영 그룹. 경로: data/&lt;ns&gt;/mayhem/monster_group/&lt;id&gt;.json, 이름 키 monster_group.&lt;ns&gt;.&lt;id&gt;.
 * 특수 그룹 {@link #ALL}(entities 비움)은 모든 적대 몹 공용. 몹은 {@code all}이 아닌 그룹 중
 * order가 가장 작은 첫 매치 하나에 속한다.
 *
 * @param entities 엔티티 id 또는 #태그
 * @param order    겹칠 때 우선순위(작을수록 먼저), 진영 뽑기 순서도 이 값
 */
public record MonsterGroup(List<MonsterTarget> entities, int order) {
	public static final ResourceKey<Registry<MonsterGroup>> KEY = ResourceKey.createRegistryKey(Mayhem.id("monster_group"));
	public static final Identifier ALL = Mayhem.id("all");

	public static final Codec<MonsterGroup> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			MonsterTarget.CODEC.listOf().optionalFieldOf("entities", List.of()).forGetter(MonsterGroup::entities),
			Codec.INT.optionalFieldOf("order", 10).forGetter(MonsterGroup::order)
	).apply(instance, MonsterGroup::new));

	public boolean matches(EntityType<?> type) {
		return entities.stream().anyMatch(t -> t.matches(type));
	}

	public static HolderLookup.RegistryLookup<MonsterGroup> lookup(MinecraftServer server) {
		return server.reloadableRegistries().lookup().lookupOrThrow(KEY);
	}

	/** 공용 그룹을 맨 앞에, 나머지는 order·id 순. 진영 뽑기·표시 순서. */
	public static List<Identifier> ordered(MinecraftServer server) {
		return lookup(server).listElements()
				.sorted(Comparator.<net.minecraft.core.Holder.Reference<MonsterGroup>>comparingInt(
								h -> h.key().identifier().equals(ALL) ? Integer.MIN_VALUE : h.value().order())
						.thenComparing(h -> h.key().identifier().toString()))
				.map(h -> h.key().identifier()).toList();
	}

	/** 이 엔티티 종류가 속한 그룹({@link #ALL} 제외). */
	public static Optional<Identifier> groupOf(MinecraftServer server, EntityType<?> type) {
		return lookup(server).listElements()
				.filter(h -> !h.key().identifier().equals(ALL) && h.value().matches(type))
				.min(Comparator.<net.minecraft.core.Holder.Reference<MonsterGroup>>comparingInt(h -> h.value().order())
						.thenComparing(h -> h.key().identifier().toString()))
				.map(h -> h.key().identifier());
	}
}
