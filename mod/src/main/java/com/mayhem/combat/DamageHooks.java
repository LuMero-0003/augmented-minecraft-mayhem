package com.mayhem.combat;

import com.mayhem.ServerMemory;
import com.mayhem.augment.CombatTracker;
import com.mayhem.augment.ModAttributes;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;

/**
 * 받는·주는 피해 조정(mixin/LivingEntityDamageMixin에서 호출, 서버 전용).
 * <ul>
 * <li>보복 {@code mayhem:retaliation}(배율): 나를 공격한 대상에게 주는 다음 공격 1번의 피해 × (1 + 배율). 대상은 마지막 공격자 1명,
 * {@link #RETALIATION_TICKS} 뒤 잊는다.</li>
 * <li>자연 면역 {@code mayhem:nature_immune}(야생 5단계): 선인장·달콤한 열매 덤불 피해 없음(독은 상태 효과 면역).</li>
 * <li>화염 약점 {@code mayhem:fire_weakness}(배율, 눈사람): 화염 피해 × (1 + 배율). 종족 4단계면 없음.</li>
 * <li>철벽 {@code mayhem:block_absorb}: 방패로 막을 때마다 흡수 체력 +값(최대 흡수 속성까지). 전투가 끝나면 1초마다 1씩 준다
 * (이 효과로 생긴 만큼만).</li>
 * <li>{@code mayhem:shield_unbreakable}(수호자 5단계): 도끼 등으로 방패가 무력화되지 않는다.</li>
 * </ul>
 */
public final class DamageHooks {
	public static final int RETALIATION_TICKS = 200;
	private record Mark(UUID attacker, int tick) {
	}

	private static final Map<UUID, Mark> RETALIATE = ServerMemory.map();
	/** 철벽으로 생긴 흡수 체력 */
	private static final Map<UUID, Float> GUARD = ServerMemory.map();

	private DamageHooks() {
	}

	public static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (entity instanceof ServerPlayer victim && source.getEntity() instanceof LivingEntity attacker
					&& attacker != victim && ModAttributes.value(victim, ModAttributes.RETALIATION) > 0) {
				RETALIATE.put(victim.getUUID(), new Mark(attacker.getUUID(), victim.level().getServer().getTickCount()));
			}
			if (source.getEntity() instanceof ServerPlayer attacker && attacker != entity) {
				extendFire(attacker, entity);
				DualBlades.afterHit(attacker, entity, source);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 != 0) {
				return;
			}
			server.getPlayerList().getPlayers().forEach(DamageHooks::decayGuard);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			RETALIATE.remove(handler.player.getUUID());
			GUARD.remove(handler.player.getUUID());
		});
	}

	/** @return true면 피해를 받지 않는다 */
	public static boolean immune(LivingEntity target, DamageSource source) {
		if (Guards.settling()) {
			return false;
		}
		if (ModAttributes.value(target, ModAttributes.NATURE_IMMUNE) > 0
				&& (source.is(DamageTypes.CACTUS) || source.is(DamageTypes.SWEET_BERRY_BUSH))) {
			return true;
		}
		if (Phoenix.shielded(target) || Cleric.shielded(target)) {
			return !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
		}
		if (com.mayhem.engineer.Engineer.ownExplosion(target, source)) {
			return true;
		}
		return Guards.immune(target, source) || dodged(target, source);
	}

	/** 신비 2단계 {@code mayhem:dodge}: 확률로 피해를 무시한다(공허·/kill 같은 무적 무시 피해는 제외). */
	private static boolean dodged(LivingEntity target, DamageSource source) {
		double chance = ModAttributes.value(target, ModAttributes.DODGE);
		if (chance <= 0 || !(target instanceof ServerPlayer player) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
				|| player.getRandom().nextDouble() >= chance) {
			return false;
		}
		player.level().sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, player.getX(), player.getY() + 1,
				player.getZ(), 8, 0.3, 0.5, 0.3, 0.02);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), com.mayhem.skill.ModSounds.SKILL_DODGE,
				net.minecraft.sounds.SoundSource.PLAYERS, 0.8F, 1F);
		return true;
	}

	public static float modify(LivingEntity target, DamageSource source, float amount) {
		if (Guards.settling()) {
			return amount;
		}
		amount = com.mayhem.pet.TamerBonus.rangedBonus(source, amount);
		DualBlades.onMelee(target, source, amount);
		amount = Crits.apply(target, source, amount);
		if (source.getEntity() instanceof ServerPlayer attacker && attacker != target && target.isOnFire()) {
			amount *= 1 + (float) ModAttributes.value(attacker, ModAttributes.BURNING_BONUS);
		}
		double resist = ModAttributes.value(target, ModAttributes.FIRE_RESIST);
		if (resist > 0 && source.is(DamageTypeTags.IS_FIRE)) {
			amount *= (float) Math.max(0, 1 - resist);
		}
		if (source.getEntity() instanceof ServerPlayer attacker && attacker != target) {
			Mark mark = RETALIATE.get(attacker.getUUID());
			if (mark != null && mark.attacker().equals(target.getUUID())) {
				RETALIATE.remove(attacker.getUUID());
				if (attacker.level().getServer().getTickCount() - mark.tick() <= RETALIATION_TICKS) {
					amount *= 1 + (float) ModAttributes.value(attacker, ModAttributes.RETALIATION);
				}
			}
		}
		double fire = ModAttributes.value(target, ModAttributes.FIRE_WEAKNESS);
		if (fire > 0 && source.is(DamageTypeTags.IS_FIRE) && ModAttributes.drawback(target)) {
			amount *= 1 + (float) fire;
		}
		// 천둥 3 thunder_damage: 내가 일으킨 낙뢰 피해 +배율(정전기 연쇄는 MoreSkills.staticCharge)
		if (source.is(net.minecraft.world.damagesource.DamageTypes.LIGHTNING_BOLT)) {
			ServerPlayer caster = DamageCredit.lightningCaster(target);
			if (caster != null) {
				amount *= 1 + (float) ModAttributes.value(caster, ModAttributes.THUNDER_DAMAGE);
			}
		}
		amount = Frost.modify(target, source, amount);
		amount = Cleric.modify(target, source, amount);
		amount = Hunter.modify(target, source, amount);
		amount = com.mayhem.engineer.Engineer.modify(target, source, amount);
		amount = DamageMods.modify(target, source, amount);
		return amount;
	}

	/** 화염 지속 연장을 마지막으로 한 서버 tick(대상별) */
	private static final Map<LivingEntity, Integer> FIRE_EXTENDED = new java.util.WeakHashMap<>();
	public static final int FIRE_EXTEND_INTERVAL = 100;

	/**
	 * 화염술사 2단계 {@code mayhem:fire_duration}(초): 내가 친 대상이 불타고 있으면 불을 그만큼 늘린다.
	 * 바닐라는 누가 불을 붙였는지 기록하지 않으므로 "내 공격을 맞은 시점에 붙어 있는 불"로 본다.
	 * 계속 때려 끝없이 늘어나지 않도록 대상마다 {@link #FIRE_EXTEND_INTERVAL} tick에 한 번만.
	 */
	private static void extendFire(ServerPlayer attacker, LivingEntity target) {
		double seconds = ModAttributes.value(attacker, ModAttributes.FIRE_DURATION);
		if (seconds <= 0 || !target.isAlive() || target.getRemainingFireTicks() <= 0 || target.fireImmune()) {
			return;
		}
		int now = attacker.level().getServer().getTickCount();
		Integer last = FIRE_EXTENDED.get(target);
		if (last != null && now - last < FIRE_EXTEND_INTERVAL) {
			return;
		}
		FIRE_EXTENDED.put(target, now);
		target.setRemainingFireTicks(target.getRemainingFireTicks() + (int) Math.round(seconds * 20));
	}

	/** 증강이 불을 붙인다: 화염술사 2단계 {@code fire_duration}을 처음부터 더한다(이어지는 적중에서 또 늘리지 않음). */
	public static void ignite(ServerPlayer attacker, LivingEntity target, float seconds) {
		double bonus = ModAttributes.value(attacker, ModAttributes.FIRE_DURATION);
		target.igniteForSeconds(seconds + (float) bonus);
		if (bonus > 0) {
			FIRE_EXTENDED.put(target, attacker.level().getServer().getTickCount());
		}
	}

	/** LivingEntityDamageMixin: 방패로 막았다 */
	public static void onBlocked(LivingEntity entity, float blocked) {
		if (!(entity instanceof ServerPlayer player) || blocked <= 0) {
			return;
		}
		double gain = ModAttributes.value(player, ModAttributes.BLOCK_ABSORB);
		if (gain <= 0) {
			return;
		}
		float before = player.getAbsorptionAmount();
		player.setAbsorptionAmount(before + (float) gain);
		float added = player.getAbsorptionAmount() - before;
		if (added > 0) {
			GUARD.merge(player.getUUID(), added, Float::sum);
		}
	}

	private static void decayGuard(ServerPlayer player) {
		Float guard = GUARD.get(player.getUUID());
		if (guard == null) {
			return;
		}
		float current = player.getAbsorptionAmount();
		guard = Math.min(guard, current);
		if (guard <= 0) {
			GUARD.remove(player.getUUID());
			return;
		}
		if (!CombatTracker.inCombat(player)) {
			float drop = Math.min(1F, guard);
			player.setAbsorptionAmount(current - drop);
			guard -= drop;
		}
		if (guard <= 0) {
			GUARD.remove(player.getUUID());
		} else {
			GUARD.put(player.getUUID(), guard);
		}
	}

	public static boolean shieldUnbreakable(LivingEntity entity) {
		return ModAttributes.value(entity, ModAttributes.SHIELD_UNBREAKABLE) > 0 || Guards.perfectGuard(entity);
	}
}
