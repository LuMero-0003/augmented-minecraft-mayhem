package com.mayhem.pet;

import com.mayhem.Mayhem;
import com.mayhem.game.GameState;
import com.mayhem.mixin.MobAccessor;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.polarbear.PolarBear;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;

/**
 * 소환수 증강(울프 라이더·흉포한 북극곰). 속성 {@code mayhem:summon_wolf}·{@code mayhem:summon_polar_bear} &gt; 0이면
 * 게임 진행 중 주인 곁에 1마리를 유지한다. 죽으면 {@link #RESPAWN_TICKS} 뒤 다시 나온다. 주인이 나가거나 증강을 잃거나
 * 게임이 끝나면 지운다(서버 종료 시에도). 소환수는 근처 적(크리퍼 제외)을 스스로 공격하고, 늑대는 탑승 중에는 싸우지 않는다.
 * 상태는 메모리(저장 안 함), 개체 표식은 {@link Companion}.
 */
public final class Companions {
	public static final int PERIOD = 20;
	public static final int RESPAWN_TICKS = 2400;
	/** 이보다 멀어지면(탑승 중 제외) 주인 곁으로 순간이동 */
	public static final double LEASH = 24;

	/** 부활 대기 tick: 기본 {@link #RESPAWN_TICKS}에서 소환사 시너지 summon_respawn_cut을 뺀다(최소 1초) */
	static int respawnTicks(net.minecraft.world.entity.LivingEntity owner) {
		return Math.max(20, RESPAWN_TICKS - (int) com.mayhem.augment.ModAttributes.value(owner,
				com.mayhem.augment.ModAttributes.SUMMON_RESPAWN_CUT));
	}

	public enum Kind {
		WOLF("wolf"),
		POLAR_BEAR("polar_bear"),
		/** 늑구: 보통 크기 늑대, 이동 속도 1.5배 */
		SWIFT_WOLF("swift_wolf");

		public final String id;
		public final Holder<Attribute> attribute;

		Kind(String id) {
			this.id = id;
			this.attribute = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE, Mayhem.id("summon_" + id),
					new RangedAttribute("attribute.name.mayhem.summon_" + id, 0.0, 0.0, 1.0));
		}

		static Kind of(String id) {
			for (Kind kind : values()) {
				if (kind.id.equals(id)) {
					return kind;
				}
			}
			return null;
		}
	}

	private static final class Slot {
		UUID entity;
		int respawnAt;
	}

	private static final Map<UUID, Map<Kind, Slot>> SLOTS = new HashMap<>();
	/** 소환 중(addFreshEntity → ENTITY_LOAD)에는 아직 슬롯에 등록되기 전이다. */
	private static boolean summoning;

	private Companions() {
	}

	public static void register() {
		Companion.init();
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PERIOD == 0) {
				server.getPlayerList().getPlayers().forEach(Companions::tick);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> onDeath(entity));
		ServerEntityEvents.ENTITY_LOAD.register(Companions::onLoad);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> dismissAll(server, handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (UUID owner : SLOTS.keySet().toArray(UUID[]::new)) {
				dismissAll(server, owner);
			}
		});
	}

	private static boolean wanted(ServerPlayer player, Kind kind) {
		AttributeInstance attr = player.getAttribute(kind.attribute);
		return attr != null && attr.getValue() > 0 && player.isAlive() && !player.isSpectator()
				&& GameState.get(player.level().getServer()).isPlaying();
	}

	public static void tick(ServerPlayer player) {
		for (Kind kind : Kind.values()) {
			Slot slot = SLOTS.getOrDefault(player.getUUID(), Map.of()).get(kind);
			if (!wanted(player, kind)) {
				if (slot != null) {
					dismiss(player.level().getServer(), player.getUUID(), kind);
				}
				continue;
			}
			slot = slots(player.getUUID()).computeIfAbsent(kind, k -> new Slot());
			Entity entity = slot.entity == null ? null : find(player.level().getServer(), slot.entity);
			int now = player.level().getServer().getTickCount();
			if (entity == null || !entity.isAlive()) {
				if (now >= slot.respawnAt) {
					slot.entity = summon(player, kind).getUUID();
				}
				continue;
			}
			follow(player, (Mob) entity);
		}
	}

	private static Map<Kind, Slot> slots(UUID owner) {
		return SLOTS.computeIfAbsent(owner, k -> new EnumMap<>(Kind.class));
	}

	private static Entity find(MinecraftServer server, UUID id) {
		for (ServerLevel level : server.getAllLevels()) {
			Entity entity = level.getEntity(id);
			if (entity != null) {
				return entity;
			}
		}
		return null;
	}

	/** 주인 곁에 소환한다. 능력치·목표 설정은 로드 시({@link #onLoad})에 한다. */
	public static Mob summon(ServerPlayer player, Kind kind) {
		ServerLevel level = player.level();
		Mob mob;
		if (kind == Kind.WOLF) {
			Wolf wolf = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
			wolf.tame(player);
			wolf.setOrderedToSit(false);
			wolf.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
			wolf.getAttribute(Attributes.SCALE).setBaseValue(1.6);
			wolf.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.35);
			mob = wolf;
		} else if (kind == Kind.SWIFT_WOLF) {
			Wolf wolf = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
			wolf.tame(player);
			wolf.setOrderedToSit(false);
			wolf.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
			wolf.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.45);
			mob = wolf;
		} else {
			PolarBear bear = EntityTypes.POLAR_BEAR.create(level, EntitySpawnReason.MOB_SUMMONED);
			// 흉포한 북극곰(2026-12-12): 바닐라 북극곰(체력 30·공격력 6)보다 크기·체력·공격력 크게, 예전 60·10에서 +50%
			bear.getAttribute(Attributes.MAX_HEALTH).setBaseValue(90);
			bear.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(15);
			bear.getAttribute(Attributes.SCALE).setBaseValue(1.5);
			bear.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.3);
			mob = bear;
		}
		mob.setPersistenceRequired();
		mob.setAttached(Companion.ATTACHMENT, new Companion(player.getUUID(), kind.id));
		// 조련사·소환사 체력 보너스를 먼저 붙이고 가득 채운다(예전에는 보너스가 1초 뒤 붙어 덜 찬 채로 소환됐다)
		TamerBonus.apply(level.getServer(), mob);
		mob.setHealth(mob.getMaxHealth());
		mob.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0);
		summoning = true;
		try {
			level.addFreshEntity(mob);
		} finally {
			summoning = false;
		}
		player.sendSystemMessage(Component.translatable("mayhem.companion.summoned." + kind.id), true);
		return mob;
	}

	private static void follow(ServerPlayer player, Mob mob) {
		if (mob.isVehicle()) {
			mob.setTarget(null);
			return;
		}
		if (mob.level() != player.level() || mob.distanceTo(player) > LEASH) {
			if (mob.level() != player.level()) {
				Kind kind = Kind.of(Companion.of(mob).kind());
				mob.discard();
				slots(player.getUUID()).get(kind).entity = summon(player, kind).getUUID();
				return;
			}
			mob.setTarget(null);
			mob.getNavigation().stop();
			mob.teleportTo(player.getX(), player.getY(), player.getZ());
			return;
		}
		if (mob instanceof PolarBear && mob.getTarget() == null && mob.distanceTo(player) > 6) {
			mob.getNavigation().moveTo(player, 1.2);
		}
	}

	/** 소환수 AI: 원래 목표 선택(북극곰은 플레이어 공격 등)을 지우고 근처 적을 노리게 한다. 다시 로드될 때마다 맞춘다. */
	private static void onLoad(Entity entity, ServerLevel level) {
		Companion companion = Companion.of(entity);
		Kind kind = companion == null ? null : Kind.of(companion.kind());
		if (kind == null || !(entity instanceof Mob mob)) {
			return;
		}
		Slot slot = SLOTS.getOrDefault(companion.owner(), Map.of()).get(kind);
		if (!summoning && (slot == null || !entity.getUUID().equals(slot.entity))) {
			entity.discard();
			return;
		}
		var targets = ((MobAccessor) mob).mayhem$targetSelector();
		if (kind == Kind.POLAR_BEAR) {
			targets.removeAllGoals(goal -> true);
		}
		targets.removeAllGoals(goal -> goal instanceof EnemyTargetGoal);
		targets.addGoal(kind == Kind.POLAR_BEAR ? 1 : 5, new EnemyTargetGoal(mob));
	}

	private static void onDeath(LivingEntity entity) {
		Companion companion = Companion.of(entity);
		Kind kind = companion == null ? null : Kind.of(companion.kind());
		if (kind == null) {
			return;
		}
		Slot slot = SLOTS.getOrDefault(companion.owner(), Map.of()).get(kind);
		MinecraftServer server = entity.level().getServer();
		if (slot != null && entity.getUUID().equals(slot.entity)) {
			slot.entity = null;
			ServerPlayer owner = server.getPlayerList().getPlayer(companion.owner());
			slot.respawnAt = server.getTickCount() + (owner == null ? RESPAWN_TICKS : respawnTicks(owner));
			if (owner != null) {
				owner.sendSystemMessage(Component.translatable("mayhem.companion.died." + kind.id, respawnTicks(owner) / 20), false);
			}
		}
	}

	private static void dismiss(MinecraftServer server, UUID owner, Kind kind) {
		Map<Kind, Slot> map = SLOTS.get(owner);
		Slot slot = map == null ? null : map.remove(kind);
		if (slot != null && slot.entity != null) {
			Entity entity = find(server, slot.entity);
			if (entity != null) {
				entity.ejectPassengers();
				entity.discard();
			}
		}
	}

	private static void dismissAll(MinecraftServer server, UUID owner) {
		for (Kind kind : Kind.values()) {
			dismiss(server, owner, kind);
		}
		SLOTS.remove(owner);
	}

	/** 늑대 소환수: 주인이 탑승할 수 있다(양쪽 사이드, 첨부가 동기화됨). */
	public static boolean rideable(Entity entity) {
		return entity instanceof Wolf && Companion.is(entity, Kind.WOLF.id);
	}

	public static Entity companion(ServerPlayer player, Kind kind) {
		Slot slot = SLOTS.getOrDefault(player.getUUID(), Map.of()).get(kind);
		return slot == null || slot.entity == null ? null : find(player.level().getServer(), slot.entity);
	}

	/** 근처 적(크리퍼 제외) 자동 공격. 탑승 중에는 쉰다. */
	static final class EnemyTargetGoal extends NearestAttackableTargetGoal<Mob> {
		EnemyTargetGoal(Mob mob) {
			super(mob, Mob.class, 10, true, false,
					(target, level) -> target instanceof Enemy && !(target instanceof Creeper) && !mob.isVehicle()
							&& !Companion.is(target, "admin"));
		}
	}
}
