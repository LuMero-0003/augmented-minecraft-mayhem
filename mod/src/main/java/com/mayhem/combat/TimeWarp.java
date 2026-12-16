package com.mayhem.combat;

import com.mayhem.ServerMemory;
import com.mayhem.augment.NetheriteRewards;
import com.mayhem.fx.SkillFx;
import com.mayhem.mixin.LivingEntityTimeAccessor;
import com.mayhem.network.TimeWarpPayload;
import com.mayhem.network.TimeZonesPayload;
import com.mayhem.pet.TamerBonus;
import com.mayhem.skill.ModSounds;
import com.mayhem.skill.Skill;
import com.mayhem.skill.Skills;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 시간 감속·산데비스탄(2026-12-13, 규칙은 design/augments.json의 두 증강 메모).
 * <ul>
 * <li>영역은 시전자를 따라간다. 영역 안 엔티티의 배율 = 걸린 영역 중 가장 강한(작은) 배율 하나. 위치 기준 매 tick 판정.</li>
 * <li>플레이어가 아닌 엔티티는 서버에서 tick을 건너뛴다(ServerLevelTimeWarpMixin). 건너뛴 tick에도 불탐·상태 효과·피격 무적 시간은
 * 실제 시간으로 줄인다.</li>
 * <li>플레이어는 클라이언트에 배율을 보내 클라이언트 tick 속도를 늦추고(S2C {@code mayhem:time_warp}), 서버에서 공격 쿨다운·아이템
 * 사용 시간도 같은 비율로 늦춘다.</li>
 * <li>제외: 시전자 자신(자기 영역만), 아군({@link Targets#canHit}), 보스(태그 {@code mayhem:netherite_bosses}), 가속 상태와 그
 * 투사체·소환수·길들인 동물·탄 탈것, 영역이 끝난 뒤 {@link #IMMUNE_TICKS} 동안 면역.</li>
 * </ul>
 */
public final class TimeWarp {
	public static final float RATIO = 1F / 3F;
	public static final double SLOW_RADIUS = 8;
	public static final int SLOW_TICKS = 60;
	public static final double SANDEVISTAN_RADIUS = 10;
	public static final int SANDEVISTAN_TICKS = 80;
	public static final int IMMUNE_TICKS = 60;
	/** 산데비스탄 잔상 하나가 사라지는 시간 */
	/** 잔상 수명: 2026-12-13 1초 더 오래(12 → 32 tick). */
	public static final int GHOST_TICKS = 32;

	/** mobsOnly: 시간정지(2026-12-14) — 플레이어는 멈추지 않고 몹·투사체만 */
	private record Zone(ServerPlayer owner, double radius, float ratio, int endTick, boolean sandevistan, boolean mobsOnly) {
	}

	private static final List<Zone> ZONES = ServerMemory.list();
	private static final Map<UUID, Integer> ACCELERATED = ServerMemory.map();
	private static final Map<UUID, Integer> IMMUNE = ServerMemory.map();
	private static final Map<Entity, Float> FACTOR = new WeakHashMap<>();
	private static final Map<Entity, Float> PROGRESS = new WeakHashMap<>();
	private static final Map<UUID, Float> SENT = ServerMemory.map();

	private TimeWarp() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(TimeWarpPayload.TYPE, TimeWarpPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TimeZonesPayload.TYPE, TimeZonesPayload.CODEC);
		ServerTickEvents.START_SERVER_TICK.register(TimeWarp::update);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player));
		ServerPlayerEvents.AFTER_RESPAWN.register(com.mayhem.Mayhem.AFTER_COPY, (oldPlayer, newPlayer, alive) -> reset(newPlayer));
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> reset(player));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				reset(player);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			ZONES.clear();
			ACCELERATED.clear();
			IMMUNE.clear();
			FACTOR.clear();
			PROGRESS.clear();
			SENT.clear();
		});
	}

	// ---- 스킬 ----

	/** 시간 감속(조건형): 3초 동안 주변 8칸의 시간 1/3 */
	public static boolean timeSlow(Skill.Context c) {
		return open(c.player(), SLOW_RADIUS * c.power(), SLOW_TICKS, false);
	}

	/** 산데비스탄(액티브): 4초 동안 주변 10칸의 시간 1/3, 시전자는 가속 상태 */
	public static boolean sandevistan(Skill.Context c) {
		return open(c.player(), SANDEVISTAN_RADIUS * c.power(), SANDEVISTAN_TICKS, true);
	}

	/** 시간정지(액티브, 2026-12-14): 2초 동안 주변 8칸의 몹·투사체가 멈춘다(배율 {@link #FREEZE_RATIO}). 플레이어는 멈추지 않는다. */
	public static boolean frozenMoment(Skill.Context c) {
		ServerPlayer player = c.player();
		int ticks = durationTicks(player, FREEZE_TICKS);
		double radius = FREEZE_RADIUS * c.power();
		ZONES.add(new Zone(player, radius, FREEZE_RATIO, player.level().getServer().getTickCount() + ticks, false, true));
		zonesChanged = true;
		ServerLevel level = player.level();
		SkillFx.spawn(level, player.position(), "time_stop", (float) radius, ticks, player);
		Skills.sound(player, ModSounds.SKILL_TIME_SLOW, 1F);
		Skills.cue(player, "teleport", 10);
		return true;
	}

	public static final float FREEZE_RATIO = 0.01F;
	public static final double FREEZE_RADIUS = 8;
	public static final int FREEZE_TICKS = 40;

	/** 시간술사 3 {@code time_duration}: 시간 감속·가속·정지 지속시간 × (1 + 값) */
	public static int durationTicks(ServerPlayer player, int base) {
		return (int) Math.round(base * (1 + com.mayhem.augment.ModAttributes.value(player, com.mayhem.augment.ModAttributes.TIME_DURATION)));
	}

	private static boolean open(ServerPlayer player, double radius, int baseTicks, boolean accelerate) {
		int now = player.level().getServer().getTickCount();
		int ticks = durationTicks(player, baseTicks);
		ZONES.add(new Zone(player, radius, RATIO, now + ticks, accelerate, false));
		zonesChanged = true;
		ServerLevel level = player.level();
		SkillFx.spawn(level, player.position(), "aim_ring", (float) radius, ticks, player);
		for (int i = 0; i < 72; i++) {
			double angle = Math.PI * 2 * i / 72;
			level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX() + Math.cos(angle) * radius, player.getY() + 0.3,
					player.getZ() + Math.sin(angle) * radius, 1, 0, 0.05, 0, 0);
		}
		if (accelerate) {
			ACCELERATED.put(player.getUUID(), now + ticks);
			Skills.sound(player, ModSounds.SKILL_SANDEVISTAN, 1F);
			// 사이버펑크 산데비스탄 연출: 시작 물결 → 지속 청록·가속 화면 → 종료 물결(update에서)
			Skills.cue(player, "sandevistan_start", 10);
			Skills.cue(player, "sandevistan", ticks);
		} else {
			Skills.sound(player, ModSounds.SKILL_TIME_SLOW, 1F);
			Skills.cue(player, "teleport", 10);
		}
		return true;
	}

	// ---- 판정 ----

	private static void update(MinecraftServer server) {
		int now = server.getTickCount();
		IMMUNE.values().removeIf(end -> end <= now);
		ACCELERATED.values().removeIf(end -> end <= now);
		ZONES.removeIf(zone -> {
			if (zone.endTick() > now && zone.owner().isAlive() && !zone.owner().isRemoved()) {
				return false;
			}
			for (Entity e : affected(zone)) {
				IMMUNE.put(e.getUUID(), now + IMMUNE_TICKS);
			}
			ServerPlayer owner = zone.owner();
			if (zone.sandevistan()) {
				owner.level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), ModSounds.SKILL_SANDEVISTAN_END, SoundSource.PLAYERS,
						0.9F, 1F);
				if (owner.isAlive()) {
					Skills.cue(owner, "sandevistan_end", 10);
				}
			} else if (!zone.mobsOnly() || owner.isAlive()) {
				owner.level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), ModSounds.SKILL_TIME_END, SoundSource.PLAYERS, 0.8F,
						1F);
			}
			zonesChanged = true;
			return true;
		});
		FACTOR.clear();
		for (Zone zone : ZONES) {
			for (Entity e : affected(zone)) {
				if (!(zone.mobsOnly() && e instanceof Player)) {
					FACTOR.merge(e, zone.ratio(), Math::min);
				}
			}
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			float factor = FACTOR.getOrDefault(player, 1F);
			Float sent = SENT.get(player.getUUID());
			if (sent == null ? factor < 1F : sent != factor) {
				send(player, factor);
			}
			if (factor < 1F) {
				slowPlayerActions(player, factor);
				capSpeed(player, factor);
			} else {
				HISTORY.remove(player.getUUID());
			}
			if (ACCELERATED.containsKey(player.getUUID())) {
				afterimage(player, now);
			}
		}
		if (zonesChanged) {
			zonesChanged = false;
			broadcastZones(server);
		}
	}

	/** 산데비스탄 잔상: 수평으로 움직이는 동안 매 tick 연한 청록 입체 사람 형상(SkillFx sandevistan_ghost, 몸 방향·팔다리 흔들림 포함)을 남긴다. */
	private static void afterimage(ServerPlayer player, int now) {
		// 걸은 거리로 팔다리 흔들림을 계산한다(바닐라 걷기 애니메이션: 위치 ≈ 거리 × 4, 각도 = cos(위치 × 0.6662) × 1.4 × 속도)
		Vec3 pos = player.position();
		Vec3 last = GHOST_LAST.put(player.getUUID(), pos);
		double step = last == null ? 0 : Math.min(1, Math.hypot(pos.x - last.x, pos.z - last.z));
		double walked = GHOST_WALK.merge(player.getUUID(), step, Double::sum);
		// 수평으로 움직일 때만 매 tick(제자리·제자리 점프는 내 위치에 겹쳐 1인칭 화면을 가리므로 남기지 않는다, 2026-12-13)
		if (step <= 0.05) {
			return;
		}
		float speed = (float) Math.min(1, step * 4);
		float swing = (float) (Math.cos(walked * 4 * 0.6662) * 1.4 * speed);
		SkillFx.spawn(player.level(), pos, "sandevistan_ghost", player.getBbHeight() / 1.8F, GHOST_TICKS, null,
				player.yBodyRot, (float) Math.toDegrees(Math.clamp(swing, -1.4F, 1.4F)));
	}

	/** 잔상 팔다리 흔들림용: 마지막 위치·누적 걸은 거리(산데비스탄 중인 플레이어만, 메모리). */
	private static final Map<UUID, Vec3> GHOST_LAST = ServerMemory.map();
	private static final Map<UUID, Double> GHOST_WALK = ServerMemory.map();

	// ---- 서버 속도 제한(조작한 클라이언트가 감속 영역에서 빨리 움직이지 못하게) ----

	/** 최근 위치(감속 중인 플레이어만) */
	private static final Map<UUID, ArrayDeque<Vec3>> HISTORY = ServerMemory.map();
	private static final int HISTORY_TICKS = 10;

	/**
	 * 감속 중 10 tick 동안의 수평 이동 거리가 (속도 속성 × 4 + 0.05) × 배율 × 10 + 1.5칸을 넘으면 10 tick 전 위치로 되돌린다.
	 * 정상 클라이언트는 tick 속도가 배율만큼 느려 이 한도 안에서 움직인다. 탈것·겉날개·크리에이티브·피격 직후(넉백)는 검사하지 않는다.
	 */
	private static void capSpeed(ServerPlayer player, float factor) {
		ArrayDeque<Vec3> history = HISTORY.computeIfAbsent(player.getUUID(), id -> new ArrayDeque<>());
		if (player.isPassenger() || player.isFallFlying() || player.isCreative() || player.isSpectator() || player.hurtTime > 0) {
			history.clear();
			return;
		}
		history.addLast(player.position());
		if (history.size() <= HISTORY_TICKS) {
			return;
		}
		Vec3 oldest = history.removeFirst();
		double perTick = player.getAttributeValue(Attributes.MOVEMENT_SPEED) * 4 + 0.05;
		double limit = perTick * factor * HISTORY_TICKS + 1.5;
		if (oldest.distanceToSqr(player.getX(), oldest.y, player.getZ()) > limit * limit) {
			player.connection.teleport(oldest.x, oldest.y, oldest.z, player.getYRot(), player.getXRot());
			history.clear();
			com.mayhem.Mayhem.LOGGER.debug("{} moved too fast inside a time slow zone", player.getPlainTextName());
		}
	}

	// ---- 클라이언트 보간용 영역 목록(S2C mayhem:time_zones) ----

	private static boolean zonesChanged;

	private static void broadcastZones(MinecraftServer server) {
		List<TimeZonesPayload.Zone> list = new ArrayList<>();
		for (Zone zone : ZONES) {
			list.add(new TimeZonesPayload.Zone(zone.owner().getId(), (float) zone.radius(), zone.ratio()));
		}
		TimeZonesPayload payload = new TimeZonesPayload(list);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (ServerPlayNetworking.canSend(player, TimeZonesPayload.TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
	}

	private static List<Entity> affected(Zone zone) {
		ServerPlayer owner = zone.owner();
		double radiusSq = zone.radius() * zone.radius();
		AABB box = owner.getBoundingBox().inflate(zone.radius());
		return owner.level().getEntities((Entity) null, box, e -> e.distanceToSqr(owner) <= radiusSq && affects(owner, e));
	}

	private static boolean affects(ServerPlayer owner, Entity e) {
		// 투사체는 쏜 사람과 관계없이 영역 안이면 모두 느려진다(시전자·아군·가속 중인 사람의 것, 면역 시간 포함, 2026-12-14)
		if (e instanceof Projectile) {
			return true;
		}
		if (e == owner || e instanceof SkillFx || e.isSpectator() || e.getType().builtInRegistryHolder().is(NetheriteRewards.BOSSES)
				|| IMMUNE.containsKey(e.getUUID()) || accelerated(e)) {
			return false;
		}
		if (e instanceof LivingEntity living && !Targets.canHit(owner, living)) {
			return false;
		}
		for (Entity passenger : e.getPassengers()) {
			if (passenger == owner || passenger instanceof LivingEntity rider && !Targets.canHit(owner, rider)) {
				return false;
			}
		}
		return true;
	}

	/** 가속 상태: 산데비스탄 시전자와 그 투사체·소환수·길들인 동물·탄 탈것 */
	public static boolean accelerated(Entity e) {
		if (ACCELERATED.isEmpty()) {
			return false;
		}
		if (ACCELERATED.containsKey(e.getUUID())) {
			return true;
		}
		if (e instanceof Projectile projectile && projectile.getOwner() != null
				&& ACCELERATED.containsKey(projectile.getOwner().getUUID())) {
			return true;
		}
		if (e instanceof LivingEntity living) {
			UUID owner = TamerBonus.owner(living);
			if (owner != null && ACCELERATED.containsKey(owner)) {
				return true;
			}
		}
		Entity driver = e.getControllingPassenger();
		return driver != null && ACCELERATED.containsKey(driver.getUUID());
	}

	/** ServerLevelTimeWarpMixin: true면 이번 tick을 건너뛴다 */
	public static boolean skipTick(Entity entity) {
		if (entity instanceof Player || FACTOR.isEmpty()) {
			return false;
		}
		Float factor = FACTOR.get(entity);
		if (factor == null || factor >= 1F) {
			PROGRESS.remove(entity);
			return false;
		}
		float progress = PROGRESS.getOrDefault(entity, 0F) + factor;
		if (progress >= 1F) {
			PROGRESS.put(entity, progress - 1F);
			return false;
		}
		PROGRESS.put(entity, progress);
		realTime(entity);
		return true;
	}

	/** 건너뛴 tick에도 시간으로 재는 것은 실제 시간대로 흐른다(불탐·상태 효과·피격 무적) */
	private static void realTime(Entity entity) {
		if (entity.getRemainingFireTicks() > 0) {
			entity.setRemainingFireTicks(entity.getRemainingFireTicks() - 1);
		}
		if (entity.getInvulnerableTime() > 0) {
			entity.setInvulnerableTime(entity.getInvulnerableTime() - 1);
		}
		if (entity instanceof LivingEntity living) {
			if (living.damageCooldownTime > 0) {
				living.damageCooldownTime--;
			}
			((LivingEntityTimeAccessor) living).mayhem$tickEffects();
		}
	}

	private static void slowPlayerActions(ServerPlayer player, float factor) {
		float progress = PROGRESS.getOrDefault(player, 0F) + factor;
		if (progress >= 1F) {
			PROGRESS.put(player, progress - 1F);
			return;
		}
		PROGRESS.put(player, progress);
		LivingEntityTimeAccessor access = (LivingEntityTimeAccessor) player;
		access.mayhem$setAttackStrengthTicker(Math.max(0, access.mayhem$getAttackStrengthTicker() - 1));
		if (player.isUsingItem()) {
			access.mayhem$setUseItemRemaining(access.mayhem$getUseItemRemaining() + 1);
		}
	}

	private static void send(ServerPlayer player, float factor) {
		SENT.put(player.getUUID(), factor);
		if (ServerPlayNetworking.canSend(player, TimeWarpPayload.TYPE)) {
			ServerPlayNetworking.send(player, new TimeWarpPayload(factor));
		}
	}

	private static void reset(ServerPlayer player) {
		ACCELERATED.remove(player.getUUID());
		PROGRESS.remove(player);
		send(player, 1F);
	}

	private static void forget(@Nullable ServerPlayer player) {
		if (player == null) {
			return;
		}
		if (ZONES.removeIf(zone -> zone.owner() == player)) {
			zonesChanged = true;
		}
		HISTORY.remove(player.getUUID());
		ACCELERATED.remove(player.getUUID());
		SENT.remove(player.getUUID());
	}

	public static void init() {
	}
}
