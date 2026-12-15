package com.mayhem.combat;

import com.mayhem.Mayhem;
import com.mayhem.augment.ModAttributes;
import com.mayhem.mixin.LivingEntityHurtAccessor;
import com.mayhem.skill.Skill;
import com.mayhem.skill.SkillService;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 출혈(2026-12-13, 약점 타격 증강): 상태 효과 {@code mayhem:bleeding}.
 * <ul>
 * <li>{@link #INTERVALS}마다 최대 체력 {@link #HEALTH_RATIO} 비례 피해(최소 {@link #MIN_DAMAGE}, 최대 {@link #MAX_DAMAGE}).
 * 단계가 오를수록 간격이 줄어 V에서 0.2초.</li>
 * <li>받는 회복량 −20% × 단계(V = −100%), {@link Cleric#received}.</li>
 * <li>건 플레이어가 있으면 그 플레이어의 증강 피해(무적 시간 무시·피해량 표시·처치 귀속), 넉백 없음.</li>
 * </ul>
 * 수치는 임시.
 */
public final class Bleed {
	public static final int[] INTERVALS = {20, 15, 10, 6, 4};
	public static final float HEALTH_RATIO = 0.02F;
	public static final float MIN_DAMAGE = 0.5F;
	public static final float MAX_DAMAGE = 4F;
	public static final int MAX_LEVEL = 5;

	public static final Holder<MobEffect> BLEEDING = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT,
			Mayhem.id("bleeding"), new BleedEffect());

	private static final Map<LivingEntity, ServerPlayer> OWNER = new WeakHashMap<>();

	/** 출혈 피해를 주는 중 */
	private static boolean ticking;

	private Bleed() {
	}

	static boolean ticking() {
		return ticking;
	}

	public static void init() {
	}

	/** 출혈 amplifier(0 = I)단계를 ticks 동안. 이미 더 높은 단계면 시간만 늘린다. */
	public static boolean apply(LivingEntity target, int ticks, int amplifier, @Nullable ServerPlayer owner) {
		if (owner != null && !Targets.canHit(owner, target)) {
			return false;
		}
		MobEffectInstance current = target.getEffect(BLEEDING);
		int level = Math.min(MAX_LEVEL - 1, current != null ? Math.max(current.getAmplifier(), amplifier) : amplifier);
		if (!target.addEffect(new MobEffectInstance(BLEEDING, Math.max(ticks, current != null ? current.getDuration() : 0), level),
				owner)) {
			return false;
		}
		if (owner != null) {
			OWNER.put(target, owner);
		}
		if (target.level() instanceof ServerLevel level2) {
			level2.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState()),
					target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), 10, 0.25, 0.3, 0.25, 0.1);
		}
		return true;
	}

	/** 받는 회복 배율(출혈 단계마다 −20%) */
	public static float healScale(LivingEntity entity) {
		MobEffectInstance effect = entity.getEffect(BLEEDING);
		return effect == null ? 1F : Math.max(0F, 1F - 0.2F * (effect.getAmplifier() + 1));
	}

	/** 스킬 melee_bleed(치명적인 상처): 근접 적중 시 출혈 I을 power초 */
	public static boolean meleeBleed(Skill.Context c) {
		LivingEntity target = c.target();
		if (target == null || !target.isAlive() || c.source() == null
				|| !c.source().is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK)) {
			return false;
		}
		return apply(target, Math.round(20 * c.power()), 0, c.player());
	}

	private static void tick(ServerLevel level, LivingEntity entity, int amplifier) {
		float damage = Math.clamp(entity.getMaxHealth() * HEALTH_RATIO, MIN_DAMAGE, MAX_DAMAGE);
		ServerPlayer owner = OWNER.get(entity);
		if (owner != null && (owner.isRemoved() || owner.level() != level)) {
			owner = null;
		}
		Vec3 motion = entity.getDeltaMovement();
		if (owner != null) {
			ServerPlayer caster = owner;
			SkillService.runGuarded(() -> AugmentDamage.deal(caster, entity, caster.damageSources().magic(), damage, false));
		} else {
			// 무적 시간 무시(증강 피해와 같은 방식), 전후로 되돌린다
			LivingEntityHurtAccessor hurt = (LivingEntityHurtAccessor) entity;
			int cooldown = entity.damageCooldownTime;
			int invulnerable = entity.getInvulnerableTime();
			float lastHurt = hurt.mayhem$getLastHurt();
			entity.damageCooldownTime = 0;
			entity.setInvulnerableTime(0);
			try {
				entity.hurtServer(level, level.damageSources().magic(), damage);
			} finally {
				entity.damageCooldownTime = cooldown;
				entity.setInvulnerableTime(invulnerable);
				hurt.mayhem$setLastHurt(lastHurt);
			}
		}
		entity.setDeltaMovement(motion);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState()),
				entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ(), 3, 0.2, 0.25, 0.2, 0.05);
	}

	private static final class BleedEffect extends MobEffect {
		BleedEffect() {
			super(MobEffectCategory.HARMFUL, 0x8A0303);
		}

		@Override
		public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
			int interval = INTERVALS[Math.clamp(amplifier, 0, INTERVALS.length - 1)];
			return duration % interval == 0;
		}

		@Override
		public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
			ticking = true;
			try {
				tick(level, entity, amplifier);
			} finally {
				ticking = false;
			}
			return true;
		}
	}
}
