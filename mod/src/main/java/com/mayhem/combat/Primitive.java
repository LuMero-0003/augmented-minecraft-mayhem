package com.mayhem.combat;

import com.mayhem.Mayhem;
import com.mayhem.augment.ModAttributes;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 원시인 {@code mayhem:primitive} &gt; 0: 태그 {@code mayhem:primitive_banned_weapons}(구리 이상 검·도끼·창, 삼지창, 철퇴)로
 * 공격·사용할 수 없고, {@code mayhem:primitive_banned_armor}(가죽 외 방어구)를 입으면 10 tick마다 인벤토리로 뺀다
 * (칸이 없으면 바닥에). 도구(곡괭이·삽 등)는 제한하지 않는다.
 */
public final class Primitive {
	public static final TagKey<Item> BANNED_WEAPONS = TagKey.create(Registries.ITEM, Mayhem.id("primitive_banned_weapons"));
	public static final TagKey<Item> BANNED_ARMOR = TagKey.create(Registries.ITEM, Mayhem.id("primitive_banned_armor"));
	private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private Primitive() {
	}

	public static boolean active(Player player) {
		return ModAttributes.value(player, ModAttributes.PRIMITIVE) > 0;
	}

	public static void register() {
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!level.isClientSide() && active(player) && player.getMainHandItem().is(BANNED_WEAPONS)) {
				player.sendOverlayMessage(Component.translatable("mayhem.primitive.blocked"));
				return InteractionResult.FAIL;
			}
			return InteractionResult.PASS;
		});
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (!level.isClientSide() && active(player) && player.getItemInHand(hand).is(BANNED_WEAPONS)) {
				player.sendOverlayMessage(Component.translatable("mayhem.primitive.blocked"));
				return InteractionResult.FAIL;
			}
			return InteractionResult.PASS;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 10 == 0) {
				server.getPlayerList().getPlayers().forEach(Primitive::stripArmor);
			}
		});
	}

	private static void stripArmor(ServerPlayer player) {
		if (!active(player)) {
			return;
		}
		for (EquipmentSlot slot : ARMOR) {
			ItemStack worn = player.getItemBySlot(slot);
			if (!worn.isEmpty() && worn.is(BANNED_ARMOR)) {
				player.setItemSlot(slot, ItemStack.EMPTY);
				if (!player.getInventory().add(worn)) {
					player.drop(worn, false, net.minecraft.util.Prediction.SERVER_ONLY);
				}
				player.sendOverlayMessage(Component.translatable("mayhem.primitive.armor"));
			}
		}
	}
}
