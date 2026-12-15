package com.mayhem.combat;

import com.mayhem.augment.AugmentMarks;
import com.mayhem.augment.BuffTimers;
import com.mayhem.augment.ModAttributes;
import com.mayhem.skill.Voidwalker;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.Items;

/**
 * 2026-12-14 편집기 반영분 피해 배율({@link DamageMods#modify} 끝에서 부른다).
 * <ul>
 * <li>받는 피해: {@code teleport_guard}(순간이동 뒤 {@link Voidwalker#GUARD_TICKS} 동안), {@code tough_life}(체력 4 이하).</li>
 * <li>주는 피해: {@code mace_damage}(철퇴 근접), {@code trident_damage}·{@code trident_flat}(던진 삼지창, 손 삼지창도 배율),
 * {@code trophy_hunt}(같은 종류 10마리 처치마다 +5%, 최대 +25%, 처치 수는 AugmentMarks {@code trophy:<종류>}).</li>
 * </ul>
 */
public final class NewDamageMods {
	public static final float TOUGH_LIFE_HEALTH = 4F;
	public static final int TROPHY_STEP = 10;
	public static final double TROPHY_PER_STEP = 0.05;
	public static final double TROPHY_MAX = 0.25;

	private NewDamageMods() {
	}

	static float taken(LivingEntity target, DamageSource source) {
		if (!(target instanceof ServerPlayer player)) {
			return 1;
		}
		double scale = Guards.taken(player, source);
		double guard = ModAttributes.value(player, ModAttributes.TELEPORT_GUARD);
		if (guard > 0 && BuffTimers.ticksSince(player, "teleport") <= Voidwalker.GUARD_TICKS) {
			scale *= 1 - guard;
		}
		double tough = ModAttributes.value(player, ModAttributes.TOUGH_LIFE);
		if (tough > 0 && player.getHealth() <= TOUGH_LIFE_HEALTH) {
			scale *= 1 - tough;
		}
		return (float) scale;
	}

	static float dealt(ServerPlayer attacker, LivingEntity target, DamageSource source, float amount) {
		boolean melee = source.getDirectEntity() == attacker;
		if (melee && attacker.getMainHandItem().is(Items.MACE)) {
			amount *= 1 + (float) ModAttributes.value(attacker, ModAttributes.MACE_DAMAGE);
		}
		boolean thrown = source.getDirectEntity() instanceof ThrownTrident;
		if (thrown || melee && attacker.getMainHandItem().is(Items.TRIDENT)) {
			amount *= 1 + (float) ModAttributes.value(attacker, ModAttributes.TRIDENT_DAMAGE);
			if (thrown) {
				amount += (float) ModAttributes.value(attacker, ModAttributes.TRIDENT_FLAT);
			}
		}
		if (ModAttributes.value(attacker, ModAttributes.TROPHY_HUNT) > 0) {
			int kills = AugmentMarks.get(attacker, trophyKey(target), 0);
			amount *= 1 + (float) Math.min(TROPHY_MAX, kills / TROPHY_STEP * TROPHY_PER_STEP);
		}
		return amount;
	}

	public static String trophyKey(LivingEntity entity) {
		return "trophy:" + BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
	}
}
