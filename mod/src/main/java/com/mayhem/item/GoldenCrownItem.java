package com.mayhem.item;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.ItemGrants;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import org.jspecify.annotations.Nullable;

/**
 * 황금 왕관(왕관의 무게): 금 투구 성능, 부서지지 않음(unbreakable)·귀속·귀속 저주.
 * 인벤토리 어디에 있든 투구 칸으로 들어가고, 원래 투구는 인벤토리(가득 차면 지급 대기열)로 옮긴다.
 * 쓰고 있는 동안 최대 체력 +{@link #HEALTH}·공격력 +{@link #DAMAGE}·구속 II, 쓴 시간 {@link #PROTECTION_TICKS}마다
 * 보호 +1(최대 {@link #MAX_PROTECTION}). 쓴 시간은 메모리(서버 재시작 시 현재 보호 단계부터 다시 센다).
 */
public class GoldenCrownItem extends Item {
	public static final double HEALTH = 4;
	public static final double DAMAGE = 4;
	public static final int PROTECTION_TICKS = 6000;
	public static final int MAX_PROTECTION = 5;
	private static final Identifier HEALTH_ID = Mayhem.id("golden_crown_health");
	private static final Identifier DAMAGE_ID = Mayhem.id("golden_crown_damage");
	private static final Map<UUID, Integer> WORN = ServerMemory.map();

	public GoldenCrownItem(Properties properties) {
		super(properties);
	}

	@Override
	public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, @Nullable EquipmentSlot slot) {
		if (slot == EquipmentSlot.HEAD || !(entity instanceof ServerPlayer player) || player.isSpectator()) {
			return;
		}
		// 투구 칸으로 옮긴다(기존 투구는 인벤토리로)
		ItemStack old = player.getItemBySlot(EquipmentSlot.HEAD);
		ItemStack crown = stack.copyAndClear();
		player.setItemSlot(EquipmentSlot.HEAD, crown);
		if (!old.isEmpty()) {
			ItemGrants.give(player, old);
		}
		Holder<Enchantment> binding = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
				.getOrThrow(Enchantments.BINDING_CURSE);
		if (EnchantmentHelper.getItemEnchantmentLevel(binding, crown) == 0) {
			crown.enchant(binding, 1);
		}
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 0) {
				tick(server);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> WORN.remove(handler.player.getUUID()));
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
			boolean worn = head.is(ModItems.GOLDEN_CROWN) && !player.isSpectator();
			set(player, Attributes.MAX_HEALTH, HEALTH_ID, worn ? HEALTH : 0);
			set(player, Attributes.ATTACK_DAMAGE, DAMAGE_ID, worn ? DAMAGE : 0);
			if (!worn) {
				continue;
			}
			player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 1, true, false, true));
			Holder<Enchantment> protection = server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
					.getOrThrow(Enchantments.PROTECTION);
			int current = EnchantmentHelper.getItemEnchantmentLevel(protection, head);
			int ticks = WORN.getOrDefault(player.getUUID(), current * PROTECTION_TICKS) + 20;
			WORN.put(player.getUUID(), ticks);
			int target = Math.min(MAX_PROTECTION, ticks / PROTECTION_TICKS);
			if (target > current) {
				head.enchant(protection, target);
				player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("mayhem.crown.protection", target),
						true);
			}
		}
	}

	private static void set(ServerPlayer player, Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute,
			Identifier id, double amount) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		if (amount == 0) {
			if (instance.getModifier(id) != null) {
				instance.removeModifier(id);
				if (attribute == Attributes.MAX_HEALTH && player.getHealth() > player.getMaxHealth()) {
					player.setHealth(player.getMaxHealth());
				}
			}
		} else if (instance.getModifier(id) == null) {
			instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_VALUE));
		}
	}
}
