package com.mayhem.monster;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;

/**
 * 몬스터 강화 대상. "#ns:tag"는 엔티티 타입 태그(그룹 강화), "ns:id"는 개별 몬스터(고유 강화).
 */
public sealed interface MonsterTarget {
	Codec<MonsterTarget> CODEC = Codec.STRING.comapFlatMap(MonsterTarget::parse, MonsterTarget::asString);

	boolean matches(EntityType<?> type);

	String asString();

	static DataResult<MonsterTarget> parse(String value) {
		boolean tag = value.startsWith("#");
		return Identifier.read(tag ? value.substring(1) : value).map(id -> tag
				? new Group(TagKey.create(Registries.ENTITY_TYPE, id))
				: new Single(id));
	}

	record Group(TagKey<EntityType<?>> tag) implements MonsterTarget {
		@Override
		public boolean matches(EntityType<?> type) {
			return type.builtInRegistryHolder().is(tag);
		}

		@Override
		public String asString() {
			return "#" + tag.location();
		}
	}

	record Single(Identifier id) implements MonsterTarget {
		@Override
		public boolean matches(EntityType<?> type) {
			return BuiltInRegistries.ENTITY_TYPE.getKey(type).equals(id);
		}

		@Override
		public String asString() {
			return id.toString();
		}
	}
}
