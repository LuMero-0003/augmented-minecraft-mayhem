package com.mayhem.combat;

import com.mayhem.ServerMemory;
import com.mayhem.augment.CombatTracker;
import com.mayhem.augment.ModAttributes;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * 시너지 없는 증강의 피해 배율(2026-12-13, DamageHooks.modify에서 호출).
 * <ul>
 * <li>받는 피해: {@code explosion_resist}(폭발)·{@code projectile_resist}(투사체)·{@code sneak_guard}(웅크린 동안)·
 * {@code hunger_guard}(허기 {@link #HUNGER_LIMIT} 이하)·{@code damage_taken}(+배율) — 감소는 1 − 값.</li>
 * <li>주는 피해(공격자가 플레이어): {@code damage_dealt}(+배율), {@code execution}(대상 체력 {@link #EXECUTE_RATIO} 이하면 ×(1+값)),
 * {@code giant_slayer}(대상 최대 체력 / 내 최대 체력 − 1 만큼 × {@link #GIANT_SCALE}, 최대 값),
 * {@code combo_strike}(같은 대상을 {@link #COMBO_TICKS} 안에 연속으로 맞힐 때마다 +값, 최대 {@link #COMBO_MAX}중첩),
 * {@code first_strike}(대상마다 첫 공격 ×(1+값), 전투가 끝나면 초기화).</li>
 * </ul>
 * 공격 배율은 근접·자기 투사체·증강 피해 모두에 적용한다(피해 원인 플레이어 기준).
 */
public final class DamageMods {
	public static final int HUNGER_LIMIT = 12;
	public static final float EXECUTE_RATIO = 0.3F;
	public static final double GIANT_SCALE = 0.3;
	public static final int COMBO_TICKS = 60;
	public static final int COMBO_MAX = 5;

	private record Combo(UUID target, int stacks, int tick) {
	}

	private static final Map<UUID, Combo> COMBO = ServerMemory.map();
	private static final Map<UUID, Set<UUID>> STRUCK = ServerMemory.map();

	private DamageMods() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 != 0 || STRUCK.isEmpty()) {
				return;
			}
			STRUCK.keySet().removeIf(id -> {
				ServerPlayer player = server.getPlayerList().getPlayer(id);
				return player == null || !CombatTracker.inCombat(player);
			});
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			COMBO.remove(handler.player.getUUID());
			STRUCK.remove(handler.player.getUUID());
		});
	}

	public static float modify(LivingEntity target, DamageSource source, float amount) {
		amount *= taken(target, source);
		if (source.getEntity() instanceof ServerPlayer attacker && attacker != target) {
			amount *= dealt(attacker, target);
			amount = NewDamageMods.dealt(attacker, target, source, amount);
		}
		return amount;
	}

	private static float taken(LivingEntity target, DamageSource source) {
		double scale = 1 + ModAttributes.value(target, ModAttributes.DAMAGE_TAKEN);
		if (source.is(DamageTypeTags.IS_EXPLOSION)) {
			scale *= 1 - ModAttributes.value(target, ModAttributes.EXPLOSION_RESIST);
		}
		if (source.is(DamageTypeTags.IS_PROJECTILE)) {
			scale *= 1 - ModAttributes.value(target, ModAttributes.PROJECTILE_RESIST);
		}
		if (target.isShiftKeyDown()) {
			scale *= 1 - ModAttributes.value(target, ModAttributes.SNEAK_GUARD);
		}
		if (target instanceof ServerPlayer player && player.getFoodData().getFoodLevel() <= HUNGER_LIMIT) {
			scale *= 1 - ModAttributes.value(target, ModAttributes.HUNGER_GUARD);
		}
		scale *= NewDamageMods.taken(target, source);
		return (float) Math.max(0, scale);
	}

	private static float dealt(ServerPlayer attacker, LivingEntity target) {
		double scale = 1 + ModAttributes.value(attacker, ModAttributes.DAMAGE_DEALT);
		double execute = ModAttributes.value(attacker, ModAttributes.EXECUTION);
		if (execute > 0 && target.getHealth() <= target.getMaxHealth() * EXECUTE_RATIO) {
			scale *= 1 + execute;
		}
		double giant = ModAttributes.value(attacker, ModAttributes.GIANT_SLAYER);
		if (giant > 0 && attacker.getMaxHealth() > 0) {
			double ratio = target.getMaxHealth() / attacker.getMaxHealth() - 1;
			if (ratio > 0) {
				scale *= 1 + Math.min(giant, ratio * GIANT_SCALE);
			}
		}
		double combo = ModAttributes.value(attacker, ModAttributes.COMBO_STRIKE);
		if (combo > 0) {
			int now = attacker.level().getServer().getTickCount();
			Combo last = COMBO.get(attacker.getUUID());
			int stacks = last != null && last.target().equals(target.getUUID()) && now - last.tick() <= COMBO_TICKS
					? last.stacks() : 0;
			scale *= 1 + combo * stacks;
			COMBO.put(attacker.getUUID(), new Combo(target.getUUID(), Math.min(COMBO_MAX, stacks + 1), now));
		}
		double first = ModAttributes.value(attacker, ModAttributes.FIRST_STRIKE);
		if (first > 0 && STRUCK.computeIfAbsent(attacker.getUUID(), k -> new HashSet<>()).add(target.getUUID())) {
			scale *= 1 + first;
		}
		return (float) scale;
	}

	public static void init() {
	}
}
