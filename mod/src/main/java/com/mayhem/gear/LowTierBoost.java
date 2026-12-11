package com.mayhem.gear;

import com.mayhem.Mayhem;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.StatFormatter;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 쓰레기를 보물로(에메랄드): 속성 {@code mayhem:low_tier_boost}(배율)만큼 철 티어 이하 장비가 좋아진다.
 * <ul>
 * <li>무기(태그 {@code mayhem:low_tier_weapons}, 주 손): 그 무기의 공격력 수치 × 배율을 더함</li>
 * <li>도구(태그 {@code mayhem:low_tier_tools}, 주 손): 블록 파괴 속도 × (1 + 배율)</li>
 * <li>방어구(태그 {@code mayhem:low_tier_armor}): 입은 조각의 방어·방어 강도 수치 × 배율을 더함</li>
 * </ul>
 * {@link #PERIOD} tick마다 transient 모디파이어로 다시 계산한다.
 * 획득 조건용 통계 {@code mayhem:low_tier_enchant}: 태그 {@code mayhem:low_tier_gear} 장비에 마법 부여대 3번째 칸으로 부여한 횟수.
 */
public final class LowTierBoost {
	public static final int PERIOD = 10;
	public static final Holder<Attribute> ATTRIBUTE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("low_tier_boost"), new RangedAttribute("attribute.name.mayhem.low_tier_boost", 0.0, 0.0, 5.0));
	public static final TagKey<Item> WEAPONS = tag("low_tier_weapons");
	public static final TagKey<Item> TOOLS = tag("low_tier_tools");
	public static final TagKey<Item> ARMOR = tag("low_tier_armor");
	public static final TagKey<Item> GEAR = tag("low_tier_gear");
	public static final Identifier ENCHANT_STAT = Mayhem.id("low_tier_enchant");
	private static final Identifier MODIFIER = Mayhem.id("low_tier_boost");
	private static final EquipmentSlot[] ARMOR_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
			EquipmentSlot.FEET};

	private LowTierBoost() {
	}

	private static TagKey<Item> tag(String name) {
		return TagKey.create(Registries.ITEM, Mayhem.id(name));
	}

	public static void register() {
		Registry.register(BuiltInRegistries.CUSTOM_STAT, ENCHANT_STAT, ENCHANT_STAT);
		Stats.CUSTOM.get(ENCHANT_STAT, StatFormatter.DEFAULT);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PERIOD == 0) {
				server.getPlayerList().getPlayers().forEach(LowTierBoost::update);
			}
		});
	}

	public static void update(ServerPlayer player) {
		double boost = player.getAttributeValue(ATTRIBUTE);
		double damage = 0;
		double breakSpeed = 0;
		double armor = 0;
		double toughness = 0;
		if (boost > 0) {
			ItemStack main = player.getMainHandItem();
			if (main.is(WEAPONS)) {
				damage = sum(main, EquipmentSlot.MAINHAND, Attributes.ATTACK_DAMAGE) * boost;
			}
			if (main.is(TOOLS)) {
				breakSpeed = boost;
			}
			for (EquipmentSlot slot : ARMOR_SLOTS) {
				ItemStack worn = player.getItemBySlot(slot);
				if (worn.is(ARMOR)) {
					armor += sum(worn, slot, Attributes.ARMOR) * boost;
					toughness += sum(worn, slot, Attributes.ARMOR_TOUGHNESS) * boost;
				}
			}
		}
		set(player, Attributes.ATTACK_DAMAGE, damage, AttributeModifier.Operation.ADD_VALUE);
		set(player, Attributes.BLOCK_BREAK_SPEED, breakSpeed, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		set(player, Attributes.ARMOR, armor, AttributeModifier.Operation.ADD_VALUE);
		set(player, Attributes.ARMOR_TOUGHNESS, toughness, AttributeModifier.Operation.ADD_VALUE);
	}

	/** 장비가 그 칸에서 주는 속성 수치(ADD_VALUE만) 합. */
	private static double sum(ItemStack stack, EquipmentSlot slot, Holder<Attribute> attribute) {
		double[] total = {0};
		stack.forEachModifier(slot, (holder, modifier) -> {
			if (holder.equals(attribute) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
				total[0] += modifier.amount();
			}
		});
		return total[0];
	}

	private static void set(ServerPlayer player, Holder<Attribute> attribute, double amount,
			AttributeModifier.Operation operation) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		AttributeModifier current = instance.getModifier(MODIFIER);
		if (amount == 0) {
			if (current != null) {
				instance.removeModifier(MODIFIER);
			}
		} else if (current == null || current.amount() != amount) {
			instance.addOrUpdateTransientModifier(new AttributeModifier(MODIFIER, amount, operation));
		}
	}

	/** 마법 부여대 3번째 칸으로 철 티어 이하 장비에 부여했으면 통계를 올린다(EnchantmentMenuMixin). */
	public static void onEnchanted(ServerPlayer player, ItemStack stack, int button) {
		if (button == 2 && stack.is(GEAR)) {
			player.awardStat(ENCHANT_STAT);
		}
	}
}
