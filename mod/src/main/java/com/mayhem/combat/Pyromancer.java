package com.mayhem.combat;

import com.mayhem.game.GameState;
import com.mayhem.pet.TamerBonus;
import com.mayhem.skill.ModSounds;
import com.mayhem.skill.Skill;
import com.mayhem.skill.Skills;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 시간에 걸쳐 동작하는 공격 스킬 모음(화염술사·종족·소환사). 피해는 {@link AugmentDamage}(증강 피해, 무적 시간 무시)로 준다.
 * <ul>
 * <li>{@code melee_ignite}(화염술사 3): 근접 공격(PLAYER_ATTACK)일 때만 대상 3 × power초 점화.</li>
 * <li>{@code fire_zone}(화염술사 5, 배틀로얄): 플레이어를 처치하면 그 자리 반경 {@link #ZONE_RADIUS}칸에 3초 불길.
 * 0.5초마다 안의 적(적대 몹·다른 플레이어)에게 화염 피해 2, 자신은 1 회복.</li>
 * <li>{@code dragon_breath}(엔더 드래곤의 심장, 액티브): 3초 동안 바라보는 방향 {@link #BREATH_RANGE}칸·30° 원뿔에 쓰는 즉시부터
 * 1.5 × power 피해를 0.25초마다(총 18 × power, 적대 몹은 2배). 숨소리는 0.25초, 발사음은 0.1초마다.</li>
 * <li>{@code ink}(먹물 주머니): {@link #INK_RADIUS}칸 안 다른 플레이어에게 실명 II 2초.</li>
 * <li>{@code body_slam}(가라 몸통박치기!, 액티브): 조준선 대상에게 내 소환수·길들인 동물(32칸 안)이 돌진해 공격력 × 1.5 × power 피해.</li>
 * </ul>
 */
public final class Pyromancer {
	public static final double ZONE_RADIUS = 4;
	public static final int ZONE_TICKS = 60;
	public static final double BREATH_RANGE = 8;
	public static final int BREATH_TICKS = 60;
	/** 브레스 피해 간격(tick)과 1회 피해(× power). 3초 동안 12번 = 총 18 × power. 몬스터(적대 몹)에게는 2배(2026-12-12). */
	public static final int BREATH_HIT_INTERVAL = 5;
	public static final float BREATH_HIT_DAMAGE = 1.5F;
	public static final float BREATH_MONSTER_MULTIPLIER = 2F;
	public static final double INK_RADIUS = 6;
	public static final double SLAM_RANGE = 24;
	public static final double PET_RANGE = 32;

	private record Zone(UUID owner, ServerLevel level, Vec3 center, int endTick) {
	}

	private record Breath(UUID owner, float power, int startTick, int endTick) {
	}

	private static final List<Zone> ZONES = new ArrayList<>();
	private static final List<Breath> BREATHS = new ArrayList<>();

	private Pyromancer() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Pyromancer::tick);
	}

	private static DamageSource source(ServerPlayer player, ResourceKey<DamageType> type) {
		return new DamageSource(player.level().registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(type), player);
	}

	/** 적: 적대 몹, 배틀로얄이면 다른 플레이어도(관전 제외) */
	private static boolean enemy(ServerPlayer owner, LivingEntity entity) {
		if (entity == owner || !entity.isAlive() || entity.isSpectator()) {
			return false;
		}
		if (entity instanceof Player) {
			return GameState.get(owner.level().getServer()).battleRoyale();
		}
		return entity instanceof Enemy;
	}

	public static boolean meleeIgnite(Skill.Context c) {
		LivingEntity target = c.target();
		if (target == null || !target.isAlive() || target.fireImmune() || c.source() == null
				|| !c.source().is(DamageTypes.PLAYER_ATTACK)) {
			return false;
		}
		target.igniteForSeconds(3F * c.power());
		c.player().level().sendParticles(ParticleTypes.FLAME, target.getX(), target.getY() + 1, target.getZ(), 10, 0.3, 0.3,
				0.3, 0.02);
		return true;
	}

	public static boolean fireZone(Skill.Context c) {
		if (!(c.target() instanceof Player)) {
			return false;
		}
		ServerPlayer player = c.player();
		ZONES.add(new Zone(player.getUUID(), player.level(), c.target().position(),
				player.level().getServer().getTickCount() + ZONE_TICKS));
		player.level().playSound(null, c.target().getX(), c.target().getY(), c.target().getZ(), ModSounds.SKILL_FIRE_ZONE,
				SoundSource.PLAYERS, 1F, 0.8F);
		return true;
	}

	public static boolean dragonBreath(Skill.Context c) {
		ServerPlayer player = c.player();
		BREATHS.removeIf(b -> b.owner().equals(player.getUUID()));
		int now = player.level().getServer().getTickCount();
		Breath breath = new Breath(player.getUUID(), c.power(), now, now + BREATH_TICKS);
		BREATHS.add(breath);
		// 첫 피해는 쓰는 즉시, 그 뒤 0.25초마다
		breathe(player, breath, now);
		Skills.cue(player, "breath", BREATH_TICKS);
		// 월드 이펙트(시선을 따라가는 원뿔·심지·입 앞 빛, 클라이언트 SkillFxRenderer)
		com.mayhem.fx.SkillFx.spawn(player.level(), player.position(), "dragon_breath", (float) BREATH_RANGE, BREATH_TICKS, player);
		return true;
	}

	public static boolean ink(Skill.Context c) {
		ServerPlayer player = c.player();
		List<ServerPlayer> targets = player.level().getEntitiesOfClass(ServerPlayer.class,
				player.getBoundingBox().inflate(INK_RADIUS), p -> p != player && !p.isSpectator() && p.isAlive()
						&& p.distanceToSqr(player) <= INK_RADIUS * INK_RADIUS);
		if (targets.isEmpty()) {
			return false;
		}
		for (ServerPlayer target : targets) {
			target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, Math.round(40 * c.power()), 1), player);
		}
		player.level().sendParticles(ParticleTypes.SQUID_INK, player.getX(), player.getY() + 1, player.getZ(), 60,
				INK_RADIUS / 3, 0.8, INK_RADIUS / 3, 0.05);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.SKILL_INK, SoundSource.PLAYERS,
				1F, 1F);
		return true;
	}

	public static boolean bodySlam(Skill.Context c) {
		ServerPlayer player = c.player();
		ServerLevel level = player.level();
		LivingEntity target = aimed(player, SLAM_RANGE);
		if (target == null) {
			return false;
		}
		List<Mob> pets = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(PET_RANGE),
				mob -> mob.isAlive() && mob != target && player.getUUID().equals(TamerBonus.owner(mob)));
		if (pets.isEmpty()) {
			return false;
		}
		// 2026-12-12: 동물이 실제로 대상에게 부딪혀야 피해(SlamCast, 최대 SLAM_TICKS 동안 대상 쪽으로 돌진)
		SlamCast cast = new SlamCast();
		int end = level.getServer().getTickCount() + SLAM_TICKS;
		for (Mob pet : pets) {
			Vec3 to = target.position().subtract(pet.position());
			// 메모(2026-12-13): 돌진 전에 대상을 바라본다
			float yaw = (float) (net.minecraft.util.Mth.atan2(to.z, to.x) * net.minecraft.util.Mth.RAD_TO_DEG) - 90F;
			pet.setYRot(yaw);
			pet.setYHeadRot(yaw);
			pet.setYBodyRot(yaw);
			pet.getLookControl().setLookAt(target);
			pet.setDeltaMovement(to.multiply(1, 0, 1).normalize().scale(slamSpeed(to)).add(0, 0.35, 0));
			pet.needsSync = true;
			pet.setTarget(target);
			double attack = pet.getAttributes().hasAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)
					? pet.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) : 2;
			float damage = (float) (Math.max(2, attack) * 1.5 * c.power());
			SLAMS.add(new Slam(player.getUUID(), pet, target, damage, end, cast));
			level.sendParticles(ParticleTypes.CLOUD, pet.getX(), pet.getY() + 0.5, pet.getZ(), 10, 0.3, 0.2, 0.3, 0.05);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.SKILL_DASH, SoundSource.PLAYERS, 0.7F, 0.8F);
		return true;
	}

	/** 몸통박치기 돌진 최대 시간(tick)과 속도(칸/tick, 먼 동물일수록 빠르게) */
	public static final int SLAM_TICKS = 40;

	private static double slamSpeed(Vec3 to) {
		return Math.clamp(to.horizontalDistance() / 15, 0.8, 2.0);
	}

	/** 한 번의 시전: 맞힘 소리는 여러 마리가 맞혀도 한 번 */
	private static final class SlamCast {
		boolean hit;
	}

	private record Slam(UUID owner, Mob pet, LivingEntity target, float damage, int endTick, SlamCast cast) {
	}

	private static final List<Slam> SLAMS = new ArrayList<>();

	private static void tickSlams(MinecraftServer server, int now) {
		SLAMS.removeIf(slam -> {
			Mob pet = slam.pet();
			LivingEntity target = slam.target();
			ServerPlayer owner = server.getPlayerList().getPlayer(slam.owner());
			if (owner == null || now > slam.endTick() || !pet.isAlive() || pet.isRemoved() || !target.isAlive()
					|| target.isRemoved() || pet.level() != target.level()) {
				return true;
			}
			if (pet.getBoundingBox().inflate(0.4).intersects(target.getBoundingBox())) {
				ServerLevel level = (ServerLevel) target.level();
				AugmentDamage.deal(owner, target, level.damageSources().mobAttack(pet), slam.damage(), false);
				Vec3 push = target.position().subtract(pet.position()).multiply(1, 0, 1);
				if (push.lengthSqr() > 1.0E-4) {
					target.setDeltaMovement(target.getDeltaMovement().add(push.normalize().scale(0.8)).add(0, 0.3, 0));
					target.needsSync = true;
				}
				level.sendParticles(ParticleTypes.CLOUD, target.getX(), target.getY() + target.getBbHeight() / 2, target.getZ(), 14,
						0.4, 0.3, 0.4, 0.08);
				if (!slam.cast().hit) {
					slam.cast().hit = true;
					level.playSound(null, target.getX(), target.getY(), target.getZ(), ModSounds.SKILL_BODY_SLAM, SoundSource.PLAYERS,
							1F, 1F);
				}
				return true;
			}
			// 대상 쪽으로 계속 돌진(높이 속도는 그대로: 점프·낙하는 물리대로)
			Vec3 to = target.position().subtract(pet.position());
			Vec3 flat = to.multiply(1, 0, 1);
			if (flat.lengthSqr() > 1.0E-4) {
				Vec3 dash = flat.normalize().scale(slamSpeed(to));
				pet.setDeltaMovement(dash.x, pet.getDeltaMovement().y, dash.z);
				pet.needsSync = true;
			}
			return false;
		});
	}

	/** 조준선 10° 안, range칸 안에서 시야가 닿는 가장 정면의 생명체 */
	private static @Nullable LivingEntity aimed(ServerPlayer player, double range) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		return player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(range),
				e -> e != player && e.isAlive() && !e.isSpectator() && e.distanceToSqr(player) <= range * range
						&& !player.getUUID().equals(TamerBonus.owner(e)) && player.hasLineOfSight(e)
						&& e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look) > Math.cos(Math.toRadians(10)))
				.stream().min(Comparator.comparingDouble(e -> -e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look)))
				.orElse(null);
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		ZONES.removeIf(zone -> now >= zone.endTick());
		BREATHS.removeIf(breath -> now >= breath.endTick());
		if (!SLAMS.isEmpty()) {
			tickSlams(server, now);
		}
		for (Zone zone : ZONES) {
			ServerPlayer owner = server.getPlayerList().getPlayer(zone.owner());
			ServerLevel level = zone.level();
			level.sendParticles(ParticleTypes.FLAME, zone.center().x, zone.center().y + 0.2, zone.center().z, 8,
					ZONE_RADIUS / 2, 0.1, ZONE_RADIUS / 2, 0.01);
			if (owner == null || now % 10 != 0) {
				continue;
			}
			AABB box = new AABB(zone.center(), zone.center()).inflate(ZONE_RADIUS, 2, ZONE_RADIUS);
			for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box,
					e -> e.position().distanceToSqr(zone.center()) <= ZONE_RADIUS * ZONE_RADIUS)) {
				if (entity == owner) {
					owner.heal(1);
				} else if (enemy(owner, entity)) {
					AugmentDamage.dealOverTime(owner, entity, source(owner, DamageTypes.IN_FIRE), 2);
				}
			}
		}
		for (Breath breath : BREATHS) {
			ServerPlayer owner = server.getPlayerList().getPlayer(breath.owner());
			if (owner == null || !owner.isAlive() || now == breath.startTick()) {
				continue;
			}
			breathe(owner, breath, now);
		}
	}

	/** 브레스 1 tick: 원뿔 모양 입자(판정 원뿔과 같은 크기), 5 tick마다 숨소리, 2 tick마다 발사음, 시작부터 5 tick마다 피해. */
	private static void breathe(ServerPlayer owner, Breath breath, int now) {
		ServerLevel level = owner.level();
		Vec3 eye = owner.getEyePosition();
		Vec3 look = owner.getLookAngle();
		double tan = Math.tan(Math.toRadians(30));
		for (int i = 1; i <= 8; i++) {
			double distance = i * BREATH_RANGE / 8;
			// 원뿔 단면 반지름 = 거리 × tan(30°). 가우스 퍼짐이라 반지름의 절반을 표준편차로 쓴다
			double spread = distance * tan * 0.5;
			Vec3 at = eye.add(look.scale(distance));
			// 용의 숨결 입자 17개/tick(예전 24개에서 30% 줄임), 화염 입자는 쓰지 않는다(월드 이펙트가 대신함)
			level.sendParticles(net.minecraft.core.particles.PowerParticleOption.create(ParticleTypes.DRAGON_BREATH, 1F), at.x, at.y, at.z, i == 8 ? 3 : 2, spread, spread, spread, 0.01);
			level.sendParticles(ParticleTypes.PORTAL, at.x, at.y, at.z, 3, spread, spread, spread, 0.1);
		}
		int elapsed = now - breath.startTick();
		// 0.25초마다: 숨소리가 끊기지 않게 겹친다
		if (elapsed % 5 == 0) {
			level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), ModSounds.SKILL_BREATH_LOOP, SoundSource.PLAYERS,
					1F, 0.9F + owner.getRandom().nextFloat() * 0.2F);
		}
		// 0.1초(2 tick)마다 화염구 발사음: 계속 뿜어내는 느낌
		if (elapsed % 2 == 0) {
			level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), ModSounds.SKILL_BREATH, SoundSource.PLAYERS, 1F,
					0.9F + owner.getRandom().nextFloat() * 0.2F);
		}
		// 0.25초마다 피해(쓰는 즉시 포함 3초에 12번)
		if (elapsed % BREATH_HIT_INTERVAL != 0) {
			return;
		}
		for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, owner.getBoundingBox().inflate(BREATH_RANGE),
				e -> e != owner && e.isAlive() && !e.isSpectator()
						&& e.getBoundingBox().getCenter().distanceToSqr(eye) <= BREATH_RANGE * BREATH_RANGE
						&& e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look) > Math.cos(Math.toRadians(30))
						&& owner.hasLineOfSight(e) && !owner.getUUID().equals(TamerBonus.owner(e)))) {
			AugmentDamage.dealOverTime(owner, entity, source(owner, DamageTypes.DRAGON_BREATH),
					BREATH_HIT_DAMAGE * breath.power() * (entity instanceof net.minecraft.world.entity.monster.Enemy ? BREATH_MONSTER_MULTIPLIER : 1F));
		}
	}
}
