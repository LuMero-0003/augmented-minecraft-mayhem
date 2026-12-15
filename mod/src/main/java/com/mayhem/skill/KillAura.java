package com.mayhem.skill;

import com.mayhem.Mayhem;
import com.mayhem.game.GameState;
import java.util.Comparator;
import java.util.Optional;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.monster.Enemy;

/**
 * 킬 오라: 속성 {@code mayhem:kill_aura} = 공격력 대비 피해 비율(0이면 끔). {@link #PERIOD} tick마다
 * {@link #RANGE}칸 안의 적(적대 몹) 하나를 자동으로 공격한다(가장 가까운 것, 시야가 닿는 것만).
 * 전투 중(CombatTracker)에만 공격하며, 일반 공격 판정 증강 피해(AugmentDamage: 무적 시간 무시, 치명타 가능)다. 공격 가능한 플레이어를 먼저 노린다(배틀로얄). 다른 트리거로 연쇄되지 않는다.
 */
public final class KillAura {
	public static final int PERIOD = 20;
	public static final double RANGE = 3.0;
	public static final Holder<Attribute> ATTRIBUTE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("kill_aura"), new RangedAttribute("attribute.name.mayhem.kill_aura", 0.0, 0.0, 10.0));
	public static final Holder<Attribute> PLAYERS = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("kill_aura_players"), new RangedAttribute("attribute.name.mayhem.kill_aura_players", 0.0, 0.0, 1.0));

	private KillAura() {
	}

	/** 플레이어가 먼저 때린 비적대 생명체(동물·주민 등) → 때린 플레이어들. 킬 오라는 적대 몹·플레이어 말고는 여기 있는 대상만 친다. */
	private static final java.util.Map<LivingEntity, java.util.Set<java.util.UUID>> PROVOKED = new java.util.WeakHashMap<>();

	public static void register() {
		com.mayhem.combat.DamageCredit.DEALT.register(hit -> {
			if (!(hit.target() instanceof Enemy) && !(hit.target() instanceof ServerPlayer)) {
				PROVOKED.computeIfAbsent(hit.target(), k -> new java.util.HashSet<>()).add(hit.attacker().getUUID());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PERIOD != 0 || !GameState.get(server).allowsSkills()) {
				return;
			}
			server.getPlayerList().getPlayers().forEach(KillAura::tick);
		});
	}

	private static double value(ServerPlayer player, Holder<Attribute> attribute) {
		AttributeInstance instance = player.getAttribute(attribute);
		return instance == null ? 0 : instance.getValue();
	}

	public static void tick(ServerPlayer player) {
		double ratio = value(player, ATTRIBUTE);
		if (ratio <= 0 || !player.isAlive() || player.isSpectator() || !com.mayhem.augment.CombatTracker.inCombat(player)) {
			return;
		}
		target(player).ifPresent(target -> strike(player, target, (float) (player.getAttributeValue(Attributes.ATTACK_DAMAGE) * ratio)));
	}

	/**
	 * 대상: 증강 대상(Targets.canHit) 중 적대 몹, 플레이어(플레이어 우선 속성이 있을 때만), 그리고 이 플레이어가 먼저 때린 동물·주민 등.
	 * 우선순위 Targets.PRIORITY, 같은 순위는 가까운 것.
	 */
	public static Optional<LivingEntity> target(ServerPlayer player) {
		var box = player.getBoundingBox().inflate(RANGE);
		var candidates = player.level().getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive()
				&& !e.isSpectator() && player.distanceTo(e) <= RANGE + e.getBbWidth() / 2 && player.hasLineOfSight(e));
		boolean players = value(player, PLAYERS) > 0;
		return candidates.stream().filter(e -> com.mayhem.combat.Targets.canHit(player, e) && (e instanceof ServerPlayer ? players
				: e instanceof Enemy || PROVOKED.getOrDefault(e, java.util.Set.of()).contains(player.getUUID())))
				.min(com.mayhem.combat.Targets.PRIORITY.thenComparingDouble(player::distanceToSqr));
	}

	static void strike(ServerPlayer player, LivingEntity target, float damage) {
		ServerLevel level = player.level();
		SkillService.runGuarded(() -> com.mayhem.combat.AugmentDamage.deal(player, target, player.damageSources().playerAttack(player), damage, true));
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY(0.5), target.getZ(), 1, 0, 0, 0, 0);
	}
}
