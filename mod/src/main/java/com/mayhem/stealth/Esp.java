package com.mayhem.stealth;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.network.EspPayload;
import java.util.ArrayList;
import java.util.Comparator;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.ContainerEntity;

/**
 * ESP: 속성 {@code mayhem:esp} = 반경(칸, 0이면 끔). {@link #PERIOD} tick마다 반경 안의 생명체(플레이어·갑옷 거치대 제외)와
 * 전리품·화물이 남은 상자 수레를 찾아 S2C로 보내고, 클라이언트가 바닐라 발광 테두리로 벽 너머에 표시한다.
 * {@code mayhem:esp_players} &gt; 0이면 플레이어도 표시한다(배틀로얄 추가 효과).
 */
public final class Esp {
	public static final int PERIOD = 10;
	public static final Holder<Attribute> ATTRIBUTE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("esp"), new RangedAttribute("attribute.name.mayhem.esp", 0.0, 0.0, 64.0));
	public static final Holder<Attribute> PLAYERS = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("esp_players"), new RangedAttribute("attribute.name.mayhem.esp_players", 0.0, 0.0, 1.0));
	private static final Map<UUID, List<Integer>> LAST_SENT = ServerMemory.map();

	private Esp() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(EspPayload.TYPE, EspPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PERIOD == 0) {
				server.getPlayerList().getPlayers().forEach(Esp::update);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST_SENT.remove(handler.player.getUUID()));
	}

	private static double value(ServerPlayer player, Holder<Attribute> attribute) {
		AttributeInstance instance = player.getAttribute(attribute);
		return instance == null ? 0 : instance.getValue();
	}

	static void update(ServerPlayer player) {
		double radius = player.isSpectator() ? 0 : value(player, ATTRIBUTE);
		List<Integer> found = radius > 0 ? scan(player, radius) : List.of();
		if (found.equals(LAST_SENT.getOrDefault(player.getUUID(), List.of()))
				|| !ServerPlayNetworking.canSend(player, EspPayload.TYPE)) {
			return;
		}
		if (found.isEmpty()) {
			LAST_SENT.remove(player.getUUID());
		} else {
			LAST_SENT.put(player.getUUID(), found);
		}
		ServerPlayNetworking.send(player, new EspPayload(found));
	}

	public static boolean visible(ServerPlayer viewer, Entity entity, boolean players) {
		if (entity == viewer || entity.isSpectator() || !entity.isAlive()) {
			return false;
		}
		if (entity instanceof Player) {
			return players;
		}
		if (entity instanceof ContainerEntity container && !(entity instanceof LivingEntity)) {
			// 상자 수레: 아직 전리품이 남았거나(루트 테이블) 화물이 실린 것만
			return container.getContainerLootTable() != null || !container.isEmpty();
		}
		return entity instanceof LivingEntity && !(entity instanceof ArmorStand);
	}

	/** 가까운 순, 최대 {@link EspPayload#MAX}개 엔티티 id. */
	public static List<Integer> scan(ServerPlayer player, double radius) {
		boolean players = value(player, PLAYERS) > 0;
		List<Entity> found = new ArrayList<>(player.level().getEntities(player, player.getBoundingBox().inflate(radius),
				e -> e.distanceToSqr(player) <= radius * radius && visible(player, e, players)));
		found.sort(Comparator.comparingDouble(player::distanceToSqr));
		return found.stream().limit(EspPayload.MAX).map(Entity::getId).toList();
	}
}
