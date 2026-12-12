package com.mayhem.combat;

import com.mayhem.augment.ModAttributes;
import com.mayhem.skill.ModSounds;
import com.mayhem.stealth.Assassin;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;

/**
 * 모드 치명타(2026-12-13 결정). 바닐라 낙하 치명타와 별개로 굴리므로 둘이 겹치면 1.5 × 1.5배가 된다.
 * <ul>
 * <li>확률 {@code mayhem:crit_chance}(기본 0.2), 배율 {@code mayhem:crit_damage}(기본 1.5). 플레이어 공격만.</li>
 * <li>대상: 근접 공격(직접 친 {@code player_attack}), 플레이어가 쏜 투사체(화살·삼지창·던진 도끼 등),
 * 일반 공격 판정 증강 피해({@link AugmentDamage}, 킬 오라·쌍검). 그 밖의 증강 피해(스킬)는 치명타가 없다.</li>
 * <li>암살자 3단계 {@code mayhem:backstab}: 등 뒤에서 근접 공격하면 확정 치명타.</li>
 * <li>연출: 대상 위치 치명타·마법 타격 파티클 + 치명타 효과음(주변 모두).</li>
 * </ul>
 */
public final class Crits {
	private Crits() {
	}

	/** DamageHooks.modify에서 호출: 치명타면 배율을 곱한 피해 */
	public static float apply(LivingEntity target, DamageSource source, float amount) {
		if (!(source.getEntity() instanceof ServerPlayer attacker) || attacker == target || !eligible(attacker, source)) {
			return amount;
		}
		// 무적 시간에 걸려 무시될 일반 타격은 굴리지 않는다(증강 피해는 무적 시간을 무시한다)
		if (AugmentDamage.current() == null && target.damageCooldownTime > 10) {
			return amount;
		}
		boolean melee = source.getDirectEntity() == attacker;
		boolean sure = melee && Assassin.backstabs(attacker, target);
		double chance = ModAttributes.value(attacker, ModAttributes.CRIT_CHANCE);
		if (!sure && attacker.getRandom().nextDouble() >= chance) {
			return amount;
		}
		effects(attacker, target);
		float multiplier = (float) ModAttributes.value(attacker, ModAttributes.CRIT_DAMAGE);
		DamageCredit.noteCrit(target, multiplier);
		return amount * multiplier;
	}

	static boolean eligible(ServerPlayer attacker, DamageSource source) {
		AugmentDamage.Hit hit = AugmentDamage.current();
		if (hit != null) {
			return hit.normalAttack() && hit.attacker() == attacker;
		}
		if (source.getDirectEntity() == attacker) {
			return source.is(DamageTypes.PLAYER_ATTACK);
		}
		return source.is(DamageTypeTags.IS_PROJECTILE) && source.getDirectEntity() instanceof Projectile projectile
				&& projectile.getOwner() == attacker;
	}

	private static void effects(ServerPlayer attacker, LivingEntity target) {
		ServerLevel level = attacker.level();
		double y = target.getY() + target.getBbHeight() * 0.6;
		level.sendParticles(ParticleTypes.CRIT, target.getX(), y, target.getZ(), 16, 0.3, 0.3, 0.3, 0.25);
		level.sendParticles(ParticleTypes.ENCHANTED_HIT, target.getX(), y, target.getZ(), 10, 0.3, 0.3, 0.3, 0.2);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), ModSounds.SKILL_CRIT, SoundSource.PLAYERS,
				1F, 0.95F + attacker.getRandom().nextFloat() * 0.15F);
	}
}
