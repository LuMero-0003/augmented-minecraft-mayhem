package com.mayhem.pet;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.game.GameState;
import com.mayhem.mixin.MobAccessor;
import java.util.EnumMap;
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
import net.minecraft.world.entity.animal.polarbear.PolarBear;
import net.minecraft.world.entity.animal.wolf.Wolf;

/**
 * 소환수 증강(울프 라이더·흉포한 북극곰). 속성 {@code mayhem:summon_wolf}·{@code mayhem:summon_polar_bear} &gt; 0이면
 * 게임 진행 중 주인 곁에 1마리를 유지한다. 죽으면 {@link #RESPAWN_TICKS} 뒤 다시 나온다. 주인이 나가거나 증강을 잃거나
 * 게임이 끝나면 지운다(서버 종료 시에도). 공격 대상은 {@link PetCombat}이 정하고, 늑대는 탑승 중에는 싸우지 않는다.
 * 상태는 메모리(저장 안 함), 개체 표식은 {@link Companion}.
 */
public final class Companions {
	public static final int PERIOD = 20;
	public static final int RESPAWN_TICKS = 2400;
	/** 이보다 멀어지면(탑승 중 제외) 주인 곁으로 순간이동 */
	public static final double LEASH = 24;
	/** 대상이 없는 벡스를 주인 곁으로 데려오는 거리 */
	private static final double VEX_ROAM = 12;
	/** 박쥐 정찰 범위: 주인에게서 이만큼까지 날아간다(2026-12-17) */
	public static final double BAT_ROAM = 20;
	private static final net.minecraft.resources.Identifier GOLEM_SPEED = Mayhem.id("golem_guard_speed");

	/** 부활 대기 tick: 기본 {@link #RESPAWN_TICKS}에서 소환사 시너지 summon_respawn_cut을 뺀다(최소 1초) */
	static int respawnTicks(net.minecraft.world.entity.LivingEntity owner) {
		return respawnTicks(owner, RESPAWN_TICKS);
	}

	static int respawnTicks(net.minecraft.world.entity.LivingEntity owner, int base) {
		return Math.max(20, base - (int) com.mayhem.augment.ModAttributes.value(owner,
				com.mayhem.augment.ModAttributes.SUMMON_RESPAWN_CUT));
	}

	public enum Kind {
		WOLF("wolf"),
		POLAR_BEAR("polar_bear"),
		/** 늑구: 보통 크기 늑대, 이동 속도 1.5배 */
		SWIFT_WOLF("swift_wolf"),
		/** 해골 기사(2026-12-13): 부서지지 않는 금 투구를 쓴 해골 궁수 2마리(속성 하나로 두 칸), 90초 뒤 부활 */
		SKELETON_KNIGHT("skeleton_knight", null, 1800),
		SKELETON_KNIGHT_2("skeleton_knight_2", SKELETON_KNIGHT, 1800),
		/** 골렘 경호원: 작은 철 골렘. 주인을 때린 대상을 공격, 주인과 멀수록 빨라진다 */
		GOLEM_GUARD("golem_guard"),
		/** 박쥐 정찰병(2026-12-14): 박쥐 2마리, 주변 적을 주인에게만 발광으로 보여 준다({@link com.mayhem.pet.Minions#batScouts}) */
		BAT("bat", null, 1200),
		BAT_2("bat_2", BAT, 1200),
		/** 벡스 계약(2026-12-14): 벡스 2마리 */
		VEX("vex", null, 1200),
		VEX_2("vex_2", VEX, 1200);

		public final String id;
		public final Holder<Attribute> attribute;
		/** 부활 대기 기본 tick */
		public final int respawn;

		Kind(String id) {
			this(id, null, RESPAWN_TICKS);
		}

		Kind(String id, Kind shared, int respawn) {
			this.id = id;
			this.respawn = respawn;
			this.attribute = shared != null ? shared.attribute : Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
					Mayhem.id("summon_" + id), new RangedAttribute("attribute.name.mayhem.summon_" + id, 0.0, 0.0, 1.0));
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

	private static final Map<UUID, Map<Kind, Slot>> SLOTS = ServerMemory.map();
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
			if (server.getTickCount() % SCOUT_PERIOD == 0) {
				server.getPlayerList().getPlayers().forEach(Companions::scoutAll);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> onDeath(entity));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> friendly(entity, source));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> guard(entity, source));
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
				&& GameState.get(player.level().getServer()).allowsSkills();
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
		} else if (kind == Kind.SKELETON_KNIGHT || kind == Kind.SKELETON_KNIGHT_2) {
			net.minecraft.world.entity.monster.skeleton.Skeleton skeleton = EntityTypes.SKELETON.create(level,
					EntitySpawnReason.MOB_SUMMONED);
			skeleton.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(
					net.minecraft.world.item.Items.BOW));
			net.minecraft.world.item.ItemStack helmet = new net.minecraft.world.item.ItemStack(
					net.minecraft.world.item.Items.GOLDEN_HELMET);
			helmet.set(net.minecraft.core.component.DataComponents.UNBREAKABLE, net.minecraft.util.Unit.INSTANCE);
			skeleton.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, helmet);
			for (net.minecraft.world.entity.EquipmentSlot equipment : net.minecraft.world.entity.EquipmentSlot.values()) {
				skeleton.setDropChance(equipment, 0F);
			}
			mob = skeleton;
		} else if (kind == Kind.GOLEM_GUARD) {
			net.minecraft.world.entity.animal.golem.IronGolem golem = EntityTypes.IRON_GOLEM.create(level,
					EntitySpawnReason.MOB_SUMMONED);
			// 플레이어가 만든 골렘은 바닐라에서 플레이어를 공격하지 못한다. 주인은 friendly()가 보호한다
			golem.setPlayerCreated(false);
			golem.getAttribute(Attributes.SCALE).setBaseValue(0.5);
			golem.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
			golem.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(10);
			mob = golem;
		} else if (kind == Kind.BAT || kind == Kind.BAT_2) {
			net.minecraft.world.entity.ambient.Bat bat = EntityTypes.BAT.create(level, EntitySpawnReason.MOB_SUMMONED);
			bat.setResting(false);
			bat.getAttribute(Attributes.MAX_HEALTH).setBaseValue(12);
			mob = bat;
		} else if (kind == Kind.VEX || kind == Kind.VEX_2) {
			net.minecraft.world.entity.monster.Vex vex = EntityTypes.VEX.create(level, EntitySpawnReason.MOB_SUMMONED);
			vex.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(
					net.minecraft.world.item.Items.IRON_SWORD));
			vex.setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND, 0F);
			vex.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);
			mob = vex;
		} else {
			PolarBear bear = EntityTypes.POLAR_BEAR.create(level, EntitySpawnReason.MOB_SUMMONED);
			// 흉포한 북극곰(2026-12-13): 체력 60·공격력 10, 크기·이동 속도 +50%(1.5배·0.45)
			bear.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
			bear.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(10);
			bear.getAttribute(Attributes.SCALE).setBaseValue(1.5);
			bear.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.45);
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
			boolean flies = mob instanceof net.minecraft.world.entity.ambient.Bat || mob instanceof net.minecraft.world.entity.monster.Vex;
			mob.teleportTo(player.getX(), player.getY() + (flies ? 1.5 : 0), player.getZ());
			return;
		}
		if (Companion.is(mob, Kind.GOLEM_GUARD.id)) {
			// 골렘 경호원: 주인과 멀수록 빠르게(8칸마다 +100%, 최대 3배)
			var speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
			double boost = Math.min(2, mob.distanceTo(player) / 8);
			speed.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(GOLEM_SPEED, boost,
					net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			if (mob.getTarget() == null && mob.distanceTo(player) > 4) {
				mob.getNavigation().moveTo(player, 1.0);
			}
			return;
		}
		if (mob instanceof net.minecraft.world.entity.ambient.Bat) {
			return;
		}
		if (mob instanceof net.minecraft.world.entity.monster.Vex vex) {
			// 대상이 없을 때 주인 둘레를 떠돌고, 많이 뒤처지면 길찾기 대신 주인 머리 위로 끌어온다
			vex.setBoundOrigin(player.blockPosition().above(2));
			if (mob.getTarget() == null && mob.distanceTo(player) > VEX_ROAM) {
				mob.teleportTo(player.getX() + (mob.getRandom().nextDouble() - 0.5) * 3, player.getY() + 2.5,
						player.getZ() + (mob.getRandom().nextDouble() - 0.5) * 3);
			}
			return;
		}
		if ((mob instanceof PolarBear || mob instanceof net.minecraft.world.entity.monster.skeleton.Skeleton)
				&& mob.getTarget() == null && mob.distanceTo(player) > 6) {
			mob.getNavigation().moveTo(player, 1.2);
		}
	}

	/** 바닐라 박쥐가 평균 30 tick마다 가까운 곳으로 목표를 바꾸므로 더 자주 되돌린다. */
	private static final int SCOUT_PERIOD = 5;

	private record Waypoint(net.minecraft.core.BlockPos at, int until) {
	}

	private static final Map<Entity, Waypoint> SCOUTING = new java.util.WeakHashMap<>();

	private static void scoutAll(ServerPlayer player) {
		for (Kind kind : new Kind[] {Kind.BAT, Kind.BAT_2}) {
			if (companion(player, kind) instanceof net.minecraft.world.entity.ambient.Bat bat && bat.isAlive() && bat.level() == player.level()) {
				scout(player, bat);
			}
		}
	}

	/** 박쥐: 주인 둘레 {@link #BAT_ROAM}칸 안의 빈 곳을 골라 다다를 때까지(최대 8초) 날아간다. 너무 멀면 주인 쪽으로 돌아온다. */
	private static void scout(ServerPlayer player, net.minecraft.world.entity.ambient.Bat bat) {
		bat.setResting(false);
		int now = player.level().getServer().getTickCount();
		Waypoint point = SCOUTING.get(bat);
		if (bat.distanceTo(player) > BAT_ROAM) {
			point = new Waypoint(player.blockPosition().above(3), now + PERIOD);
		} else if (point == null || now >= point.until() || point.at().closerToCenterThan(bat.position(), 3)) {
			// 동굴에서는 대부분 막혀 있으므로 빈 곳이 나올 때까지 몇 번 골라 본다
			for (int i = 0; i < 8; i++) {
				double angle = bat.getRandom().nextDouble() * Math.PI * 2;
				double distance = BAT_ROAM * (0.6 + 0.3 * bat.getRandom().nextDouble());
				point = new Waypoint(net.minecraft.core.BlockPos.containing(player.getX() + Math.cos(angle) * distance,
						player.getY() + 1 + bat.getRandom().nextInt(6), player.getZ() + Math.sin(angle) * distance), now + 160);
				if (bat.level().isEmptyBlock(point.at())) {
					break;
				}
			}
		}
		SCOUTING.put(bat, point);
		// 막힌 곳이면 바닐라가 스스로 고른 근처로 난다
		if (bat.level().isEmptyBlock(point.at())) {
			((com.mayhem.mixin.BatAccessor) bat).mayhem$setTargetPosition(point.at());
		}
	}

	/** 소환수 AI: 원래 목표 선택(북극곰은 플레이어 공격 등)을 지운다. 대상은 {@link PetCombat}이 정한다. 다시 로드될 때마다 맞춘다. */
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
		if (kind == Kind.POLAR_BEAR || kind == Kind.SKELETON_KNIGHT || kind == Kind.SKELETON_KNIGHT_2 || kind == Kind.GOLEM_GUARD
				|| kind == Kind.VEX || kind == Kind.VEX_2 || kind == Kind.BAT || kind == Kind.BAT_2) {
			targets.removeAllGoals(goal -> true);
		}
		if (mob instanceof net.minecraft.world.entity.monster.Vex vex) {
			((MobAccessor) mob).mayhem$goalSelector().addGoal(1, new VexAttackGoal(vex));
		}
	}

	/** 골렘 경호원: 주인을 때린 대상을 노린다(주인 자신의 동물 제외). 플레이어가 때리면 몹과 싸우다가도 그 플레이어를 노린다 */
	private static void guard(LivingEntity victim, net.minecraft.world.damagesource.DamageSource source) {
		if (!(victim instanceof ServerPlayer owner) || !(source.getEntity() instanceof LivingEntity attacker) || attacker == owner
				|| owner.getUUID().equals(TamerBonus.owner(attacker))) {
			return;
		}
		Entity golem = companion(owner, Kind.GOLEM_GUARD);
		if (golem instanceof Mob mob && mob.isAlive() && (mob.getTarget() == null || !mob.getTarget().isAlive()
				|| attacker instanceof ServerPlayer && !(mob.getTarget() instanceof ServerPlayer))) {
			mob.setTarget(attacker);
		}
	}

	/** 소환수가 주인·주인의 다른 동물을 해치지 않게(해골 기사 화살 등). 박쥐 정찰병은 벽에 끼어도 피해를 받지 않는다 */
	private static boolean friendly(LivingEntity target, net.minecraft.world.damagesource.DamageSource source) {
		if (target instanceof net.minecraft.world.entity.ambient.Bat && source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)
				&& Companion.of(target) != null) {
			return false;
		}
		Companion companion = source.getEntity() == null ? null : Companion.of(source.getEntity());
		if (companion == null || companion.kind().equals("admin")) {
			return true;
		}
		return !(target.getUUID().equals(companion.owner()) || companion.owner().equals(TamerBonus.owner(target)));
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
			slot.respawnAt = server.getTickCount() + (owner == null ? kind.respawn : respawnTicks(owner, kind.respawn));
			if (owner != null) {
				owner.sendSystemMessage(Component.translatable("mayhem.companion.died." + kind.id,
						respawnTicks(owner, kind.respawn) / 20), false);
			}
		}
	}

	/** 새 게임·디버그: 쓰러진 소환수의 부활 대기를 없앤다 */
	public static void resetRespawn(ServerPlayer player) {
		SLOTS.getOrDefault(player.getUUID(), Map.of()).values().forEach(slot -> slot.respawnAt = 0);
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

	/** 소환수가 먼저 찾아 공격하는 적 플레이어인가: 진행 중이고 PVP가 켜져 있을 때(배틀로얄 평화 시간·아군 제외) */
	public static boolean rival(Mob mob, LivingEntity target) {
		Companion companion = Companion.of(mob);
		MinecraftServer server = mob.level().getServer();
		return companion != null && server != null
				&& server.getPlayerList().getPlayer(companion.owner()) instanceof ServerPlayer owner && owner.level() == target.level()
				&& PetCombat.hunts(owner) && com.mayhem.combat.Targets.canHit(owner, target);
	}
}
