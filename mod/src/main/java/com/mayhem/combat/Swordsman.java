package com.mayhem.combat;

import com.mayhem.Mayhem;
import com.mayhem.augment.ModAttributes;
import com.mayhem.network.AirSweepPayload;
import com.mayhem.skill.Skill;
import com.mayhem.skill.SkillService;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 검사·천둥 시너지와 검 증강.
 * <ul>
 * <li>{@code mayhem:air_sweep} &gt; 0: 검을 허공에 휘둘러도(공격 충전 90% 이상) 앞쪽 {@link #AIR_SWEEP_RANGE}칸에 휩쓸기
 * (바닐라 식 1 + 휩쓸기 비율 × 공격력). 클라이언트가 C2S {@code mayhem:air_sweep}을 보내고 서버가 검사한다.</li>
 * <li>스킬 {@code spin_slash}(회전 베기): 검을 들고 있을 때만, 반경 {@link #SPIN_RADIUS}칸 적에게 공격력 × power 피해.</li>
 * <li>스킬 {@code lightning}(천둥검): 대상에 낙뢰(원인 = 사용자) + 신속 II 4 × power초.</li>
 * <li>{@code mayhem:lightning_immune} &gt; 0: 자신이 일으킨 낙뢰에 맞지 않는다({@code mixin/EntityThunderMixin}).</li>
 * </ul>
 */
public final class Swordsman {
	public static final double AIR_SWEEP_RANGE = 3;
	public static final double SPIN_RADIUS = 3.75;
	/** 회전 베기 바닥 소용돌이 지속 시간(tick). */
	public static final int SPIN_FX_TICKS = 11;

	private Swordsman() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(AirSweepPayload.TYPE, AirSweepPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(AirSweepPayload.TYPE, (payload, context) -> {
			if (!airSweep(context.player())) {
				Mayhem.LOGGER.debug("Rejected air sweep from {}", context.player().getPlainTextName());
			}
		});
	}

	/** @return 휩쓸기를 했으면 true */
	public static boolean airSweep(ServerPlayer player) {
		if (ModAttributes.value(player, ModAttributes.AIR_SWEEP) <= 0 || !player.isAlive() || player.isSpectator()
				|| !com.mayhem.item.ModItems.isBlade(player.getMainHandItem()) || player.getAttackStrengthScale(0.5F) < 0.9F) {
			return false;
		}
		ServerLevel level = player.level();
		float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		float sweep = 1F + (float) player.getAttributeValue(Attributes.SWEEPING_DAMAGE_RATIO) * damage;
		Vec3 look = player.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0, look.z).normalize();
		Vec3 center = player.position().add(flat.scale(AIR_SWEEP_RANGE / 2)).add(0, 1, 0);
		for (LivingEntity target : targets(player, new AABB(center, center).inflate(AIR_SWEEP_RANGE / 2 + 0.5, 1, AIR_SWEEP_RANGE / 2 + 0.5))) {
			AugmentDamage.deal(player, target, player.damageSources().playerAttack(player), sweep, true);
		}
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, center.x, center.y, center.z, 1, 0, 0, 0, 0);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP,
				SoundSource.PLAYERS, 1F, 1F);
		player.resetAttackStrengthTicker();
		return true;
	}

	private static List<LivingEntity> targets(ServerPlayer player, AABB box) {
		return player.level().getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive()
				&& !(e instanceof ArmorStand) && !e.isAlliedTo(player) && !(e.isSpectator()) && Targets.canHit(player, e));
	}

	/** 회전 베기: 검이 없으면 발동하지 않는다(쿨다운 없음). */
	public static boolean spinSlash(Skill.Context c) {
		ServerPlayer player = c.player();
		if (!com.mayhem.item.ModItems.isBlade(player.getMainHandItem())) {
			return false;
		}
		ServerLevel level = player.level();
		float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE) * c.power();
		boolean hitAny = false;
		for (LivingEntity target : targets(player, player.getBoundingBox().inflate(SPIN_RADIUS, 1, SPIN_RADIUS))) {
			if (target.distanceToSqr(player) <= SPIN_RADIUS * SPIN_RADIUS) {
				hitAny |= AugmentDamage.deal(player, target, player.damageSources().playerAttack(player), damage, false);
			}
		}
		// 판정 반경(SPIN_RADIUS)에 맞춘 허리 높이 소용돌이(월드 이펙트, 클라이언트 SkillFxRenderer) + 바깥 불티
		// 화면 후처리는 쓰지 않는다(시야를 가림, 2026-12-12 결정)
		com.mayhem.fx.SkillFx.spawn(level, player.position(), "spin_slash", (float) SPIN_RADIUS, SPIN_FX_TICKS, player);
		for (int i = 0; i < 24; i++) {
			double angle = Math.PI * 2 * i / 24;
			level.sendParticles(ParticleTypes.SMALL_FLAME, player.getX() + Math.cos(angle) * SPIN_RADIUS, player.getY() + 0.9,
					player.getZ() + Math.sin(angle) * SPIN_RADIUS, 1, 0.1, 0.2, 0.1, 0.02);
			if (i % 2 == 0) {
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX() + Math.cos(angle) * (SPIN_RADIUS + 0.7),
						player.getY() + 0.8, player.getZ() + Math.sin(angle) * (SPIN_RADIUS + 0.7), 1, 0.05, 0.05, 0.05, 0.0);
			}
		}
		// 시전음: 날카로운 칼바람(skill.spin_slash) + 높은 휘두름
		level.playSound(null, player.getX(), player.getY(), player.getZ(), com.mayhem.skill.ModSounds.SKILL_SPIN_SLASH,
				SoundSource.PLAYERS, 1.2F, 1F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP,
				SoundSource.PLAYERS, 1F, 1.45F);
		if (hitAny) {
			// 맞힌 수와 관계없이 한 번만
			level.playSound(null, player.getX(), player.getY(), player.getZ(), com.mayhem.skill.ModSounds.SKILL_SPIN_HIT,
					SoundSource.PLAYERS, 1F, 0.95F + player.getRandom().nextFloat() * 0.1F);
		}
		return true;
	}

	/** 천둥검: 대상 위치에 낙뢰, 사용자에게 신속 II 4 × power초. */
	public static boolean lightning(Skill.Context c) {
		LivingEntity target = c.target();
		ServerPlayer player = c.player();
		if (target == null || !target.isAlive()) {
			return false;
		}
		ServerLevel level = player.level();
		LightningBolt bolt = net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
		if (bolt == null) {
			return false;
		}
		bolt.snapTo(target.getX(), target.getY(), target.getZ());
		bolt.setCause(player);
		level.addFreshEntity(bolt);
		com.mayhem.skill.Skills.cue(player, "lightning", 8);
		player.addEffect(new MobEffectInstance(MobEffects.SPEED, Math.round(80 * c.power()), 1));
		return true;
	}

	/** EntityThunderMixin: 자기가 일으킨 낙뢰 면역 */
	public static boolean immuneToLightning(net.minecraft.world.entity.Entity entity, LightningBolt bolt) {
		return com.mayhem.skill.MoreSkills.ownStormBolt(entity, bolt) || entity instanceof ServerPlayer player
				&& bolt.getCause() == player && (ModAttributes.value(player, ModAttributes.LIGHTNING_IMMUNE) > 0
						|| Storm.thunderGodActive(player));
	}

	public static void init() {
		SkillService.class.getName();
	}
}
