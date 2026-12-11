package com.mayhem.combat;

import com.mayhem.augment.CombatTracker;
import com.mayhem.augment.ModAttributes;
import java.util.HashMap;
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

	private static final Map<UUID, Mark> RETALIATE = new HashMap<>();
	/** 철벽으로 생긴 흡수 체력 */
	private static final Map<UUID, Float> GUARD = new HashMap<>();

	private DamageHooks() {
	}

	public static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (entity instanceof ServerPlayer victim && source.getEntity() instanceof LivingEntity attacker
					&& attacker != victim && ModAttributes.value(victim, ModAttributes.RETALIATION) > 0) {
				RETALIATE.put(victim.getUUID(), new Mark(attacker.getUUID(), victim.level().getServer().getTickCount()));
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
		return ModAttributes.value(target, ModAttributes.NATURE_IMMUNE) > 0
				&& (source.is(DamageTypes.CACTUS) || source.is(DamageTypes.SWEET_BERRY_BUSH));
	}

	public static float modify(LivingEntity target, DamageSource source, float amount) {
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
		return amount;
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
		return ModAttributes.value(entity, ModAttributes.SHIELD_UNBREAKABLE) > 0;
	}
}
