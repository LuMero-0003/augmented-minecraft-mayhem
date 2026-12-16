package com.mayhem.combat;

import com.mayhem.ServerMemory;
import com.mayhem.augment.BuffTimers;
import com.mayhem.augment.ModAttributes;
import com.mayhem.game.GameState;
import com.mayhem.skill.ModSounds;
import com.mayhem.skill.Skill;
import com.mayhem.skill.Skills;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * 불굴 시너지·생존 증강(2026-12-14). 죽을 피해를 막는 효과는 모두 {@code ALLOW_DEATH}에서 체력 1로 남긴다.
 * <ul>
 * <li>{@code drown_guard}(Drowning): 익사로는 죽지 않는다(체력 1).</li>
 * <li>{@code last_stand}(최후의 저항): 3초 무적 + BuffTimers "last_stand"(scaled source last_stand로 공격력 ×2), 끝나면 체력 1. 재사용 5분.</li>
 * <li>{@code death_guard}(불굴 3): 1초 무적. 재사용 3분.</li>
 * <li>{@code miracle}(기적): 16칸 안 아군 플레이어가 죽을 피해를 받으면 체력 1. 아군마다 10분에 1번.</li>
 * <li>{@code prayer}(기도): 아무 행동도 하지 않으면 3초마다 값만큼 회복. 부활 뒤 BuffTimers "respawn"(불굴 4).</li>
 * <li>무적 중에는 모든 피해를 막고 해로운 효과를 지운다({@link #invulnerable}, 슈퍼히어로 착지도 씀).</li>
 * </ul>
 * 재사용 대기는 메모리(서버 재시작 시 초기화).
 */
public final class Survivor {
	public static final int LAST_STAND_TICKS = 60;
	public static final int LAST_STAND_COOLDOWN = 6000;
	public static final int DEATH_GUARD_TICKS = 20;
	public static final int DEATH_GUARD_COOLDOWN = 3600;
	public static final double MIRACLE_RADIUS = 16;
	public static final int MIRACLE_COOLDOWN = 12000;
	public static final int PRAYER_TICKS = 60;
	public static final double BLESSING_RADIUS = 8;

	private static final Map<UUID, Integer> INVULNERABLE_UNTIL = ServerMemory.map();
	private static final Map<UUID, Integer> LAST_STAND_END = ServerMemory.map();
	private static final Map<String, Integer> COOLDOWN_UNTIL = ServerMemory.map();
	private record Pose(Vec3 pos, float yRot, float xRot) {
	}
	private static final Map<UUID, Pose> LAST_POSE = ServerMemory.map();
	private static final Map<UUID, Integer> STILL_TICKS = ServerMemory.map();

	private Survivor() {
	}

	public static void register() {
		ServerLivingEntityEvents.ALLOW_DEATH.register(Survivor::allowDeath);
		// 역행(게임당 1번)은 재사용되는 죽음 방지가 모두 실패한 뒤에만 쓴다
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !(entity instanceof ServerPlayer player)
				|| !com.mayhem.augment.MiscPassives.rewindDeath(player, source));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !isInvulnerable(entity, source));
		ServerPlayerEvents.AFTER_RESPAWN.register(com.mayhem.Mayhem.AFTER_COPY, (oldPlayer, newPlayer, alive) -> BuffTimers.mark(newPlayer, "respawn"));
		ServerTickEvents.END_SERVER_TICK.register(Survivor::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			INVULNERABLE_UNTIL.remove(id);
			LAST_STAND_END.remove(id);
			LAST_POSE.remove(id);
			STILL_TICKS.remove(id);
		});
	}

	private static int now(LivingEntity entity) {
		return entity.level().getServer().getTickCount();
	}

	/** 무적 시간을 준다(그동안 모든 피해 무시·해로운 효과 제거). */
	public static void invulnerable(LivingEntity entity, int ticks) {
		INVULNERABLE_UNTIL.merge(entity.getUUID(), now(entity) + ticks, Math::max);
	}

	public static boolean invulnerableNow(LivingEntity entity) {
		return now(entity) < INVULNERABLE_UNTIL.getOrDefault(entity.getUUID(), 0);
	}

	private static boolean isInvulnerable(LivingEntity entity, DamageSource source) {
		Integer until = INVULNERABLE_UNTIL.get(entity.getUUID());
		return until != null && now(entity) < until && !source.is(DamageTypes.FELL_OUT_OF_WORLD)
				&& !source.is(DamageTypes.GENERIC_KILL);
	}

	/** 새 게임·디버그: 최후의 저항·죽음 버티기·기적 재사용 대기 초기화 */
	public static void resetCooldowns(ServerPlayer player) {
		String id = player.getUUID().toString();
		COOLDOWN_UNTIL.keySet().removeIf(key -> key.contains(id));
	}

	private static boolean ready(String key, LivingEntity entity) {
		return now(entity) >= COOLDOWN_UNTIL.getOrDefault(key, 0);
	}

	private static boolean allowDeath(LivingEntity entity, DamageSource source, float amount) {
		if (source.is(DamageTypes.FELL_OUT_OF_WORLD) || source.is(DamageTypes.GENERIC_KILL)
				|| !GameState.get(entity.level().getServer()).allowsSkills()) {
			return true;
		}
		if (entity instanceof ServerPlayer player) {
			if (source.is(DamageTypes.DROWN) && ModAttributes.value(player, ModAttributes.DROWN_GUARD) > 0) {
				player.setHealth(1);
				return false;
			}
			String key = player.getUUID() + "#last_stand";
			if (ModAttributes.value(player, ModAttributes.LAST_STAND) > 0 && ready(key, player)) {
				COOLDOWN_UNTIL.put(key, now(player) + LAST_STAND_COOLDOWN);
				player.setHealth(1);
				invulnerable(player, LAST_STAND_TICKS);
				LAST_STAND_END.put(player.getUUID(), now(player) + LAST_STAND_TICKS);
				BuffTimers.mark(player, "last_stand");
				player.level().sendParticles(ParticleTypes.TOTEM_OF_UNDYING, player.getX(), player.getY() + 1, player.getZ(), 40, 0.5, 0.8,
						0.5, 0.3);
				Skills.sound(player, ModSounds.SKILL_LAST_STAND, 1F);
				Skills.cue(player, "rage", 40);
				player.sendSystemMessage(Component.translatable("mayhem.survivor.last_stand"), true);
				return false;
			}
			key = player.getUUID() + "#death_guard";
			if (ModAttributes.value(player, ModAttributes.DEATH_GUARD) > 0 && ready(key, player)) {
				COOLDOWN_UNTIL.put(key, now(player) + DEATH_GUARD_COOLDOWN);
				player.setHealth(1);
				invulnerable(player, DEATH_GUARD_TICKS);
				player.level().sendParticles(ParticleTypes.ENCHANTED_HIT, player.getX(), player.getY() + 1, player.getZ(), 20, 0.4, 0.6, 0.4,
						0.2);
				Skills.sound(player, ModSounds.SKILL_SECOND_WIND, 1F);
				player.sendSystemMessage(Component.translatable("mayhem.survivor.death_guard"), true);
				return false;
			}
			for (ServerPlayer saint : player.level().players()) {
				if (saint == player || ModAttributes.value(saint, ModAttributes.MIRACLE) <= 0 || !saint.isAlive()
						|| saint.distanceToSqr(player) > MIRACLE_RADIUS * MIRACLE_RADIUS || !Cleric.ally(saint, player)) {
					continue;
				}
				key = saint.getUUID() + "#miracle#" + player.getUUID();
				if (!ready(key, player)) {
					continue;
				}
				COOLDOWN_UNTIL.put(key, now(player) + MIRACLE_COOLDOWN);
				player.setHealth(1);
				invulnerable(player, 10);
				com.mayhem.fx.SkillFx.spawn(player.level(), player.position(), "divine", 1.2F, 20, player);
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.SKILL_MIRACLE, SoundSource.PLAYERS, 1F, 1F);
				player.sendSystemMessage(Component.translatable("mayhem.survivor.miracle", saint.getDisplayName()));
				saint.sendSystemMessage(Component.translatable("mayhem.survivor.miracle_saved", player.getDisplayName()), true);
				return false;
			}
		}
		return true;
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		INVULNERABLE_UNTIL.values().removeIf(until -> until < now);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (INVULNERABLE_UNTIL.containsKey(player.getUUID())) {
				player.getActiveEffects().stream().filter(e -> e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL)
						.map(MobEffectInstance::getEffect).toList().forEach(player::removeEffect);
				player.clearFire();
			}
			Integer end = LAST_STAND_END.get(player.getUUID());
			if (end != null && now >= end) {
				LAST_STAND_END.remove(player.getUUID());
				if (player.isAlive()) {
					player.setHealth(1);
				}
			}
			trackStillness(player);
			double prayer = ModAttributes.value(player, ModAttributes.PRAYER);
			int still = stillTicks(player);
			if (prayer > 0 && still > 0 && still % PRAYER_TICKS == 0 && player.isAlive()
					&& player.getHealth() < player.getMaxHealth() && GameState.get(server).allowsSkills()) {
				player.heal((float) prayer);
				player.level().sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 2.1, player.getZ(), 4, 0.2, 0.1, 0.2, 0.01);
			}
		}
	}

	/** 아무 행동도 하지 않은 tick 수(움직임·시선·입력·아이템 사용이 없음) */
	public static int stillTicks(ServerPlayer player) {
		return STILL_TICKS.getOrDefault(player.getUUID(), 0);
	}

	private static void trackStillness(ServerPlayer player) {
		Pose pose = new Pose(player.position(), player.getYRot(), player.getXRot());
		Pose last = LAST_POSE.put(player.getUUID(), pose);
		var input = player.getLastClientInput();
		boolean idle = last != null && last.pos().distanceToSqr(pose.pos()) < 1.0E-4 && Math.abs(last.yRot() - pose.yRot()) < 0.5F
				&& Math.abs(last.xRot() - pose.xRot()) < 0.5F && !input.forward() && !input.backward() && !input.left() && !input.right()
				&& !input.jump() && !input.shift() && !player.isUsingItem() && !player.isSwinging();
		STILL_TICKS.put(player.getUUID(), idle ? STILL_TICKS.getOrDefault(player.getUUID(), 0) + 1 : 0);
	}

	/** 축복(액티브): 8칸 안 아군에게 저항 I 30초 */
	public static boolean blessing(Skill.Context c) {
		ServerPlayer player = c.player();
		int ticks = Math.round(600 * c.power());
		for (LivingEntity ally : Cleric.allies(player, BLESSING_RADIUS)) {
			ally.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, ticks, 0), player);
			player.level().sendParticles(ParticleTypes.END_ROD, ally.getX(), ally.getY() + ally.getBbHeight() + 0.3, ally.getZ(), 6, 0.3,
					0.2, 0.3, 0.02);
		}
		com.mayhem.fx.SkillFx.spawn(player.level(), player.position(), "heal_bell", (float) BLESSING_RADIUS, 20, null);
		Skills.sound(player, ModSounds.SKILL_BLESSING, 1F);
		return true;
	}
}
