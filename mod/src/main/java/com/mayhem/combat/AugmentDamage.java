package com.mayhem.combat;

import com.mayhem.augment.ModAttributes;
import com.mayhem.mixin.LivingEntityHurtAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * 증강 피해(스킬·킬 오라·쌍검 등 증강이 직접 주는 피해). 2026-12-13 결정.
 * <ul>
 * <li>바닐라 무적 시간(맞은 뒤 10 tick 동안 더 큰 피해만 들어가는 판정)을 무시한다. 이 피해가 대상의 무적 시간·마지막 피해량을
 * 바꾸지 않도록 전후로 되돌리므로 일반 공격 흐름에도 끼어들지 않는다.</li>
 * <li>공격자의 {@code mayhem:augment_damage}(배율 +)만큼 커진다.</li>
 * <li>일반 공격 판정({@code normalAttack})이면 근접 공격처럼 취급한다: 치명타({@link Crits})가 터질 수 있고
 * 일반 공격 피해 증가(공격력 등)와 증강 피해 증가를 모두 받는다. 아니면 치명타가 없다.</li>
 * </ul>
 * 서버 스레드 전용이다.
 */
public final class AugmentDamage {
	public record Hit(ServerPlayer attacker, boolean normalAttack) {
	}

	private static @Nullable Hit current;

	private AugmentDamage() {
	}

	/** 지속 피해(장판·눈보라·브레스 등)의 넉백 비율: 바닐라 넉백의 이만큼만 남긴다(2026-12-13 요청: 아주 약간만). */
	public static final double DOT_KNOCKBACK = 0.15;

	/** 지속 피해: 넉백을 {@link #DOT_KNOCKBACK}배로 줄인다. */
	public static boolean dealOverTime(ServerPlayer attacker, LivingEntity target, DamageSource source, float amount) {
		net.minecraft.world.phys.Vec3 before = target.getDeltaMovement();
		boolean hurt = deal(attacker, target, source, amount, false);
		if (hurt && target.isAlive()) {
			net.minecraft.world.phys.Vec3 after = target.getDeltaMovement();
			target.setDeltaMovement(before.add(after.subtract(before).scale(DOT_KNOCKBACK)));
			target.needsSync = true;
			if (target instanceof ServerPlayer player) {
				player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(player));
			}
		}
		return hurt;
	}

	/** @return 피해가 들어갔으면 true */
	public static boolean deal(ServerPlayer attacker, LivingEntity target, DamageSource source, float amount,
			boolean normalAttack) {
		if (!(target.level() instanceof ServerLevel level) || amount <= 0 || !target.isAlive()) {
			return false;
		}
		float scaled = amount * (1F + (float) ModAttributes.value(attacker, ModAttributes.AUGMENT_DAMAGE));
		LivingEntityHurtAccessor hurt = (LivingEntityHurtAccessor) target;
		// 26.4 피해 무적 판정은 LivingEntity.damageCooldownTime(+ lastHurt)이다. invulnerableTime도 함께 되돌린다.
		int cooldown = target.damageCooldownTime;
		int invulnerable = target.getInvulnerableTime();
		float lastHurt = hurt.mayhem$getLastHurt();
		target.damageCooldownTime = 0;
		target.setInvulnerableTime(0);
		Hit previous = current;
		current = new Hit(attacker, normalAttack);
		try {
			return target.hurtServer(level, source, scaled);
		} finally {
			current = previous;
			target.damageCooldownTime = cooldown;
			target.setInvulnerableTime(invulnerable);
			hurt.mayhem$setLastHurt(lastHurt);
		}
	}

	/** 지금 처리 중인 증강 피해(없으면 null) */
	public static @Nullable Hit current() {
		return current;
	}
}
