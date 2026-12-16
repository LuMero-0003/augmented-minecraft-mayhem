package com.mayhem.skill;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.ModAttributes;
import com.mayhem.combat.AugmentDamage;
import com.mayhem.combat.Cleric;
import com.mayhem.combat.Frost;
import com.mayhem.combat.TimedModifiers;
import com.mayhem.game.GameState;
import com.mayhem.mixin.BeeAccessor;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 2026-12-13 추가 액티브 스킬과 일부 패시브. 연출은 입자·기존 화면 연출·바닐라 이벤트 소리(skill-fx 규칙: 모양이 뚜렷한 스킬만 전용 이펙트).
 * <ul>
 * <li>flame_dash(화염 돌진): 돌진 + 0.5초 동안 지나간 자리에 불, 시전자 화염 저항 3초</li>
 * <li>meteor(운석): 시선 지점(최대 {@link #METEOR_RANGE}칸) 위에서 떨어져 반경 {@link #METEOR_RADIUS} 피해 10 × power + 점화, 블록 피해 없음</li>
 * <li>war_drum(전쟁의 북): 16칸 안 아군 공격력 +20% 10초</li>
 * <li>sonic_blast(음파 폭발): 앞쪽 10칸·30° 원뿔 피해 6 × power + 넉백</li>
 * <li>smoke_bomb(연막탄): 6칸 안 적 실명 3초(몹은 대상 해제), 자신 신속 II 4초</li>
 * <li>summon_storm(폭풍 소환): 10초 동안 2초마다 12칸 안 무작위 적에게 낙뢰(시전자·시전자 동물은 맞지 않음)</li>
 * <li>call_trader(상인 호출): 떠돌이 상인 소환(5분 뒤 떠남)</li>
 * <li>time_rewind(시간 역행): 5초 전 위치·체력으로(같은 차원일 때만)</li>
 * <li>bee_lord(벌의 군주): 벌 3마리 10초, 16칸 안 적 공격(배틀로얄은 적 플레이어 우선), 침을 잃지 않음</li>
 * <li>패시브 {@code mayhem:static_charge}(피해): 근접 3번째마다 대상 주변 적 3명에게 연쇄 피해</li>
 * </ul>
 */
public final class MoreSkills {
	public static final double METEOR_RANGE = 32;
	public static final double METEOR_RADIUS = 4;
	public static final double SONIC_RANGE = 10;
	/**
	 * 운석이 떨어지기 시작하는 위치(목표 기준)와 낙하 tick. 효과음(sounds/ai/skill/meteor.ogg)의 폭발이 0.94초에 터지므로
	 * 19 tick째에 착지한다(효과음을 바꾸면 같이 맞출 것). 클라이언트 이펙트(SkillFxExtra)도 같은 값으로 그린다.
	 */
	public static final Vec3 METEOR_OFFSET = new Vec3(-6, 24, -6);
	public static final int METEOR_FALL_TICKS = 19;
	public static final double METEOR_SPEED = METEOR_OFFSET.length() / METEOR_FALL_TICKS;
	public static final double SONIC_COS = Math.cos(Math.toRadians(30));
	public static final double SMOKE_RADIUS = 6;
	public static final double STORM_RADIUS = 12;
	public static final int STORM_PERIOD = 40;
	public static final int STORM_STRIKES = 5;
	public static final int STORM_DURATION = STORM_PERIOD * STORM_STRIKES;
	public static final double ALLY_RADIUS = 16;
	public static final int REWIND_TICKS = 100;
	public static final int BEE_TICKS = 200;
	public static final double BEE_RANGE = 16;
	public static final double STATIC_RANGE = 6;

	private record Trail(UUID owner, int endTick) {
	}

	private static final class Meteor {
		final UUID owner;
		final ServerLevel level;
		final Vec3 target;
		Vec3 pos;
		final float power;

		Meteor(UUID owner, ServerLevel level, Vec3 target, float power) {
			this.owner = owner;
			this.level = level;
			this.target = target;
			this.pos = target.add(METEOR_OFFSET);
			this.power = power;
		}
	}

	private static final class Storm {
		final UUID owner;
		int next;
		int left;
		final float power;
		/** 지속 시간 끝(10초): 남은 낙뢰가 있어도 여기서 끝난다 */
		final int endTick;

		Storm(UUID owner, int next, int left, float power) {
			this.owner = owner;
			this.next = next;
			this.endTick = next + STORM_DURATION;
			this.left = left;
			this.power = power;
		}
	}

	private record Snapshot(ResourceKey<Level> dimension, Vec3 pos, float yRot, float xRot, float health) {
	}

	private record Swarm(UUID owner, List<Bee> bees, int endTick) {
	}

	private static final List<Trail> TRAILS = ServerMemory.list();
	/** 화염 돌진이 놓은 불 → 시전자(시전자에게는 불이 붙지 않는다, mixin/BaseFireBlockMixin). 불이 꺼지면 지운다. */
	private static final Map<GlobalPos, UUID> DASH_FIRES = ServerMemory.map();
	private static final List<Meteor> METEORS = ServerMemory.list();
	private static final List<Storm> STORMS = ServerMemory.list();
	private static final Set<LightningBolt> STORM_BOLTS = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
	private static final Map<UUID, Deque<Snapshot>> HISTORY = ServerMemory.map();
	private static final List<Swarm> SWARMS = ServerMemory.list();
	private static final Map<UUID, Integer> STATIC_HITS = ServerMemory.map();

	private MoreSkills() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(MoreSkills::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			HISTORY.remove(id);
			STATIC_HITS.remove(id);
			SWARMS.removeIf(s -> {
				if (s.owner().equals(id)) {
					s.bees().forEach(Bee::discard);
					return true;
				}
				return false;
			});
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			SWARMS.forEach(s -> s.bees().forEach(Bee::discard));
			SWARMS.clear();
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0 && source.is(DamageTypes.PLAYER_ATTACK) && source.getEntity() instanceof ServerPlayer attacker) {
				staticCharge(attacker, entity);
			}
		});
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		tickTrails(server, now);
		forgetBurntOutFires(server);
		tickMeteors(server);
		tickStorms(server, now);
		tickSwarms(server, now);
		if (now % 5 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				Deque<Snapshot> history = HISTORY.computeIfAbsent(player.getUUID(), id -> new ArrayDeque<>());
				if (!player.isAlive()) {
					history.clear();
					continue;
				}
				history.addLast(new Snapshot(player.level().dimension(), player.position(), player.getYRot(), player.getXRot(),
						player.getHealth()));
				while (history.size() > REWIND_TICKS / 5 + 1) {
					history.removeFirst();
				}
			}
		}
	}

	// ---- 화염 돌진 ----

	public static boolean flameDash(Skill.Context c) {
		Skill dash = Skills.get("dash");
		if (dash == null || !dash.run(c)) {
			return false;
		}
		ServerPlayer player = c.player();
		player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 60, 0, false, false, true));
		TRAILS.add(new Trail(player.getUUID(), player.level().getServer().getTickCount() + 10));
		player.level().sendParticles(ParticleTypes.FLAME, player.getX(), player.getY() + 0.8, player.getZ(), 30, 0.4, 0.5, 0.4, 0.12);
		ring(player.level(), player.position(), 1.5, ParticleTypes.SMALL_FLAME);
		Skills.sound(player, ModSounds.SKILL_FLAME_DASH, 1F);
		return true;
	}

	private static void tickTrails(MinecraftServer server, int now) {
		TRAILS.removeIf(trail -> {
			ServerPlayer player = server.getPlayerList().getPlayer(trail.owner());
			if (player == null || now > trail.endTick()) {
				return true;
			}
			ServerLevel level = player.level();
			BlockPos pos = player.blockPosition();
			if (level.getBlockState(pos).isAir() && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(),
					net.minecraft.core.Direction.UP)) {
				level.setBlockAndUpdate(pos, BaseFireBlock.getState(level, pos));
				DASH_FIRES.put(GlobalPos.of(level.dimension(), pos.immutable()), trail.owner());
			}
			level.sendParticles(ParticleTypes.FLAME, player.getX(), player.getY() + 0.3, player.getZ(), 6, 0.3, 0.2, 0.3, 0.02);
			return false;
		});
	}

	/** 이 불이 entity가 화염 돌진으로 놓은 불인가 */
	public static boolean isOwnDashFire(Level level, BlockPos pos, Entity entity) {
		return !DASH_FIRES.isEmpty() && entity instanceof ServerPlayer
				&& entity.getUUID().equals(DASH_FIRES.get(GlobalPos.of(level.dimension(), pos)));
	}

	private static void forgetBurntOutFires(MinecraftServer server) {
		DASH_FIRES.keySet().removeIf(at -> {
			ServerLevel level = server.getLevel(at.dimension());
			return level == null || level.isLoaded(at.pos()) && !(level.getBlockState(at.pos()).getBlock() instanceof BaseFireBlock);
		});
	}

	// ---- 운석 ----

	public static boolean meteor(Skill.Context c) {
		ServerPlayer player = c.player();
		Vec3 eye = player.getEyePosition();
		var hit = player.level().clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(METEOR_RANGE)),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		Vec3 target = hit.getType() == HitResult.Type.MISS ? eye.add(player.getLookAngle().scale(METEOR_RANGE)) : hit.getLocation();
		METEORS.add(new Meteor(player.getUUID(), player.level(), target, c.power()));
		com.mayhem.fx.SkillFx.spawn(player.level(), target, "meteor", (float) METEOR_RADIUS,
				METEOR_FALL_TICKS + 26, null);
		// 낙하음과 폭발이 한 파일: 착지 지점에서 재생해 폭발 순간이 착지와 겹친다
		player.level().playSound(null, target.x, target.y, target.z, ModSounds.SKILL_METEOR, SoundSource.PLAYERS, 1F, 1F);
		Skills.cue(player, "breath", 10);
		return true;
	}

	private static void tickMeteors(MinecraftServer server) {
		for (Iterator<Meteor> it = METEORS.iterator(); it.hasNext();) {
			Meteor meteor = it.next();
			Vec3 step = meteor.target.subtract(meteor.pos);
			double distance = step.length();
			boolean landing = distance <= METEOR_SPEED + 1.0E-6;
			Vec3 next = landing ? meteor.target : meteor.pos.add(step.scale(METEOR_SPEED / distance));
			for (int i = 0; i < 3; i++) {
				Vec3 p = meteor.pos.lerp(next, i / 3.0);
				meteor.level.sendParticles(ParticleTypes.FLAME, p.x, p.y, p.z, 6, 0.35, 0.35, 0.35, 0.02);
				meteor.level.sendParticles(ParticleTypes.LARGE_SMOKE, p.x, p.y, p.z, 2, 0.3, 0.3, 0.3, 0.01);
			}
			meteor.pos = next;
			if (!landing) {
				continue;
			}
			it.remove();
			ServerPlayer owner = server.getPlayerList().getPlayer(meteor.owner);
			Vec3 at = meteor.target;
			meteor.level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 1, 0, 0, 0, 0);
			meteor.level.sendParticles(ParticleTypes.LAVA, at.x, at.y + 0.5, at.z, 30, METEOR_RADIUS / 2, 0.5, METEOR_RADIUS / 2, 0);
			ring(meteor.level, at, METEOR_RADIUS, ParticleTypes.FLAME);
			if (owner == null || owner.level() != meteor.level) {
				continue;
			}
			for (LivingEntity target : meteor.level.getEntitiesOfClass(LivingEntity.class,
					new net.minecraft.world.phys.AABB(at, at).inflate(METEOR_RADIUS),
					e -> Frost.enemy(owner, e) && e.position().distanceToSqr(at) <= METEOR_RADIUS * METEOR_RADIUS)) {
				AugmentDamage.deal(owner, target, meteor.level.damageSources().indirectMagic(owner, owner), 10 * meteor.power, false);
				com.mayhem.combat.DamageHooks.ignite(owner, target, 4);
			}
		}
	}

	// ---- 전쟁의 북 ----

	public static boolean warDrum(Skill.Context c) {
		ServerPlayer player = c.player();
		int ticks = Math.round(200 * c.power());
		for (LivingEntity ally : Cleric.allies(player, ALLY_RADIUS)) {
			TimedModifiers.apply(ally, Attributes.ATTACK_DAMAGE, Mayhem.id("war_drum"), 0.2,
					AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, ticks);
			player.level().sendParticles(ParticleTypes.NOTE, ally.getX(), ally.getY() + ally.getBbHeight() + 0.4, ally.getZ(), 3, 0.3,
					0.1, 0.3, 1);
			// 적용 중 표시: 머리 위 전쟁의 북 아이콘(효과 시간 동안, 대상을 따라감)
			com.mayhem.fx.SkillFx.spawn(player.level(), ally.position(), "icon:war_drum", 0.3F, ticks, ally);
		}
		ring(player.level(), player.position(), ALLY_RADIUS, ParticleTypes.CRIT);
		Skills.sound(player, ModSounds.SKILL_WAR_DRUM, 1.4F);
		Skills.cue(player, "rage", 20);
		return true;
	}

	// ---- 얘가 초대형거인이야. ----

	/** 6×power초 동안 크기 +500%, 이동 속도 -70%. 끝나면 TimedModifiers가 되돌린다. */
	public static boolean titan(Skill.Context c) {
		ServerPlayer player = c.player();
		int ticks = Math.round(120 * c.power());
		TimedModifiers.apply(player, Attributes.SCALE, Mayhem.id("titan_scale"), 5, AttributeModifier.Operation.ADD_VALUE, ticks);
		TimedModifiers.apply(player, Attributes.MOVEMENT_SPEED, Mayhem.id("titan_speed"), -0.7,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, ticks);
		// 2026-12-14: 점프력 크게 증가 + 착지 폭발(com.mayhem.combat.Crusher.titanLanding), 높이 뛰어도 낙하 피해 없음
		TimedModifiers.apply(player, Attributes.JUMP_STRENGTH, Mayhem.id("titan_jump"), 1.2,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, ticks);
		TimedModifiers.apply(player, Attributes.SAFE_FALL_DISTANCE, Mayhem.id("titan_fall"), 40, AttributeModifier.Operation.ADD_VALUE,
				ticks);
		com.mayhem.combat.Crusher.startTitan(player, ticks, c.power());
		player.level().sendParticles(ParticleTypes.EXPLOSION, player.getX(), player.getY() + 1, player.getZ(), 6, 1.5, 1, 1.5, 0);
		ring(player.level(), player.position(), 3, ParticleTypes.CLOUD);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
				net.minecraft.sounds.SoundEvents.RAVAGER_ROAR, net.minecraft.sounds.SoundSource.PLAYERS, 1.5F, 0.6F);
		Skills.cue(player, "rage", 20);
		return true;
	}

	// ---- 음파 폭발 ----

	public static boolean sonicBlast(Skill.Context c) {
		ServerPlayer player = c.player();
		com.mayhem.fx.SkillFx.spawn(player.level(), player.position(), "sonic_blast", (float) SONIC_RANGE, 12, player);
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		for (LivingEntity target : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SONIC_RANGE),
				e -> Frost.enemy(player, e))) {
			Vec3 to = target.getBoundingBox().getCenter().subtract(eye);
			if (to.length() > SONIC_RANGE || to.normalize().dot(look) < SONIC_COS) {
				continue;
			}
			AugmentDamage.deal(player, target, player.level().damageSources().sonicBoom(player), 6 * c.power(), false);
			target.push(look.x * 1.4, 0.45, look.z * 1.4);
			target.needsSync = true;
		}
		// 원뿔 판정 크기에 맞춘 입자(축 따라 음파 고리, 끝 지름 = 거리 × tan 30°)
		for (int i = 1; i <= SONIC_RANGE; i++) {
			Vec3 p = eye.add(look.scale(i));
			player.level().sendParticles(ParticleTypes.SONIC_BOOM, p.x, p.y, p.z, 1, 0, 0, 0, 0);
			double spread = i * Math.tan(Math.toRadians(30)) / 2;
			player.level().sendParticles(ParticleTypes.CLOUD, p.x, p.y, p.z, 3, spread, spread, spread, 0.01);
		}
		Skills.sound(player, ModSounds.SKILL_SONIC_BLAST, 1F);
		Skills.cue(player, "shockwave", 10);
		return true;
	}

	// ---- 연막탄 ----

	public static boolean smokeBomb(Skill.Context c) {
		ServerPlayer player = c.player();
		int ticks = Math.round(60 * c.power());
		for (LivingEntity target : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SMOKE_RADIUS),
				e -> Frost.enemy(player, e) && e.distanceToSqr(player) <= SMOKE_RADIUS * SMOKE_RADIUS)) {
			target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, ticks, 0), player);
			if (target instanceof Mob mob && mob.getTarget() == player) {
				mob.setTarget(null);
			}
		}
		player.addEffect(new MobEffectInstance(MobEffects.SPEED, 80, 1));
		player.level().sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, player.getX(), player.getY() + 1, player.getZ(), 50,
				SMOKE_RADIUS / 3, 0.8, SMOKE_RADIUS / 3, 0.02);
		player.level().sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY() + 0.5, player.getZ(), 40,
				SMOKE_RADIUS / 2, 0.4, SMOKE_RADIUS / 2, 0.02);
		Skills.sound(player, ModSounds.SKILL_SMOKE_BOMB, 1F);
		Skills.cue(player, "shadow_step", 10);
		return true;
	}

	// ---- 폭풍 소환 ----

	public static boolean summonStorm(Skill.Context c) {
		ServerPlayer player = c.player();
		STORMS.removeIf(s -> s.owner.equals(player.getUUID()));
		STORMS.add(new Storm(player.getUUID(), player.level().getServer().getTickCount(), STORM_STRIKES, c.power()));
		Skills.sound(player, ModSounds.SKILL_STORM, 1.2F);
		stormCloud(player);
		player.level().sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 1, player.getZ(), 30, 0.5, 0.8, 0.5,
				0.2);
		Skills.cue(player, "lightning", 10);
		return true;
	}

	private static void tickStorms(MinecraftServer server, int now) {
		STORMS.removeIf(storm -> {
			ServerPlayer player = server.getPlayerList().getPlayer(storm.owner);
			if (player == null || !player.isAlive() || storm.left <= 0 || now >= storm.endTick) {
				return true;
			}
			if (now % 4 == 0) {
				stormCloud(player);
			}
			if (now < storm.next) {
				return false;
			}
			storm.next = now + STORM_PERIOD;
			List<LivingEntity> targets = player.level().getEntitiesOfClass(LivingEntity.class,
					player.getBoundingBox().inflate(STORM_RADIUS),
					e -> Frost.enemy(player, e) && e.distanceToSqr(player) <= STORM_RADIUS * STORM_RADIUS);
			if (targets.isEmpty()) {
				return false;
			}
			storm.left--;
			// 우선순위가 가장 높은 무리 안에서 무작위(Targets.PRIORITY: 적 플레이어 → 적대 → 평화 → 중립)
			int best = targets.stream().mapToInt(com.mayhem.combat.Targets::rank).min().orElse(0);
			List<LivingEntity> top = targets.stream().filter(e -> com.mayhem.combat.Targets.rank(e) == best).toList();
			LivingEntity target = top.get(player.getRandom().nextInt(top.size()));
			LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(player.level(), EntitySpawnReason.TRIGGERED);
			if (bolt != null) {
				bolt.snapTo(target.getX(), target.getY(), target.getZ());
				bolt.setCause(player);
				STORM_BOLTS.add(bolt);
				player.level().addFreshEntity(bolt);
			}
			return false;
		});
	}

	/** 먹구름: 시전자 위 5~6칸에 낙뢰 범위(STORM_RADIUS)만큼 퍼진 연기 + 가끔 전기. 지속 시간 동안 4 tick마다. */
	private static void stormCloud(ServerPlayer player) {
		ServerLevel level = player.level();
		var random = player.getRandom();
		for (int i = 0; i < 40; i++) {
			double r = STORM_RADIUS * Math.sqrt(random.nextDouble());
			double angle = random.nextDouble() * Math.PI * 2;
			level.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX() + Math.cos(angle) * r, player.getY() + 5.5 + random.nextDouble() * 0.8,
					player.getZ() + Math.sin(angle) * r, 1, 0.3, 0.1, 0.3, 0.0);
		}
		if (random.nextInt(3) == 0) {
			double angle = random.nextDouble() * Math.PI * 2;
			double r = STORM_RADIUS * random.nextDouble();
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX() + Math.cos(angle) * r, player.getY() + 5.5,
					player.getZ() + Math.sin(angle) * r, 6, 0.5, 0.2, 0.5, 0.1);
		}
	}

	/** EntityThunderMixin(Swordsman.immuneToLightning): 폭풍 소환 낙뢰는 시전자와 그 동물을 맞히지 않는다 */
	public static boolean ownStormBolt(net.minecraft.world.entity.Entity entity, LightningBolt bolt) {
		ServerPlayer cause = bolt.getCause();
		return cause != null && STORM_BOLTS.contains(bolt)
				&& (entity == cause || entity instanceof LivingEntity living
						&& cause.getUUID().equals(com.mayhem.pet.TamerBonus.owner(living)));
	}

	// ---- 상인 호출 ----

	public static boolean callTrader(Skill.Context c) {
		ServerPlayer player = c.player();
		WanderingTrader trader = EntityTypes.WANDERING_TRADER.create(player.level(), EntitySpawnReason.TRIGGERED);
		if (trader == null) {
			return false;
		}
		Vec3 flat = player.getLookAngle().multiply(1, 0, 1);
		Vec3 at = player.position().add(flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize().scale(2));
		trader.snapTo(at.x, player.getY(), at.z, player.getYRot() + 180, 0);
		trader.setDespawnDelay(6000);
		player.level().addFreshEntity(trader);
		player.level().sendParticles(ParticleTypes.HAPPY_VILLAGER, at.x, player.getY() + 1, at.z, 20, 0.4, 0.8, 0.4, 0);
		player.level().sendParticles(ParticleTypes.POOF, at.x, player.getY() + 0.5, at.z, 15, 0.3, 0.5, 0.3, 0.05);
		Skills.sound(player, ModSounds.SKILL_TRADER, 1F);
		return true;
	}

	// ---- 시간 역행 ----

	public static boolean timeRewind(Skill.Context c) {
		ServerPlayer player = c.player();
		Deque<Snapshot> history = HISTORY.get(player.getUUID());
		Snapshot past = history == null ? null : history.peekFirst();
		if (past == null || !past.dimension().equals(player.level().dimension())) {
			return false;
		}
		ServerLevel level = player.level();
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1, player.getZ(), 40, 0.4, 0.8, 0.4, 0.05);
		player.teleportTo(level, past.pos().x, past.pos().y, past.pos().z, Set.of(), past.yRot(), past.xRot(), true);
		Voidwalker.onTeleport(player);
		player.setHealth(Math.min(player.getMaxHealth(), Math.max(player.getHealth(), past.health())));
		player.fallDistance = 0;
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, past.pos().x, past.pos().y + 1, past.pos().z, 40, 0.4, 0.8, 0.4, 0.05);
		com.mayhem.fx.SkillFx.spawn(level, past.pos(), "rewind", 1.6F, 16, null);
		history.clear();
		Skills.sound(player, ModSounds.SKILL_REWIND, 1F);
		Skills.cue(player, "teleport", 12);
		return true;
	}

	// ---- 벌의 군주 ----

	public static boolean beeLord(Skill.Context c) {
		ServerPlayer player = c.player();
		List<Bee> bees = new ArrayList<>();
		int count = Math.max(1, Math.round(3 * c.power()));
		for (int i = 0; i < count; i++) {
			Bee bee = EntityTypes.BEE.create(player.level(), EntitySpawnReason.TRIGGERED);
			if (bee == null) {
				continue;
			}
			double angle = Math.PI * 2 * i / count;
			bee.snapTo(player.getX() + Math.cos(angle), player.getY() + 1.5, player.getZ() + Math.sin(angle), player.getYRot(), 0);
			bee.setStayOutOfHiveCountdown(BEE_TICKS + 100);
			player.level().addFreshEntity(bee);
			bees.add(bee);
		}
		if (bees.isEmpty()) {
			return false;
		}
		SWARMS.add(new Swarm(player.getUUID(), bees, player.level().getServer().getTickCount() + BEE_TICKS));
		for (Bee bee : bees) {
			player.level().sendParticles(ParticleTypes.WAX_ON, bee.getX(), bee.getY() + 0.3, bee.getZ(), 6, 0.2, 0.2, 0.2, 0.5);
		}
		player.level().sendParticles(ParticleTypes.FALLING_HONEY, player.getX(), player.getY() + 2, player.getZ(), 12, 0.6, 0.2, 0.6, 0);
		Skills.sound(player, ModSounds.SKILL_SUMMON, 1F);
		return true;
	}

	private static void tickSwarms(MinecraftServer server, int now) {
		SWARMS.removeIf(swarm -> {
			ServerPlayer player = server.getPlayerList().getPlayer(swarm.owner());
			if (player == null || now > swarm.endTick()) {
				swarm.bees().forEach(bee -> {
					if (bee.isAlive()) {
						((ServerLevel) bee.level()).sendParticles(ParticleTypes.POOF, bee.getX(), bee.getY(), bee.getZ(), 4, 0.1, 0.1,
								0.1, 0.01);
					}
					bee.discard();
				});
				return true;
			}
			swarm.bees().removeIf(bee -> !bee.isAlive());
			if (now % 10 != 0) {
				return false;
			}
			LivingEntity target = beeTarget(player);
			for (Bee bee : swarm.bees()) {
				((BeeAccessor) bee).mayhem$setHasStung(false);
				if (target != null) {
					bee.setPersistentAngerTarget(EntityReference.of(target));
					bee.startPersistentAngerTimer();
					bee.setTarget(target);
				} else if (bee.distanceToSqr(player) > 9) {
					bee.getNavigation().moveTo(player, 1.2);
				}
			}
			return false;
		});
	}

	private static LivingEntity beeTarget(ServerPlayer player) {
		List<LivingEntity> enemies = player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(BEE_RANGE),
				e -> Frost.enemy(player, e) && e.distanceToSqr(player) <= BEE_RANGE * BEE_RANGE);
		return enemies.stream().min(com.mayhem.combat.Targets.PRIORITY.thenComparingDouble(e -> e.distanceToSqr(player))).orElse(null);
	}

	/** 벌의 군주 벌이면 주인 UUID(TamerBonus.owner: 처치 귀속·자기 스킬 보호) */
	public static UUID beeOwnerId(LivingEntity entity) {
		if (!(entity instanceof Bee) || SWARMS.isEmpty()) {
			return null;
		}
		for (Swarm swarm : SWARMS) {
			if (swarm.bees().contains(entity)) {
				return swarm.owner();
			}
		}
		return null;
	}

	// ---- 정전기(패시브) ----

	private static void staticCharge(ServerPlayer attacker, LivingEntity first) {
		double damage = ModAttributes.value(attacker, ModAttributes.STATIC_CHARGE)
				* (1 + ModAttributes.value(attacker, ModAttributes.THUNDER_DAMAGE));
		if (damage <= 0) {
			return;
		}
		int hits = STATIC_HITS.merge(attacker.getUUID(), 1, Integer::sum);
		if (hits < 3) {
			return;
		}
		STATIC_HITS.put(attacker.getUUID(), 0);
		ServerLevel level = attacker.level();
		List<LivingEntity> chained = level.getEntitiesOfClass(LivingEntity.class, first.getBoundingBox().inflate(STATIC_RANGE),
				e -> e != first && Frost.enemy(attacker, e) && e.distanceToSqr(first) <= STATIC_RANGE * STATIC_RANGE).stream()
				.sorted(Comparator.comparingDouble(e -> e.distanceToSqr(first))).limit(3).toList();
		Vec3 from = first.getBoundingBox().getCenter();
		for (LivingEntity target : chained) {
			Vec3 to = target.getBoundingBox().getCenter();
			for (int i = 0; i <= 8; i++) {
				Vec3 p = from.lerp(to, i / 8.0);
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 2, 0.05, 0.05, 0.05, 0);
			}
			AugmentDamage.deal(attacker, target, level.damageSources().indirectMagic(attacker, attacker), (float) damage, false);
			from = to;
		}
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, first.getX(), first.getY() + first.getBbHeight() / 2, first.getZ(), 10, 0.3,
				0.3, 0.3, 0.1);
		level.playSound(null, first.getX(), first.getY(), first.getZ(), ModSounds.SKILL_STATIC, SoundSource.PLAYERS, 1F, 1.2F);
	}

	private static void ring(ServerLevel level, Vec3 center, double radius, net.minecraft.core.particles.SimpleParticleType particle) {
		int points = (int) Math.ceil(radius * 6);
		for (int i = 0; i < points; i++) {
			double angle = Math.PI * 2 * i / points;
			level.sendParticles(particle, center.x + Math.cos(angle) * radius, center.y + 0.2, center.z + Math.sin(angle) * radius, 1,
					0, 0.05, 0, 0.01);
		}
	}

	public static void init() {
	}
}