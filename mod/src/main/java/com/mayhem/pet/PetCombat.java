package com.mayhem.pet;

import com.mayhem.ServerMemory;
import com.mayhem.combat.DamageCredit;
import com.mayhem.combat.Targets;
import com.mayhem.game.ClearService;
import com.mayhem.game.GamePhase;
import com.mayhem.game.GameState;
import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * 소환수·길들인 늑대의 공격 대상 선택(2026-12-17). 플레이어마다 {@link #PERIOD} tick에 한 번(서로 다른 tick) 자기 동물의 대상을 정한다.
 * <ol>
 * <li>적 플레이어: 주인과 방금 싸운 플레이어 → 게임 진행 중이고 PVP가 켜져 있으면 가까운 적 플레이어</li>
 * <li>주인이 방금 때렸거나 주인을 때린 대상</li>
 * <li>가까운 적대 몹(크리퍼 제외)</li>
 * </ol>
 * 대기실과 뒤풀이에서는 주인과 싸운 플레이어만 노린다(옆에 있는 아군을 먼저 물지 않게). 벡스는 벽을 지나다니므로 시야를 보지 않는다.
 */
public final class PetCombat {
	public static final int PERIOD = 10;
	public static final double RANGE = 24;
	/** 적대 몹을 스스로 찾는 거리 */
	public static final double ENEMY_RANGE = 16;
	/** 주인의 싸움을 기억하는 시간 */
	public static final int MEMORY_TICKS = 200;

	private record Fight(UUID player, int tick) {
	}

	/** 플레이어가 마지막으로 피해를 주고받은 다른 플레이어 */
	private static final Map<UUID, Fight> FIGHTS = ServerMemory.map();

	private PetCombat() {
	}

	public static void register() {
		DamageCredit.DEALT.register(hit -> {
			if (hit.target() instanceof ServerPlayer target && target != hit.attacker()) {
				int now = target.level().getServer().getTickCount();
				FIGHTS.put(hit.attacker().getUUID(), new Fight(target.getUUID(), now));
				FIGHTS.put(target.getUUID(), new Fight(hit.attacker().getUUID(), now));
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if ((server.getTickCount() + player.getId()) % PERIOD == 0) {
					update(player);
				}
			}
		});
	}

	/** 이 플레이어의 소환수와 길들인 늑대의 대상을 다시 정한다. */
	public static void update(ServerPlayer owner) {
		for (Companions.Kind kind : Companions.Kind.values()) {
			if (kind != Companions.Kind.GOLEM_GUARD && Companions.companion(owner, kind) instanceof Mob mob) {
				retarget(owner, mob);
			}
		}
		for (Wolf wolf : owner.level().getEntitiesOfClass(Wolf.class, owner.getBoundingBox().inflate(RANGE),
				w -> Companion.of(w) == null && w.isTame() && owner.getUUID().equals(TamerBonus.owner(w)))) {
			retarget(owner, wolf);
		}
	}

	static void retarget(ServerPlayer owner, Mob mob) {
		if (!mob.isAlive() || mob.level() != owner.level() || mob instanceof net.minecraft.world.entity.ambient.Bat) {
			return;
		}
		if (mob.isVehicle() || mob instanceof Wolf wolf && wolf.isOrderedToSit()) {
			return;
		}
		ServerLevel level = owner.level();
		LivingEntity current = mob.getTarget();
		if (current != null && !keeps(owner, mob, current, level)) {
			mob.setTarget(null);
			current = null;
		}
		LivingEntity wanted = player(owner, mob, level, current);
		if (wanted == null && !(current instanceof Player)) {
			wanted = ownerFight(owner, mob, level);
			if (wanted == null && current == null) {
				wanted = enemy(owner, mob, level);
			}
		}
		if (wanted != null && wanted != current) {
			mob.setTarget(wanted);
		}
	}

	private static TargetingConditions conditions(Mob mob, double range) {
		TargetingConditions conditions = TargetingConditions.forCombat().range(range);
		return mob instanceof Vex ? conditions.ignoreLineOfSight() : conditions;
	}

	/** 이미 잡은 대상은 벽 뒤로 숨어도 놓지 않는다(투명·거리·PVP 변화만 본다). */
	private static boolean keeps(ServerPlayer owner, Mob mob, LivingEntity target, ServerLevel level) {
		return target.level() == level && Targets.canHit(owner, target)
				&& (!(target instanceof ServerPlayer p) || hunts(owner) || fought(owner, p))
				&& TargetingConditions.forCombat().range(RANGE + 8).ignoreLineOfSight().test(level, mob, target);
	}

	/** 먼저 공격받지 않아도 적 플레이어를 찾아 공격하는 상황: 게임 진행 중 + PVP 가능(배틀로얄 평화 시간 제외) */
	static boolean hunts(ServerPlayer owner) {
		MinecraftServer server = owner.level().getServer();
		return GameState.get(server).phase() == GamePhase.RUNNING && ClearService.pvpNow(server);
	}

	private static boolean fought(ServerPlayer owner, ServerPlayer other) {
		Fight fight = FIGHTS.get(owner.getUUID());
		return fight != null && fight.player().equals(other.getUUID())
				&& owner.level().getServer().getTickCount() - fight.tick() <= MEMORY_TICKS;
	}

	private static @Nullable LivingEntity player(ServerPlayer owner, Mob mob, ServerLevel level, @Nullable LivingEntity current) {
		boolean hunts = hunts(owner);
		TargetingConditions conditions = conditions(mob, RANGE);
		ServerPlayer best = null;
		for (ServerPlayer other : level.players()) {
			boolean fought = fought(owner, other);
			if (!fought && !hunts || !Targets.canHit(owner, other) || other != current && !conditions.test(level, mob, other)) {
				continue;
			}
			if (fought) {
				return other;
			}
			if (best == null || other == current
					|| best != current && other.distanceToSqr(mob) < best.distanceToSqr(mob)) {
				best = other;
			}
		}
		return best;
	}

	/** 주인이 방금 때린 대상, 없으면 주인을 방금 때린 대상(플레이어 제외) */
	private static @Nullable LivingEntity ownerFight(ServerPlayer owner, Mob mob, ServerLevel level) {
		LivingEntity hit = owner.getLastHurtMob();
		if (owner.tickCount - owner.getLastHurtMobTimestamp() <= MEMORY_TICKS && joins(owner, mob, hit, level)) {
			return hit;
		}
		LivingEntity attacker = owner.getLastHurtByMob();
		return owner.tickCount - owner.getLastHurtByMobTimestamp() <= MEMORY_TICKS && joins(owner, mob, attacker, level) ? attacker : null;
	}

	private static boolean joins(ServerPlayer owner, Mob mob, @Nullable LivingEntity target, ServerLevel level) {
		return target != null && target != mob && !(target instanceof Player) && target.level() == level && Targets.canHit(owner, target)
				&& wants(owner, mob, target) && conditions(mob, RANGE).test(level, mob, target);
	}

	private static @Nullable LivingEntity enemy(ServerPlayer owner, Mob mob, ServerLevel level) {
		TargetingConditions conditions = conditions(mob, ENEMY_RANGE);
		// 시야 검사가 비싸므로 가까운 순서로 첫 대상만 찾는다
		return level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(ENEMY_RANGE),
				e -> e instanceof Enemy && e != mob && e.isAlive() && Companion.of(e) == null && Targets.canHit(owner, e)
						&& wants(owner, mob, e))
				.stream().sorted(Comparator.comparingDouble(e -> e.distanceToSqr(mob)))
				.filter(e -> conditions.test(level, mob, e)).findFirst().orElse(null);
	}

	private static boolean wants(ServerPlayer owner, Mob mob, LivingEntity target) {
		return !(target instanceof Creeper) && (!(mob instanceof Wolf wolf) || wolf.wantsToAttack(target, owner));
	}
}
