package com.mayhem.skill;

import com.mayhem.ServerMemory;
import com.mayhem.augment.BuffTimers;
import com.mayhem.augment.ModAttributes;
import com.mayhem.combat.Targets;
import com.mayhem.fx.SkillFx;
import com.mayhem.game.GameState;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 공허술사 시너지·증강(2026-12-14).
 * <ul>
 * <li>{@code pearl_safe}: 엔더 진주 피해 없음. {@code pearl_cooldown_cut}: 진주 재사용 대기 감소(바닐라 1초).</li>
 * <li>{@link #onTeleport}: 순간이동 스킬·그림자 밟기·되감기·공허 걸음·엔더 진주가 부른다. BuffTimers "teleport"(scaled source
 * teleported), {@code teleport_guard}(2초 동안 받는 피해 감소, {@link com.mayhem.combat.NewDamageMods}), {@code teleport_well}(도착 지점
 * 0.5초 미니 중력장).</li>
 * <li>{@code void_step}: 웅크린 채 점프하면 시선 방향 4칸 순간이동(재사용 {@link #VOID_STEP_COOLDOWN}).</li>
 * <li>{@code black_hole_arrow}: 내 화살이 맞은 곳에 1초 미니 중력장(재사용 {@link #ARROW_WELL_COOLDOWN}).</li>
 * </ul>
 */
public final class Voidwalker {
	public static final int PEARL_COOLDOWN = 20;
	public static final int GUARD_TICKS = 40;
	public static final int VOID_STEP_COOLDOWN = 160;
	public static final int ARROW_WELL_COOLDOWN = 200;
	public static final double WELL_RADIUS = 4;

	private record MiniWell(UUID owner, ServerLevel level, Vec3 center, int end) {
	}

	private static final List<MiniWell> WELLS = ServerMemory.list();
	private static final List<ServerPlayer> PEARL_COOLDOWNS = ServerMemory.list();
	private static final Map<UUID, Boolean> JUMP_WAS = ServerMemory.map();
	private static final Map<UUID, Integer> VOID_STEP_AT = ServerMemory.map();
	/** 마지막으로 땅에 있던 서버 tick: 점프 입력이 처리될 때는 이동 패킷으로 이미 땅을 떠나 있다. */
	private static final Map<UUID, Integer> GROUND_AT = ServerMemory.map();
	private static final int GROUND_GRACE = 4;
	private static final Map<UUID, Integer> ARROW_WELL_AT = ServerMemory.map();

	private Voidwalker() {
	}

	public static void register() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer player && source.is(DamageTypes.ENDER_PEARL)) {
				onTeleport(player);
				return ModAttributes.value(player, ModAttributes.PEARL_SAFE) <= 0;
			}
			return true;
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof ThrownEnderpearl pearl && pearl.getOwner() instanceof ServerPlayer player
					&& ModAttributes.value(player, ModAttributes.PEARL_COOLDOWN_CUT) > 0) {
				// 바닐라가 use 뒤에 재사용 대기를 덮어쓰므로 tick 끝에 다시 건다
				PEARL_COOLDOWNS.add(player);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Voidwalker::tick);
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : PEARL_COOLDOWNS) {
			double cut = Math.min(1, ModAttributes.value(player, ModAttributes.PEARL_COOLDOWN_CUT));
			ItemStack pearl = new ItemStack(Items.ENDER_PEARL);
			player.getCooldowns().removeCooldown(player.getCooldowns().getCooldownGroup(pearl));
			int ticks = (int) Math.round(PEARL_COOLDOWN * (1 - cut));
			if (ticks > 0) {
				player.getCooldowns().addCooldown(pearl, ticks);
			}
		}
		PEARL_COOLDOWNS.clear();
		int now = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			voidStep(player, now);
		}
		WELLS.removeIf(well -> tickWell(server, well, now));
	}

	/** 모든 순간이동 뒤 */
	public static void onTeleport(ServerPlayer player) {
		BuffTimers.mark(player, "teleport");
		if (ModAttributes.value(player, ModAttributes.TELEPORT_WELL) > 0) {
			miniWell(player, player.position().add(0, 1, 0), 10);
		}
	}

	/** 짧은 미니 중력장: 반경 {@link #WELL_RADIUS} 안 대상을 끌어당긴다(피해 없음). */
	public static void miniWell(ServerPlayer owner, Vec3 center, int ticks) {
		ServerLevel level = owner.level();
		WELLS.add(new MiniWell(owner.getUUID(), level, center, level.getServer().getTickCount() + ticks));
		SkillFx.spawn(level, center, "gravity_well", (float) WELL_RADIUS * 0.5F, ticks, null);
		level.playSound(null, center.x, center.y, center.z, ModSounds.SKILL_GRAVITY_PULL, SoundSource.PLAYERS, 1F, 1.4F);
	}

	private static boolean tickWell(MinecraftServer server, MiniWell well, int now) {
		ServerPlayer owner = server.getPlayerList().getPlayer(well.owner());
		if (now >= well.end() || owner == null || owner.level() != well.level()) {
			return true;
		}
		for (LivingEntity e : well.level().getEntitiesOfClass(LivingEntity.class, new AABB(well.center(), well.center()).inflate(WELL_RADIUS),
				e -> Targets.canHit(owner, e) && e.getBoundingBox().getCenter().distanceToSqr(well.center()) <= WELL_RADIUS * WELL_RADIUS)) {
			Vec3 to = well.center().subtract(e.getBoundingBox().getCenter());
			double distance = to.length();
			if (distance > 0.3) {
				e.setDeltaMovement(e.getDeltaMovement().scale(0.5).add(to.normalize().scale(Math.min(distance, 0.45))));
				e.needsSync = true;
			}
		}
		well.level().sendParticles(ParticleTypes.REVERSE_PORTAL, well.center().x, well.center().y, well.center().z, 8, 0.6, 0.6, 0.6, 0.05);
		return false;
	}

	private static void voidStep(ServerPlayer player, int now) {
		boolean jump = player.getLastClientInput().jump();
		boolean was = Boolean.TRUE.equals(JUMP_WAS.put(player.getUUID(), jump));
		if (player.onGround()) {
			GROUND_AT.put(player.getUUID(), now);
		}
		boolean grounded = now - GROUND_AT.getOrDefault(player.getUUID(), now - GROUND_GRACE - 1) <= GROUND_GRACE;
		if (!jump || was || !player.getLastClientInput().shift() || !grounded
				|| ModAttributes.value(player, ModAttributes.VOID_STEP) <= 0 || player.isSpectator()
				|| !GameState.get(player.level().getServer()).allowsSkills()
				|| now < VOID_STEP_AT.getOrDefault(player.getUUID(), 0)) {
			return;
		}
		double blocks = ModAttributes.value(player, ModAttributes.VOID_STEP);
		if (Skills.get("teleport").run(new Skill.Context(player, (float) (blocks / Skills.TELEPORT_RANGE), null, 0))) {
			VOID_STEP_AT.put(player.getUUID(), now + VOID_STEP_COOLDOWN);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.SKILL_VOID_STEP, SoundSource.PLAYERS, 0.8F,
					1F);
		}
	}

	/** AbstractArrowMixin: 화살이 블록·대상에 맞았을 때 */
	public static void onArrowHit(AbstractArrow arrow, Vec3 at) {
		if (!(arrow.getOwner() instanceof ServerPlayer player) || ModAttributes.value(player, ModAttributes.BLACK_HOLE_ARROW) <= 0
				|| !com.mayhem.combat.Archery.arrowEffects(arrow)) {
			return;
		}
		int now = player.level().getServer().getTickCount();
		if (now < ARROW_WELL_AT.getOrDefault(player.getUUID(), 0)) {
			return;
		}
		ARROW_WELL_AT.put(player.getUUID(), now + ARROW_WELL_COOLDOWN);
		miniWell(player, at, 20);
	}

	public static void clear(UUID player) {
		JUMP_WAS.remove(player);
		VOID_STEP_AT.remove(player);
		GROUND_AT.remove(player);
		ARROW_WELL_AT.remove(player);
	}
}
