package com.mayhem.item;

import com.mayhem.Mayhem;
import com.mojang.serialization.Codec;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

/** 모드 아이템·데이터 컴포넌트 등록. */
public final class ModItems {
	/** 탐험가의 나침반이 고른 목표 구조물 순번(ExplorerCompassItem.TARGETS). */
	public static final DataComponentType<Integer> EXPLORER_TARGET = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE, Mayhem.id("explorer_target"),
			DataComponentType.<Integer>builder().persistent(Codec.intRange(0, 255)).networkSynchronized(ByteBufCodecs.VAR_INT)
					.build());

	/** 성장하는 곡괭이 표식(mining/GrowingPickaxe). 증강 grant_item의 components로 붙인다. */
	/** 표식: 이 아이템은 사용해도 줄지 않는다(탐험가 9단계 폭죽, mixin/FireworkInfiniteMixin). */
	public static final DataComponentType<net.minecraft.util.Unit> INFINITE = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE, Mayhem.id("infinite"),
			DataComponentType.<net.minecraft.util.Unit>builder().persistent(net.minecraft.util.Unit.CODEC)
					.networkSynchronized(net.minecraft.util.Unit.STREAM_CODEC).build());
	public static final DataComponentType<net.minecraft.util.Unit> GROWING_PICKAXE = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE, Mayhem.id("growing_pickaxe"),
			DataComponentType.<net.minecraft.util.Unit>builder().persistent(net.minecraft.util.Unit.CODEC)
					.networkSynchronized(net.minecraft.util.Unit.STREAM_CODEC).build());

	public static final Item EXPLORER_COMPASS = register("explorer_compass",
			new Item.Properties().stacksTo(1).component(EXPLORER_TARGET, 0), ExplorerCompassItem::new);
	public static final Item PORTABLE_ANVIL = register("portable_anvil", new Item.Properties().stacksTo(1),
			PortableAnvilItem::new);

	private ModItems() {
	}

	private static Item register(String path, Item.Properties properties,
			java.util.function.Function<Item.Properties, Item> factory) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Mayhem.id(path));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
	}

	/** 클래스 로딩으로 등록을 확정한다. */
	public static void register() {
	}
}
