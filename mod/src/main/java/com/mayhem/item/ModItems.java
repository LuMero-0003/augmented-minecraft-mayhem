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
	/** 귀속 표식(item/BoundItems): 버리기·다른 보관함에 넣기 불가, 사망해도 유지. 증강 grant_item의 components로 붙인다. */
	public static final DataComponentType<net.minecraft.util.Unit> BOUND = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE, Mayhem.id("bound"),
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

	/** 포션 합성(모루): 무기·방어구에 합성한 물약 효과(alchemy/ImbuedGear) */
	public static final DataComponentType<net.minecraft.world.item.alchemy.PotionContents> IMBUED_POTION = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE, Mayhem.id("imbued_potion"),
			DataComponentType.<net.minecraft.world.item.alchemy.PotionContents>builder()
					.persistent(net.minecraft.world.item.alchemy.PotionContents.CODEC)
					.networkSynchronized(net.minecraft.world.item.alchemy.PotionContents.STREAM_CODEC).build());
	/** 간이 대장간 현재 기능 순번(forge/PortableForge.Mode) */
	public static final DataComponentType<Integer> FORGE_MODE = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE, Mayhem.id("forge_mode"),
			DataComponentType.<Integer>builder().persistent(Codec.intRange(0, 15)).networkSynchronized(ByteBufCodecs.VAR_INT)
					.build());

	// ---- 강철(대장장이): 다이아몬드와 같은 성능, 내구도 1.5배 ----
	public static final net.minecraft.tags.TagKey<Item> STEEL_TOOL_MATERIALS = net.minecraft.tags.TagKey.create(
			Registries.ITEM, Mayhem.id("steel_tool_materials"));
	public static final net.minecraft.world.item.ToolMaterial STEEL_TOOL = new net.minecraft.world.item.ToolMaterial(
			net.minecraft.tags.BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 2342, 8.0F, 3.0F, 10, STEEL_TOOL_MATERIALS);
	public static final net.minecraft.world.item.equipment.ArmorMaterial STEEL_ARMOR = new net.minecraft.world.item.equipment.ArmorMaterial(
			50, net.minecraft.world.item.equipment.ArmorMaterials.DIAMOND.defense(), 10,
			net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_DIAMOND, 2.0F, 0.0F, STEEL_TOOL_MATERIALS,
			ResourceKey.create(net.minecraft.world.item.equipment.EquipmentAssets.ROOT_ID, Mayhem.id("steel")));
	public static final Item STEEL_INGOT = register("steel_ingot", new Item.Properties(), Item::new);
	public static final Item STEEL_SWORD = register("steel_sword", new Item.Properties().sword(STEEL_TOOL, 3.0F, -2.4F), Item::new);
	public static final Item STEEL_PICKAXE = register("steel_pickaxe", new Item.Properties().pickaxe(STEEL_TOOL, 1.0F, -2.8F), Item::new);
	public static final Item STEEL_AXE = register("steel_axe", new Item.Properties().axe(STEEL_TOOL, 5.0F, -3.0F),
			Item::new);
	public static final Item STEEL_SHOVEL = register("steel_shovel", new Item.Properties().shovel(STEEL_TOOL, 1.5F, -3.0F),
			Item::new);
	public static final Item STEEL_HOE = register("steel_hoe", new Item.Properties().hoe(STEEL_TOOL, -3.0F, 0.0F),
			Item::new);
	public static final Item STEEL_HELMET = armor("steel_helmet", net.minecraft.world.item.equipment.ArmorType.HELMET);
	public static final Item STEEL_CHESTPLATE = armor("steel_chestplate", net.minecraft.world.item.equipment.ArmorType.CHESTPLATE);
	public static final Item STEEL_LEGGINGS = armor("steel_leggings", net.minecraft.world.item.equipment.ArmorType.LEGGINGS);
	public static final Item STEEL_BOOTS = armor("steel_boots", net.minecraft.world.item.equipment.ArmorType.BOOTS);

	public static final Item PORTABLE_FORGE = register("portable_forge",
			new Item.Properties().stacksTo(1).component(FORGE_MODE, 0), com.mayhem.forge.PortableForgeItem::new);

	/** 짐꾼: 27칸 귀속 배낭(내용은 플레이어 첨부 mayhem:backpack) */
	public static final Item BACKPACK = register("backpack",
			new Item.Properties().stacksTo(1).component(BOUND, net.minecraft.util.Unit.INSTANCE), BackpackItem::new);
	/** 강태공: 특별한 물고기(상점 판매용) */
	public static final Item LEGENDARY_FISH = register("legendary_fish",
			new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.RARE)
					.component(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true), Item::new);

	/** 붐박스 현재 음반 순번(music/Musician.songs) */
	public static final DataComponentType<Integer> BOOMBOX_TRACK = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE, Mayhem.id("boombox_track"),
			DataComponentType.<Integer>builder().persistent(Codec.intRange(0, 1023)).networkSynchronized(ByteBufCodecs.VAR_INT)
					.build());
	/** 음악가: 붐박스(귀속은 증강 grant_item components) */
	public static final Item BOOMBOX = register("boombox", new Item.Properties().stacksTo(1)
			.component(BOOMBOX_TRACK, 0), com.mayhem.music.BoomboxItem::new);
	/** 휴대용 작업대 */
	public static final Item PORTABLE_WORKBENCH = register("portable_workbench", new Item.Properties().stacksTo(1),
			PortableWorkbenchItem::new);
	/** 피리 부는 사나이의 뿔피리(모델은 바닐라 염소 뿔) */
	public static final Item PIPER_HORN = register("piper_horn", new Item.Properties().stacksTo(1), PiperHornItem::new);
	/** 왕관의 무게: 금 투구 성능, 모습은 장비 에셋 mayhem:golden_crown */
	public static final net.minecraft.world.item.equipment.ArmorMaterial CROWN_ARMOR = new net.minecraft.world.item.equipment.ArmorMaterial(
			net.minecraft.world.item.equipment.ArmorMaterials.GOLD.durability(),
			net.minecraft.world.item.equipment.ArmorMaterials.GOLD.defense(),
			net.minecraft.world.item.equipment.ArmorMaterials.GOLD.enchantmentValue(),
			net.minecraft.world.item.equipment.ArmorMaterials.GOLD.equipSound(), 0.0F, 0.0F,
			net.minecraft.world.item.equipment.ArmorMaterials.GOLD.repairIngredient(),
			ResourceKey.create(net.minecraft.world.item.equipment.EquipmentAssets.ROOT_ID, Mayhem.id("golden_crown")));
	public static final Item GOLDEN_CROWN = register("golden_crown", new Item.Properties()
			.humanoidArmor(CROWN_ARMOR, net.minecraft.world.item.equipment.ArmorType.HELMET)
			.component(net.minecraft.core.component.DataComponents.UNBREAKABLE, net.minecraft.util.Unit.INSTANCE)
			.component(BOUND, net.minecraft.util.Unit.INSTANCE)
			.rarity(net.minecraft.world.item.Rarity.EPIC), GoldenCrownItem::new);

	/** 떠돌이 음유시인의 수금(모델은 바닐라 염소 뿔 임시) */
	public static final Item BARD_LYRE = register("bard_lyre", new Item.Properties().stacksTo(1), BardLyreItem::new);
	/** 귀환 주문서(모델은 바닐라 종이 임시) */
	public static final Item RECALL_SCROLL = register("recall_scroll", new Item.Properties().stacksTo(16), RecallScrollItem::new);

	/**
	 * 단검(2026-12-13 메모): 같은 재료 검의 피해 절반(검 총 피해 4 + 재료 보너스의 절반), 공격 속도 2배(1.6 → 3.2),
	 * 엔티티 상호작용 거리 −1. 태그 mayhem:daggers. 검 전용 증강 보너스는 50%만 받는다(ScaledEffects).
	 */
	public static final net.minecraft.tags.TagKey<Item> DAGGERS = net.minecraft.tags.TagKey.create(Registries.ITEM, Mayhem.id("daggers"));
	public static final Item WOODEN_DAGGER = dagger("wooden_dagger", net.minecraft.world.item.ToolMaterial.WOOD, new Item.Properties());
	public static final Item STONE_DAGGER = dagger("stone_dagger", net.minecraft.world.item.ToolMaterial.STONE, new Item.Properties());
	public static final Item IRON_DAGGER = dagger("iron_dagger", net.minecraft.world.item.ToolMaterial.IRON, new Item.Properties());
	public static final Item GOLDEN_DAGGER = dagger("golden_dagger", net.minecraft.world.item.ToolMaterial.GOLD, new Item.Properties());
	public static final Item DIAMOND_DAGGER = dagger("diamond_dagger", net.minecraft.world.item.ToolMaterial.DIAMOND, new Item.Properties());
	public static final Item NETHERITE_DAGGER = dagger("netherite_dagger", net.minecraft.world.item.ToolMaterial.NETHERITE,
			new Item.Properties().fireResistant());
	public static final Item STEEL_DAGGER = dagger("steel_dagger", STEEL_TOOL, new Item.Properties());

	/**
	 * 엑스칼리버(2026-12-15): 공격 피해 10(1 + 5 + 네더라이트 4)·공격 속도 1.6, 부서지지 않음. 모습은 Blender 메시를 그대로
	 * 그린다(클라이언트 item/ExcaliburRenderer, 원본 design/models/excalibur).
	 */
	public static final Item EXCALIBUR = register("excalibur", new Item.Properties()
			.sword(net.minecraft.world.item.ToolMaterial.NETHERITE, 5.0F, -2.4F).fireResistant()
			.component(net.minecraft.core.component.DataComponents.UNBREAKABLE, net.minecraft.util.Unit.INSTANCE)
			.rarity(net.minecraft.world.item.Rarity.EPIC), Item::new);

	/** 검 또는 단검(쌍검·공중 베기·회전 베기 판정) */
	public static boolean isBlade(net.minecraft.world.item.ItemStack stack) {
		return stack.is(net.minecraft.tags.ItemTags.SWORDS) || stack.is(DAGGERS);
	}

	private static Item dagger(String path, net.minecraft.world.item.ToolMaterial material, Item.Properties properties) {
		float bonus = material.attackDamageBonus();
		// 검(바닐라 sword 3.0F, -2.4F)의 총 피해 1 + 3 + bonus의 절반 → 모디파이어 = (2 + bonus) / 2
		float damage = (2F + bonus) / 2F;
		var attributes = net.minecraft.world.item.component.ItemAttributeModifiers.builder()
				.add(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE,
						new net.minecraft.world.entity.ai.attributes.AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, damage,
								net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE),
						net.minecraft.world.entity.EquipmentSlotGroup.MAINHAND)
				.add(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED,
						new net.minecraft.world.entity.ai.attributes.AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -0.8,
								net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE),
						net.minecraft.world.entity.EquipmentSlotGroup.MAINHAND)
				.add(net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE,
						new net.minecraft.world.entity.ai.attributes.AttributeModifier(Mayhem.id("dagger_range"), -1,
								net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE),
						net.minecraft.world.entity.EquipmentSlotGroup.MAINHAND)
				.build();
		return register(path, properties.sword(material, 3.0F, -2.4F).attributes(attributes), Item::new);
	}

	private static Item armor(String path, net.minecraft.world.item.equipment.ArmorType type) {
		return register(path, new Item.Properties().humanoidArmor(STEEL_ARMOR, type), Item::new);
	}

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
