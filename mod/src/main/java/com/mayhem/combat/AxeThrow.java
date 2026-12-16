package com.mayhem.combat;

import com.mayhem.Mayhem;
import com.mayhem.augment.ModAttributes;
import com.mayhem.game.GameState;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/**
 * 도끼 투척 {@code mayhem:axe_throw}(추가 피해 배율): 도끼를 들고 웅크린 채 우클릭(허공)하면 손의 도끼를 던진다.
 * 피해 = 던질 때 공격력(도끼 포함) × (1 + 배율), 내구도 1. 떨어진 도끼는 던진 사람만 주울 수 있고 사라지지 않는다.
 * 배틀로얄에서는 {@link #BR_RELEASE_TICKS} 뒤 누구나 주울 수 있다.
 */
public final class AxeThrow {
	public static final ResourceKey<EntityType<?>> KEY = ResourceKey.create(Registries.ENTITY_TYPE, Mayhem.id("thrown_axe"));
	public static final EntityType<ThrownAxe> TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, KEY,
			EntityType.Builder.<ThrownAxe>of(ThrownAxe::new, MobCategory.MISC).sized(1.0F, 1.0F)
					.clientTrackingRange(4).updateInterval(10).build(KEY));
	public static final int BR_RELEASE_TICKS = 160;
	/** 배틀로얄: 떨어진 도끼 → 누구나 주울 수 있게 되는 서버 tick */
	private static final Map<ItemEntity, Integer> RELEASE = new WeakHashMap<>();

	private AxeThrow() {
	}

	public static void register() {
		UseItemCallback.EVENT.register((player, level, hand) -> {
			ItemStack stack = player.getItemInHand(hand);
			if (!player.isShiftKeyDown() || !stack.is(ItemTags.AXES) || ModAttributes.value(player, ModAttributes.AXE_THROW) <= 0) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer serverPlayer) {
				throwAxe(serverPlayer, hand);
			}
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (RELEASE.isEmpty()) {
				return;
			}
			int now = server.getTickCount();
			RELEASE.entrySet().removeIf(entry -> {
				if (entry.getKey().isRemoved()) {
					return true;
				}
				if (now >= entry.getValue()) {
					entry.getKey().setTarget(null);
					return true;
				}
				return false;
			});
		});
	}

	public static void throwAxe(ServerPlayer player, net.minecraft.world.InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		float damage = (float) (attack(player, hand)
				* (1 + ModAttributes.value(player, ModAttributes.AXE_THROW)));
		ItemStack axe = held.copy();
		player.setItemInHand(hand, ItemStack.EMPTY);
		axe.hurtAndBreak(1, player.level(), player, item -> {
		});
		if (axe.isEmpty()) {
			return;
		}
		ThrownAxe thrown = new ThrownAxe(player.level(), player, axe, damage);
		thrown.shootFromRotation(player, player.getXRot(), player.getYRot(), 0F, 1.5F, 1F);
		player.level().addFreshEntity(thrown);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_THROW,
				SoundSource.PLAYERS, 1F, 1.2F);
	}

	/** 던지는 손의 도끼로 친 공격력: 속성은 주 손 무기 기준이라, 보조 손 도끼면 주 손 몫을 빼고 도끼 몫을 더한다 */
	private static double attack(ServerPlayer player, net.minecraft.world.InteractionHand hand) {
		double value = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		if (hand == net.minecraft.world.InteractionHand.MAIN_HAND) {
			return value;
		}
		ItemStack main = player.getMainHandItem();
		ItemStack off = player.getOffhandItem();
		return value - DualBlades.itemDamage(main) - com.mayhem.augment.ScaledEffects.heldBonus(player, Attributes.ATTACK_DAMAGE, main)
				+ DualBlades.itemDamage(off) + com.mayhem.augment.ScaledEffects.heldBonus(player, Attributes.ATTACK_DAMAGE, off);
	}

	/** 떨어진 도끼를 던진 사람 것으로(배틀로얄은 잠시 뒤 풀림) */
	static void claim(ItemEntity drop, Entity owner) {
		drop.setUnlimitedLifetime();
		drop.setPickUpDelay(10);
		if (owner != null) {
			drop.setTarget(owner.getUUID());
			if (owner.level().getServer() != null && GameState.get(owner.level().getServer()).battleRoyale()) {
				RELEASE.put(drop, owner.level().getServer().getTickCount() + BR_RELEASE_TICKS);
			}
		}
	}

	public static void init() {
	}
}
