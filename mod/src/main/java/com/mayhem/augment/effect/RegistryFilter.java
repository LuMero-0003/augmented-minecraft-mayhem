package com.mayhem.augment.effect;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** 효과 조건용 블록·아이템 필터. JSON 문자열 "#ns:tag"(태그) 또는 "ns:id"(개별). */
public record RegistryFilter(Identifier id, boolean tag) {
	public static final Codec<RegistryFilter> CODEC = Codec.STRING.comapFlatMap(RegistryFilter::parse,
			RegistryFilter::toString);

	private static DataResult<RegistryFilter> parse(String text) {
		boolean tag = text.startsWith("#");
		Identifier id = Identifier.tryParse(tag ? text.substring(1) : text);
		return id == null ? DataResult.error(() -> "Invalid block/item filter: " + text)
				: DataResult.success(new RegistryFilter(id, tag));
	}

	public boolean matches(BlockState state) {
		return tag ? state.is(TagKey.create(Registries.BLOCK, id))
				: state.typeHolder().unwrapKey().map(key -> key.identifier().equals(id)).orElse(false);
	}

	public boolean matches(net.minecraft.world.entity.EntityType<?> type) {
		return tag ? type.builtInRegistryHolder().is(TagKey.create(Registries.ENTITY_TYPE, id))
				: net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type).equals(id);
	}

	public boolean matches(ItemStack stack) {
		return tag ? stack.is(TagKey.create(Registries.ITEM, id))
				: stack.typeHolder().unwrapKey().map(key -> key.identifier().equals(id)).orElse(false);
	}

	@Override
	public String toString() {
		return (tag ? "#" : "") + id;
	}
}
