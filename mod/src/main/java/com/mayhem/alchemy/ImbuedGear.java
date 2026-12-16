package com.mayhem.alchemy;

import com.mayhem.Mayhem;
import com.mayhem.item.ModItems;
import com.mayhem.skill.SkillService;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.equipment.Equippable;

/**
 * 포션 합성(증강 {@code potion_imbue}): 모루에서 무기·방어구 + 물약 → 장비에 물약 효과({@code mayhem:imbued_potion}).
 * <ul>
 * <li>방어구: 입고 있는 동안 이로운 효과(즉시 효과 제외)를 계속 받는다. 이로운 지속 효과가 없는 물약은 합성되지 않는다.</li>
 * <li>무기(태그 {@code minecraft:enchantable/weapon}): 손에 든 동안 이로운 지속 효과, 근접 적중 시 대상에게 해로운 효과
 * {@link #HIT_TICKS} 동안(즉시 효과는 적중마다 1번).</li>
 * </ul>
 * 비용은 {@link #COST} 레벨, 이미 합성된 장비는 새 물약으로 바뀐다.
 */
public final class ImbuedGear {
	public static final Holder<Attribute> ATTRIBUTE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("potion_imbue"), new RangedAttribute("attribute.name.mayhem.potion_imbue", 0.0, 0.0, 1.0));
	public static final TagKey<Item> WEAPONS = TagKey.create(Registries.ITEM,
			net.minecraft.resources.Identifier.withDefaultNamespace("enchantable/weapon"));
	public static final int COST = 5;
	public static final int HIT_TICKS = 100;
	public static final int PERIOD = 20;
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST,
			EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private ImbuedGear() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PERIOD == 0) {
				server.getPlayerList().getPlayers().forEach(ImbuedGear::applyWorn);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (source.getEntity() instanceof ServerPlayer attacker && source.getDirectEntity() == attacker
					&& entity != attacker && entity.isAlive() && SkillService.isMeleeHit(source)) {
				onHit(attacker, entity);
			}
		});
	}

	private static boolean isArmor(ItemStack stack) {
		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		return equippable != null && equippable.slot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
	}

	private static boolean beneficial(MobEffectInstance effect) {
		return effect.getEffect().value().getCategory() != MobEffectCategory.HARMFUL
				&& !effect.getEffect().value().isInstantaneous();
	}

	public static boolean isImbue(Player player, ItemStack left, ItemStack right) {
		if (!(player instanceof ServerPlayer serverPlayer) || serverPlayer.getAttributeValue(ATTRIBUTE) <= 0
				|| left.isEmpty() || !(right.getItem() instanceof PotionItem)) {
			return false;
		}
		PotionContents contents = right.get(DataComponents.POTION_CONTENTS);
		if (contents == null || !contents.hasEffects()) {
			return false;
		}
		if (isArmor(left)) {
			for (MobEffectInstance effect : contents.getAllEffects()) {
				if (beneficial(effect)) {
					return true;
				}
			}
			return false;
		}
		return left.is(WEAPONS);
	}

	/** 합성 결과(합성이 아니면 빈 스택) */
	public static ItemStack combine(Player player, ItemStack left, ItemStack right) {
		if (!isImbue(player, left, right)) {
			return ItemStack.EMPTY;
		}
		ItemStack result = left.copy();
		result.set(ModItems.IMBUED_POTION, right.get(DataComponents.POTION_CONTENTS));
		List<Component> lines = new ArrayList<>();
		ItemLore lore = result.getOrDefault(DataComponents.LORE, ItemLore.EMPTY);
		for (Component line : lore.lines()) {
			if (!line.getString().startsWith(Component.translatable("mayhem.imbue.prefix").getString())) {
				lines.add(line);
			}
		}
		lines.add(Component.translatable("mayhem.imbue.lore", right.getHoverName()).withStyle(ChatFormatting.LIGHT_PURPLE));
		result.set(DataComponents.LORE, new ItemLore(lines));
		return result;
	}

	/** 입은 방어구·든 무기의 이로운 지속 효과 */
	public static void applyWorn(ServerPlayer player) {
		if (player.isSpectator()) {
			return;
		}
		for (EquipmentSlot slot : SLOTS) {
			ItemStack stack = player.getItemBySlot(slot);
			PotionContents contents = stack.get(ModItems.IMBUED_POTION);
			if (contents == null || (slot == EquipmentSlot.MAINHAND ? !stack.is(WEAPONS) : !isArmor(stack))) {
				continue;
			}
			for (MobEffectInstance effect : contents.getAllEffects()) {
				if (beneficial(effect)) {
					player.addEffect(new MobEffectInstance(effect.getEffect(), PERIOD * 3, effect.getAmplifier(), true, false, true));
				}
			}
		}
	}

	/** 근접 적중: 해로운 효과를 대상에게 */
	public static void onHit(ServerPlayer attacker, LivingEntity target) {
		ItemStack weapon = attacker.getMainHandItem();
		PotionContents contents = weapon.get(ModItems.IMBUED_POTION);
		if (contents == null || !weapon.is(WEAPONS)) {
			return;
		}
		for (MobEffectInstance effect : contents.getAllEffects()) {
			if (effect.getEffect().value().getCategory() != MobEffectCategory.HARMFUL) {
				continue;
			}
			if (effect.getEffect().value().isInstantaneous()) {
				effect.getEffect().value().applyInstantaneousEffect(attacker.level(), attacker, attacker, target,
						effect.getAmplifier(), 1.0);
			} else {
				target.addEffect(new MobEffectInstance(effect.getEffect(), HIT_TICKS, effect.getAmplifier()), attacker);
			}
		}
	}

	public static void init() {
	}
}
