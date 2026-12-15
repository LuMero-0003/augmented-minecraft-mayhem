package com.mayhem.stealth;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.game.GameState;
import com.mayhem.network.ScoutPayload;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.phys.Vec3;

/**
 * 정찰병(에메랄드): 망원경으로 들여다본 생명체를 {@link #MARK_TICKS} 동안 표시해 그 플레이어에게만 벽 너머 발광으로 보여 준다
 * (S2C {@code mayhem:scout}). 배틀로얄에서 적 플레이어는 붉은색.
 */
public final class Scout {
	public static final Holder<Attribute> ATTRIBUTE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("scout"), new RangedAttribute("attribute.name.mayhem.scout", 0.0, 0.0, 1.0));
	public static final int MARK_TICKS = 600;
	public static final double RANGE = 160;
	public static final double AIM_ANGLE = Math.toRadians(2.5);

	/** 관찰자 → (표시한 개체 → 만료 tick) */
	private static final Map<UUID, Map<Entity, Integer>> MARKS = ServerMemory.map();
	private static final Map<UUID, ScoutPayload> LAST_SENT = ServerMemory.map();

	private Scout() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(ScoutPayload.TYPE, ScoutPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(Scout::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			MARKS.remove(handler.player.getUUID());
			LAST_SENT.remove(handler.player.getUUID());
		});
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (now % 2 == 0 && player.isScoping() && player.getAttributeValue(ATTRIBUTE) > 0) {
				Entity seen = look(player);
				if (seen != null) {
					MARKS.computeIfAbsent(player.getUUID(), id -> new LinkedHashMap<>()).put(seen, now + MARK_TICKS);
				}
			}
			if (now % 10 == 0) {
				send(player, now);
			}
		}
	}

	/** 망원경 조준선에 가장 가까운(각도 {@link #AIM_ANGLE} 안, 보이는) 생명체 */
	public static Entity look(ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		return player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RANGE),
						e -> e != player && e.isAlive() && !e.isSpectator() && e.distanceToSqr(player) <= RANGE * RANGE
								&& angle(eye, look, e) < AIM_ANGLE && player.hasLineOfSight(e))
				.stream().min(Comparator.comparingDouble(e -> angle(eye, look, e))).orElse(null);
	}

	private static double angle(Vec3 eye, Vec3 look, Entity e) {
		Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
		return Math.acos(Math.max(-1, Math.min(1, to.normalize().dot(look))));
	}

	/** 다른 증강이 개체를 ticks 동안 표시(발광)한다(사냥꾼 추적자의 눈). */
	public static void mark(ServerPlayer viewer, Entity entity, int ticks) {
		MARKS.computeIfAbsent(viewer.getUUID(), id -> new LinkedHashMap<>())
				.put(entity, viewer.level().getServer().getTickCount() + ticks);
	}

	public static void unmark(ServerPlayer viewer, Entity entity) {
		Map<Entity, Integer> marks = MARKS.get(viewer.getUUID());
		if (marks != null) {
			marks.remove(entity);
		}
	}

	public static boolean marked(ServerPlayer viewer, Entity entity) {
		Map<Entity, Integer> marks = MARKS.get(viewer.getUUID());
		return marks != null && marks.containsKey(entity);
	}

	private static void send(ServerPlayer player, int now) {
		Map<Entity, Integer> marks = MARKS.getOrDefault(player.getUUID(), Map.of());
		marks.entrySet().removeIf(e -> e.getValue() <= now || e.getKey().isRemoved() || !e.getKey().isAlive());
		boolean battleRoyale = GameState.get(player.level().getServer()).battleRoyale();
		List<Integer> ids = new ArrayList<>();
		List<Integer> red = new ArrayList<>();
		for (Entity entity : marks.keySet()) {
			if (entity.level() != player.level() || ids.size() >= ScoutPayload.MAX) {
				continue;
			}
			ids.add(entity.getId());
			if (battleRoyale && entity instanceof ServerPlayer) {
				red.add(entity.getId());
			}
		}
		ScoutPayload payload = new ScoutPayload(ids, red);
		if (payload.equals(LAST_SENT.getOrDefault(player.getUUID(), new ScoutPayload(List.of(), List.of())))
				|| !ServerPlayNetworking.canSend(player, ScoutPayload.TYPE)) {
			return;
		}
		LAST_SENT.put(player.getUUID(), payload);
		ServerPlayNetworking.send(player, payload);
	}

	public static void init() {
	}
}
