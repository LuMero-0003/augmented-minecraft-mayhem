package com.mayhem.combat;

import com.mayhem.ServerMemory;
import com.mayhem.augment.BuffTimers;
import com.mayhem.augment.ModAttributes;
import com.mayhem.skill.ModSounds;
import com.mayhem.skill.Skill;
import com.mayhem.skill.Skills;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * 번개 증강(2026-12-14).
 * <ul>
 * <li>{@code lightning_rod}(피뢰침): 16칸 안에 낙뢰가 치면 신속 II 값초.</li>
 * <li>{@code chain_lightning}(연쇄 번개): 내 번개가 맞힌 대상에서 4칸 안 다른 대상 값만큼에게 50% 피해(대상마다 10 tick에 1번).</li>
 * <li>스킬 thunder_god(뇌신): 5초 동안 근접 적중마다 대상에게 낙뢰(10 tick 간격). 그동안 자기 낙뢰에 면역.</li>
 * </ul>
 */
public final class Storm {
	public static final double ROD_RADIUS = 16;
	public static final double CHAIN_RADIUS = 4;
	public static final float CHAIN_RATIO = 0.5F;
	public static final int THUNDER_GOD_TICKS = 100;
	public static final int THUNDER_GOD_INTERVAL = 10;

	private static final Map<UUID, Integer> CHAINED_AT = ServerMemory.map();
	private static final Map<UUID, Integer> BOLT_AT = ServerMemory.map();

	private Storm() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof LightningBolt bolt && !bolt.isRemoved()) {
				for (ServerPlayer player : level.players()) {
					double seconds = ModAttributes.value(player, ModAttributes.LIGHTNING_ROD);
					if (seconds > 0 && player.distanceToSqr(bolt) <= ROD_RADIUS * ROD_RADIUS) {
						player.addEffect(new MobEffectInstance(MobEffects.SPEED, (int) Math.round(seconds * 20), 1));
					}
				}
			}
		});
		DamageCredit.DEALT.register(Storm::onDealt);
	}

	private static void onDealt(DamageCredit.Hit hit) {
		ServerPlayer player = hit.attacker();
		LivingEntity target = hit.target();
		ServerLevel level = player.level();
		int now = level.getServer().getTickCount();
		if (hit.kind() == DamageCredit.Kind.LIGHTNING) {
			int count = (int) ModAttributes.value(player, ModAttributes.CHAIN_LIGHTNING);
			if (count > 0 && now >= CHAINED_AT.getOrDefault(target.getUUID(), 0)) {
				CHAINED_AT.put(target.getUUID(), now + 10);
				Vec3 from = target.getBoundingBox().getCenter();
				level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(CHAIN_RADIUS),
						e -> e != target && Targets.canHit(player, e) && e.distanceToSqr(target) <= CHAIN_RADIUS * CHAIN_RADIUS)
						.stream().sorted(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(target))).limit(count).forEach(e -> {
							CHAINED_AT.put(e.getUUID(), now + 10);
							AugmentDamage.deal(player, e, level.damageSources().lightningBolt(), hit.amount() * CHAIN_RATIO, false);
							spark(level, from, e.getBoundingBox().getCenter());
						});
			}
			return;
		}
		if (hit.kind() == DamageCredit.Kind.NORMAL && BuffTimers.ticksSince(player, "thunder_god") <= THUNDER_GOD_TICKS
				&& now >= BOLT_AT.getOrDefault(player.getUUID(), 0) && target.isAlive()) {
			BOLT_AT.put(player.getUUID(), now + THUNDER_GOD_INTERVAL);
			LightningBolt bolt = net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
			if (bolt != null) {
				bolt.snapTo(target.getX(), target.getY(), target.getZ());
				bolt.setCause(player);
				level.addFreshEntity(bolt);
			}
		}
	}

	/** EntityThunderMixin: 플레이어가 일으킨 낙뢰의 첫 적중은 남아 있던 무적 시간을 무시한다(끝나면 되돌림) */
	public static void strike(net.minecraft.world.entity.Entity entity, LightningBolt bolt, Runnable hit) {
		// 바닐라: 무적 시간이 10 tick보다 많이 남아 있을 때만 피해를 막는다
		if (!(entity instanceof LivingEntity target) || bolt.getCause() == null || target == bolt.getCause()
				|| target.damageCooldownTime <= 10 || bolt.getHitEntities().anyMatch(e -> e == entity)) {
			hit.run();
			return;
		}
		var hurt = (com.mayhem.mixin.LivingEntityHurtAccessor) target;
		int cooldown = target.damageCooldownTime;
		int invulnerable = target.getInvulnerableTime();
		float lastHurt = hurt.mayhem$getLastHurt();
		target.damageCooldownTime = 0;
		target.setInvulnerableTime(0);
		try {
			hit.run();
		} finally {
			target.damageCooldownTime = cooldown;
			target.setInvulnerableTime(invulnerable);
			hurt.mayhem$setLastHurt(lastHurt);
		}
	}

	private static void spark(ServerLevel level, Vec3 from, Vec3 to) {
		Vec3 step = to.subtract(from);
		for (int i = 0; i <= 10; i++) {
			Vec3 at = from.add(step.scale(i / 10.0));
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 2, 0.08, 0.08, 0.08, 0);
		}
	}

	/** 뇌신 중에는 자기 낙뢰 면역(Swordsman.immuneToLightning) */
	public static boolean thunderGodActive(ServerPlayer player) {
		return BuffTimers.ticksSince(player, "thunder_god") <= THUNDER_GOD_TICKS + 20;
	}

	public static boolean thunderGod(Skill.Context c) {
		ServerPlayer player = c.player();
		BuffTimers.mark(player, "thunder_god");
		player.level().sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 1, player.getZ(), 40, 0.5, 0.9, 0.5,
				0.2);
		Skills.sound(player, ModSounds.SKILL_THUNDER_GOD, 1F);
		Skills.cue(player, "lightning", 10);
		return true;
	}
}
