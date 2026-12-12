package com.mayhem.combat;

import com.mayhem.Mayhem;
import com.mayhem.augment.ModAttributes;
import com.mayhem.game.GameState;
import com.mayhem.skill.ModSounds;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.cubemob.MagmaCube;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * 불사조 {@code mayhem:phoenix}: 죽을 피해를 받으면 죽지 않고 불사조 알({@link PhoenixEgg}, 체력 {@link #EGG_HEALTH}·
 * 방어력 {@link #EGG_ARMOR})이 된다. 알 상태 동안 플레이어는 피해를 받지 않고(무적 무시 피해 제외) 알 자리에 묶이며,
 * 알은 {@link #BURN_RADIUS}칸 안 적(배틀로얄은 다른 플레이어, 그 밖은 적대 몹)을 불태운다.
 * {@link #HATCH_TICKS} 동안 알이 버티면 체력 {@link #REVIVE_HEALTH} 비율로 부활하고, 그 전에 알이 부서지면 원래 피해로 죽는다.
 * 재사용 대기 {@link #COOLDOWN_TICKS}(임시, 기획 미정). 게임 중(isPlaying)에만.
 */
public final class Phoenix {
	public static final ResourceKey<EntityType<?>> KEY = ResourceKey.create(Registries.ENTITY_TYPE, Mayhem.id("phoenix_egg"));
	public static final EntityType<PhoenixEgg> EGG = Registry.register(BuiltInRegistries.ENTITY_TYPE, KEY,
			EntityType.Builder.<PhoenixEgg>of(PhoenixEgg::new, MobCategory.MISC).sized(1.04F, 1.04F).fireImmune()
					.clientTrackingRange(8).build(KEY));
	public static final float EGG_HEALTH = 50;
	public static final float EGG_ARMOR = 10;
	public static final int HATCH_TICKS = 80;
	public static final double BURN_RADIUS = 3;
	public static final float REVIVE_HEALTH = 0.5F;
	public static final int COOLDOWN_TICKS = 6000;

	private record Egg(PhoenixEgg entity, DamageSource cause, int hatchAt) {
	}

	private static final Map<UUID, Egg> EGGS = new HashMap<>();
	/** 플레이어 → 다시 쓸 수 있는 서버 tick(메모리, 새 게임이면 서버 tick 기준이라 자연히 지남) */
	private static final Map<UUID, Integer> READY_AT = new HashMap<>();

	private Phoenix() {
	}

	public static void register() {
		FabricDefaultAttributeRegistry.register(EGG, MagmaCube.createAttributes());
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) ->
				!(entity instanceof ServerPlayer player) || !tryEgg(player, source));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof PhoenixEgg egg) {
				eggBroken(egg);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Phoenix::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Egg egg = EGGS.remove(handler.player.getUUID());
			if (egg != null) {
				egg.entity().discard();
			}
		});
	}

	/** 알 상태(피해 무시) */
	public static boolean shielded(LivingEntity entity) {
		return entity instanceof ServerPlayer && EGGS.containsKey(entity.getUUID());
	}

	private static boolean tryEgg(ServerPlayer player, DamageSource source) {
		MinecraftServer server = player.level().getServer();
		int now = server.getTickCount();
		if (EGGS.containsKey(player.getUUID()) || ModAttributes.value(player, ModAttributes.PHOENIX) <= 0
				|| source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || !GameState.get(server).isPlaying()
				|| READY_AT.getOrDefault(player.getUUID(), 0) > now) {
			return false;
		}
		ServerLevel level = player.level();
		PhoenixEgg egg = EGG.create(level, EntitySpawnReason.TRIGGERED);
		if (egg == null) {
			return false;
		}
		egg.setSize(1, true);
		egg.getAttribute(Attributes.MAX_HEALTH).setBaseValue(EGG_HEALTH);
		egg.getAttribute(Attributes.ARMOR).setBaseValue(EGG_ARMOR);
		egg.setHealth(EGG_HEALTH);
		egg.setPersistenceRequired();
		egg.setCustomName(Component.translatable("entity.mayhem.phoenix_egg"));
		egg.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0);
		level.addFreshEntity(egg);
		READY_AT.put(player.getUUID(), now + COOLDOWN_TICKS);
		EGGS.put(player.getUUID(), new Egg(egg, source, now + HATCH_TICKS));
		player.setHealth(1);
		player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, HATCH_TICKS + 5, 0, false, false, false));
		level.sendParticles(ParticleTypes.FLAME, player.getX(), player.getY() + 1, player.getZ(), 40, 0.5, 0.8, 0.5, 0.05);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.SKILL_PHOENIX, SoundSource.PLAYERS, 1F, 0.8F);
		player.sendSystemMessage(Component.translatable("mayhem.phoenix.egg"), true);
		Mayhem.LOGGER.info("{} became a phoenix egg", player.getPlainTextName());
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (EGGS.isEmpty()) {
			return;
		}
		int now = server.getTickCount();
		boolean battleRoyale = GameState.get(server).battleRoyale();
		var iterator = EGGS.entrySet().iterator();
		while (iterator.hasNext()) {
			var entry = iterator.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			Egg egg = entry.getValue();
			if (player == null || !player.isAlive()) {
				egg.entity().discard();
				iterator.remove();
				continue;
			}
			PhoenixEgg entity = egg.entity();
			if (!entity.isAlive()) {
				continue; // AFTER_DEATH가 처리한다
			}
			// 알 자리에 묶는다
			if (player.level() == entity.level()) {
				player.teleportTo(entity.getX(), entity.getY(), entity.getZ());
				player.setDeltaMovement(0, 0, 0);
			}
			embers(entity, now);
			if (now % 10 == 0) {
				burn(player, entity, battleRoyale);
			}
			if (now >= egg.hatchAt()) {
				iterator.remove();
				hatch(player, entity);
			}
		}
	}

	/** 알 둘레를 도는 불씨 3개(높이가 오르내림)와 가끔 튀는 용암 불똥. */
	private static void embers(PhoenixEgg egg, int now) {
		ServerLevel level = (ServerLevel) egg.level();
		for (int i = 0; i < 3; i++) {
			double angle = now * 0.35 + i * Math.PI * 2 / 3;
			double y = egg.getY() + 0.65 + Math.sin(now * 0.2 + i * 2.1) * 0.45;
			level.sendParticles(ParticleTypes.SMALL_FLAME, egg.getX() + Math.cos(angle) * 0.95, y,
					egg.getZ() + Math.sin(angle) * 0.95, 1, 0, 0, 0, 0);
		}
		if (now % 6 == 0) {
			level.sendParticles(ParticleTypes.LAVA, egg.getX(), egg.getY() + 0.9, egg.getZ(), 1, 0.2, 0.2, 0.2, 0);
		}
	}

	private static void burn(ServerPlayer owner, PhoenixEgg egg, boolean battleRoyale) {
		ServerLevel level = (ServerLevel) egg.level();
		level.sendParticles(ParticleTypes.FLAME, egg.getX(), egg.getY() + 0.5, egg.getZ(), 12, BURN_RADIUS / 2, 0.3,
				BURN_RADIUS / 2, 0.02);
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(egg.blockPosition()).inflate(BURN_RADIUS),
				e -> e != owner && e != egg && e.isAlive() && e.distanceToSqr(egg) <= BURN_RADIUS * BURN_RADIUS
						&& (e instanceof Enemy && !(e instanceof PhoenixEgg)
								|| battleRoyale && e instanceof Player other && !other.isSpectator()))) {
			target.igniteForSeconds(3);
		}
	}

	private static void hatch(ServerPlayer player, PhoenixEgg egg) {
		egg.discard();
		player.removeEffect(MobEffects.INVISIBILITY);
		player.setHealth(Math.max(1, player.getMaxHealth() * REVIVE_HEALTH));
		player.clearFire();
		ServerLevel level = player.level();
		level.sendParticles(ParticleTypes.FLAME, player.getX(), player.getY() + 1, player.getZ(), 60, 0.6, 1, 0.6, 0.1);
		level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, player.getX(), player.getY() + 1, player.getZ(), 30, 0.5, 0.8, 0.5, 0.3);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.SKILL_PHOENIX, SoundSource.PLAYERS, 1.2F, 1.3F);
		player.sendSystemMessage(Component.translatable("mayhem.phoenix.revived"), true);
	}

	private static void eggBroken(PhoenixEgg egg) {
		var iterator = EGGS.entrySet().iterator();
		while (iterator.hasNext()) {
			var entry = iterator.next();
			if (entry.getValue().entity() != egg) {
				continue;
			}
			iterator.remove();
			ServerPlayer player = egg.level().getServer().getPlayerList().getPlayer(entry.getKey());
			if (player != null && player.isAlive()) {
				player.removeEffect(MobEffects.INVISIBILITY);
				player.hurtServer(player.level(), entry.getValue().cause(), Float.MAX_VALUE);
			}
			return;
		}
	}

	/** 새 게임: 재사용 대기 초기화 */
	public static void reset(@Nullable ServerPlayer player) {
		if (player == null) {
			READY_AT.clear();
		} else {
			READY_AT.remove(player.getUUID());
		}
	}
}
