package com.mayhem.farm;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.AugmentMarks;
import com.mayhem.augment.ModAttributes;
import com.mayhem.combat.Cleric;
import com.mayhem.game.GameState;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.SuspiciousStewEffects;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;

/**
 * 미식가 시너지·음식 증강(2026-12-14). SimplePassives.afterEat(FoodPropertiesMixin)과 mixin/ItemStackUseDurationMixin이 부른다.
 * 음식 효과(소비 효과)가 음식보다 늦게 붙을 수 있어 효과를 고치는 처리는 tick 끝에 한다.
 * <ul>
 * <li>{@code eat_speed}: 음식 먹는 시간 ÷ (1 + 값).</li>
 * <li>{@code food_variety}: 이번 게임에 처음 먹은 음식 종류마다 최대 체력 +1(최대 +6). AugmentMarks {@code food:<id>}·{@code food_variety}.</li>
 * <li>{@code golden_apple_boost}: 황금 사과(마법 포함) 효과 지속시간·단계 2배.</li>
 * <li>{@code honey_cure}: 꿀병을 마시면 해로운 효과 제거 + 재생 I 5초. {@code stew_safe}: 수상한 스튜의 해로운 효과를 지운다.</li>
 * <li>{@code banquet}: 웅크리고 먹으면 8칸 안 아군 플레이어도 같은 허기·포화와 음식 효과를 받는다.</li>
 * </ul>
 */
public final class Gourmet {
	public static final int VARIETY_MAX = 6;
	public static final double BANQUET_RADIUS = 8;
	private static final Identifier VARIETY_ID = Mayhem.id("food_variety");

	private record Pending(ServerPlayer player, ItemStack stack) {
	}

	private static final List<Pending> PENDING = ServerMemory.list();

	private Gourmet() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Gourmet::tick);
	}

	/** ItemStackUseDurationMixin */
	public static int useDuration(LivingEntity entity, ItemStack stack, int duration) {
		double speed = ModAttributes.value(entity, ModAttributes.EAT_SPEED);
		if (speed <= 0 || !stack.has(DataComponents.FOOD)) {
			return duration;
		}
		return Math.max(1, (int) Math.round(duration / (1 + speed)));
	}

	public static void afterEat(LivingEntity entity, ItemStack stack) {
		if (!(entity instanceof ServerPlayer player)) {
			return;
		}
		PENDING.add(new Pending(player, stack.copyWithCount(1)));
		if (ModAttributes.value(player, ModAttributes.FOOD_VARIETY) > 0 && GameState.get(player.level().getServer()).isPlaying()) {
			String key = "food:" + BuiltInRegistries.ITEM.getKey(stack.getItem());
			if (!AugmentMarks.has(player, key)) {
				AugmentMarks.set(player, key, 1);
				if (AugmentMarks.get(player, "food_variety", 0) < VARIETY_MAX) {
					AugmentMarks.add(player, "food_variety", 1);
					player.level().sendParticles(ParticleTypes.HEART, player.getX(), player.getY() + 1.8, player.getZ(), 3, 0.3, 0.2, 0.3, 0);
				}
			}
		}
		applyVariety(player);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 == 0) {
			server.getPlayerList().getPlayers().forEach(Gourmet::applyVariety);
		}
		if (PENDING.isEmpty()) {
			return;
		}
		List<Pending> list = new ArrayList<>(PENDING);
		PENDING.clear();
		for (Pending pending : list) {
			ServerPlayer player = pending.player();
			ItemStack stack = pending.stack();
			if (!player.isAlive()) {
				continue;
			}
			if (ModAttributes.value(player, ModAttributes.STEW_SAFE) > 0 && stack.has(DataComponents.SUSPICIOUS_STEW_EFFECTS)) {
				for (SuspiciousStewEffects.Entry entry : stack.get(DataComponents.SUSPICIOUS_STEW_EFFECTS).effects()) {
					if (entry.effect().value().getCategory() == MobEffectCategory.HARMFUL) {
						player.removeEffect(entry.effect());
					}
				}
			}
			if (ModAttributes.value(player, ModAttributes.HONEY_CURE) > 0 && stack.is(Items.HONEY_BOTTLE)) {
				removeHarmful(player);
				player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 0));
			}
			if (ModAttributes.value(player, ModAttributes.GOLDEN_APPLE_BOOST) > 0
					&& (stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE))) {
				for (Holder<MobEffect> effect : consumeEffects(stack).stream().map(MobEffectInstance::getEffect).toList()) {
					MobEffectInstance current = player.getEffect(effect);
					if (current != null) {
						player.removeEffect(effect);
						player.addEffect(new MobEffectInstance(effect, current.getDuration() * 2, (current.getAmplifier() + 1) * 2 - 1));
					}
				}
			}
			if (ModAttributes.value(player, ModAttributes.BANQUET) > 0 && player.isShiftKeyDown()) {
				banquet(player, stack);
			}
		}
	}

	private static void banquet(ServerPlayer player, ItemStack stack) {
		FoodProperties food = stack.get(DataComponents.FOOD);
		List<MobEffectInstance> effects = consumeEffects(stack);
		for (LivingEntity ally : Cleric.allies(player, BANQUET_RADIUS)) {
			if (ally == player || !(ally instanceof ServerPlayer other)) {
				continue;
			}
			if (food != null) {
				other.getFoodData().eat(food);
			}
			for (MobEffectInstance effect : effects) {
				other.addEffect(new MobEffectInstance(effect), player);
			}
			other.level().sendParticles(ParticleTypes.HAPPY_VILLAGER, other.getX(), other.getY() + 1.6, other.getZ(), 6, 0.3, 0.3, 0.3, 0);
		}
	}

	private static List<MobEffectInstance> consumeEffects(ItemStack stack) {
		List<MobEffectInstance> list = new ArrayList<>();
		Consumable consumable = stack.get(DataComponents.CONSUMABLE);
		if (consumable != null) {
			consumable.onConsumeEffects().forEach(effect -> {
				if (effect instanceof ApplyStatusEffectsConsumeEffect apply) {
					list.addAll(apply.effects());
				}
			});
		}
		return list;
	}

	private static void removeHarmful(ServerPlayer player) {
		Set<Holder<MobEffect>> harmful = new HashSet<>();
		player.getActiveEffects().stream().filter(e -> e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL)
				.forEach(e -> harmful.add(e.getEffect()));
		harmful.forEach(player::removeEffect);
	}

	private static void applyVariety(ServerPlayer player) {
		AttributeInstance health = player.getAttribute(Attributes.MAX_HEALTH);
		int amount = ModAttributes.value(player, ModAttributes.FOOD_VARIETY) > 0 ? AugmentMarks.get(player, "food_variety", 0) : 0;
		AttributeModifier current = health.getModifier(VARIETY_ID);
		if (amount <= 0) {
			if (current != null) {
				health.removeModifier(VARIETY_ID);
			}
		} else if (current == null || current.amount() != amount) {
			health.addOrUpdateTransientModifier(new AttributeModifier(VARIETY_ID, amount, AttributeModifier.Operation.ADD_VALUE));
		}
	}
}
