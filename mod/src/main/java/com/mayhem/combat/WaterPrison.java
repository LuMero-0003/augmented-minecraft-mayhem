package com.mayhem.combat;

import com.mayhem.Mayhem;
import com.mayhem.fx.SkillFx;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * 물 감옥(2026-12-17, 포세이돈): 상태 효과 {@code mayhem:water_prison}. 물 밖에 있어도 눈이 물에 잠긴 것처럼 산소가 줄고
 * 0이 되면 바닐라 익사 피해를 받는다({@code mixin/WaterPrisonAirMixin}: 호흡 인챈트·수중 호흡 등 바닐라 판정을 그대로 탄다).
 * 산소 감소 속도: I = 물속과 같음, II = +50%, III = +100%.
 * 머리의 물은 SkillFx {@value #FX}(효과가 끝나면 스스로 사라짐), 본인 화면은 클라이언트 후처리 {@code water_prison}.
 */
public final class WaterPrison {
	public static final int MAX_LEVEL = 3;
	public static final String FX = "water_prison";

	public static final Holder<MobEffect> EFFECT = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT,
			Mayhem.id("water_prison"), new PrisonEffect());

	private static final Map<LivingEntity, ServerPlayer> OWNER = new WeakHashMap<>();
	private static final Map<LivingEntity, SkillFx> BUBBLES = new WeakHashMap<>();

	private WaterPrison() {
	}

	public static void init() {
	}

	/** 물 감옥 amplifier(0 = I)단계를 ticks 동안. */
	public static boolean apply(LivingEntity target, int ticks, int amplifier, @Nullable ServerPlayer owner) {
		if (owner != null && !Targets.canHit(owner, target)
				|| !target.addEffect(new MobEffectInstance(EFFECT, ticks, Math.clamp(amplifier, 0, MAX_LEVEL - 1)), owner)) {
			return false;
		}
		if (owner != null && owner != target) {
			// 이 효과로 익사하면 건 플레이어의 처치
			OWNER.put(target, owner);
			target.setLastHurtByPlayer(owner, ticks + 20);
		}
		target.level().playSound(null, target.getX(), target.getEyeY(), target.getZ(), SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS,
				0.7F, 1.2F);
		return true;
	}

	public static boolean active(LivingEntity entity) {
		return entity.hasEffect(EFFECT);
	}

	/** 이번 tick에 산소를 한 번 더 줄이는가(II는 2 tick마다, III은 매 tick) */
	public static boolean extraAirLoss(LivingEntity entity) {
		MobEffectInstance effect = entity.getEffect(EFFECT);
		return effect != null && (effect.getAmplifier() >= 2 || effect.getAmplifier() == 1 && entity.tickCount % 2 == 0);
	}

	/** 지금 걸린 물 감옥을 건 플레이어(접속 중·같은 차원) */
	public static @Nullable ServerPlayer owner(LivingEntity target) {
		ServerPlayer owner = OWNER.get(target);
		return owner != null && active(target) && !owner.isRemoved() && owner.level() == target.level() ? owner : null;
	}

	private static void showBubble(ServerLevel level, LivingEntity entity) {
		SkillFx fx = BUBBLES.get(entity);
		if (fx == null || fx.isRemoved() || fx.level() != level) {
			BUBBLES.put(entity, SkillFx.spawn(level, entity.position(), FX, headRadius(entity), Integer.MAX_VALUE, entity));
		}
		if (entity.tickCount % 6 == 0) {
			level.sendParticles(ParticleTypes.BUBBLE_POP, entity.getX(), entity.getEyeY(), entity.getZ(), 2, 0.25, 0.2, 0.25, 0.01);
		}
	}

	/** 머리를 덮는 물방울 반지름(플레이어 0.45칸) */
	private static float headRadius(LivingEntity entity) {
		return Math.clamp(Math.min(entity.getBbWidth(), entity.getBbHeight()) * 0.75F, 0.25F, 2F);
	}

	private static final class PrisonEffect extends MobEffect {
		PrisonEffect() {
			super(MobEffectCategory.HARMFUL, 0x2F7FD8);
		}

		@Override
		public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
			return true;
		}

		@Override
		public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
			showBubble(level, entity);
			return true;
		}
	}
}
