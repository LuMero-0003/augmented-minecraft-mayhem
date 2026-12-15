package com.mayhem.cheat;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.AugmentService;
import com.mayhem.game.GameState;
import com.mayhem.mixin.MobAccessor;
import com.mayhem.pet.Companion;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.monster.Vex;

/**
 * 치트 시너지 4단계 "밴 웨이브": 속성 {@code mayhem:ban_wave} &gt; 0인 플레이어에게 {@link #ROLL_TICKS}마다
 * {@link #CHANCE} 확률로 그 플레이어만 쫓는 관리자(벡스, 벽 통과)가 나온다. 처치한 플레이어는 증강 조각 {@link #REWARD}개.
 * {@link #LIFE_TICKS}가 지나거나 대상이 죽거나 나가면 사라지고, 사라진 뒤 {@link #COOLDOWN_TICKS} 동안은 굴리지 않는다.
 * 게임 진행 중에만, 상태는 메모리(저장 안 함). 수치는 모두 임시.
 */
public final class BanWave {
	public static final int ROLL_TICKS = 1200;
	public static final float CHANCE = 0.1F;
	public static final int LIFE_TICKS = 3600;
	public static final int COOLDOWN_TICKS = 12000;
	public static final int REWARD = 2;
	public static final String KIND = "admin";
	public static final Holder<Attribute> ATTRIBUTE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("ban_wave"), new RangedAttribute("attribute.name.mayhem.ban_wave", 0.0, 0.0, 1.0));

	private static final class State {
		UUID admin;
		int spawnedAt;
		int nextRoll;
	}

	private static final Map<UUID, State> STATES = ServerMemory.map();
	private static boolean spawning;

	private BanWave() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 0) {
				server.getPlayerList().getPlayers().forEach(BanWave::tick);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (Companion.is(entity, KIND)) {
				if (com.mayhem.pet.TamerBonus.creditedPlayer(entity.level().getServer(), source.getEntity()) instanceof ServerPlayer killer) {
					AugmentService.addFragments(killer, REWARD);
					killer.sendSystemMessage(Component.translatable("mayhem.ban_wave.killed", REWARD)
							.withStyle(ChatFormatting.GOLD), false);
					if (killer.getUUID().equals(Companion.of(entity).owner())) {
						com.mayhem.augment.ModAdvancements.award(killer, com.mayhem.augment.ModAdvancements.BAN_WAVE);
					}
				}
				ended(entity.level().getServer(), Companion.of(entity).owner());
			}
			onTargetDeath(entity);
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (Companion.is(entity, KIND) && !spawning) {
				State state = STATES.get(Companion.of(entity).owner());
				if (state == null || !entity.getUUID().equals(state.admin)) {
					entity.discard();
				} else {
					setupTarget((Vex) entity);
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> remove(server, handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (UUID id : STATES.keySet().toArray(UUID[]::new)) {
				remove(server, id);
			}
		});
	}

	private static boolean active(ServerPlayer player) {
		AttributeInstance attr = player.getAttribute(ATTRIBUTE);
		return attr != null && attr.getValue() > 0 && player.isAlive() && !player.isSpectator()
				&& GameState.get(player.level().getServer()).isPlaying();
	}

	static void tick(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		int now = server.getTickCount();
		State state = STATES.get(player.getUUID());
		Entity admin = state == null || state.admin == null ? null : find(server, state.admin);
		if (admin != null) {
			if (!active(player) || now - state.spawnedAt >= LIFE_TICKS || admin.level() != player.level()) {
				despawn(admin);
				ended(server, player.getUUID());
				return;
			}
			chase(player, (Vex) admin);
			return;
		}
		if (state != null && state.admin != null) {
			// 개체가 사라졌다(청크 언로드 등)
			ended(server, player.getUUID());
			return;
		}
		if (!active(player)) {
			return;
		}
		state = STATES.computeIfAbsent(player.getUUID(), k -> new State());
		if (state.nextRoll == 0) {
			state.nextRoll = now + ROLL_TICKS;
		}
		if (now >= state.nextRoll) {
			state.nextRoll = now + ROLL_TICKS;
			if (player.getRandom().nextFloat() < CHANCE) {
				spawn(player);
			}
		}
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

	/** 관리자를 대상 근처(12칸)에 소환한다. 테스트도 이 경로를 쓴다. */
	public static Vex spawn(ServerPlayer player) {
		ServerLevel level = player.level();
		Vex vex = EntityTypes.VEX.create(level, EntitySpawnReason.MOB_SUMMONED);
		double angle = player.getRandom().nextDouble() * Math.PI * 2;
		double x = player.getX() + Math.cos(angle) * 12;
		double z = player.getZ() + Math.sin(angle) * 12;
		if (!level.hasChunkAt(net.minecraft.core.BlockPos.containing(x, player.getY(), z))) {
			// 그 자리 청크가 로드되지 않았으면 추가가 조용히 실패하므로 플레이어 위에 소환한다
			x = player.getX();
			z = player.getZ();
		}
		vex.snapTo(x, player.getY() + 3, z, 0, 0);
		vex.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
		vex.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(6);
		vex.getAttribute(Attributes.SCALE).setBaseValue(1.5);
		vex.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(64);
		vex.setHealth(vex.getMaxHealth());
		vex.setCustomName(Component.translatable("mayhem.ban_wave.admin").withStyle(ChatFormatting.RED));
		vex.setCustomNameVisible(true);
		vex.setGlowingTag(true);
		vex.setPersistenceRequired();
		vex.setAttached(Companion.ATTACHMENT, new Companion(player.getUUID(), KIND));
		State state = STATES.computeIfAbsent(player.getUUID(), k -> new State());
		spawning = true;
		try {
			level.addFreshEntity(vex);
		} finally {
			spawning = false;
		}
		state.admin = vex.getUUID();
		state.spawnedAt = level.getServer().getTickCount();
		setupTarget(vex);
		vex.setTarget(player);
		player.sendSystemMessage(Component.translatable("mayhem.ban_wave.spawned").withStyle(ChatFormatting.RED), false);
		level.playSound(null, player.blockPosition(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 0.6F, 1.4F);
		return vex;
	}

	/** 바닐라 목표 선택(주변 플레이어·주인 목표 따라가기)을 지운다. 목표는 {@link #chase}가 매초 대상으로 맞춘다. */
	private static void setupTarget(Vex vex) {
		((MobAccessor) vex).mayhem$targetSelector().removeAllGoals(goal -> true);
	}

	private static void chase(ServerPlayer player, Vex vex) {
		if (vex.distanceTo(player) > 40) {
			double angle = player.getRandom().nextDouble() * Math.PI * 2;
			vex.teleportTo(player.getX() + Math.cos(angle) * 16, player.getY() + 3, player.getZ() + Math.sin(angle) * 16);
		}
		vex.setTarget(player);
	}

	private static void despawn(Entity admin) {
		admin.level().playSound(null, admin.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 0.8F, 0.6F);
		admin.discard();
	}

	/** 관리자가 퇴장(처치·시간·대상 사망)하면 쿨다운을 건다. */
	private static void ended(MinecraftServer server, UUID target) {
		State state = STATES.get(target);
		if (state == null) {
			return;
		}
		state.admin = null;
		state.nextRoll = server.getTickCount() + COOLDOWN_TICKS;
	}

	private static void remove(MinecraftServer server, UUID target) {
		State state = STATES.remove(target);
		if (state != null && state.admin != null) {
			Entity admin = find(server, state.admin);
			if (admin != null) {
				admin.discard();
			}
		}
	}

	/** 대상이 죽으면 관리자도 퇴장한다. */
	private static void onTargetDeath(LivingEntity entity) {
		if (entity instanceof ServerPlayer player) {
			State state = STATES.get(player.getUUID());
			Entity admin = state == null || state.admin == null ? null : find(player.level().getServer(), state.admin);
			if (admin != null) {
				despawn(admin);
				ended(player.level().getServer(), player.getUUID());
			}
		}
	}

	public static Entity admin(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		return state == null || state.admin == null ? null : find(player.level().getServer(), state.admin);
	}
}
